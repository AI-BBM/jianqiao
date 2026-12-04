export const NEAR_BOTTOM_TOLERANCE_PX = 48;

export function isNearBottom({ scrollTop, clientHeight, scrollHeight }, tolerancePx = NEAR_BOTTOM_TOLERANCE_PX) {
  if (!scrollHeight || scrollHeight <= clientHeight) return true;
  const remaining = scrollHeight - (scrollTop + clientHeight);
  return remaining <= tolerancePx;
}

export function shouldAutoScrollOnIncoming({ pinnedToBottom, forceScroll = false }) {
  return Boolean(forceScroll || pinnedToBottom);
}
