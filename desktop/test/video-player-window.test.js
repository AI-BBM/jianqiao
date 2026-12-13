'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const videoWindowMod = require('../src/video-player-window');

test('buildVideoPlayerUrl constructs strict same-origin URL and blocks malicious params', () => {
  const ok = videoWindowMod.buildVideoPlayerUrl({
    allowedOrigin: 'https://chat.aibbm.cn/',
    roomToken: 'room_demo-1',
    attachmentId: 'att_video_42.mp4',
    fileName: '产品演示\r\n录屏.mp4'
  });
  assert.equal(ok.ok, true);
  assert.equal(
    ok.url,
    'https://chat.aibbm.cn/app?video_window=1&room=room_demo-1&att=att_video_42.mp4&name=%E4%BA%A7%E5%93%81%E6%BC%94%E7%A4%BA%E5%BD%95%E5%B1%8F.mp4'
  );
  assert.equal(ok.title, '产品演示录屏.mp4 - 舰桥视频播放');

  // Block path traversal / injection / arbitrary URLs
  for (const bad of [
    { roomToken: '../etc', attachmentId: 'att1' },
    { roomToken: 'room1', attachmentId: 'att/../../secret' },
    { roomToken: 'https://evil.com', attachmentId: 'att1' },
    { roomToken: 'room1', attachmentId: 'att1?x=1' },
    { roomToken: '', attachmentId: 'att1' },
    { roomToken: 'room1', attachmentId: '' }
  ]) {
    const res = videoWindowMod.buildVideoPlayerUrl({
      allowedOrigin: 'https://chat.aibbm.cn',
      ...bad
    });
    assert.equal(res.ok, false, `Expected rejection for ${JSON.stringify(bad)}`);
  }

  // Block non-http(s) origin
  const badOrigin = videoWindowMod.buildVideoPlayerUrl({
    allowedOrigin: 'file:///C:/evil',
    roomToken: 'room1',
    attachmentId: 'att1'
  });
  assert.equal(badOrigin.ok, false);

  // Truncate overly long file names safely
  const longName = videoWindowMod.buildVideoPlayerUrl({
    allowedOrigin: 'https://chat.aibbm.cn',
    roomToken: 'room1',
    attachmentId: 'att1',
    fileName: 'A'.repeat(200)
  });
  assert.equal(longName.ok, true);
  assert.ok(longName.fileName.length <= videoWindowMod.MAX_VIDEO_FILENAME_LEN);
});

test('isAllowedVideoNavigationUrl allows ONLY same-origin /app?video_window=1 with valid room & att', () => {
  const origin = 'https://chat.aibbm.cn';
  assert.equal(
    videoWindowMod.isAllowedVideoNavigationUrl(
      'https://chat.aibbm.cn/app?video_window=1&room=r1&att=a1&name=demo.mp4',
      origin
    ),
    true
  );
  assert.equal(
    videoWindowMod.isAllowedVideoNavigationUrl('https://chat.aibbm.cn/app', origin),
    false
  );
  assert.equal(
    videoWindowMod.isAllowedVideoNavigationUrl('https://chat.aibbm.cn/r/r1', origin),
    false
  );
  assert.equal(
    videoWindowMod.isAllowedVideoNavigationUrl(
      'https://evil.example.com/app?video_window=1&room=r1&att=a1',
      origin
    ),
    false
  );
  assert.equal(
    videoWindowMod.isAllowedVideoNavigationUrl(
      'https://chat.aibbm.cn/app?video_window=1&room=../x&att=a1',
      origin
    ),
    false
  );
});

test('computeVideoWindowBounds centers on active monitor and clamps to workArea', () => {
  const displays = [
    { workArea: { x: 0, y: 0, width: 1920, height: 1040 } },
    { workArea: { x: 1920, y: 0, width: 1280, height: 720 } }
  ];

  // Main window on second monitor -> centers video window on second monitor
  const bSecond = videoWindowMod.computeVideoWindowBounds(displays, {
    mainWindowBounds: { x: 2000, y: 100, width: 900, height: 600 }
  });
  assert.equal(bSecond.width, videoWindowMod.DEFAULT_VIDEO_WIDTH);
  assert.equal(bSecond.height, videoWindowMod.DEFAULT_VIDEO_HEIGHT);
  assert.equal(bSecond.x, 1920 + Math.round((1280 - 960) / 2));
  assert.equal(bSecond.y, Math.round((720 - 640) / 2));

  // Small monitor -> clamps to workArea
  const bSmall = videoWindowMod.computeVideoWindowBounds([
    { workArea: { x: 0, y: 0, width: 800, height: 500 } }
  ]);
  assert.equal(bSmall.width, 800);
  assert.equal(bSmall.height, 500);
  assert.equal(bSmall.x, 0);
  assert.equal(bSmall.y, 0);
});

test('createVideoPlayerWindowManager creates isolated top-level window, reuses single window, toggles AlwaysOnTop, and disposes cleanly', async () => {
  const createdWindows = [];
  const externalUrls = [];

  class FakeBrowserWindow {
    constructor(opts) {
      this.opts = opts;
      this.destroyed = false;
      this.minimized = false;
      this.visible = true;
      this.alwaysOnTop = false;
      this.title = opts.title || '';
      this.loadedUrls = [];
      this.focusCount = 0;
      this.restoreCount = 0;
      this.closeCount = 0;
      this.destroyCount = 0;
      this.listeners = new Map();
      this.webContents = {
        _url: '',
        _listeners: new Map(),
        _windowOpenHandler: null,
        getURL: () => this.webContents._url,
        on: (ev, fn) => this.webContents._listeners.set(ev, fn),
        setWindowOpenHandler: (fn) => {
          this.webContents._windowOpenHandler = fn;
        }
      };
      createdWindows.push(this);
    }
    isDestroyed() { return this.destroyed; }
    isMinimized() { return this.minimized; }
    isVisible() { return this.visible; }
    restore() { this.minimized = false; this.restoreCount += 1; }
    show() { this.visible = true; }
    focus() { this.focusCount += 1; }
    setTitle(t) { this.title = t; }
    setAlwaysOnTop(flag) { this.alwaysOnTop = Boolean(flag); }
    isAlwaysOnTop() { return this.alwaysOnTop; }
    async loadURL(url) {
      this.loadedUrls.push(url);
      this.webContents._url = url;
    }
    on(ev, fn) { this.listeners.set(ev, fn); }
    close() {
      this.closeCount += 1;
      this.destroyed = true;
      const onClosed = this.listeners.get('closed');
      if (onClosed) onClosed();
    }
    destroy() {
      this.destroyCount += 1;
      this.destroyed = true;
      const onClosed = this.listeners.get('closed');
      if (onClosed) onClosed();
    }
  }

  const manager = videoWindowMod.createVideoPlayerWindowManager({
    BrowserWindow: FakeBrowserWindow,
    screen: {
      getAllDisplays: () => [{ workArea: { x: 0, y: 0, width: 1920, height: 1040 } }]
    },
    nativeImage: { createFromPath: () => ({ mockedIcon: true }) },
    iconPath: 'C:/fake/jianqiao.ico',
    preloadPath: 'C:/fake/preload.js',
    appVersion: '2.5.20',
    getAllowedOrigin: () => 'https://chat.aibbm.cn',
    getMainWindow: () => null,
    openExternalSafely: (u) => externalUrls.push(u)
  });

  // 1) First open creates independent top-level sandboxed BrowserWindow (NO parent/modal)
  const r1 = await manager.openVideo({
    roomToken: 'room_a',
    attachmentId: 'att_1',
    fileName: 'first.mp4'
  });
  assert.equal(r1.ok, true);
  assert.equal(r1.reused, false);
  assert.equal(createdWindows.length, 1);

  const win = createdWindows[0];
  assert.equal(win.opts.parent, undefined);
  assert.equal(win.opts.modal, undefined);
  assert.equal(win.opts.resizable, true);
  assert.equal(win.opts.minimizable, true);
  assert.equal(win.opts.maximizable, true);
  assert.equal(win.opts.fullscreenable, true);
  assert.equal(win.opts.webPreferences.contextIsolation, true);
  assert.equal(win.opts.webPreferences.nodeIntegration, false);
  assert.equal(win.opts.webPreferences.sandbox, true);
  assert.equal(win.opts.webPreferences.webSecurity, true);
  assert.deepEqual(win.opts.webPreferences.additionalArguments, ['--jianqiao-version=2.5.20']);
  assert.equal(win.loadedUrls.length, 1);

  // Navigation guard blocks external URLs and opens them externally
  let prevented = false;
  win.webContents._listeners.get('will-navigate')(
    { preventDefault: () => { prevented = true; } },
    'https://evil.example.com/phish'
  );
  assert.equal(prevented, true);
  assert.deepEqual(externalUrls, ['https://evil.example.com/phish']);

  // Navigation guard blocks same-origin non-video URLs (e.g. /app or /r/room) WITHOUT opening external browser
  let preventedSameOrigin = false;
  win.webContents._listeners.get('will-navigate')(
    { preventDefault: () => { preventedSameOrigin = true; } },
    'https://chat.aibbm.cn/r/room_a'
  );
  assert.equal(preventedSameOrigin, true);
  assert.deepEqual(externalUrls, ['https://evil.example.com/phish']);

  // In-page SPA navigation guard (did-navigate-in-page) recovers immediately if renderer drifts to /r/... or /app
  const urlsBeforeInPageGuard = win.loadedUrls.length;
  const inPageHandler = win.webContents._listeners.get('did-navigate-in-page');
  assert.equal(typeof inPageHandler, 'function');
  inPageHandler({}, 'https://chat.aibbm.cn/r/room_a');
  assert.equal(win.loadedUrls.length, urlsBeforeInPageGuard + 1);
  assert.equal(win.loadedUrls[win.loadedUrls.length - 1], r1.url);

  // Page title guard prevents non-video page title (e.g. '舰桥') from hijacking OS window title
  const titleHandler = win.listeners.get('page-title-updated');
  assert.equal(typeof titleHandler, 'function');
  let titlePrevented = false;
  titleHandler({ preventDefault: () => { titlePrevented = true; } }, '舰桥');
  assert.equal(titlePrevented, true);
  let validTitlePrevented = false;
  titleHandler({ preventDefault: () => { validTitlePrevented = true; } }, 'first.mp4 - 舰桥视频播放');
  assert.equal(validTitlePrevented, false);

  // Window open handler denies popups
  const openDecision = win.webContents._windowOpenHandler({ url: 'https://example.org/docs' });
  assert.deepEqual(openDecision, { action: 'deny' });

  // 2) Opening same video reuses window without reloading URL when URL is healthy
  const loadedBeforeSame = win.loadedUrls.length;
  win.minimized = true;
  const r2 = await manager.openVideo({
    roomToken: 'room_a',
    attachmentId: 'att_1',
    fileName: 'first.mp4'
  });
  assert.equal(r2.ok, true);
  assert.equal(r2.reused, true);
  assert.equal(r2.switched, false);
  assert.equal(createdWindows.length, 1);
  assert.equal(win.loadedUrls.length, loadedBeforeSame);
  assert.equal(win.restoreCount, 1);

  // 2b) Opening same video DOES reload if the window URL had drifted away from allowed video URL
  win.webContents._url = 'https://chat.aibbm.cn/r/room_a';
  const r2Recover = await manager.openVideo({
    roomToken: 'room_a',
    attachmentId: 'att_1',
    fileName: 'first.mp4'
  });
  assert.equal(r2Recover.ok, true);
  assert.equal(r2Recover.reused, true);
  assert.equal(win.loadedUrls.length, loadedBeforeSame + 1);
  assert.equal(win.webContents.getURL(), r1.url);

  // 3) Opening another video reuses single window and loads new video URL
  const loadedBeforeSwitch = win.loadedUrls.length;
  const r3 = await manager.openVideo({
    roomToken: 'room_a',
    attachmentId: 'att_2',
    fileName: 'second.mp4'
  });
  assert.equal(r3.ok, true);
  assert.equal(r3.reused, true);
  assert.equal(r3.switched, true);
  assert.equal(createdWindows.length, 1);
  assert.equal(win.loadedUrls.length, loadedBeforeSwitch + 1);
  assert.equal(win.title, 'second.mp4 - 舰桥视频播放');

  // 4) AlwaysOnTop toggle works and reports state
  assert.deepEqual(manager.setAlwaysOnTop(true), { ok: true, alwaysOnTop: true });
  assert.equal(win.alwaysOnTop, true);
  assert.deepEqual(manager.setAlwaysOnTop(false), { ok: true, alwaysOnTop: false });
  assert.equal(win.alwaysOnTop, false);

  // 5) Trusted sender check accepts only videoWindow with allowed video URL
  assert.equal(
    manager.isTrustedSender({
      sender: win.webContents,
      senderFrame: { url: win.webContents.getURL() }
    }),
    true
  );
  assert.equal(
    manager.isTrustedSender({
      sender: {},
      senderFrame: { url: win.webContents.getURL() }
    }),
    false
  );
  assert.equal(
    manager.isTrustedSender({
      sender: win.webContents,
      senderFrame: { url: 'https://evil.example.com/app?video_window=1&room=a&att=b' }
    }),
    false
  );

  // 6) Dispose destroys video window cleanly
  manager.dispose();
  assert.equal(win.destroyCount, 1);
  assert.equal(manager.getWindow(), null);
});

test('main.js, preload.js, and package.json wire native video player IPC, download support, fullscreen permission, and v2.5.22', () => {
  const pkg = JSON.parse(fs.readFileSync(path.resolve(__dirname, '../package.json'), 'utf8'));
  const mainSrc = fs.readFileSync(path.resolve(__dirname, '../src/main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.resolve(__dirname, '../src/preload.js'), 'utf8');

  assert.equal(pkg.version, '2.5.22');
  assert.match(mainSrc, /2\.5\.22/);
  assert.match(mainSrc, /video-player-window/);
  assert.match(mainSrc, /jianqiao:open-video-player/);
  assert.match(mainSrc, /jianqiao:set-video-always-on-top/);
  assert.match(mainSrc, /jianqiao:close-video-player/);
  assert.match(mainSrc, /isTrustedVideoSender/);
  assert.match(mainSrc, /'fullscreen'/);

  assert.match(preloadSrc, /2\.5\.22/);
  assert.match(preloadSrc, /openVideoPlayer:/);
  assert.match(preloadSrc, /setVideoWindowAlwaysOnTop:/);
  assert.match(preloadSrc, /closeVideoPlayerWindow:/);
  assert.match(preloadSrc, /jianqiao:open-video-player/);
  assert.match(preloadSrc, /jianqiao:set-video-always-on-top/);
  assert.match(preloadSrc, /jianqiao:close-video-player/);
});
