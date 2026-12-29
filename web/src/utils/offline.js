import { readCurrentEntryAssets } from './webUpdate.js';

export const OFFLINE_AUTH_STORAGE_KEY = 'jianqiao_offline_auth_v1';
export const OFFLINE_BANNER_TEXT = '当前网络已断开，正在浏览本地缓存记录，恢复网络后自动重连';
export const OFFLINE_SEND_TIP = '当前处于离线状态，恢复网络后即可发送';

const STATIC_ASSET_PATHS = new Set([
  '/logo.png',
  '/favicon.ico',
  '/apple-touch-icon.png',
  '/icon.svg',
  '/icon-192.png'
]);

function getDefaultLocalStorage() {
  try {
    return typeof globalThis !== 'undefined' ? globalThis.localStorage : null;
  } catch {
    return null;
  }
}

export function sanitizeOfflineAuthSnapshot(authState, nowMs = Date.now()) {
  if (!authState || typeof authState !== 'object') return null;
  const isAdmin = Boolean(authState.isAdmin);
  const staffName = String(authState.staffName || '').trim();
  const workerId = String(authState.workerId || '').trim();
  const botNickname = String(authState.botNickname || '').trim();
  const userId = String(authState.userId || '').trim();
  const phoneMasked = String(authState.phoneMasked || '').trim();
  const emailMasked = String(authState.emailMasked || '').trim();
  const nickname = String(authState.nickname || '').trim();

  if (!isAdmin && !userId && !phoneMasked && !emailMasked && !nickname) {
    return null;
  }

  return {
    isAdmin,
    staffName,
    workerId,
    botNickname,
    userId,
    phoneMasked,
    emailMasked,
    nickname,
    savedAt: Number.isFinite(Number(authState.savedAt))
      ? Number(authState.savedAt)
      : Number.isFinite(Number(nowMs))
        ? Number(nowMs)
        : Date.now()
  };
}

export function saveOfflineAuthSnapshot(
  authState,
  storage = getDefaultLocalStorage(),
  nowMs = Date.now()
) {
  if (!authState?.authenticated || !storage || typeof storage.setItem !== 'function') return null;
  const snap = sanitizeOfflineAuthSnapshot(authState, nowMs);
  if (!snap) return null;
  try {
    storage.setItem(OFFLINE_AUTH_STORAGE_KEY, JSON.stringify(snap));
    return snap;
  } catch {
    return null;
  }
}

export function loadOfflineAuthSnapshot(storage = getDefaultLocalStorage()) {
  if (!storage || typeof storage.getItem !== 'function') return null;
  try {
    const raw = storage.getItem(OFFLINE_AUTH_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    return sanitizeOfflineAuthSnapshot(parsed);
  } catch {
    return null;
  }
}

export function clearOfflineAuthSnapshot(storage = getDefaultLocalStorage()) {
  if (!storage || typeof storage.removeItem !== 'function') return;
  try {
    storage.removeItem(OFFLINE_AUTH_STORAGE_KEY);
  } catch {}
}

export function resolveOfflineBootstrapAction(sessionState, cachedSnapshot) {
  const st = sessionState && typeof sessionState === 'object' ? sessionState : { authenticated: false };
  if (st.authenticated) {
    return {
      mode: 'online',
      auth: st,
      shouldSaveSnapshot: true,
      shouldClearSnapshot: false
    };
  }

  if (st.networkError && cachedSnapshot) {
    const safeSnap = sanitizeOfflineAuthSnapshot(cachedSnapshot);
    if (safeSnap) {
      return {
        mode: 'offline',
        auth: {
          ...safeSnap,
          authenticated: true,
          needNickname: false,
          teamsConnected: false,
          rooms: []
        },
        shouldSaveSnapshot: false,
        shouldClearSnapshot: false
      };
    }
  }

  return {
    mode: 'unauthenticated',
    auth: st,
    shouldSaveSnapshot: false,
    shouldClearSnapshot: !st.networkError
  };
}

export function classifySwRequest({
  method = 'GET',
  url = '',
  origin = '',
  mode = '',
  cache = ''
} = {}) {
  if (String(method || '').toUpperCase() !== 'GET') return 'bypass';
  if (String(cache || '').toLowerCase() === 'no-store') return 'bypass';

  let parsed;
  try {
    parsed = new URL(String(url || ''), origin || undefined);
  } catch {
    return 'bypass';
  }

  if (!origin || parsed.origin !== origin) return 'bypass';

  const pathname = parsed.pathname;
  if (
    pathname === '/sw.js' ||
    pathname === '/health' ||
    pathname.startsWith('/api/') ||
    pathname.startsWith('/download/') ||
    parsed.searchParams.has('_v')
  ) {
    return 'bypass';
  }

  if (
    mode === 'navigate' &&
    (pathname === '/' || pathname === '/app' || pathname.startsWith('/r/'))
  ) {
    return 'navigate-network-first';
  }

  if (pathname.startsWith('/assets/') || STATIC_ASSET_PATHS.has(pathname)) {
    return 'asset-cache-first';
  }

  return 'bypass';
}

function isSwEligibleOrigin(win) {
  try {
    const proto = win?.location?.protocol || '';
    const host = win?.location?.hostname || '';
    return proto === 'https:' || host === 'localhost' || host === '127.0.0.1';
  } catch {
    return false;
  }
}

export function registerOfflineServiceWorker({
  win = typeof window !== 'undefined' ? window : null,
  nav = typeof navigator !== 'undefined' ? navigator : null,
  doc = typeof document !== 'undefined' ? document : null
} = {}) {
  if (!win || !nav || !('serviceWorker' in nav) || !isSwEligibleOrigin(win)) {
    return Promise.resolve(null);
  }

  const warmShell = (worker) => {
    if (!worker || typeof worker.postMessage !== 'function') return;
    try {
      const entry = readCurrentEntryAssets(doc);
      const urls = [
        '/app',
        entry.js,
        entry.css,
        '/logo.png',
        '/favicon.ico',
        '/apple-touch-icon.png',
        '/icon.svg'
      ].filter(Boolean);
      worker.postMessage({ type: 'WARM_SHELL', urls });
    } catch {}
  };

  return nav.serviceWorker
    .register('/sw.js', { scope: '/' })
    .then((reg) => {
      if (reg?.active) {
        warmShell(reg.active);
      } else if (nav.serviceWorker?.ready) {
        nav.serviceWorker.ready
          .then((readyReg) => warmShell(readyReg?.active || nav.serviceWorker.controller))
          .catch(() => {});
      }
      return reg;
    })
    .catch(() => null);
}
