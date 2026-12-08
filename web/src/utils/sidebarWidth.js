export const SIDEBAR_WIDTH_STORAGE_KEY = 'jianqiao_sidebar_width_v1';
export const SIDEBAR_DEFAULT_WIDTH = 304;
export const SIDEBAR_MIN_WIDTH = 220;
export const SIDEBAR_MAX_WIDTH = 520;
export const CHAT_MAIN_MIN_WIDTH = 420;

export function resolveSidebarMaxWidth(viewportWidth) {
  const vp = Number(viewportWidth);
  if (Number.isFinite(vp) && vp > 0) {
    return Math.max(SIDEBAR_MIN_WIDTH, Math.min(SIDEBAR_MAX_WIDTH, Math.floor(vp - CHAT_MAIN_MIN_WIDTH)));
  }
  return SIDEBAR_MAX_WIDTH;
}

export function clampSidebarWidth(rawWidth, viewportWidth) {
  const maxWidth = resolveSidebarMaxWidth(viewportWidth);
  const isBlankString = typeof rawWidth === 'string' && rawWidth.trim() === '';
  const parsed =
    rawWidth === null || rawWidth === undefined || isBlankString ? NaN : Number(rawWidth);
  const candidate = Number.isFinite(parsed) ? parsed : SIDEBAR_DEFAULT_WIDTH;
  const rounded = Math.round(candidate);
  return Math.max(SIDEBAR_MIN_WIDTH, Math.min(maxWidth, rounded));
}

export function loadSavedSidebarWidth(storage = globalThis.localStorage, viewportWidth) {
  try {
    const raw = storage?.getItem(SIDEBAR_WIDTH_STORAGE_KEY);
    if (raw === null || raw === undefined || String(raw).trim() === '') {
      return clampSidebarWidth(SIDEBAR_DEFAULT_WIDTH, viewportWidth);
    }
    return clampSidebarWidth(raw, viewportWidth);
  } catch {
    return clampSidebarWidth(SIDEBAR_DEFAULT_WIDTH, viewportWidth);
  }
}

export function saveSidebarWidth(width, storage = globalThis.localStorage) {
  const clamped = clampSidebarWidth(width);
  try {
    storage?.setItem(SIDEBAR_WIDTH_STORAGE_KEY, String(clamped));
  } catch {}
  return clamped;
}
