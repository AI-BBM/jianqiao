'use strict';

const mediaCacheMod = require('./media-cache');
const navPolicy = require('./navigation-policy');

const DEFAULT_VIDEO_WIDTH = 960;
const DEFAULT_VIDEO_HEIGHT = 640;
const MIN_VIDEO_WIDTH = 480;
const MIN_VIDEO_HEIGHT = 340;
const MAX_VIDEO_FILENAME_LEN = 120;

function sanitizeVideoFileName(rawName, fallback = '视频播放') {
  const cleaned = String(rawName || '')
    .replace(/[\x00-\x1f\x7f]/g, '')
    .trim();
  if (!cleaned) return fallback;
  return cleaned.length > MAX_VIDEO_FILENAME_LEN
    ? cleaned.slice(0, MAX_VIDEO_FILENAME_LEN)
    : cleaned;
}

function normalizeHttpOrigin(rawOrigin) {
  try {
    const parsed = new URL(String(rawOrigin || '').trim());
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      return '';
    }
    return parsed.origin;
  } catch {
    return '';
  }
}

function buildVideoPlayerUrl({ allowedOrigin, roomToken, attachmentId, fileName = '' } = {}) {
  const origin = normalizeHttpOrigin(allowedOrigin);
  if (!origin) {
    return { ok: false, error: 'invalid-origin' };
  }
  const tok = String(roomToken || '').trim();
  const att = String(attachmentId || '').trim();
  if (!mediaCacheMod.isValidCacheId(tok) || !mediaCacheMod.isValidCacheId(att)) {
    return { ok: false, error: 'invalid-params' };
  }
  const safeFileName = sanitizeVideoFileName(fileName, '视频播放');
  const url =
    `${origin}/app?video_window=1` +
    `&room=${encodeURIComponent(tok)}` +
    `&att=${encodeURIComponent(att)}` +
    `&name=${encodeURIComponent(safeFileName)}`;
  return {
    ok: true,
    url,
    roomToken: tok,
    attachmentId: att,
    fileName: safeFileName,
    title: `${safeFileName} - 舰桥视频播放`
  };
}

function isAllowedVideoNavigationUrl(rawUrl, allowedOrigin) {
  const origin = normalizeHttpOrigin(allowedOrigin);
  if (!origin) return false;
  try {
    const parsed = new URL(String(rawUrl || '').trim());
    if (parsed.origin !== origin) return false;
    if (parsed.pathname !== '/app') return false;
    if (parsed.searchParams.get('video_window') !== '1') return false;
    const room = String(parsed.searchParams.get('room') || '').trim();
    const att = String(parsed.searchParams.get('att') || '').trim();
    return mediaCacheMod.isValidCacheId(room) && mediaCacheMod.isValidCacheId(att);
  } catch {
    return false;
  }
}

function pickTargetWorkArea(displays, mainWindowBounds) {
  const validDisplays = Array.isArray(displays)
    ? displays.filter((d) => d && d.workArea && d.workArea.width > 0 && d.workArea.height > 0)
    : [];
  if (validDisplays.length === 0) {
    return { x: 0, y: 0, width: 1280, height: 800 };
  }
  if (
    mainWindowBounds &&
    Number.isFinite(mainWindowBounds.x) &&
    Number.isFinite(mainWindowBounds.y) &&
    Number.isFinite(mainWindowBounds.width) &&
    Number.isFinite(mainWindowBounds.height)
  ) {
    const cx = mainWindowBounds.x + mainWindowBounds.width / 2;
    const cy = mainWindowBounds.y + mainWindowBounds.height / 2;
    const matched = validDisplays.find((d) => {
      const wa = d.workArea;
      return cx >= wa.x && cx <= wa.x + wa.width && cy >= wa.y && cy <= wa.y + wa.height;
    });
    if (matched) return matched.workArea;
  }
  return validDisplays[0].workArea;
}

function computeVideoWindowBounds(displays, { mainWindowBounds = null } = {}) {
  const workArea = pickTargetWorkArea(displays, mainWindowBounds);
  const minW = Math.min(MIN_VIDEO_WIDTH, workArea.width);
  const minH = Math.min(MIN_VIDEO_HEIGHT, workArea.height);
  const width = Math.max(minW, Math.min(DEFAULT_VIDEO_WIDTH, workArea.width));
  const height = Math.max(minH, Math.min(DEFAULT_VIDEO_HEIGHT, workArea.height));
  const x = Math.round(workArea.x + (workArea.width - width) / 2);
  const y = Math.round(workArea.y + (workArea.height - height) / 2);
  return { x, y, width, height, minWidth: minW, minHeight: minH };
}

function createVideoPlayerWindowManager({
  BrowserWindow,
  screen,
  nativeImage,
  iconPath,
  preloadPath,
  appVersion,
  getAllowedOrigin,
  getMainWindow,
  openExternalSafely
}) {
  let videoWindow = null;
  let currentKey = '';
  let currentUrl = '';
  let alwaysOnTop = false;
  let inPageGuardCount = 0;

  function getWindow() {
    if (!videoWindow || videoWindow.isDestroyed()) {
      return null;
    }
    return videoWindow;
  }

  function isTrustedSender(event) {
    const win = getWindow();
    if (!win || !event || event.sender !== win.webContents) {
      return false;
    }
    const senderUrl =
      (event.senderFrame && event.senderFrame.url) ||
      (typeof event.sender.getURL === 'function' ? event.sender.getURL() : '') ||
      '';
    return isAllowedVideoNavigationUrl(senderUrl, getAllowedOrigin());
  }

  async function openVideo({ roomToken, attachmentId, fileName = '' } = {}) {
    const built = buildVideoPlayerUrl({
      allowedOrigin: getAllowedOrigin(),
      roomToken,
      attachmentId,
      fileName
    });
    if (!built.ok) {
      return { ok: false, error: built.error };
    }

    const nextKey = `${built.roomToken}/${built.attachmentId}`;
    const existing = getWindow();
    if (existing) {
      const switched = nextKey !== currentKey;
      const existingUrl =
        existing.webContents && typeof existing.webContents.getURL === 'function'
          ? existing.webContents.getURL()
          : '';
      const drifted = !isAllowedVideoNavigationUrl(existingUrl, getAllowedOrigin());
      currentKey = nextKey;
      currentUrl = built.url;
      inPageGuardCount = 0;
      try {
        existing.setTitle(built.title);
      } catch {}
      if (switched || drifted) {
        await existing.loadURL(built.url);
      }
      if (existing.isMinimized()) {
        existing.restore();
      }
      if (!existing.isVisible()) {
        existing.show();
      }
      existing.focus();
      return { ok: true, reused: true, switched, url: built.url };
    }

    const mainWin = typeof getMainWindow === 'function' ? getMainWindow() : null;
    const mainBounds =
      mainWin && !mainWin.isDestroyed() && typeof mainWin.getBounds === 'function'
        ? mainWin.getBounds()
        : null;
    const displays = screen && typeof screen.getAllDisplays === 'function' ? screen.getAllDisplays() : [];
    const bounds = computeVideoWindowBounds(displays, { mainWindowBounds: mainBounds });

    const icon =
      nativeImage && typeof nativeImage.createFromPath === 'function' && iconPath
        ? nativeImage.createFromPath(iconPath)
        : undefined;

    // Top-level independent OS window (NO parent / NO modal) so users can move it freely across monitors
    const win = new BrowserWindow({
      title: built.title,
      icon,
      x: bounds.x,
      y: bounds.y,
      width: bounds.width,
      height: bounds.height,
      minWidth: bounds.minWidth,
      minHeight: bounds.minHeight,
      resizable: true,
      minimizable: true,
      maximizable: true,
      fullscreenable: true,
      autoHideMenuBar: true,
      backgroundColor: '#0b0e14',
      show: true,
      webPreferences: {
        preload: preloadPath,
        additionalArguments: [`--jianqiao-version=${appVersion || '2.5.22'}`],
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
        webSecurity: true,
        spellcheck: false
      }
    });

    videoWindow = win;
    currentKey = nextKey;
    currentUrl = built.url;
    alwaysOnTop = false;
    inPageGuardCount = 0;

    win.webContents.setWindowOpenHandler(({ url }) => {
      if (navPolicy.isSafeExternalUrl(url) && typeof openExternalSafely === 'function') {
        openExternalSafely(url);
      }
      return { action: 'deny' };
    });

    win.webContents.on('will-navigate', (event, url) => {
      if (isAllowedVideoNavigationUrl(url, getAllowedOrigin())) {
        currentUrl = url;
        inPageGuardCount = 0;
        return;
      }
      event.preventDefault();
      const verdict = navPolicy.evaluateNavigation(url, getAllowedOrigin());
      if (verdict.action === 'external' && typeof openExternalSafely === 'function') {
        openExternalSafely(verdict.normalizedUrl);
      }
    });

    const guardAllowedVideoUrl = (_event, url) => {
      if (isAllowedVideoNavigationUrl(url, getAllowedOrigin())) {
        currentUrl = url;
        inPageGuardCount = 0;
        return;
      }
      if (currentUrl && inPageGuardCount < 2) {
        inPageGuardCount += 1;
        try {
          const maybePromise = win.loadURL(currentUrl);
          if (maybePromise && typeof maybePromise.catch === 'function') {
            maybePromise.catch(() => {});
          }
        } catch {}
      }
    };

    win.webContents.on('did-navigate-in-page', guardAllowedVideoUrl);
    win.webContents.on('did-navigate', guardAllowedVideoUrl);

    win.on('page-title-updated', (event, title) => {
      if (!String(title || '').includes('舰桥视频播放')) {
        event.preventDefault();
      }
    });

    win.on('closed', () => {
      if (videoWindow === win) {
        videoWindow = null;
        currentKey = '';
        currentUrl = '';
        alwaysOnTop = false;
        inPageGuardCount = 0;
      }
    });

    await win.loadURL(built.url);
    win.focus();
    return { ok: true, reused: false, switched: true, url: built.url };
  }

  function setAlwaysOnTop(flag) {
    const win = getWindow();
    if (!win) {
      return { ok: false, alwaysOnTop: false, error: 'window-closed' };
    }
    alwaysOnTop = Boolean(flag);
    win.setAlwaysOnTop(alwaysOnTop);
    return { ok: true, alwaysOnTop };
  }

  function close() {
    const win = getWindow();
    if (!win) return { ok: true, closed: false };
    try {
      win.close();
    } catch {}
    return { ok: true, closed: true };
  }

  function dispose() {
    const win = getWindow();
    if (!win) return;
    try {
      win.destroy();
    } catch {}
    videoWindow = null;
    currentKey = '';
    currentUrl = '';
    alwaysOnTop = false;
    inPageGuardCount = 0;
  }

  return {
    openVideo,
    setAlwaysOnTop,
    close,
    dispose,
    getWindow,
    isTrustedSender
  };
}

module.exports = {
  DEFAULT_VIDEO_WIDTH,
  DEFAULT_VIDEO_HEIGHT,
  MIN_VIDEO_WIDTH,
  MIN_VIDEO_HEIGHT,
  MAX_VIDEO_FILENAME_LEN,
  sanitizeVideoFileName,
  buildVideoPlayerUrl,
  isAllowedVideoNavigationUrl,
  computeVideoWindowBounds,
  createVideoPlayerWindowManager
};
