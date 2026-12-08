'use strict';

const FLASH_INTERVAL_MS = 450;
// Verified 16x16 RGBA fully transparent PNG for reliable Windows Shell_NotifyIcon tray flashing
const TRANSPARENT_16X16_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAEklEQVR4nGNgGAWjYBSMAggAAAQQAAFVN1rQAAAAAElFTkSuQmCC',
  'base64'
);

function shouldHideInsteadOfQuit({ isQuitting }) {
  return !Boolean(isQuitting);
}

function buildTrayMenuTemplate({
  version,
  autoStart,
  screenshotShortcut = 'Alt+A',
  shortcutRegistered = true,
  readyUpdateVersion = '',
  handlers
}) {
  const h = handlers || {};
  const verLabel = version ? ` (v${version})` : '';
  const shortcutLabel = String(screenshotShortcut || 'Alt+A').trim() || 'Alt+A';
  const screenshotLabel = shortcutRegistered === false
    ? `截图 (${shortcutLabel} 已被占用)`
    : `截图 (${shortcutLabel})`;
  const readyVer = String(readyUpdateVersion || '').trim();
  const updateItem = readyVer
    ? {
        label: `立即重启更新 (v${readyVer})`,
        click: () => {
          if (typeof h.onInstallUpdate === 'function') h.onInstallUpdate();
          else if (typeof h.onCheckUpdate === 'function') h.onCheckUpdate();
        }
      }
    : {
        label: `检查更新${verLabel}`,
        click: () => {
          if (typeof h.onCheckUpdate === 'function') h.onCheckUpdate();
        }
      };

  return [
    {
      label: '打开舰桥',
      click: () => {
        if (typeof h.onShow === 'function') h.onShow();
      }
    },
    {
      label: screenshotLabel,
      click: () => {
        if (typeof h.onScreenshot === 'function') h.onScreenshot();
      }
    },
    updateItem,
    {
      label: '开机自启动',
      type: 'checkbox',
      checked: Boolean(autoStart),
      click: (menuItem) => {
        if (typeof h.onToggleAutoStart === 'function') {
          h.onToggleAutoStart(Boolean(menuItem && menuItem.checked));
        }
      }
    },
    {
      type: 'separator'
    },
    {
      label: '退出舰桥',
      click: () => {
        if (typeof h.onQuit === 'function') h.onQuit();
      }
    }
  ];
}

function createAppTray({
  Tray,
  Menu,
  nativeImage,
  iconPath,
  version,
  autoStart,
  screenshotShortcut = 'Alt+A',
  shortcutRegistered = true,
  handlers,
  flashIntervalMs = FLASH_INTERVAL_MS
}) {
  const normalImage = nativeImage.createFromPath(iconPath);
  const blankImage =
    typeof nativeImage.createFromBuffer === 'function'
      ? nativeImage.createFromBuffer(TRANSPARENT_16X16_PNG)
      : nativeImage.createEmpty();
  const defaultTooltip = `舰桥 (Jianqiao Desktop) v${version}`;
  const tray = new Tray(normalImage);
  tray.setToolTip(defaultTooltip);

  let currentAutoStart = Boolean(autoStart);
  let currentShortcut = screenshotShortcut;
  let currentShortcutRegistered = shortcutRegistered !== false;
  let currentReadyUpdateVersion = '';
  let statusTooltip = '';
  let flashTimer = null;
  let flashShowingBlank = false;
  let disposed = false;

  const isTrayDestroyed = () => Boolean(typeof tray.isDestroyed === 'function' && tray.isDestroyed());

  const safeSetImage = (img) => {
    if (isTrayDestroyed()) return;
    try {
      tray.setImage(img);
    } catch {}
  };

  const safeSetToolTip = (tip) => {
    if (isTrayDestroyed()) return;
    try {
      tray.setToolTip(tip);
    } catch {}
  };

  const setStatusTooltip = (tip = '') => {
    statusTooltip = String(tip || '').trim();
    if (flashTimer === null) {
      safeSetToolTip(statusTooltip || defaultTooltip);
    }
  };

  const stopFlashing = () => {
    if (flashTimer !== null) {
      clearInterval(flashTimer);
      flashTimer = null;
    }
    flashShowingBlank = false;
    safeSetImage(normalImage);
    safeSetToolTip(statusTooltip || defaultTooltip);
  };

  const startFlashing = ({ tooltip } = {}) => {
    if (disposed || isTrayDestroyed()) return false;
    const nextTooltip = String(tooltip || '').trim() || '舰桥 - 有新消息';
    safeSetToolTip(nextTooltip);

    // Idempotent guard: never stack duplicate timers when already flashing
    if (flashTimer !== null) {
      return true;
    }

    flashShowingBlank = true;
    safeSetImage(blankImage);
    const interval = Math.max(10, Number(flashIntervalMs) || FLASH_INTERVAL_MS);
    flashTimer = setInterval(() => {
      if (disposed || isTrayDestroyed()) {
        stopFlashing();
        return;
      }
      flashShowingBlank = !flashShowingBlank;
      safeSetImage(flashShowingBlank ? blankImage : normalImage);
    }, interval);
    if (typeof flashTimer.unref === 'function') {
      flashTimer.unref();
    }
    return true;
  };

  const isFlashing = () => flashTimer !== null;

  const dispose = () => {
    disposed = true;
    stopFlashing();
  };

  const updateMenu = (nextAutoStart, extraOpts) => {
    if (nextAutoStart !== undefined) {
      currentAutoStart = Boolean(nextAutoStart);
    }
    if (extraOpts && typeof extraOpts === 'object') {
      if (extraOpts.screenshotShortcut !== undefined) {
        currentShortcut = extraOpts.screenshotShortcut;
      }
      if (extraOpts.shortcutRegistered !== undefined) {
        currentShortcutRegistered = Boolean(extraOpts.shortcutRegistered);
      }
      if (extraOpts.readyUpdateVersion !== undefined) {
        currentReadyUpdateVersion = String(extraOpts.readyUpdateVersion || '').trim();
      }
    }
    const template = buildTrayMenuTemplate({
      version,
      autoStart: currentAutoStart,
      screenshotShortcut: currentShortcut,
      shortcutRegistered: currentShortcutRegistered,
      readyUpdateVersion: currentReadyUpdateVersion,
      handlers
    });
    tray.setContextMenu(Menu.buildFromTemplate(template));
  };

  updateMenu(currentAutoStart);

  const showHandler = () => {
    stopFlashing();
    if (handlers && typeof handlers.onShow === 'function') {
      handlers.onShow();
    }
  };
  tray.on('click', showHandler);
  tray.on('double-click', showHandler);

  return {
    tray,
    updateMenu,
    setStatusTooltip,
    startFlashing,
    stopFlashing,
    isFlashing,
    dispose
  };
}

module.exports = {
  FLASH_INTERVAL_MS,
  TRANSPARENT_16X16_PNG,
  shouldHideInsteadOfQuit,
  buildTrayMenuTemplate,
  createAppTray
};
