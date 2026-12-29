import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchSessionState } from '../src/api/client.js';
import {
  OFFLINE_AUTH_STORAGE_KEY,
  OFFLINE_BANNER_TEXT,
  OFFLINE_SEND_TIP,
  classifySwRequest,
  clearOfflineAuthSnapshot,
  loadOfflineAuthSnapshot,
  resolveOfflineBootstrapAction,
  sanitizeOfflineAuthSnapshot,
  saveOfflineAuthSnapshot
} from '../src/utils/offline.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webRoot = path.resolve(thisDir, '..');
const webSrc = path.resolve(webRoot, 'src');

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    },
    removeItem(k) {
      map.delete(k);
    }
  };
}

describe('Offline Cold-Start Read-Only Mode, Service Worker & Auto Reconnect (Issue #218)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('persists strictly sanitized non-sensitive offline auth snapshot and clears on logout/expiry', () => {
    expect(OFFLINE_AUTH_STORAGE_KEY).toBe('jianqiao_offline_auth_v1');

    const storage = createMemoryStorage();
    const rawUserAuth = {
      authenticated: true,
      isAdmin: false,
      userId: 'u_1001',
      phoneMasked: '138****8888',
      nickname: '王总',
      phone: '13812348888',
      password: 'secret-password',
      session_token: 'tok_secret_xyz',
      cookie: 'sid=abc',
      rooms: [{ token: 'r1' }]
    };

    const sanitized = sanitizeOfflineAuthSnapshot(rawUserAuth, 1_765_000_000_000);
    expect(sanitized).toEqual({
      isAdmin: false,
      staffName: '',
      workerId: '',
      botNickname: '',
      userId: 'u_1001',
      phoneMasked: '138****8888',
      emailMasked: '',
      nickname: '王总',
      savedAt: 1_765_000_000_000
    });
    // Strictly zero sensitive fields leaked
    expect('phone' in sanitized).toBe(false);
    expect('password' in sanitized).toBe(false);
    expect('session_token' in sanitized).toBe(false);
    expect('cookie' in sanitized).toBe(false);
    expect('rooms' in sanitized).toBe(false);

    saveOfflineAuthSnapshot(rawUserAuth, storage, 1_765_000_000_000);
    const loaded = loadOfflineAuthSnapshot(storage);
    expect(loaded).toEqual(sanitized);

    // Clear on logout / 401 expiry MUST remove snapshot completely
    clearOfflineAuthSnapshot(storage);
    expect(loadOfflineAuthSnapshot(storage)).toBeNull();
    expect(storage.getItem(OFFLINE_AUTH_STORAGE_KEY)).toBeNull();

    // Admin snapshot works cleanly too
    const adminAuth = {
      authenticated: true,
      isAdmin: true,
      staffName: '小旭',
      workerId: 'w_1',
      botNickname: '项目助手'
    };
    saveOfflineAuthSnapshot(adminAuth, storage, 1_765_000_001_000);
    expect(loadOfflineAuthSnapshot(storage)).toMatchObject({
      isAdmin: true,
      staffName: '小旭',
      workerId: 'w_1',
      botNickname: '项目助手'
    });

    // Corrupt storage degrades safely to null
    storage.setItem(OFFLINE_AUTH_STORAGE_KEY, '{broken');
    expect(loadOfflineAuthSnapshot(storage)).toBeNull();
  });

  it('fetchSessionState distinguishes pure networkError (both status 0) from real HTTP 401/200 responses', async () => {
    // Both /api/admin/me and /api/users/me reject (offline / DNS failure) -> networkError = true
    const fetchMock = vi
      .fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'));
    vi.stubGlobal('fetch', fetchMock);

    const offlineState = await fetchSessionState();
    expect(offlineState.authenticated).toBe(false);
    expect(offlineState.networkError).toBe(true);

    // Server returns HTTP 401 -> networkError MUST be false (real unauthenticated)
    fetchMock
      .mockResolvedValueOnce({ status: 401, ok: false, json: async () => ({ authenticated: false }) })
      .mockResolvedValueOnce({ status: 401, ok: false, json: async () => ({ authenticated: false }) });

    const unauthState = await fetchSessionState();
    expect(unauthState.authenticated).toBe(false);
    expect(unauthState.networkError).toBe(false);

    // Server returns HTTP 200 authenticated user -> networkError = false
    fetchMock
      .mockResolvedValueOnce({ status: 401, ok: false, json: async () => ({ authenticated: false }) })
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({
          authenticated: true,
          need_nickname: false,
          user: { user_id: 'u_9', phone_masked: '139****0009', nickname: '李工' },
          rooms: []
        })
      });

    const onlineState = await fetchSessionState();
    expect(onlineState.authenticated).toBe(true);
    expect(onlineState.networkError).toBe(false);
    expect(onlineState.userId).toBe('u_9');
  });

  it('resolves offline cold-start, online recovery, and 401 eviction state transitions accurately', () => {
    const snap = sanitizeOfflineAuthSnapshot({
      authenticated: true,
      isAdmin: false,
      userId: 'u_9',
      phoneMasked: '139****0009',
      nickname: '李工'
    });

    // Offline cold start with snapshot -> enter read-only offline mode
    const offlineBoot = resolveOfflineBootstrapAction(
      { authenticated: false, networkError: true },
      snap
    );
    expect(offlineBoot.mode).toBe('offline');
    expect(offlineBoot.auth.authenticated).toBe(true);
    expect(offlineBoot.auth.userId).toBe('u_9');
    expect(offlineBoot.shouldClearSnapshot).toBe(false);

    // Offline cold start AFTER logout (no snapshot) -> stay unauthenticated (cannot bypass login)
    const loggedOutOffline = resolveOfflineBootstrapAction(
      { authenticated: false, networkError: true },
      null
    );
    expect(loggedOutOffline.mode).toBe('unauthenticated');

    // Online server explicitly says unauthenticated (401/200 false) -> evict snapshot immediately
    const expiredOnline = resolveOfflineBootstrapAction(
      { authenticated: false, networkError: false },
      snap
    );
    expect(expiredOnline.mode).toBe('unauthenticated');
    expect(expiredOnline.shouldClearSnapshot).toBe(true);

    // Online authenticated -> enter online mode & refresh snapshot
    const authedOnline = resolveOfflineBootstrapAction(
      { authenticated: true, networkError: false, isAdmin: true, staffName: '小旭' },
      snap
    );
    expect(authedOnline.mode).toBe('online');
    expect(authedOnline.shouldSaveSnapshot).toBe(true);
  });

  it('classifies Service Worker requests strictly: bypasses API/health/download/sw/_v/non-GET/cross-origin and caches app-shell', () => {
    const origin = 'https://chat.aibbm.cn';

    // Strict bypasses
    expect(classifySwRequest({ method: 'POST', url: `${origin}/app`, origin, mode: 'cors' })).toBe('bypass');
    expect(classifySwRequest({ method: 'PUT', url: 'https://oss-cn-hangzhou.aliyuncs.com/file', origin })).toBe(
      'bypass'
    );
    expect(classifySwRequest({ method: 'GET', url: 'https://cdn.other.com/assets/a.js', origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/api/rooms/r1/messages`, origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/api/admin/events`, origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/health`, origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/download/desktop`, origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/sw.js`, origin })).toBe('bypass');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/app?_v=1765000000`, origin, mode: 'cors' })).toBe(
      'bypass'
    );
    expect(classifySwRequest({ method: 'GET', url: `${origin}/app`, origin, mode: 'navigate', cache: 'no-store' })).toBe(
      'bypass'
    );

    // Navigation app-shell routes -> network-first with offline fallback
    expect(classifySwRequest({ method: 'GET', url: `${origin}/app`, origin, mode: 'navigate' })).toBe(
      'navigate-network-first'
    );
    expect(classifySwRequest({ method: 'GET', url: `${origin}/r/room_abc`, origin, mode: 'navigate' })).toBe(
      'navigate-network-first'
    );
    expect(classifySwRequest({ method: 'GET', url: `${origin}/`, origin, mode: 'navigate' })).toBe(
      'navigate-network-first'
    );

    // Hashed bundles & static icons -> cache-first
    expect(classifySwRequest({ method: 'GET', url: `${origin}/assets/index-Abc123.js`, origin })).toBe(
      'asset-cache-first'
    );
    expect(classifySwRequest({ method: 'GET', url: `${origin}/assets/index-Abc123.css`, origin })).toBe(
      'asset-cache-first'
    );
    expect(classifySwRequest({ method: 'GET', url: `${origin}/logo.png`, origin })).toBe('asset-cache-first');
    expect(classifySwRequest({ method: 'GET', url: `${origin}/favicon.ico`, origin })).toBe('asset-cache-first');
  });

  it('preserves 100% of live /sw.js Web Push + iOS Safari 16.4+ notification logic and wires offline UI cleanly', () => {
    const swPath = path.join(webRoot, 'public', 'sw.js');
    expect(fs.existsSync(swPath)).toBe(true);
    const sw = fs.readFileSync(swPath, 'utf8');

    // Must preserve full Web Push + iOS Safari 16.4+ & notificationclick contract verbatim
    expect(sw).toContain('jianqiao-app-shell-v1');
    expect(sw).toContain("self.addEventListener('push'");
    expect(sw).toContain('iOS Safari 16.4+');
    expect(sw).toContain("icon: '/icon-192.png'");
    expect(sw).toContain("self.addEventListener('notificationclick'");
    expect(sw).toContain("type: 'OPEN_ROOM'");
    expect(sw).toContain('clients.openWindow');
    expect(sw).toContain('WARM_SHELL');

    // Must enforce all bypass rules in sw.js
    expect(sw).toContain("request.method !== 'GET'");
    expect(sw).toContain('url.origin !== self.location.origin');
    expect(sw).toContain("url.pathname.startsWith('/api/')");
    expect(sw).toContain("url.pathname === '/health'");
    expect(sw).toContain("url.pathname.startsWith('/download/')");
    expect(sw).toContain("url.pathname === '/sw.js'");
    expect(sw).toContain("url.searchParams.has('_v')");
    expect(sw).toContain("request.cache === 'no-store'");

    // Must wire SW registration in main.js and offline banner/reconnect in ChatShellApp.vue
    const mainSrc = fs.readFileSync(path.join(webSrc, 'main.js'), 'utf8');
    expect(mainSrc).toContain('registerOfflineServiceWorker');

    const shellSrc = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shellSrc).toContain('id="offlineBanner"');
    expect(shellSrc).toContain('OFFLINE_BANNER_TEXT');
    expect(OFFLINE_BANNER_TEXT).toBe('当前网络已断开，正在浏览本地缓存记录，恢复网络后自动重连');
    expect(shellSrc).toContain('立即重连');
    expect(shellSrc).toContain('clearOfflineAuthSnapshot');
    expect(shellSrc).toContain('handleReconnectOnline');

    const workspaceSrc = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(workspaceSrc).toContain('offlineMode');
    expect(OFFLINE_SEND_TIP).toContain('离线');
  });
});
