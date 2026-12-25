'use strict';

const {
  app,
  BrowserWindow,
  Menu,
  Tray,
  clipboard,
  ClipboardItem,
  desktopCapturer,
  dialog,
  globalShortcut,
  ipcMain,
  nativeImage,
  protocol,
  screen,
  session,
  shell
} = require('electron');
const fs = require('node:fs');
const path = require('node:path');

const pkg = require('../package.json');
const configMod = require('./config');
const navPolicy = require('./navigation-policy');
const windowStateMod = require('./window-state');
const windowModeMod = require('./window-mode');
const desktopStyles = require('./desktop-styles');
const updater = require('./updater');
const trayMod = require('./tray');
const screenshotUtils = require('./screenshot-utils');
const mediaCacheMod = require('./media-cache');
const videoPlayerMod = require('./video-player-window');
const { readClipboardImageDataUrl } = require('./clipboard-image');
const { createScreenshotController } = require('./screenshot-controller');

const APP_VERSION = pkg.version || '2.5.24';

if (process.argv.includes('--version') || process.argv.includes('-v')) {
  process.stdout.write(`${APP_VERSION}\n`);
  app.exit(0);
}

app.setAppUserModelId(configMod.APP_ID);

if (protocol && typeof protocol.registerSchemesAsPrivileged === 'function') {
  protocol.registerSchemesAsPrivileged([
    {
      scheme: mediaCacheMod.CACHE_SCHEME,
      privileges: {
        standard: true,
        secure: true,
        supportFetchAPI: true,
        bypassCSP: true,
        corsEnabled: true
      }
    }
  ]);
}

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  let mainWindow = null;
  let trayController = null;
  let modeController = null;
  let screenshotController = null;
  let videoPlayerManager = null;
  let mediaCache = null;
  let screenshotShortcutRegistered = false;
  let isQuitting = false;
  let isCheckingUpdate = false;
  let downloadedInstallerPath = '';
  let updateState = {
    status: 'idle',
    currentVersion: APP_VERSION,
    version: '',
    releaseNotes: '',
    downloadUrl: '',
    percent: 0,
    downloadedBytes: 0,
    totalBytes: 0,
    error: '',
    manual: false
  };
  let isApplyingModeBounds = false;
  let hasShownInitialWindow = false;
  let initialShowTimer = null;
  let updateTimer = null;
  let appConfig = configMod.defaultConfig();

  const iconPath = path.join(__dirname, '..', 'assets', 'jianqiao.ico');
  const offlinePagePath = path.join(__dirname, 'offline.html');

  function getConfigFilePath() {
    return path.join(app.getPath('userData'), 'config.json');
  }

  function getWindowStateFilePath() {
    return path.join(app.getPath('userData'), 'window-state.json');
  }

  function getUpdatesDir() {
    return path.join(app.getPath('userData'), 'updates');
  }

  function getMediaCacheDir() {
    return path.join(app.getPath('userData'), 'media-cache');
  }

  function buildAttachmentUpstreamUrl(roomToken, attachmentId, download = false) {
    const base = `${getAllowedOrigin()}/api/rooms/${encodeURIComponent(roomToken)}/attachments/${encodeURIComponent(attachmentId)}`;
    return download ? `${base}?download=1` : base;
  }

  function setupMediaCacheProtocol() {
    if (!mediaCache || !session.defaultSession?.protocol?.handle) return;
    session.defaultSession.protocol.handle(mediaCacheMod.CACHE_SCHEME, async (request) => {
      try {
        const parsed = mediaCacheMod.parseCacheImageUrl(request.url);
        if (!parsed) {
          return new Response('Forbidden', { status: 403 });
        }
        if (request.referrer) {
          const refVerdict = navPolicy.evaluateNavigation(request.referrer, getAllowedOrigin());
          if (refVerdict.action !== 'allow') {
            return new Response('Forbidden', { status: 403 });
          }
        }
        const upstreamUrl = buildAttachmentUpstreamUrl(parsed.roomToken, parsed.attachmentId, false);
        const result = await mediaCache.getOrFetchImage({
          roomToken: parsed.roomToken,
          attachmentId: parsed.attachmentId,
          fetcher: async () => {
            const resp = await session.defaultSession.fetch(upstreamUrl, {
              method: 'GET',
              credentials: 'include'
            });
            const contentType = resp.headers.get('content-type') || '';
            const arrayBuf = await resp.arrayBuffer();
            return {
              status: resp.status,
              contentType,
              buffer: Buffer.from(arrayBuf)
            };
          }
        });
        if (result.status !== 200 || !result.buffer) {
          return new Response(result.buffer || 'Not Found', {
            status: result.status || 502,
            headers: result.contentType ? { 'content-type': result.contentType } : {}
          });
        }
        return new Response(result.buffer, {
          status: 200,
          headers: {
            'content-type': result.contentType || 'application/octet-stream',
            'cache-control': 'public, max-age=31536000, immutable',
            'x-jianqiao-cache': result.hit ? 'HIT' : (result.cached ? 'MISS-STORED' : 'BYPASS')
          }
        });
      } catch {
        return new Response('Bad Gateway', { status: 502 });
      }
    });
  }

  function getAllowedOrigin() {
    return configMod.normalizeServerUrl(appConfig.serverUrl);
  }

  function getTargetAppUrl() {
    return configMod.buildAppUrl(appConfig.serverUrl, configMod.DEFAULT_APP_PATH);
  }

  function clearIncomingAlerts() {
    if (mainWindow && !mainWindow.isDestroyed()) {
      try {
        mainWindow.flashFrame(false);
      } catch {}
    }
    if (trayController && typeof trayController.stopFlashing === 'function') {
      trayController.stopFlashing();
    }
  }

  function showAndFocusMainWindow() {
    clearIncomingAlerts();
    if (!mainWindow || mainWindow.isDestroyed()) {
      createMainWindow();
      return;
    }
    if (mainWindow.isMinimized()) {
      mainWindow.restore();
    }
    if (!mainWindow.isVisible()) {
      mainWindow.show();
    }
    mainWindow.focus();
    clearIncomingAlerts();
  }

  function applyAutoStartSetting(enabled) {
    const launchExe = configMod.resolveLaunchExecutable(process.env, process.execPath);
    appConfig.autoStart = Boolean(enabled);
    try {
      configMod.saveConfig(getConfigFilePath(), appConfig);
    } catch {}
    if (app.isPackaged && process.platform === 'win32') {
      try {
        app.setLoginItemSettings({
          openAtLogin: appConfig.autoStart,
          path: launchExe
        });
      } catch {}
    }
    if (trayController) {
      trayController.updateMenu(appConfig.autoStart);
    }
  }

  function readEffectiveAutoStart() {
    if (app.isPackaged && process.platform === 'win32') {
      try {
        const launchExe = configMod.resolveLaunchExecutable(process.env, process.execPath);
        const settings = app.getLoginItemSettings({ path: launchExe });
        return Boolean(settings && settings.openAtLogin);
      } catch {}
    }
    return Boolean(appConfig.autoStart);
  }

  function openExternalSafely(rawUrl) {
    if (!navPolicy.isSafeExternalUrl(rawUrl)) return;
    shell.openExternal(rawUrl).catch(() => {});
  }

  function startScreenshot({ delayMs = 0 } = {}) {
    if (!screenshotController) return;
    screenshotController.startCapture({ delayMs }).catch(() => {});
  }

  function registerScreenshotShortcut() {
    const shortcut = screenshotUtils.normalizeShortcut(appConfig.screenshotShortcut);
    appConfig.screenshotShortcut = shortcut;
    try {
      globalShortcut.unregisterAll();
    } catch {}
    let ok = false;
    try {
      ok = Boolean(globalShortcut.register(shortcut, () => {
        startScreenshot();
      }));
    } catch {
      ok = false;
    }
    screenshotShortcutRegistered = ok;
    if (trayController) {
      trayController.updateMenu(appConfig.autoStart, {
        screenshotShortcut: shortcut,
        shortcutRegistered: ok
      });
    }
    return ok;
  }

  function setupMinimalApplicationMenu() {
    const shortcut = screenshotUtils.normalizeShortcut(appConfig.screenshotShortcut);
    const template = [
      {
        label: '编辑',
        submenu: [
          { label: '撤销', role: 'undo' },
          { label: '重做', role: 'redo' },
          { type: 'separator' },
          { label: '剪切', role: 'cut' },
          { label: '复制', role: 'copy' },
          {
            label: '粘贴',
            accelerator: 'CmdOrCtrl+V',
            click: (_menuItem, focusedWindow) => {
              if (!focusedWindow || focusedWindow.isDestroyed()) return;
              focusedWindow.webContents.paste();
              if (mainWindow && !mainWindow.isDestroyed() && focusedWindow === mainWindow) {
                try {
                  mainWindow.webContents.send('jianqiao:paste-requested');
                } catch {}
              }
            }
          },
          { label: '全选', role: 'selectAll' }
        ]
      },
      {
        label: '工具',
        submenu: [
          {
            label: `截图 (${shortcut})`,
            accelerator: shortcut,
            click: () => startScreenshot({ delayMs: 120 })
          }
        ]
      },
      {
        label: '视图',
        submenu: [
          { label: '重新加载', accelerator: 'CmdOrCtrl+R', role: 'reload' },
          { label: '强制刷新', accelerator: 'CmdOrCtrl+Shift+R', role: 'forceReload' },
          { type: 'separator' },
          { label: '实际大小', role: 'resetZoom' },
          { label: '放大', role: 'zoomIn' },
          { label: '缩小', role: 'zoomOut' },
          { type: 'separator' },
          { label: '切换全屏', role: 'togglefullscreen' }
        ]
      }
    ];
    Menu.setApplicationMenu(Menu.buildFromTemplate(template));
  }

  function attachContextMenu(win) {
    win.webContents.on('context-menu', (_event, params) => {
      const items = [];
      if (params.selectionText && params.selectionText.trim().length > 0) {
        items.push({ label: '复制', role: 'copy' });
      }
      if (params.isEditable) {
        if (items.length > 0) items.push({ type: 'separator' });
        items.push(
          { label: '剪切', role: 'cut', enabled: params.editFlags.canCut },
          { label: '复制', role: 'copy', enabled: params.editFlags.canCopy },
          {
            label: '粘贴',
            enabled: true,
            click: () => {
              if (win.isDestroyed()) return;
              win.webContents.paste();
              if (mainWindow && !mainWindow.isDestroyed() && win === mainWindow) {
                try {
                  mainWindow.webContents.send('jianqiao:paste-requested');
                } catch {}
              }
            }
          },
          { type: 'separator' },
          { label: '全选', role: 'selectAll', enabled: params.editFlags.canSelectAll }
        );
      }
      if (params.linkURL && navPolicy.isSafeExternalUrl(params.linkURL)) {
        if (items.length > 0) items.push({ type: 'separator' });
        items.push(
          {
            label: '在浏览器中打开链接',
            click: () => openExternalSafely(params.linkURL)
          },
          {
            label: '复制链接地址',
            click: () => {
              Promise.resolve(clipboard.writeText(params.linkURL)).catch(() => {});
            }
          }
        );
      }
      if (items.length === 0) {
        items.push(
          { label: '刷新页面', click: () => win.webContents.reload() },
          { label: '全选', role: 'selectAll' }
        );
      }
      Menu.buildFromTemplate(items).popup({ window: win });
    });
  }

  function installNotificationBridge(win) {
    const currentUrl = win.webContents.getURL();
    const verdict = navPolicy.evaluateNavigation(currentUrl, getAllowedOrigin());
    if (verdict.action !== 'allow' || currentUrl === 'about:blank') {
      return;
    }
    // Suppress Windows bottom-right OS Toast completely and route to tray + taskbar flashing
    const hookScript = `
      (function () {
        if (window.__jianqiaoNotifHooked || !window.jianqiaoDesktop) {
          return;
        }
        window.__jianqiaoNotifHooked = true;
        function DesktopFlashNotification(title, options) {
          this.title = String(title || '');
          this.body = options && options.body ? String(options.body) : '';
          this.icon = options && options.icon ? String(options.icon) : '';
          this.onclick = null;
          this.onclose = null;
          this.onerror = null;
          this.onshow = null;
          try { window.jianqiaoDesktop.notifyIncoming({ title: this.title }); } catch (_) {}
        }
        DesktopFlashNotification.prototype.close = function () {};
        DesktopFlashNotification.prototype.addEventListener = function () {};
        DesktopFlashNotification.prototype.removeEventListener = function () {};
        DesktopFlashNotification.prototype.dispatchEvent = function () { return true; };
        Object.defineProperty(DesktopFlashNotification, 'permission', {
          configurable: true,
          get: function () { return 'granted'; }
        });
        DesktopFlashNotification.requestPermission = function (cb) {
          if (typeof cb === 'function') {
            try { cb('granted'); } catch (_) {}
          }
          return Promise.resolve('granted');
        };
        window.Notification = DesktopFlashNotification;
      })();
    `;
    win.webContents.executeJavaScript(hookScript, true).catch(() => {});
  }

  function injectDesktopLoginCss(win) {
    if (!win || win.isDestroyed()) return Promise.resolve();
    const currentUrl = win.webContents.getURL();
    if (!desktopStyles.shouldInjectDesktopLoginCss(currentUrl, getAllowedOrigin())) {
      return Promise.resolve();
    }
    return win.webContents.insertCSS(desktopStyles.LOGIN_DESKTOP_CSS).catch(() => {});
  }

  async function inspectDomModeSignals(win) {
    if (!win || win.isDestroyed()) {
      return { hasLoginCard: false, hasChatWorkspace: false };
    }
    const probeScript = `
      (function () {
        var isVisible = function (el) {
          if (!el) return false;
          var style = window.getComputedStyle(el);
          if (!style || style.display === 'none' || style.visibility === 'hidden') return false;
          var rect = el.getBoundingClientRect();
          return rect.width > 0 && rect.height > 0;
        };
        var loginCard = document.querySelector('.app-entry-card');
        var chatWorkspace = document.querySelector('.chat-shell, .admin-shell, .room-shell, #messages, #chatMessages, .room-layout, .admin-layout');
        return {
          hasLoginCard: isVisible(loginCard),
          hasChatWorkspace: isVisible(chatWorkspace)
        };
      })();
    `;
    try {
      const res = await win.webContents.executeJavaScript(probeScript, true);
      if (res && typeof res === 'object') {
        return {
          hasLoginCard: Boolean(res.hasLoginCard),
          hasChatWorkspace: Boolean(res.hasChatWorkspace)
        };
      }
    } catch {}
    return { hasLoginCard: false, hasChatWorkspace: false };
  }

  function snapshotMainWindowBounds(win) {
    if (!win || win.isDestroyed()) return null;
    const isMaximized = win.isMaximized();
    const rect = isMaximized ? win.getNormalBounds() : win.getBounds();
    return {
      x: rect.x,
      y: rect.y,
      width: rect.width,
      height: rect.height,
      isMaximized
    };
  }

  function applyWindowModeResult(win, transition) {
    if (!win || win.isDestroyed() || !transition || !transition.changed) {
      return;
    }
    const b = transition.bounds;
    isApplyingModeBounds = true;
    try {
      if (transition.mode === windowModeMod.MODE_LOGIN) {
        if (win.isMaximized()) {
          win.unmaximize();
        }
        // Temporarily enable resizable before setBounds so Windows always applies exact 430x590 bounds cleanly
        win.setResizable(true);
        win.setMinimumSize(b.minWidth, b.minHeight);
        win.setBounds({ x: b.x, y: b.y, width: b.width, height: b.height }, true);
        win.setMaximizable(false);
        win.setResizable(false);
      } else {
        win.setResizable(true);
        win.setMaximizable(true);
        if (win.isMaximized()) {
          win.unmaximize();
        }
        win.setMinimumSize(b.minWidth, b.minHeight);
        win.setBounds({ x: b.x, y: b.y, width: b.width, height: b.height }, true);
        if (b.isMaximized) {
          win.maximize();
        }
      }
    } finally {
      setTimeout(() => {
        isApplyingModeBounds = false;
      }, 150);
    }
  }

  function applyRequestedWindowMode(win, requestedMode) {
    if (!win || win.isDestroyed() || !modeController) return;
    const normalized = requestedMode === windowModeMod.MODE_LOGIN
      ? windowModeMod.MODE_LOGIN
      : windowModeMod.MODE_MAIN;
    const mainSnapshot = modeController.getMode() === windowModeMod.MODE_MAIN
      ? snapshotMainWindowBounds(win)
      : null;
    const transition = modeController.transitionTo(normalized, mainSnapshot);
    applyWindowModeResult(win, transition);
  }

  function installWindowModeObserver(win) {
    if (!win || win.isDestroyed()) return;
    const url = win.webContents.getURL();
    if (!desktopStyles.shouldInjectDesktopLoginCss(url, getAllowedOrigin())) return;
    const observerScript = `
      (function () {
        if (window.__jianqiaoModeObserverInstalled) return;
        if (!window.jianqiaoDesktop || typeof window.jianqiaoDesktop.setWindowMode !== 'function') return;
        window.__jianqiaoModeObserverInstalled = true;
        var lastMode = '';
        var timer = null;
        var isVisible = function (el) {
          if (!el) return false;
          var style = window.getComputedStyle(el);
          if (!style || style.display === 'none' || style.visibility === 'hidden') return false;
          var rect = el.getBoundingClientRect();
          return rect.width > 0 && rect.height > 0;
        };
        var reportMode = function () {
          var loginCard = document.querySelector('.app-entry-card');
          var chatWorkspace = document.querySelector('.chat-shell, .admin-shell, .room-shell, #chatApp, #messages, #chatMessages, .room-layout, .admin-layout');
          var nextMode = isVisible(chatWorkspace) ? 'main' : (isVisible(loginCard) ? 'login' : '');
          if (nextMode && nextMode !== lastMode) {
            lastMode = nextMode;
            window.jianqiaoDesktop.setWindowMode(nextMode);
          }
        };
        var schedule = function () {
          if (timer) clearTimeout(timer);
          timer = setTimeout(reportMode, 60);
        };
        var observer = new MutationObserver(schedule);
        if (document.body) {
          observer.observe(document.body, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ['class', 'style']
          });
        }
        reportMode();
      })();
    `;
    win.webContents.executeJavaScript(observerScript, true).catch(() => {});
  }

  function revealInitialWindowIfNeeded(win) {
    if (hasShownInitialWindow || !win || win.isDestroyed()) return;
    hasShownInitialWindow = true;
    if (initialShowTimer) {
      clearTimeout(initialShowTimer);
      initialShowTimer = null;
    }
    win.show();
  }

  async function syncWindowModeForPage(win, { isInitialReveal = false } = {}) {
    if (!win || win.isDestroyed() || !modeController) return;
    const currentUrl = win.webContents.getURL();
    let targetMode = windowModeMod.detectWindowModeFromUrl(currentUrl);
    if (!targetMode) {
      if (navPolicy.isExactLocalFileUrl(currentUrl, offlinePagePath)) {
        targetMode = windowModeMod.MODE_LOGIN;
      } else {
        await injectDesktopLoginCss(win);
        const signals = await inspectDomModeSignals(win);
        targetMode = windowModeMod.detectWindowMode({
          url: currentUrl,
          hasLoginCard: signals.hasLoginCard,
          hasChatWorkspace: signals.hasChatWorkspace
        });
      }
    }
    const mainSnapshot = modeController.getMode() === windowModeMod.MODE_MAIN
      ? snapshotMainWindowBounds(win)
      : null;
    const transition = modeController.transitionTo(targetMode, mainSnapshot);
    applyWindowModeResult(win, transition);
    if (isInitialReveal) {
      revealInitialWindowIfNeeded(win);
    }
  }

  function createMainWindow() {
    hasShownInitialWindow = false;
    modeController = windowModeMod.createWindowModeController({
      loadMainState: (displays) => windowStateMod.loadWindowState(getWindowStateFilePath(), displays, {
        defaultWidth: windowModeMod.MAIN_DEFAULT_WIDTH,
        defaultHeight: windowModeMod.MAIN_DEFAULT_HEIGHT,
        minWidth: windowModeMod.MAIN_MIN_WIDTH,
        minHeight: windowModeMod.MAIN_MIN_HEIGHT
      }),
      saveMainState: (state) => {
        try {
          windowStateMod.saveWindowState(getWindowStateFilePath(), state);
        } catch {}
      },
      getDisplays: () => screen.getAllDisplays()
    });

    const displays = screen.getAllDisplays();
    const initialBounds = windowModeMod.computeLoginBounds(displays);

    mainWindow = new BrowserWindow({
      title: configMod.PRODUCT_NAME,
      icon: nativeImage.createFromPath(iconPath),
      x: initialBounds.x,
      y: initialBounds.y,
      width: initialBounds.width,
      height: initialBounds.height,
      minWidth: initialBounds.minWidth,
      minHeight: initialBounds.minHeight,
      resizable: false,
      maximizable: false,
      autoHideMenuBar: true,
      show: false,
      backgroundColor: '#181818',
      webPreferences: {
        preload: path.join(__dirname, 'preload.js'),
        additionalArguments: [`--jianqiao-version=${APP_VERSION}`],
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
        webSecurity: true,
        spellcheck: false
      }
    });

    let saveBoundsTimer = null;
    const saveWindowStateNow = () => {
      if (!mainWindow || mainWindow.isDestroyed() || isApplyingModeBounds || !modeController) return;
      clearTimeout(saveBoundsTimer);
      saveBoundsTimer = null;
      if (!windowModeMod.shouldPersistWindowState(modeController.getMode())) {
        return;
      }
      const snapshot = snapshotMainWindowBounds(mainWindow);
      if (snapshot) {
        modeController.recordMainBounds(snapshot);
      }
    };
    const scheduleSaveWindowState = () => {
      if (!mainWindow || mainWindow.isDestroyed() || isApplyingModeBounds || !modeController) return;
      if (!windowModeMod.shouldPersistWindowState(modeController.getMode())) {
        return;
      }
      clearTimeout(saveBoundsTimer);
      saveBoundsTimer = setTimeout(saveWindowStateNow, 250);
    };

    mainWindow.on('resize', scheduleSaveWindowState);
    mainWindow.on('move', scheduleSaveWindowState);
    mainWindow.on('maximize', scheduleSaveWindowState);
    mainWindow.on('unmaximize', scheduleSaveWindowState);

    // Fallback safety timer: always reveal window even if server is slow
    initialShowTimer = setTimeout(() => {
      revealInitialWindowIfNeeded(mainWindow);
    }, 3000);

    mainWindow.on('focus', () => {
      clearIncomingAlerts();
    });

    mainWindow.on('close', (event) => {
      saveWindowStateNow();
      if (trayMod.shouldHideInsteadOfQuit({ isQuitting })) {
        event.preventDefault();
        mainWindow.hide();
      }
    });

    mainWindow.on('closed', () => {
      clearTimeout(saveBoundsTimer);
      if (initialShowTimer) {
        clearTimeout(initialShowTimer);
        initialShowTimer = null;
      }
      mainWindow = null;
    });

    // Strict navigation & popup policy
    mainWindow.webContents.setWindowOpenHandler(({ url }) => {
      const verdict = navPolicy.evaluateNavigation(url, getAllowedOrigin());
      if (verdict.action === 'external') {
        openExternalSafely(verdict.normalizedUrl);
      } else if (verdict.action === 'allow' && verdict.normalizedUrl !== 'about:blank') {
        mainWindow.loadURL(verdict.normalizedUrl).catch(() => {});
      }
      return { action: 'deny' };
    });

    mainWindow.webContents.on('will-navigate', (event, url) => {
      // Allow ONLY the bundled offline fallback page (with optional query params)
      if (navPolicy.isExactLocalFileUrl(url, offlinePagePath)) {
        return;
      }
      const verdict = navPolicy.evaluateNavigation(url, getAllowedOrigin());
      if (verdict.action === 'allow') {
        return;
      }
      event.preventDefault();
      if (verdict.action === 'external') {
        openExternalSafely(verdict.normalizedUrl);
      }
    });

    mainWindow.webContents.on('dom-ready', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        injectDesktopLoginCss(mainWindow);
      }
    });

    mainWindow.webContents.on('did-navigate', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        syncWindowModeForPage(mainWindow, { isInitialReveal: false });
      }
    });

    mainWindow.webContents.on('did-navigate-in-page', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        syncWindowModeForPage(mainWindow, { isInitialReveal: false });
      }
    });

    mainWindow.webContents.on('did-finish-load', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        installNotificationBridge(mainWindow);
        installWindowModeObserver(mainWindow);
        syncWindowModeForPage(mainWindow, { isInitialReveal: true });
      }
    });

    mainWindow.webContents.on('did-fail-load', (_event, errorCode, errorDescription, validatedURL, isMainFrame) => {
      if (!isMainFrame || errorCode === -3) return; // Ignore subframes & intentional aborts
      if (validatedURL && validatedURL.startsWith('file://')) return;
      if (!mainWindow || mainWindow.isDestroyed()) return;
      mainWindow.loadFile(offlinePagePath, {
        query: {
          target: validatedURL || getTargetAppUrl(),
          reason: `${errorDescription || '网络错误'} (${errorCode})`
        }
      }).catch(() => {});
    });

    attachContextMenu(mainWindow);
    mainWindow.loadURL(getTargetAppUrl()).catch(() => {});
  }

  function setupPermissions() {
    const allowedPermissions = new Set([
      'notifications',
      'media',
      'fullscreen',
      'clipboard-read',
      'clipboard-sanitized-write'
    ]);
    session.defaultSession.setPermissionRequestHandler((webContents, permission, callback) => {
      const url = webContents ? webContents.getURL() : '';
      const verdict = navPolicy.evaluateNavigation(url, getAllowedOrigin());
      callback(verdict.action === 'allow' && allowedPermissions.has(permission));
    });
  }

  function showMessageBoxSafe(options) {
    // Never attach modal dialogs to a hidden or minimized window (prevents permanent lockup)
    if (
      mainWindow &&
      !mainWindow.isDestroyed() &&
      mainWindow.isVisible() &&
      !mainWindow.isMinimized()
    ) {
      return dialog.showMessageBox(mainWindow, options);
    }
    return dialog.showMessageBox(options);
  }

  function broadcastUpdateState(patch = {}) {
    updateState = {
      ...updateState,
      ...patch,
      currentVersion: APP_VERSION
    };

    if (mainWindow && !mainWindow.isDestroyed()) {
      try {
        if (updateState.status === 'downloading') {
          const ratio =
            updateState.totalBytes > 0
              ? Math.max(0.02, Math.min(0.99, updateState.downloadedBytes / updateState.totalBytes))
              : 2; // Indeterminate taskbar progress when Content-Length is absent
          mainWindow.setProgressBar(ratio);
        } else {
          mainWindow.setProgressBar(-1);
        }
      } catch {}
      try {
        mainWindow.webContents.send('jianqiao:update-status', { ...updateState });
      } catch {}
    }

    if (trayController) {
      if (updateState.status === 'downloading') {
        trayController.setStatusTooltip?.(
          `舰桥 - 正在下载更新 v${updateState.version} (${Math.round(updateState.percent || 0)}%)`
        );
        trayController.updateMenu(undefined, { readyUpdateVersion: '' });
      } else if (updateState.status === 'downloaded' && updateState.version) {
        trayController.setStatusTooltip?.(`舰桥 - 新版本 v${updateState.version} 已就绪，点击重启更新`);
        trayController.updateMenu(undefined, { readyUpdateVersion: updateState.version });
      } else {
        trayController.setStatusTooltip?.('');
        trayController.updateMenu(undefined, { readyUpdateVersion: '' });
      }
    }

    return { ...updateState };
  }

  function installDownloadedUpdate() {
    if (
      updateState.status !== 'downloaded' ||
      !downloadedInstallerPath ||
      !fs.existsSync(downloadedInstallerPath)
    ) {
      return { ok: false, error: '当前没有已下载就绪的安装包' };
    }
    try {
      const appExePath = app.isPackaged
        ? configMod.resolveLaunchExecutable(process.env, process.execPath)
        : '';
      updater.launchInstallerUpdate(downloadedInstallerPath, {
        silent: true,
        relaunch: true,
        parentPid: process.pid,
        appExePath,
        updatesDir: getUpdatesDir()
      });
      isQuitting = true;
      clearIncomingAlerts();
      if (mainWindow && !mainWindow.isDestroyed()) {
        try {
          mainWindow.setProgressBar(-1);
        } catch {}
      }
      app.quit();
      return { ok: true, version: updateState.version };
    } catch (err) {
      const msg = err && err.message ? err.message : String(err);
      broadcastUpdateState({ status: 'error', manual: true, error: msg });
      return { ok: false, error: msg };
    }
  }

  async function runUpdateCheck({ manual = false, source = 'background' } = {}) {
    // If an update is already verified and ready on disk, handle without re-downloading
    if (
      updateState.status === 'downloaded' &&
      downloadedInstallerPath &&
      fs.existsSync(downloadedInstallerPath)
    ) {
      const readyState = broadcastUpdateState({ manual });
      if (source === 'tray') {
        showAndFocusMainWindow();
        const choice = await showMessageBoxSafe({
          type: 'info',
          title: '新版本已就绪',
          message: `新版本 v${updateState.version} 已下载完毕，是否立即重启安装？`,
          detail: updateState.releaseNotes || '包含体验优化与问题修复。',
          buttons: ['立即重启更新', '稍后提醒'],
          defaultId: 0,
          cancelId: 1
        });
        if (choice.response === 0) {
          installDownloadedUpdate();
        }
      }
      return readyState;
    }

    if (isCheckingUpdate) {
      if (source === 'tray') {
        showAndFocusMainWindow();
      }
      return { ...updateState };
    }

    isCheckingUpdate = true;
    try {
      broadcastUpdateState({ status: 'checking', manual, error: '' });
      const result = await updater.checkDesktopUpdate({
        serverUrl: appConfig.serverUrl,
        currentVersion: APP_VERSION
      });
      if (!result.hasUpdate) {
        const upToDateState = broadcastUpdateState({
          status: 'up-to-date',
          manual,
          version: '',
          releaseNotes: '',
          downloadUrl: '',
          percent: 0,
          downloadedBytes: 0,
          totalBytes: 0,
          error: ''
        });
        if (source === 'tray') {
          await showMessageBoxSafe({
            type: 'info',
            title: '检查更新',
            message: `当前已是最新版本 (v${APP_VERSION})`
          });
        }
        return upToDateState;
      }

      const info = result.info;
      const updatesDir = getUpdatesDir();
      const notes = info.release_notes || '包含体验优化与问题修复。';

      // Reuse already verified installer of the exact same version if present on disk
      const cachedInstaller = await updater.findVerifiedInstaller({
        version: info.version,
        expectedSha256: info.sha256,
        destDir: updatesDir
      });
      if (cachedInstaller) {
        downloadedInstallerPath = cachedInstaller;
        const readyState = broadcastUpdateState({
          status: 'downloaded',
          manual,
          version: info.version,
          releaseNotes: notes,
          downloadUrl: info.download_url,
          percent: 100,
          error: ''
        });
        if (source === 'tray') {
          showAndFocusMainWindow();
        }
        return readyState;
      }

      // Silent background pre-download with throttled progress broadcast
      broadcastUpdateState({
        status: 'downloading',
        manual,
        version: info.version,
        releaseNotes: notes,
        downloadUrl: info.download_url,
        percent: 0,
        downloadedBytes: 0,
        totalBytes: 0,
        error: ''
      });

      let lastProgressEmitAt = 0;
      let lastEmittedPercent = -1;
      const verifiedTmpPath = await updater.downloadAndVerify({
        downloadUrl: info.download_url,
        expectedSha256: info.sha256,
        destDir: updatesDir,
        onProgress: ({ downloadedBytes, totalBytes }) => {
          const pct = totalBytes > 0 ? Math.min(99, Math.floor((downloadedBytes * 100) / totalBytes)) : 0;
          const nowTs = Date.now();
          if (pct !== lastEmittedPercent || nowTs - lastProgressEmitAt >= 250) {
            lastProgressEmitAt = nowTs;
            lastEmittedPercent = pct;
            broadcastUpdateState({
              status: 'downloading',
              manual,
              percent: pct,
              downloadedBytes,
              totalBytes
            });
          }
        }
      });

      downloadedInstallerPath = updater.prepareInstallerFile(verifiedTmpPath, info.version, updatesDir);
      const readyState = broadcastUpdateState({
        status: 'downloaded',
        manual,
        version: info.version,
        releaseNotes: notes,
        downloadUrl: info.download_url,
        percent: 100,
        error: ''
      });
      if (source === 'tray') {
        showAndFocusMainWindow();
      }
      return readyState;
    } catch (err) {
      const errMsg = err && err.message ? err.message : String(err);
      const errState = broadcastUpdateState({
        status: 'error',
        manual,
        percent: 0,
        error: errMsg
      });
      if (source === 'tray') {
        const downloadUrl = updateState.downloadUrl;
        if (downloadUrl && navPolicy.isSafeExternalUrl(downloadUrl)) {
          const fallback = await showMessageBoxSafe({
            type: 'warning',
            title: '自动更新失败',
            message: '无法完成自动下载或校验更新',
            detail: `${errMsg}\n\n是否改用浏览器手动下载最新版本？`,
            buttons: ['浏览器下载', '取消'],
            defaultId: 0,
            cancelId: 1
          });
          if (fallback.response === 0) {
            openExternalSafely(downloadUrl);
          }
        } else {
          await showMessageBoxSafe({
            type: 'error',
            title: '检查更新失败',
            message: '无法获取最新版本信息',
            detail: errMsg
          });
        }
      }
      return errState;
    } finally {
      isCheckingUpdate = false;
    }
  }

  function isTrustedMainSender(event, { allowOffline = false } = {}) {
    if (!mainWindow || mainWindow.isDestroyed() || event.sender !== mainWindow.webContents) {
      return false;
    }
    const senderUrl = (event.senderFrame && event.senderFrame.url) || event.sender.getURL() || '';
    if (allowOffline && navPolicy.isExactLocalFileUrl(senderUrl, offlinePagePath)) {
      return true;
    }
    return navPolicy.evaluateNavigation(senderUrl, getAllowedOrigin()).action === 'allow';
  }

  function isTrustedVideoSender(event) {
    return Boolean(videoPlayerManager && videoPlayerManager.isTrustedSender(event));
  }

  function isTrustedAttachmentSender(event) {
    return isTrustedMainSender(event) || isTrustedVideoSender(event);
  }

  app.on('second-instance', () => {
    showAndFocusMainWindow();
  });

  app.on('before-quit', () => {
    isQuitting = true;
    clearIncomingAlerts();
    if (videoPlayerManager) {
      videoPlayerManager.dispose();
    }
    if (updateTimer) {
      clearInterval(updateTimer);
      updateTimer = null;
    }
  });

  app.on('will-quit', () => {
    try {
      globalShortcut.unregisterAll();
    } catch {}
    if (trayController && typeof trayController.dispose === 'function') {
      trayController.dispose();
      trayController = null;
    }
    if (screenshotController) {
      screenshotController.dispose();
      screenshotController = null;
    }
  });

  ipcMain.on('jianqiao:notify-incoming', (event, payload) => {
    if (!isTrustedMainSender(event)) return;
    if (!mainWindow || mainWindow.isDestroyed()) return;
    const needsAttention = !mainWindow.isFocused() || mainWindow.isMinimized() || !mainWindow.isVisible();
    if (!needsAttention) return;
    if (trayController && typeof trayController.startFlashing === 'function') {
      const unreadCount = Number(payload && typeof payload === 'object' ? payload.unreadCount : 0);
      const tooltip = unreadCount > 0 ? `舰桥 - 有 ${unreadCount} 条未读消息` : '舰桥 - 有新消息';
      trayController.startFlashing({ tooltip });
    }
    if (mainWindow.isVisible()) {
      mainWindow.flashFrame(true);
    }
  });

  ipcMain.on('jianqiao:clear-incoming', (event) => {
    if (!isTrustedMainSender(event)) return;
    clearIncomingAlerts();
  });

  ipcMain.on('jianqiao:notify-click', (event) => {
    if (!isTrustedMainSender(event)) return;
    showAndFocusMainWindow();
  });

  ipcMain.on('jianqiao:retry-connect', (event) => {
    if (!isTrustedMainSender(event, { allowOffline: true })) return;
    mainWindow.loadURL(getTargetAppUrl()).catch(() => {});
  });

  ipcMain.on('jianqiao:start-screenshot', (event) => {
    if (!isTrustedMainSender(event)) return;
    startScreenshot();
  });

  ipcMain.on('jianqiao:set-window-mode', (event, rawMode) => {
    if (!isTrustedMainSender(event)) return;
    if (rawMode !== windowModeMod.MODE_LOGIN && rawMode !== windowModeMod.MODE_MAIN) return;
    applyRequestedWindowMode(mainWindow, rawMode);
  });

  ipcMain.handle('jianqiao:read-clipboard-image', async (event) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    return readClipboardImageDataUrl({ clipboard, nativeImage });
  });

  ipcMain.handle('jianqiao:get-cached-file-status', async (event, payload) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, cached: false, error: 'untrusted-sender' };
    }
    if (!mediaCache || !payload || typeof payload !== 'object') {
      return { ok: true, cached: false };
    }
    const roomToken = String(payload.roomToken || '').trim();
    const attachmentId = String(payload.attachmentId || '').trim();
    if (!mediaCacheMod.isValidCacheId(roomToken) || !mediaCacheMod.isValidCacheId(attachmentId)) {
      return { ok: false, cached: false, error: 'invalid-params' };
    }
    try {
      const st = await mediaCache.getCachedFileStatus(roomToken, attachmentId);
      return { ok: true, ...st };
    } catch {
      return { ok: false, cached: false };
    }
  });

  ipcMain.handle('jianqiao:open-or-download-attachment', async (event, payload) => {
    if (!isTrustedAttachmentSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    if (!mediaCache || !payload || typeof payload !== 'object') {
      return { ok: false, error: 'cache-unavailable' };
    }
    const roomToken = String(payload.roomToken || '').trim();
    const attachmentId = String(payload.attachmentId || '').trim();
    const mode = payload.mode === 'preview' ? 'preview' : payload.mode === 'download' ? 'download' : '';
    const requestedFileName = String(payload.fileName || '').trim();
    if (!mediaCacheMod.isValidCacheId(roomToken) || !mediaCacheMod.isValidCacheId(attachmentId) || !mode) {
      return { ok: false, error: 'invalid-params' };
    }

    try {
      const upstreamUrl = buildAttachmentUpstreamUrl(roomToken, attachmentId, true);
      const res = await mediaCache.getOrFetchFile({
        roomToken,
        attachmentId,
        fileName: requestedFileName,
        fetcher: async () => {
          const resp = await session.defaultSession.fetch(upstreamUrl, {
            method: 'GET',
            credentials: 'include'
          });
          const contentType = resp.headers.get('content-type') || 'application/octet-stream';
          const arrayBuf = await resp.arrayBuffer();
          return {
            status: resp.status,
            contentType,
            fileName: requestedFileName,
            buffer: Buffer.from(arrayBuf)
          };
        }
      });

      if (!res || !res.cached || !res.filePath) {
        return {
          ok: false,
          cached: false,
          error: res && res.status === 401 ? '登录状态已过期，请重新登录' : '下载文件失败，请稍后重试'
        };
      }

      if (mode === 'preview') {
        const openErr = await shell.openPath(res.filePath);
        if (openErr) {
          return { ok: false, cached: true, fromCache: res.hit, error: openErr };
        }
        return {
          ok: true,
          cached: true,
          fromCache: res.hit,
          mode: 'preview',
          fileName: res.fileName,
          size: res.size
        };
      }

      const defaultName = mediaCacheMod.sanitizeFileName(requestedFileName || res.fileName, 'attachment');
      const defaultPath = path.join(app.getPath('downloads'), defaultName);
      const saveOptions = {
        title: '保存文件',
        defaultPath
      };
      const senderWin = BrowserWindow.fromWebContents(event.sender);
      const anchorWin =
        senderWin && !senderWin.isDestroyed()
          ? senderWin
          : mainWindow && !mainWindow.isDestroyed()
            ? mainWindow
            : null;
      const saveRes = anchorWin
        ? await dialog.showSaveDialog(anchorWin, saveOptions)
        : await dialog.showSaveDialog(saveOptions);

      if (saveRes.canceled || !saveRes.filePath) {
        return {
          ok: true,
          canceled: true,
          cached: true,
          fromCache: res.hit,
          mode: 'download'
        };
      }

      await fs.promises.copyFile(res.filePath, saveRes.filePath);
      return {
        ok: true,
        canceled: false,
        cached: true,
        fromCache: res.hit,
        mode: 'download',
        savedName: path.basename(saveRes.filePath)
      };
    } catch (err) {
      return {
        ok: false,
        error: err && err.message ? err.message : String(err)
      };
    }
  });

  ipcMain.handle('jianqiao:open-video-player', async (event, payload) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    if (!videoPlayerManager || !payload || typeof payload !== 'object') {
      return { ok: false, error: 'video-player-unavailable' };
    }
    try {
      return await videoPlayerManager.openVideo({
        roomToken: String(payload.roomToken || '').trim(),
        attachmentId: String(payload.attachmentId || '').trim(),
        fileName: String(payload.fileName || '').trim()
      });
    } catch (err) {
      return { ok: false, error: err && err.message ? err.message : String(err) };
    }
  });

  ipcMain.handle('jianqiao:set-video-always-on-top', (event, flag) => {
    if (!isTrustedVideoSender(event)) {
      return { ok: false, alwaysOnTop: false, error: 'untrusted-sender' };
    }
    if (!videoPlayerManager) {
      return { ok: false, alwaysOnTop: false, error: 'video-player-unavailable' };
    }
    return videoPlayerManager.setAlwaysOnTop(Boolean(flag));
  });

  ipcMain.handle('jianqiao:close-video-player', (event) => {
    if (!isTrustedVideoSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    if (!videoPlayerManager) {
      return { ok: false, error: 'video-player-unavailable' };
    }
    return videoPlayerManager.close();
  });

  ipcMain.handle('jianqiao:get-update-state', (event) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    return { ok: true, state: { ...updateState } };
  });

  ipcMain.handle('jianqiao:check-for-updates', async (event) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    const state = await runUpdateCheck({ manual: true, source: 'renderer' });
    return { ok: true, state };
  });

  ipcMain.handle('jianqiao:install-update', (event) => {
    if (!isTrustedMainSender(event)) {
      return { ok: false, error: 'untrusted-sender' };
    }
    return installDownloadedUpdate();
  });

  app.whenReady().then(() => {
    appConfig = configMod.loadConfig(getConfigFilePath());
    mediaCache = mediaCacheMod.createMediaCache({ cacheRoot: getMediaCacheDir() });
    setupMediaCacheProtocol();
    setTimeout(() => updater.cleanupOldInstallers(getUpdatesDir(), { currentVersion: APP_VERSION }), 3000);
    setTimeout(() => {
      if (!mediaCache) return;
      mediaCache.prune('image').catch(() => {});
      mediaCache.prune('file').catch(() => {});
    }, 8000);

    screenshotController = createScreenshotController({
      app,
      BrowserWindow,
      clipboard,
      ClipboardItem,
      desktopCapturer,
      dialog,
      ipcMain,
      nativeImage,
      screen,
      getMainWindow: () => mainWindow
    });

    videoPlayerManager = videoPlayerMod.createVideoPlayerWindowManager({
      BrowserWindow,
      screen,
      nativeImage,
      iconPath,
      preloadPath: path.join(__dirname, 'preload.js'),
      appVersion: APP_VERSION,
      getAllowedOrigin,
      getMainWindow: () => mainWindow,
      openExternalSafely
    });

    setupPermissions();
    setupMinimalApplicationMenu();
    createMainWindow();
    registerScreenshotShortcut();

    trayController = trayMod.createAppTray({
      Tray,
      Menu,
      nativeImage,
      iconPath,
      version: APP_VERSION,
      autoStart: readEffectiveAutoStart(),
      screenshotShortcut: appConfig.screenshotShortcut,
      shortcutRegistered: screenshotShortcutRegistered,
      handlers: {
        onShow: () => showAndFocusMainWindow(),
        onScreenshot: () => startScreenshot({ delayMs: 120 }),
        onCheckUpdate: () => runUpdateCheck({ manual: true, source: 'tray' }),
        onInstallUpdate: () => installDownloadedUpdate(),
        onToggleAutoStart: (checked) => applyAutoStartSetting(checked),
        onQuit: () => {
          isQuitting = true;
          app.quit();
        }
      }
    });

    setTimeout(() => runUpdateCheck({ manual: false, source: 'background' }), configMod.STARTUP_UPDATE_DELAY_MS);
    updateTimer = setInterval(
      () => runUpdateCheck({ manual: false, source: 'background' }),
      configMod.UPDATE_CHECK_INTERVAL_MS
    );
  });

  app.on('window-all-closed', () => {
    if (isQuitting) {
      app.quit();
    }
  });
}
