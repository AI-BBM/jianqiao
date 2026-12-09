export const RESTORE_ROOM_STORAGE_KEY = 'jianqiao_restore_room_v1';
export const RESTORE_ROOM_TTL_MS = 15 * 1000;
export const RELOAD_GUARD_STORAGE_KEY = 'jianqiao_web_reload_guard_v1';
export const RELOAD_GUARD_COOLDOWN_MS = 60 * 1000;
export const WEB_UPDATE_POLL_INTERVAL_MS = 3 * 60 * 1000;
export const WEB_UPDATE_THROTTLE_MS = 30 * 1000;

const ENTRY_JS_HTML_RE = /(?:^|["'=\s])(\/assets\/index-[A-Za-z0-9_-]+\.js)(?:[?"'\s>]|$)/i;
const ENTRY_CSS_HTML_RE = /(?:^|["'=\s])(\/assets\/index-[A-Za-z0-9_-]+\.css)(?:[?"'\s>]|$)/i;
const ENTRY_JS_PATH_RE = /^\/assets\/index-[A-Za-z0-9_-]+\.js$/i;
const ENTRY_CSS_PATH_RE = /^\/assets\/index-[A-Za-z0-9_-]+\.css$/i;

function normalizeAssetPath(raw) {
  const str = String(raw || '').trim();
  if (!str) return '';
  try {
    const parsed = new URL(str, 'https://local.invalid');
    return parsed.pathname || '';
  } catch {
    return str.split(/[?#]/)[0] || '';
  }
}

export function extractEntryAssetsFromHtml(html) {
  const raw = String(html || '');
  if (!raw) return { js: '', css: '' };
  const jsMatch = raw.match(ENTRY_JS_HTML_RE);
  const cssMatch = raw.match(ENTRY_CSS_HTML_RE);
  return {
    js: jsMatch ? jsMatch[1] : '',
    css: cssMatch ? cssMatch[1] : ''
  };
}

export function readCurrentEntryAssets(doc = typeof document !== 'undefined' ? document : null) {
  if (!doc || typeof doc.querySelectorAll !== 'function') {
    return { js: '', css: '' };
  }
  let js = '';
  let css = '';
  try {
    const scripts = doc.querySelectorAll('script[src]');
    for (const s of scripts) {
      const p = normalizeAssetPath(s.getAttribute('src') || s.src || '');
      if (ENTRY_JS_PATH_RE.test(p)) {
        js = p;
        break;
      }
    }
    const links = doc.querySelectorAll('link[rel="stylesheet"][href]');
    for (const l of links) {
      const p = normalizeAssetPath(l.getAttribute('href') || l.href || '');
      if (ENTRY_CSS_PATH_RE.test(p)) {
        css = p;
        break;
      }
    }
  } catch {}
  return { js, css };
}

export function getAssetVersionSignature(assets) {
  const js = String(assets?.js || '').trim();
  const css = String(assets?.css || '').trim();
  if (!js) return '';
  return `${js}|${css}`;
}

export function hasNewerWebAssets(currentAssets, remoteAssets) {
  const curJs = String(currentAssets?.js || '').trim();
  const remJs = String(remoteAssets?.js || '').trim();
  if (!ENTRY_JS_PATH_RE.test(curJs) || !ENTRY_JS_PATH_RE.test(remJs)) {
    return false;
  }
  if (curJs !== remJs) {
    return true;
  }
  const curCss = String(currentAssets?.css || '').trim();
  const remCss = String(remoteAssets?.css || '').trim();
  if (ENTRY_CSS_PATH_RE.test(curCss) && ENTRY_CSS_PATH_RE.test(remCss) && curCss !== remCss) {
    return true;
  }
  return false;
}

export function isSafeToAutoReload({
  hasActiveUploads = false,
  hasDraftText = false,
  hasOpenModal = false
} = {}) {
  return !hasActiveUploads && !hasDraftText && !hasOpenModal;
}

function getDefaultSessionStorage() {
  try {
    return typeof globalThis !== 'undefined' ? globalThis.sessionStorage : null;
  } catch {
    return null;
  }
}

export function canAutoReloadForAsset(
  assetKey,
  storage = getDefaultSessionStorage(),
  nowMs = Date.now()
) {
  const key = String(assetKey || '').trim();
  if (!key) return false;
  if (!storage || typeof storage.getItem !== 'function') return true;
  try {
    const raw = storage.getItem(RELOAD_GUARD_STORAGE_KEY);
    if (!raw) return true;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') return true;
    const prevAsset = String(parsed.asset || '').trim();
    const prevTs = Number(parsed.ts || 0);
    const delta = Number(nowMs) - prevTs;
    if (prevAsset === key && Number.isFinite(delta) && delta >= 0 && delta < RELOAD_GUARD_COOLDOWN_MS) {
      return false;
    }
  } catch {}
  return true;
}

export function markAutoReloadedAsset(
  assetKey,
  storage = getDefaultSessionStorage(),
  nowMs = Date.now()
) {
  const key = String(assetKey || '').trim();
  if (!key || !storage || typeof storage.setItem !== 'function') return;
  try {
    storage.setItem(
      RELOAD_GUARD_STORAGE_KEY,
      JSON.stringify({
        asset: key,
        ts: Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now()
      })
    );
  } catch {}
}

export function saveRestoreRoomToken(
  roomToken,
  storage = getDefaultSessionStorage(),
  nowMs = Date.now()
) {
  const clean = String(roomToken || '').trim();
  if (!clean || !storage || typeof storage.setItem !== 'function') return;
  try {
    storage.setItem(
      RESTORE_ROOM_STORAGE_KEY,
      JSON.stringify({
        token: clean,
        ts: Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now()
      })
    );
  } catch {}
}

export function consumeRestoreRoomToken(
  storage = getDefaultSessionStorage(),
  nowMs = Date.now()
) {
  if (!storage || typeof storage.getItem !== 'function') return '';
  let raw = null;
  try {
    raw = storage.getItem(RESTORE_ROOM_STORAGE_KEY);
    storage.removeItem?.(RESTORE_ROOM_STORAGE_KEY);
  } catch {
    return '';
  }
  if (!raw) return '';
  try {
    const parsed = JSON.parse(raw);
    const token = String(parsed?.token || '').trim();
    const ts = Number(parsed?.ts || 0);
    const delta = Number(nowMs) - ts;
    if (token && Number.isFinite(delta) && delta >= 0 && delta <= RESTORE_ROOM_TTL_MS) {
      return token;
    }
  } catch {}
  return '';
}

export async function checkForNewWebAssets({
  currentAssets = readCurrentEntryAssets(),
  fetchImpl = typeof fetch !== 'undefined' ? fetch : null,
  entryUrl = '/app',
  nowMs = Date.now()
} = {}) {
  const empty = { hasUpdate: false, remoteAssets: { js: '', css: '' }, assetKey: '' };
  if (!currentAssets?.js || typeof fetchImpl !== 'function') {
    return empty;
  }
  const sep = entryUrl.includes('?') ? '&' : '?';
  try {
    const resp = await fetchImpl(`${entryUrl}${sep}_v=${encodeURIComponent(String(nowMs))}`, {
      cache: 'no-store',
      credentials: 'same-origin'
    });
    if (!resp || !resp.ok) {
      return empty;
    }
    const html = await resp.text();
    const remoteAssets = extractEntryAssetsFromHtml(html);
    const hasUpdate = hasNewerWebAssets(currentAssets, remoteAssets);
    return {
      hasUpdate,
      remoteAssets,
      assetKey: hasUpdate ? getAssetVersionSignature(remoteAssets) : ''
    };
  } catch {
    return empty;
  }
}
