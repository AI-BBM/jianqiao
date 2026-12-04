'use strict';

const { app, BrowserWindow, Menu, Tray, clipboard, dialog, ipcMain, nativeImage, screen, session, shell } = require('electron');
const { spawn } = require('node:child_process');
const path = require('node:path');

const pkg = require('../package.json');
const configMod = require('./config');
const navPolicy = require('./navigation-policy');
const windowStateMod = require('./window-state');
const updater = require('./updater');
const trayMod = require('./tray');

const APP_VERSION = pkg.version || '2.4.0';

if (process.argv.includes('--version') || process.argv.includes('-v')) {
  process.stdout.write(`${APP_VERSION}\n`);
  app.exit(0);
}

app.setAppUserModelId(configMod.APP_ID);

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  let mainWindow = null;
  let trayController = null;
  let isQuitting = false;
  let isCheckingUpdate = false;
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

  function getAllowedOrigin() {
    return configMod.normalizeServerUrl(appConfig.serverUrl);
  }

  function getTargetAppUrl() {
    return configMod.buildAppUrl(appConfig.serverUrl, configMod.DEFAULT_APP_PATH);
  }

  function showAndFocusMainWindow() {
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
    mainWindow.flashFrame(false);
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

  function setupMinimalApplicationMenu() {
    const template = [
      {
        label: '编辑',
        submenu: [
          { label: '撤销', role: 'undo' },
          { label: '重做', role: 'redo' },
          { type: 'separator' },
          { label: '剪切', role: 'cut' },
          { label: '复制', role: 'copy' },
          { label: '粘贴', role: 'paste' },
          { label: '全选', role: 'selectAll' }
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
          { label: '粘贴', role: 'paste', enabled: params.editFlags.canPaste },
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
            click: () => clipboard.writeText(params.linkURL)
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
    const hookScript = `
      (function () {
        if (window.__jianqiaoNotifHooked || typeof window.Notification !== 'function' || !window.jianqiaoDesktop) {
          return;
        }
        window.__jianqiaoNotifHooked = true;
        const NativeNotification = window.Notification;
        function WrappedNotification(title, options) {
          const instance = new NativeNotification(title, options);
          try { window.jianqiaoDesktop.notifyIncoming(); } catch (_) {}
          try {
            instance.addEventListener('click', function () {
              try { window.jianqiaoDesktop.notifyClick(); } catch (_) {}
            });
          } catch (_) {}
          return instance;
        }
        WrappedNotification.prototype = NativeNotification.prototype;
        Object.defineProperty(WrappedNotification, 'permission', {
          get: function () { return NativeNotification.permission; }
        });
        WrappedNotification.requestPermission = function () {
          return NativeNotification.requestPermission.apply(NativeNotification, arguments);
        };
        window.Notification = WrappedNotification;
      })();
    `;
    win.webContents.executeJavaScript(hookScript, true).catch(() => {});
  }

  function createMainWindow() {
    const displays = screen.getAllDisplays();
    const bounds = windowStateMod.loadWindowState(getWindowStateFilePath(), displays);

    mainWindow = new BrowserWindow({
      title: configMod.PRODUCT_NAME,
      icon: nativeImage.createFromPath(iconPath),
      x: bounds.x,
      y: bounds.y,
      width: bounds.width,
      height: bounds.height,
      minWidth: windowStateMod.MIN_WINDOW_WIDTH,
      minHeight: windowStateMod.MIN_WINDOW_HEIGHT,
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

    if (bounds.isMaximized) {
      mainWindow.maximize();
    }

    let saveBoundsTimer = null;
    const saveWindowStateNow = () => {
      if (!mainWindow || mainWindow.isDestroyed()) return;
      clearTimeout(saveBoundsTimer);
      saveBoundsTimer = null;
      const isMaximized = mainWindow.isMaximized();
      const rect = isMaximized ? mainWindow.getNormalBounds() : mainWindow.getBounds();
      try {
        windowStateMod.saveWindowState(getWindowStateFilePath(), {
          x: rect.x,
          y: rect.y,
          width: rect.width,
          height: rect.height,
          isMaximized
        });
      } catch {}
    };
    const scheduleSaveWindowState = () => {
      if (!mainWindow || mainWindow.isDestroyed()) return;
      clearTimeout(saveBoundsTimer);
      saveBoundsTimer = setTimeout(saveWindowStateNow, 250);
    };

    mainWindow.on('resize', scheduleSaveWindowState);
    mainWindow.on('move', scheduleSaveWindowState);
    mainWindow.on('maximize', scheduleSaveWindowState);
    mainWindow.on('unmaximize', scheduleSaveWindowState);

    mainWindow.once('ready-to-show', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.show();
      }
    });

    mainWindow.on('focus', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.flashFrame(false);
      }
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

    mainWindow.webContents.on('did-finish-load', () => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        installNotificationBridge(mainWindow);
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
    if (mainWindow && !mainWindow.isDestroyed()) {
      return dialog.showMessageBox(mainWindow, options);
    }
    return dialog.showMessageBox(options);
  }

  async function runUpdateCheck({ manual = false } = {}) {
    if (isCheckingUpdate) {
      if (manual) {
        showMessageBoxSafe({
          type: 'info',
          title: '检查更新',
          message: '正在检查更新，请稍候…'
        }).catch(() => {});
      }
      return;
    }
    isCheckingUpdate = true;
    try {
      const result = await updater.checkDesktopUpdate({
        serverUrl: appConfig.serverUrl,
        currentVersion: APP_VERSION
      });
      if (!result.hasUpdate) {
        if (manual) {
          await showMessageBoxSafe({
            type: 'info',
            title: '检查更新',
            message: `当前已是最新版本 (v${APP_VERSION})`
          });
        }
        return;
      }

      const info = result.info;
      const notes = info.release_notes || '包含体验优化与问题修复。';
      const choice = await showMessageBoxSafe({
        type: 'info',
        title: '发现舰桥新版本',
        message: `发现新版本 v${info.version}（当前 v${APP_VERSION}）`,
        detail: `${notes}\n\n是否立即下载并安装更新？`,
        buttons: ['立即更新', '浏览器下载', '稍后提醒'],
        defaultId: 0,
        cancelId: 2
      });

      if (choice.response === 1) {
        openExternalSafely(info.download_url);
        return;
      }
      if (choice.response !== 0) {
        return;
      }

      const currentExe = configMod.resolveLaunchExecutable(process.env, process.execPath);
      const isPortableMode = Boolean(process.env.PORTABLE_EXECUTABLE_FILE);
      const destDir = isPortableMode ? path.dirname(currentExe) : app.getPath('downloads');

      try {
        const verifiedPath = await updater.downloadAndVerify({
          downloadUrl: info.download_url,
          expectedSha256: info.sha256,
          destDir
        });

        if (isPortableMode) {
          updater.atomicReplaceExecutable(currentExe, verifiedPath);
          isQuitting = true;
          spawn(currentExe, [], { detached: true, stdio: 'ignore' }).unref();
          app.quit();
        } else {
          // Non-portable fallback: launch downloaded executable directly
          const finalPath = path.join(destDir, `jianqiao-desktop-${info.version}.exe`);
          try {
            require('node:fs').renameSync(verifiedPath, finalPath);
          } catch {}
          const launchPath = require('node:fs').existsSync(finalPath) ? finalPath : verifiedPath;
          isQuitting = true;
          spawn(launchPath, [], { detached: true, stdio: 'ignore' }).unref();
          app.quit();
        }
      } catch (err) {
        const fallback = await showMessageBoxSafe({
          type: 'warning',
          title: '自动更新失败',
          message: '无法完成自动下载或替换更新',
          detail: `${err && err.message ? err.message : String(err)}\n\n是否改用浏览器手动下载最新版本？`,
          buttons: ['浏览器下载', '取消'],
          defaultId: 0,
          cancelId: 1
        });
        if (fallback.response === 0) {
          openExternalSafely(info.download_url);
        }
      }
    } catch (err) {
      if (manual) {
        await showMessageBoxSafe({
          type: 'error',
          title: '检查更新失败',
          message: '无法获取最新版本信息',
          detail: err && err.message ? err.message : String(err)
        });
      }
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

  app.on('second-instance', () => {
    showAndFocusMainWindow();
  });

  app.on('before-quit', () => {
    isQuitting = true;
    if (updateTimer) {
      clearInterval(updateTimer);
      updateTimer = null;
    }
  });

  ipcMain.on('jianqiao:notify-incoming', (event) => {
    if (!isTrustedMainSender(event)) return;
    if (!mainWindow.isFocused() || mainWindow.isMinimized() || !mainWindow.isVisible()) {
      mainWindow.flashFrame(true);
    }
  });

  ipcMain.on('jianqiao:notify-click', (event) => {
    if (!isTrustedMainSender(event)) return;
    showAndFocusMainWindow();
  });

  ipcMain.on('jianqiao:retry-connect', (event) => {
    if (!isTrustedMainSender(event, { allowOffline: true })) return;
    mainWindow.loadURL(getTargetAppUrl()).catch(() => {});
  });

  app.whenReady().then(() => {
    appConfig = configMod.loadConfig(getConfigFilePath());
    const launchExe = configMod.resolveLaunchExecutable(process.env, process.execPath);
    if (process.env.PORTABLE_EXECUTABLE_FILE) {
      setTimeout(() => updater.cleanupOldExecutable(launchExe), 3000);
    }

    setupPermissions();
    setupMinimalApplicationMenu();
    createMainWindow();

    trayController = trayMod.createAppTray({
      Tray,
      Menu,
      nativeImage,
      iconPath,
      version: APP_VERSION,
      autoStart: readEffectiveAutoStart(),
      handlers: {
        onShow: () => showAndFocusMainWindow(),
        onCheckUpdate: () => runUpdateCheck({ manual: true }),
        onToggleAutoStart: (checked) => applyAutoStartSetting(checked),
        onQuit: () => {
          isQuitting = true;
          app.quit();
        }
      }
    });

    setTimeout(() => runUpdateCheck({ manual: false }), configMod.STARTUP_UPDATE_DELAY_MS);
    updateTimer = setInterval(() => runUpdateCheck({ manual: false }), configMod.UPDATE_CHECK_INTERVAL_MS);
  });

  app.on('window-all-closed', () => {
    if (isQuitting) {
      app.quit();
    }
  });
}
