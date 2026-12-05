export const NEAR_BOTTOM_TOLERANCE_PX = 80;
export const JUMP_SHOW_THRESHOLD_PX = 200;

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

  function afterAppendMessage({ shouldScroll, isOwnMessage = false, count = 1 } = {}) {
    const effectiveScroll = Boolean(shouldScroll || isOwnMessage || pinnedToBottom);
    if (effectiveScroll) {
      pinnedToBottom = true;
      unreadBelowCount = 0;
      distanceFromBottom = 0;
    } else {
      const increment = Math.max(1, Number(count) || 1);
      unreadBelowCount += increment;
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
