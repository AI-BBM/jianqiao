export const NEAR_BOTTOM_TOLERANCE_PX = 80;
export const JUMP_SHOW_THRESHOLD_PX = 200;
export const TOP_LOAD_THRESHOLD_PX = 120;
const OVERFLOW_MIN_MARGIN_PX = 20;

export function computeDistanceFromBottom({
  scrollTop = 0,
  clientHeight = 0,
  scrollHeight = 0
} = {}) {
  const safeScrollTop = Math.max(0, Number(scrollTop) || 0);
  const safeClientHeight = Math.max(0, Number(clientHeight) || 0);
  const safeScrollHeight = Math.max(0, Number(scrollHeight) || 0);
  if (!safeScrollHeight || safeScrollHeight <= safeClientHeight) return 0;
  return Math.max(0, safeScrollHeight - (safeScrollTop + safeClientHeight));
}

export function isNearBottom(metrics, tolerancePx = NEAR_BOTTOM_TOLERANCE_PX) {
  return computeDistanceFromBottom(metrics) <= tolerancePx;
}

export function shouldAutoScrollOnIncoming({ pinnedToBottom, forceScroll = false } = {}) {
  return Boolean(forceScroll || pinnedToBottom);
}

/**
 * Detects whether a scroll event coincided with container or content geometry changes
 * (composer height growth, attach panel toggle, window/keyboard resize, image load, new message render)
 * rather than a pure user-initiated scroll gesture.
 */
export function detectGeometryChange(prevMetrics, nextMetrics) {
  const prevClient = Number(prevMetrics?.clientHeight) || 0;
  const prevScroll = Number(prevMetrics?.scrollHeight) || 0;
  const nextClient = Number(nextMetrics?.clientHeight) || 0;
  const nextScroll = Number(nextMetrics?.scrollHeight) || 0;
  const hasBaseline = prevClient > 0 || prevScroll > 0;
  const clientHeightChanged = hasBaseline && nextClient !== prevClient;
  const scrollHeightChanged = hasBaseline && nextScroll !== prevScroll;
  return {
    geometryChanged: clientHeightChanged || scrollHeightChanged,
    clientHeightChanged,
    scrollHeightChanged
  };
}

/**
 * Pure-function chat auto-scroll & bottom-pinning state machine.
 * - Pinned at bottom (within thresholdPx, default 80px): incoming messages, media loads,
 *   viewport/container resizes, and foreground resumes stay smoothly snapped to bottom.
 * - Scrolled up reading history: preserves scroll position, never yanks user down,
 *   accumulates unreadBelowCount and displays "↓ N 条新消息" (or "↓ 回到底部" when >= 200px).
 * - Own sent message: always forces bottom snap, restores pinning, and clears unread counter.
 */
export function createScrollController({
  thresholdPx = NEAR_BOTTOM_TOLERANCE_PX,
  jumpShowThresholdPx = JUMP_SHOW_THRESHOLD_PX
} = {}) {
  const nearThreshold = Math.max(0, Number(thresholdPx) || NEAR_BOTTOM_TOLERANCE_PX);
  const jumpThreshold = Math.max(nearThreshold, Number(jumpShowThresholdPx) || JUMP_SHOW_THRESHOLD_PX);

  let pinnedToBottom = true;
  let unreadBelowCount = 0;
  let distanceFromBottom = 0;

  function getState() {
    const hasUnreadBelow = unreadBelowCount > 0;
    const showJumpButton =
      !pinnedToBottom && (hasUnreadBelow || distanceFromBottom >= jumpThreshold);
    const jumpLabel = hasUnreadBelow ? `↓ ${unreadBelowCount} 条新消息` : '↓ 回到底部';
    return {
      pinnedToBottom,
      unreadBelowCount,
      distanceFromBottom,
      hasUnreadBelow,
      showJumpButton,
      jumpLabel
    };
  }

  function resetForRoom() {
    pinnedToBottom = true;
    unreadBelowCount = 0;
    distanceFromBottom = 0;
    return getState();
  }

  function onUserScroll(metrics = {}) {
    const dist = computeDistanceFromBottom(metrics);
    distanceFromBottom = dist;
    if (dist <= nearThreshold) {
      pinnedToBottom = true;
      unreadBelowCount = 0;
    } else {
      pinnedToBottom = false;
    }
    return getState();
  }

  function beforeAppendMessage({ isOwnMessage = false } = {}) {
    return {
      shouldScroll: Boolean(isOwnMessage || pinnedToBottom)
    };
  }

  function afterAppendMessage({ shouldScroll, isOwnMessage = false, count = 1, silent = false } = {}) {
    const effectiveScroll = Boolean(shouldScroll || isOwnMessage || pinnedToBottom);
    if (effectiveScroll) {
      pinnedToBottom = true;
      unreadBelowCount = 0;
      distanceFromBottom = 0;
    } else if (!silent) {
      const increment = Math.max(1, Number(count) || 1);
      unreadBelowCount += increment;
      pinnedToBottom = false;
    } else {
      pinnedToBottom = false;
    }
    return {
      shouldScroll: effectiveScroll,
      state: getState()
    };
  }

  function onForceSend() {
    pinnedToBottom = true;
    unreadBelowCount = 0;
    distanceFromBottom = 0;
    return {
      shouldScroll: true,
      state: getState()
    };
  }

  function onMediaLoaded() {
    if (pinnedToBottom) {
      distanceFromBottom = 0;
      return { shouldScroll: true, state: getState() };
    }
    return { shouldScroll: false, state: getState() };
  }

  function onViewportOrContainerResize(metrics) {
    if (pinnedToBottom) {
      distanceFromBottom = 0;
      return { shouldScroll: true, state: getState() };
    }
    if (metrics && typeof metrics === 'object') {
      const dist = computeDistanceFromBottom(metrics);
      distanceFromBottom = dist;
      if (dist <= nearThreshold) {
        pinnedToBottom = true;
        unreadBelowCount = 0;
        return { shouldScroll: true, state: getState() };
      }
    }
    return { shouldScroll: false, state: getState() };
  }

  function onForegroundResume(metrics) {
    if (pinnedToBottom) {
      distanceFromBottom = 0;
      return { shouldScroll: true, state: getState() };
    }
    if (metrics && typeof metrics === 'object') {
      const dist = computeDistanceFromBottom(metrics);
      distanceFromBottom = dist;
      if (dist <= nearThreshold) {
        pinnedToBottom = true;
        unreadBelowCount = 0;
        return { shouldScroll: true, state: getState() };
      }
    }
    return { shouldScroll: false, state: getState() };
  }

  function onPrependHistory() {
    return { shouldScroll: false, state: getState() };
  }

  function onJumpToBottomClick() {
    pinnedToBottom = true;
    unreadBelowCount = 0;
    distanceFromBottom = 0;
    return { shouldScroll: true, state: getState() };
  }

  return {
    getState,
    resetForRoom,
    onUserScroll,
    beforeAppendMessage,
    afterAppendMessage,
    onForceSend,
    onMediaLoaded,
    onViewportOrContainerResize,
    onForegroundResume,
    onPrependHistory,
    onJumpToBottomClick
  };
}

/**
 * Pure guard deciding whether an upward user scroll near the top should trigger
 * loading the next older batch of messages. Strictly blocks initial snap-to-bottom
 * cascading loads, programmatic scrolls, in-flight prepends, and non-overflowing lists.
 */
export function shouldTriggerLoadMoreOnScroll({
  scrollTop = 0,
  prevScrollTop = 0,
  clientHeight = 0,
  scrollHeight = 0,
  hasMore = false,
  loadingMore = false,
  initialLoading = false,
  isPrependingHistory = false,
  isProgrammaticScroll = false,
  roomScrollReady = false,
  hasUserScrolled = false,
  messageCount = 0,
  thresholdPx = TOP_LOAD_THRESHOLD_PX
} = {}) {
  if (!roomScrollReady) return false;
  if (!hasMore || loadingMore || initialLoading) return false;
  if (isPrependingHistory || isProgrammaticScroll) return false;

  const count = Number(messageCount) || 0;
  if (count <= 0) return false;

  const safeClientHeight = Math.max(0, Number(clientHeight) || 0);
  const safeScrollHeight = Math.max(0, Number(scrollHeight) || 0);
  if (safeScrollHeight <= safeClientHeight + OVERFLOW_MIN_MARGIN_PX) return false;

  const safeTop = Math.max(0, Number(scrollTop) || 0);
  const safePrevTop = Math.max(0, Number(prevScrollTop) || 0);
  const safeThreshold = Math.max(0, Number(thresholdPx) || TOP_LOAD_THRESHOLD_PX);
  if (safeTop > safeThreshold) return false;

  const scrollingUp = safeTop < safePrevTop;
  const atTopAfterUserIntent = Boolean(hasUserScrolled) && safeTop === 0;
  return scrollingUp || atTopAfterUserIntent;
}

/**
 * Computes the restored scrollTop after prepending older messages so the user's
 * visual reading anchor stays seamlessly locked without jumping.
 */
export function computePrependedScrollTop({
  prevScrollTop = 0,
  prevScrollHeight = 0,
  nextScrollHeight = 0
} = {}) {
  const safePrevTop = Math.max(0, Number(prevScrollTop) || 0);
  const safePrevHeight = Math.max(0, Number(prevScrollHeight) || 0);
  const safeNextHeight = Math.max(0, Number(nextScrollHeight) || 0);
  return safePrevTop + Math.max(0, safeNextHeight - safePrevHeight);
}

/**
 * Deduplicates and prepends an older message page by id, converging hasMore to false
 * whenever no fresh messages were added (including exact page-size multiple empty pages).
 */
export function mergeOlderMessagesPage(
  existingMessages = [],
  incomingMessages = [],
  serverHasMore = false
) {
  const current = Array.isArray(existingMessages) ? existingMessages : [];
  const incoming = Array.isArray(incomingMessages) ? incomingMessages : [];
  const existingIds = new Set(current.map((m) => m?.id).filter(Boolean));
  const seenIncomingIds = new Set();
  const fresh = [];
  for (const msg of incoming) {
    if (!msg) continue;
    if (msg.id) {
      if (existingIds.has(msg.id) || seenIncomingIds.has(msg.id)) continue;
      seenIncomingIds.add(msg.id);
    }
    fresh.push(msg);
  }
  const messages = fresh.length > 0 ? [...fresh, ...current] : current;
  const hasMore = Boolean(serverHasMore) && fresh.length > 0;
  return {
    messages,
    fresh,
    prependedCount: fresh.length,
    hasMore
  };
}
