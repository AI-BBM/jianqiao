'use strict';

const fs = require('node:fs');
const path = require('node:path');
const screenshotUtils = require('./screenshot-utils');
const { writePngToClipboardWithRetry } = require('./clipboard-image');

function decodePngPayloadToBuffer(payload) {
  if (!payload) return Buffer.alloc(0);
  if (typeof payload === 'string') {
    const trimmed = payload.trim();
    if (!trimmed) return Buffer.alloc(0);
    const stripped = trimmed.replace(/^data:image\/[a-z0-9.+-]+;base64,/i, '');
    if (!stripped) return Buffer.alloc(0);
    return Buffer.from(stripped, 'base64');
  }
  if (Buffer.isBuffer(payload)) {
    return Buffer.from(payload);
  }
  if (ArrayBuffer.isView(payload)) {
    return Buffer.from(payload.buffer, payload.byteOffset, payload.byteLength);
  }
  if (payload instanceof ArrayBuffer) {
    return Buffer.from(payload);
  }
  if (Array.isArray(payload)) {
    return Buffer.from(payload);
  }
  return Buffer.alloc(0);
}

function createScreenshotController({
  app,
  BrowserWindow,
  clipboard,
  ClipboardItem,
  desktopCapturer,
  dialog,
  ipcMain,
  nativeImage,
  screen,
  getMainWindow,
  clipboardRetryDelayMs = 50
}) {
  const overlayHtmlPath = path.join(__dirname, 'screenshot.html');
  const overlayPreloadPath = path.join(__dirname, 'screenshot-preload.js');

  let isCapturing = false;
  let shouldRestoreMainWindow = false;
  const overlayEntries = new Map(); // webContentsId -> { win, display, readyTimer }

  function isActiveOverlaySender(event) {
    if (!event || !event.sender) return false;
    return overlayEntries.has(event.sender.id);
  }

  function closeAllOverlays() {
    const entries = Array.from(overlayEntries.values());
    overlayEntries.clear();
    isCapturing = false;
    for (const entry of entries) {
      if (entry.readyTimer) {
        clearTimeout(entry.readyTimer);
        entry.readyTimer = null;
      }
      if (entry.win && !entry.win.isDestroyed()) {
        try {
          entry.win.destroy();
        } catch {}
      }
    }
  }

  function focusExistingOverlay() {
    for (const entry of overlayEntries.values()) {
      if (entry.win && !entry.win.isDestroyed()) {
        try {
          if (!entry.win.isVisible()) entry.win.show();
          entry.win.focus();
          return true;
        } catch {}
      }
    }
    return false;
  }

  function restoreMainWindowIfNeeded({
    notifyCopied = false,
    notifyFailed = false,
    size = null,
    error = '',
    message = ''
  } = {}) {
    const mainWin = typeof getMainWindow === 'function' ? getMainWindow() : null;
    const shouldFocus = shouldRestoreMainWindow;
    shouldRestoreMainWindow = false;
    if (!mainWin || mainWin.isDestroyed()) return;
    if (shouldFocus && mainWin.isVisible() && !mainWin.isMinimized()) {
      try {
        mainWin.focus();
      } catch {}
    }
    if (!mainWin.webContents || typeof mainWin.webContents.send !== 'function') return;
    if (notifyCopied) {
      try {
        mainWin.webContents.send('jianqiao:screenshot-copied', {
          width: Number(size?.width || 0),
          height: Number(size?.height || 0)
        });
      } catch {}
    } else if (notifyFailed) {
      try {
        mainWin.webContents.send('jianqiao:screenshot-failed', {
          error: String(error || 'clipboard-write-failed'),
          message: String(message || '截图复制到剪贴板失败，请重试')
        });
      } catch {}
    }
  }

  async function writeImageToClipboardWithRetry(pngBuf, maxAttempts = 5) {
    return writePngToClipboardWithRetry({
      clipboard,
      ClipboardItem,
      pngBuffer: pngBuf,
      maxAttempts,
      retryDelayMs: clipboardRetryDelayMs
    });
  }

  function revealOverlayEntry(entry, focusWindow) {
    if (!entry || !entry.win || entry.win.isDestroyed()) return;
    if (entry.readyTimer) {
      clearTimeout(entry.readyTimer);
      entry.readyTimer = null;
    }
    if (!entry.win.isVisible()) {
      entry.win.show();
    }
    if (focusWindow) {
      try {
        entry.win.focus();
      } catch {}
    }
  }

  function onOverlayReady(event) {
    if (!isActiveOverlaySender(event)) return;
    const entry = overlayEntries.get(event.sender.id);
    if (!entry) return;
    revealOverlayEntry(entry, entry.shouldFocus);
  }

  function onOverlayActive(event) {
    if (!isActiveOverlaySender(event)) return;
    const activeId = event.sender.id;
    for (const [id, entry] of overlayEntries.entries()) {
      if (id !== activeId && entry.win && !entry.win.isDestroyed()) {
        try {
          entry.win.webContents.send('jianqiao:screenshot-peer-active');
        } catch {}
      }
    }
  }

  function onOverlayCancel(event) {
    if (!isActiveOverlaySender(event)) return;
    closeAllOverlays();
    restoreMainWindowIfNeeded();
  }

  async function onOverlayConfirm(event, pngPayload) {
    if (!isActiveOverlaySender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    try {
      const buf = decodePngPayloadToBuffer(pngPayload);
      if (!buf.length) {
        setImmediate(() => {
          closeAllOverlays();
          restoreMainWindowIfNeeded({
            notifyFailed: true,
            error: 'empty-image',
            message: '截图生成失败（图像数据为空），请重试'
          });
        });
        return { ok: false, error: 'empty-image' };
      }
      const img = nativeImage.createFromBuffer(buf);
      if (!img || img.isEmpty()) {
        setImmediate(() => {
          closeAllOverlays();
          restoreMainWindowIfNeeded({
            notifyFailed: true,
            error: 'invalid-image',
            message: '截图图像解析失败，请重试'
          });
        });
        return { ok: false, error: 'invalid-image' };
      }
      const size = typeof img.getSize === 'function' ? img.getSize() : { width: 0, height: 0 };
      const writeRes = await writeImageToClipboardWithRetry(buf, 5);
      const written = Boolean(writeRes && writeRes.ok);
      // Defer overlay destruction via setImmediate so ipcMain.handle completes cleanly before caller window closes
      setImmediate(() => {
        closeAllOverlays();
        if (written) {
          restoreMainWindowIfNeeded({ notifyCopied: true, size });
        } else {
          restoreMainWindowIfNeeded({
            notifyFailed: true,
            error: writeRes && writeRes.error ? writeRes.error : 'clipboard-write-failed',
            message: '截图复制到剪贴板失败，请重试'
          });
        }
      });
      if (!written) {
        return { ok: false, error: 'clipboard-write-failed' };
      }
      return { ok: true, width: size.width, height: size.height };
    } catch (err) {
      const errMsg = err && err.message ? err.message : String(err);
      setImmediate(() => {
        closeAllOverlays();
        restoreMainWindowIfNeeded({
          notifyFailed: true,
          error: errMsg,
          message: '截图复制到剪贴板失败，请重试'
        });
      });
      return { ok: false, error: errMsg };
    }
  }

  async function onOverlaySave(event, pngPayload) {
    if (!isActiveOverlaySender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    const buf = decodePngPayloadToBuffer(pngPayload);
    // Always close overlays BEFORE opening the native save dialog so it is never occluded
    closeAllOverlays();
    if (!buf.length) {
      return { ok: false, error: 'empty-image' };
    }

    let defaultDir = '';
    try {
      defaultDir = app.getPath('pictures') || app.getPath('desktop') || '';
    } catch {
      defaultDir = '';
    }
    const defaultName = screenshotUtils.formatScreenshotFilename(new Date());
    const defaultPath = defaultDir ? path.join(defaultDir, defaultName) : defaultName;

    try {
      const mainWin = typeof getMainWindow === 'function' ? getMainWindow() : null;
      const dialogOpts = {
        title: '保存截图',
        defaultPath,
        filters: [{ name: 'PNG 图片', extensions: ['png'] }]
      };
      const result = mainWin && !mainWin.isDestroyed() && mainWin.isVisible()
        ? await dialog.showSaveDialog(mainWin, dialogOpts)
        : await dialog.showSaveDialog(dialogOpts);
      if (result.canceled || !result.filePath) {
        return { ok: false, canceled: true };
      }
      fs.writeFileSync(result.filePath, buf);
      restoreMainWindowIfNeeded();
      return { ok: true, filePath: result.filePath };
    } catch (err) {
      return { ok: false, error: err && err.message ? err.message : String(err) };
    }
  }

  ipcMain.on('jianqiao:screenshot-ready', onOverlayReady);
  ipcMain.on('jianqiao:screenshot-active', onOverlayActive);
  ipcMain.on('jianqiao:screenshot-cancel', onOverlayCancel);
  ipcMain.handle('jianqiao:screenshot-confirm', onOverlayConfirm);
  ipcMain.handle('jianqiao:screenshot-save', onOverlaySave);

  async function startCapture({ delayMs = 0 } = {}) {
    if (isCapturing || overlayEntries.size > 0) {
      focusExistingOverlay();
      return false;
    }
    isCapturing = true;

    try {
      const waitMs = Math.max(0, Number(delayMs) || 0);
      if (waitMs > 0) {
        await new Promise((resolve) => setTimeout(resolve, waitMs));
        if (!isCapturing) return false;
      }

      const mainWin = typeof getMainWindow === 'function' ? getMainWindow() : null;
      shouldRestoreMainWindow = Boolean(
        mainWin && !mainWin.isDestroyed() && mainWin.isVisible() && !mainWin.isMinimized()
      );

      const displays = screen.getAllDisplays();
      if (!displays || displays.length === 0) {
        isCapturing = false;
        return false;
      }

      let maxPhysW = 1920;
      let maxPhysH = 1080;
      for (const d of displays) {
        const sf = Number(d.scaleFactor) > 0 ? Number(d.scaleFactor) : 1;
        maxPhysW = Math.max(maxPhysW, Math.ceil(d.bounds.width * sf));
        maxPhysH = Math.max(maxPhysH, Math.ceil(d.bounds.height * sf));
      }

      // Capture all screens BEFORE creating or showing any overlay window
      const sources = await desktopCapturer.getSources({
        types: ['screen'],
        thumbnailSize: { width: maxPhysW, height: maxPhysH },
        fetchWindowIcons: false
      });

      if (!isCapturing) {
        return false;
      }

      if (!sources || sources.length === 0) {
        isCapturing = false;
        return false;
      }

      const cursorPoint = screen.getCursorScreenPoint();
      const cursorDisplay = screen.getDisplayNearestPoint(cursorPoint);
      const cursorDisplayId = cursorDisplay ? String(cursorDisplay.id) : '';

      const prepared = [];
      for (let i = 0; i < displays.length; i += 1) {
        const display = displays[i];
        const source = screenshotUtils.matchSourceToDisplay(sources, display, i);
        if (!source || !source.thumbnail || source.thumbnail.isEmpty()) {
          continue;
        }
        const imgSize = source.thumbnail.getSize();
        const pngBuffer = source.thumbnail.toPNG();
        if (!pngBuffer || pngBuffer.length === 0) {
          continue;
        }
        prepared.push({
          display,
          pngBytes: new Uint8Array(pngBuffer.buffer, pngBuffer.byteOffset, pngBuffer.byteLength),
          imageWidth: imgSize.width,
          imageHeight: imgSize.height,
          shouldFocus: String(display.id) === cursorDisplayId
        });
      }

      if (prepared.length === 0) {
        isCapturing = false;
        return false;
      }
      if (!prepared.some((p) => p.shouldFocus)) {
        prepared[0].shouldFocus = true;
      }

      for (const item of prepared) {
        const { display, pngBytes, imageWidth, imageHeight, shouldFocus } = item;
        const win = new BrowserWindow({
          x: display.bounds.x,
          y: display.bounds.y,
          width: display.bounds.width,
          height: display.bounds.height,
          frame: false,
          transparent: false,
          resizable: false,
          movable: false,
          minimizable: false,
          maximizable: false,
          fullscreenable: false,
          skipTaskbar: true,
          alwaysOnTop: true,
          hasShadow: false,
          enableLargerThanScreen: true,
          show: false,
          backgroundColor: '#000000',
          webPreferences: {
            preload: overlayPreloadPath,
            contextIsolation: true,
            nodeIntegration: false,
            sandbox: true,
            webSecurity: true,
            spellcheck: false
          }
        });

        try {
          win.setAlwaysOnTop(true, 'screen-saver');
          win.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
          win.setBounds(display.bounds);
        } catch {}

        win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
        win.webContents.on('will-navigate', (ev) => {
          ev.preventDefault();
        });

        const wcId = win.webContents.id;
        const entry = {
          win,
          display,
          shouldFocus,
          readyTimer: null
        };
        overlayEntries.set(wcId, entry);

        win.on('closed', () => {
          if (entry.readyTimer) {
            clearTimeout(entry.readyTimer);
            entry.readyTimer = null;
          }
          overlayEntries.delete(wcId);
          if (overlayEntries.size === 0) {
            isCapturing = false;
          }
        });

        win.webContents.once('did-finish-load', () => {
          if (!overlayEntries.has(wcId) || win.isDestroyed()) return;
          win.webContents.send('jianqiao:screenshot-init', {
            pngBytes,
            imageWidth,
            imageHeight,
            scaleFactor: Number(display.scaleFactor) > 0 ? Number(display.scaleFactor) : 1,
            displayWidth: display.bounds.width,
            displayHeight: display.bounds.height
          });
          // Fallback reveal timer in case renderer notification is delayed
          entry.readyTimer = setTimeout(() => {
            revealOverlayEntry(entry, entry.shouldFocus);
          }, 800);
        });

        win.loadFile(overlayHtmlPath).catch(() => {
          closeAllOverlays();
        });
      }

      return true;
    } catch {
      closeAllOverlays();
      return false;
    }
  }

  function dispose() {
    closeAllOverlays();
    ipcMain.removeListener('jianqiao:screenshot-ready', onOverlayReady);
    ipcMain.removeListener('jianqiao:screenshot-active', onOverlayActive);
    ipcMain.removeListener('jianqiao:screenshot-cancel', onOverlayCancel);
    try {
      ipcMain.removeHandler('jianqiao:screenshot-confirm');
    } catch {}
    try {
      ipcMain.removeHandler('jianqiao:screenshot-save');
    } catch {}
  }

  return {
    startCapture,
    cancel: closeAllOverlays,
    isActive: () => isCapturing || overlayEntries.size > 0,
    dispose
  };
}

module.exports = {
  decodePngPayloadToBuffer,
  createScreenshotController
};
