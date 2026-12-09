const SHELL_CACHE = 'jianqiao-app-shell-v1';
const STATIC_ASSET_PATHS = new Set([
  '/logo.png',
  '/favicon.ico',
  '/apple-touch-icon.png',
  '/icon.svg',
  '/icon-192.png'
]);

function isShellNavigationPath(pathname) {
  return pathname === '/' || pathname === '/app' || pathname.startsWith('/r/');
}

function isCacheableStaticPath(pathname) {
  return pathname.startsWith('/assets/') || STATIC_ASSET_PATHS.has(pathname);
}

self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((key) => key.startsWith('jianqiao-app-shell-') && key !== SHELL_CACHE)
            .map((key) => caches.delete(key))
        )
      )
      .catch(() => {})
      .then(() => self.clients.claim())
  );
});

self.addEventListener('message', (event) => {
  const data = event && event.data;
  if (!data || data.type !== 'WARM_SHELL' || !Array.isArray(data.urls)) return;
  event.waitUntil(
    caches
      .open(SHELL_CACHE)
      .then((cache) =>
        Promise.all(
          data.urls.map(async (rawUrl) => {
            try {
              const parsed = new URL(String(rawUrl || ''), self.location.origin);
              if (parsed.origin !== self.location.origin) return;
              if (!isShellNavigationPath(parsed.pathname) && !isCacheableStaticPath(parsed.pathname)) {
                return;
              }
              const resp = await fetch(parsed.href, { credentials: 'same-origin' });
              if (!resp || !resp.ok) return;
              if (isShellNavigationPath(parsed.pathname)) {
                const ct = (resp.headers.get('content-type') || '').toLowerCase();
                if (!ct.includes('text/html')) return;
                await cache.put('/app', resp.clone());
                if (parsed.pathname === '/') {
                  await cache.put('/', resp.clone());
                }
              } else {
                await cache.put(parsed.pathname, resp.clone());
              }
            } catch (_) {}
          })
        )
      )
      .catch(() => {})
  );
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (!request || request.method !== 'GET') return;

  let url;
  try {
    url = new URL(request.url);
  } catch (_) {
    return;
  }

  // Strict bypasses: cross-origin (including OSS PUT), API, health, downloads, sw.js, webUpdate ?_v=, no-store
  if (url.origin !== self.location.origin) return;
  if (
    url.pathname === '/sw.js' ||
    url.pathname === '/health' ||
    url.pathname.startsWith('/api/') ||
    url.pathname.startsWith('/download/') ||
    url.searchParams.has('_v') ||
    request.cache === 'no-store'
  ) {
    return;
  }

  // App-Shell page navigations: Network-First with offline fallback to cached '/app'
  if (request.mode === 'navigate' && isShellNavigationPath(url.pathname)) {
    event.respondWith(
      fetch(request)
        .then((resp) => {
          if (resp && resp.ok) {
            const ct = (resp.headers.get('content-type') || '').toLowerCase();
            if (ct.includes('text/html')) {
              const copyForApp = resp.clone();
              const copyForRoot = url.pathname === '/' ? resp.clone() : null;
              caches
                .open(SHELL_CACHE)
                .then((cache) => {
                  cache.put('/app', copyForApp).catch(() => {});
                  if (copyForRoot) {
                    cache.put('/', copyForRoot).catch(() => {});
                  }
                })
                .catch(() => {});
            }
          }
          return resp;
        })
        .catch(async () => {
          const cache = await caches.open(SHELL_CACHE);
          if (url.pathname === '/') {
            const rootHit = await cache.match('/');
            if (rootHit) return rootHit;
          }
          const appHit = await cache.match('/app');
          if (appHit) return appHit;
          return Response.error();
        })
    );
    return;
  }

  // Hashed bundle assets & static icons: Cache-First with network fallback & write-through
  if (isCacheableStaticPath(url.pathname)) {
    event.respondWith(
      caches.open(SHELL_CACHE).then(async (cache) => {
        const cached = (await cache.match(url.pathname)) || (await cache.match(request));
        if (cached) return cached;
        const resp = await fetch(request);
        if (resp && resp.ok) {
          cache.put(url.pathname, resp.clone()).catch(() => {});
        }
        return resp;
      })
    );
  }
});

self.addEventListener('push', (event) => {
  let data = {};
  if (event.data) {
    try {
      data = event.data.json() || {};
    } catch (_) {
      data = { body: event.data.text() || '' };
    }
  }
  const title = (data.title && String(data.title).trim()) || '舰桥';
  const body = (data.body && String(data.body).trim()) || '您收到一条新消息';
  const roomToken = data.room_token ? String(data.room_token) : '';
  const targetUrl = (data.url && String(data.url).trim()) || (roomToken ? ('/r/' + encodeURIComponent(roomToken)) : '/app');
  const tag = (data.tag && String(data.tag).trim()) || (roomToken ? ('webchat-' + roomToken) : 'webchat-general');

  // iOS Safari 16.4+ requires every push event to display a visible notification,
  // otherwise repeated silent pushes cause the OS to revoke the push subscription.
  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag,
      renotify: true,
      data: {
        url: targetUrl,
        room_token: roomToken,
        message_id: data.message_id || 0,
      },
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const payload = (event.notification && event.notification.data) || {};
  const targetPath = (payload.url && String(payload.url)) || '/app';
  const roomToken = payload.room_token ? String(payload.room_token) : '';
  const targetURL = new URL(targetPath, self.location.origin).href;

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clientList) => {
      for (const client of clientList) {
        if (!client.url || !client.url.startsWith(self.location.origin)) continue;
        if (roomToken && client.url.includes('/r/')) {
          try {
            client.postMessage({ type: 'OPEN_ROOM', room_token: roomToken, url: targetPath });
          } catch (_) {}
          return client.focus();
        }
        if (typeof client.navigate === 'function') {
          return client.navigate(targetURL).then((c) => (c ? c.focus() : client.focus())).catch(() => client.focus());
        }
        return client.focus();
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetURL);
      }
      return undefined;
    })
  );
});
