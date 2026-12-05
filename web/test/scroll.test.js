import { describe, expect, it } from 'vitest';
import {
  computeDistanceFromBottom,
  createScrollController,
  detectGeometryChange,
  isNearBottom,
  JUMP_SHOW_THRESHOLD_PX,
  NEAR_BOTTOM_TOLERANCE_PX,
  shouldAutoScrollOnIncoming
} from '../src/utils/scroll.js';

describe('Chat Auto-Scroll Pinning State Machine (Issue #95)', () => {
  it('uses 80px near-bottom tolerance and keeps legacy helpers compatible', () => {
    expect(NEAR_BOTTOM_TOLERANCE_PX).toBe(80);
    expect(JUMP_SHOW_THRESHOLD_PX).toBe(200);
    expect(computeDistanceFromBottom({ scrollTop: 520, clientHeight: 400, scrollHeight: 1000 })).toBe(80);
    expect(isNearBottom({ scrollTop: 520, clientHeight: 400, scrollHeight: 1000 })).toBe(true);
    expect(isNearBottom({ scrollTop: 519, clientHeight: 400, scrollHeight: 1000 })).toBe(false);
    expect(isNearBottom({ scrollTop: 0, clientHeight: 600, scrollHeight: 420 })).toBe(true);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: true })).toBe(true);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: false, forceScroll: true })).toBe(true);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: false, forceScroll: false })).toBe(false);
  });

  it('auto-pins on single and consecutive incoming messages while at bottom', () => {
    const ctrl = createScrollController();
    expect(ctrl.getState().pinnedToBottom).toBe(true);
    expect(ctrl.getState().showJumpButton).toBe(false);

    for (let i = 0; i < 4; i += 1) {
      const pre = ctrl.beforeAppendMessage({ isOwnMessage: false });
      expect(pre.shouldScroll).toBe(true);
      const post = ctrl.afterAppendMessage({ shouldScroll: pre.shouldScroll, isOwnMessage: false });
      expect(post.shouldScroll).toBe(true);
      expect(post.state.pinnedToBottom).toBe(true);
      expect(post.state.unreadBelowCount).toBe(0);
      expect(post.state.showJumpButton).toBe(false);
    }
  });

  it('never unpins when container shrinks or content grows while pinned (geometry guard + resize + media)', () => {
    const ctrl = createScrollController();

    // Detect geometry changes from composer growth / attach panel / image load
    expect(
      detectGeometryChange(
        { clientHeight: 600, scrollHeight: 1400 },
        { clientHeight: 460, scrollHeight: 1400 }
      )
    ).toEqual({
      geometryChanged: true,
      clientHeightChanged: true,
      scrollHeightChanged: false
    });

    expect(
      detectGeometryChange(
        { clientHeight: 600, scrollHeight: 1400 },
        { clientHeight: 600, scrollHeight: 1850 }
      )
    ).toEqual({
      geometryChanged: true,
      clientHeightChanged: false,
      scrollHeightChanged: true
    });

    // Pure user scroll has unchanged geometry
    expect(
      detectGeometryChange(
        { clientHeight: 600, scrollHeight: 1400 },
        { clientHeight: 600, scrollHeight: 1400 }
      ).geometryChanged
    ).toBe(false);

    // Resize while pinned keeps pinnedToBottom = true and requests re-snap
    const resizeRes = ctrl.onViewportOrContainerResize({
      scrollTop: 800,
      clientHeight: 420,
      scrollHeight: 1400
    });
    expect(resizeRes.shouldScroll).toBe(true);
    expect(resizeRes.state.pinnedToBottom).toBe(true);

    // Media load while pinned requests re-snap
    const mediaRes = ctrl.onMediaLoaded();
    expect(mediaRes.shouldScroll).toBe(true);
    expect(mediaRes.state.pinnedToBottom).toBe(true);
  });

  it('unpins when user scrolls up > 80px, preserves position on incoming, and accumulates unread pill', () => {
    const ctrl = createScrollController();

    // Scroll up 150px (unpinned, below 200px jump button threshold while 0 unread)
    const s1 = ctrl.onUserScroll({ scrollTop: 450, clientHeight: 400, scrollHeight: 1000 });
    expect(s1.pinnedToBottom).toBe(false);
    expect(s1.distanceFromBottom).toBe(150);
    expect(s1.showJumpButton).toBe(false);

    // Scroll up 260px (>= 200px) -> shows "↓ 回到底部"
    const s2 = ctrl.onUserScroll({ scrollTop: 340, clientHeight: 400, scrollHeight: 1000 });
    expect(s2.pinnedToBottom).toBe(false);
    expect(s2.showJumpButton).toBe(true);
    expect(s2.hasUnreadBelow).toBe(false);
    expect(s2.jumpLabel).toBe('↓ 回到底部');

    // Incoming message from others while reading history -> does NOT yank down, shows "↓ 1 条新消息"
    const pre1 = ctrl.beforeAppendMessage({ isOwnMessage: false });
    expect(pre1.shouldScroll).toBe(false);
    const post1 = ctrl.afterAppendMessage({ shouldScroll: pre1.shouldScroll, isOwnMessage: false });
    expect(post1.shouldScroll).toBe(false);
    expect(post1.state.pinnedToBottom).toBe(false);
    expect(post1.state.unreadBelowCount).toBe(1);
    expect(post1.state.hasUnreadBelow).toBe(true);
    expect(post1.state.showJumpButton).toBe(true);
    expect(post1.state.jumpLabel).toBe('↓ 1 条新消息');

    // Batch of 2 more incoming messages -> "↓ 3 条新消息"
    const post2 = ctrl.afterAppendMessage({ shouldScroll: false, isOwnMessage: false, count: 2 });
    expect(post2.state.unreadBelowCount).toBe(3);
    expect(post2.state.jumpLabel).toBe('↓ 3 条新消息');

    // Media load while reading history does NOT yank user down
    expect(ctrl.onMediaLoaded().shouldScroll).toBe(false);
  });

  it('forces scroll to bottom, restores pinning, and clears unread count when user sends own message', () => {
    const ctrl = createScrollController();
    ctrl.onUserScroll({ scrollTop: 200, clientHeight: 400, scrollHeight: 1200 });
    ctrl.afterAppendMessage({ shouldScroll: false, isOwnMessage: false, count: 2 });
    expect(ctrl.getState().unreadBelowCount).toBe(2);

    const sendRes = ctrl.onForceSend();
    expect(sendRes.shouldScroll).toBe(true);
    expect(sendRes.state.pinnedToBottom).toBe(true);
    expect(sendRes.state.unreadBelowCount).toBe(0);
    expect(sendRes.state.showJumpButton).toBe(false);

    // Also test beforeAppendMessage / afterAppendMessage with isOwnMessage: true while unpinned
    ctrl.onUserScroll({ scrollTop: 100, clientHeight: 400, scrollHeight: 1200 });
    const preOwn = ctrl.beforeAppendMessage({ isOwnMessage: true });
    expect(preOwn.shouldScroll).toBe(true);
    const postOwn = ctrl.afterAppendMessage({ shouldScroll: preOwn.shouldScroll, isOwnMessage: true });
    expect(postOwn.shouldScroll).toBe(true);
    expect(postOwn.state.pinnedToBottom).toBe(true);
    expect(postOwn.state.unreadBelowCount).toBe(0);
  });

  it('restores pinning and clears unread count when scrolling back to bottom or clicking jump button', () => {
    const ctrl = createScrollController();
    ctrl.onUserScroll({ scrollTop: 100, clientHeight: 400, scrollHeight: 1200 });
    ctrl.afterAppendMessage({ shouldScroll: false, isOwnMessage: false, count: 5 });
    expect(ctrl.getState().jumpLabel).toBe('↓ 5 条新消息');

    // Case A: user scrolls back within 80px of bottom
    const backState = ctrl.onUserScroll({ scrollTop: 740, clientHeight: 400, scrollHeight: 1200 });
    expect(backState.pinnedToBottom).toBe(true);
    expect(backState.unreadBelowCount).toBe(0);
    expect(backState.showJumpButton).toBe(false);

    // Case B: user scrolls up again, gets unread, clicks jump button
    ctrl.onUserScroll({ scrollTop: 100, clientHeight: 400, scrollHeight: 1200 });
    ctrl.afterAppendMessage({ shouldScroll: false, isOwnMessage: false, count: 2 });
    const jumpRes = ctrl.onJumpToBottomClick();
    expect(jumpRes.shouldScroll).toBe(true);
    expect(jumpRes.state.pinnedToBottom).toBe(true);
    expect(jumpRes.state.unreadBelowCount).toBe(0);
    expect(jumpRes.state.showJumpButton).toBe(false);
  });

  it('re-snaps on foreground resume when pinned, and preserves anchor on history prepend', () => {
    const ctrl = createScrollController();

    // Foreground resume while pinned -> snap to bottom
    const fgPinned = ctrl.onForegroundResume({ scrollTop: 700, clientHeight: 400, scrollHeight: 1200 });
    expect(fgPinned.shouldScroll).toBe(true);
    expect(fgPinned.state.pinnedToBottom).toBe(true);

    // User scrolls up to top to load older history
    ctrl.onUserScroll({ scrollTop: 0, clientHeight: 400, scrollHeight: 1200 });
    const prependRes = ctrl.onPrependHistory();
    expect(prependRes.shouldScroll).toBe(false);
    expect(prependRes.state.pinnedToBottom).toBe(false);

    // Foreground resume while explicitly scrolled up far from bottom -> stay put
    const fgUnpinned = ctrl.onForegroundResume({ scrollTop: 120, clientHeight: 400, scrollHeight: 1800 });
    expect(fgUnpinned.shouldScroll).toBe(false);
    expect(fgUnpinned.state.pinnedToBottom).toBe(false);

    // Switching rooms resets everything cleanly
    const reset = ctrl.resetForRoom();
    expect(reset.pinnedToBottom).toBe(true);
    expect(reset.unreadBelowCount).toBe(0);
    expect(reset.showJumpButton).toBe(false);
  });
});
