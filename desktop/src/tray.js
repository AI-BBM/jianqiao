'use strict';

function shouldHideInsteadOfQuit({ isQuitting }) {
  return !Boolean(isQuitting);
}

function buildTrayMenuTemplate({
  version,
  autoStart,
  screenshotShortcut = 'Alt+A',
  shortcutRegistered = true,
  handlers
}) {
  const h = handlers || {};
  const verLabel = version ? ` (v${version})` : '';
  const shortcutLabel = String(screenshotShortcut || 'Alt+A').trim() || 'Alt+A';
  const screenshotLabel = shortcutRegistered === false
    ? `截图 (${shortcutLabel} 已被占用)`
    : `截图 (${shortcutLabel})`;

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
    {
      label: `检查更新${verLabel}`,
      click: () => {
        if (typeof h.onCheckUpdate === 'function') h.onCheckUpdate();
      }
    },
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
  handlers
}) {
  const image = nativeImage.createFromPath(iconPath);
  const tray = new Tray(image);
  tray.setToolTip(`舰桥 (Jianqiao Desktop) v${version}`);

  let currentAutoStart = Boolean(autoStart);
  let currentShortcut = screenshotShortcut;
  let currentShortcutRegistered = shortcutRegistered !== false;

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
    }
    const template = buildTrayMenuTemplate({
      version,
      autoStart: currentAutoStart,
      screenshotShortcut: currentShortcut,
      shortcutRegistered: currentShortcutRegistered,
      handlers
    });
    tray.setContextMenu(Menu.buildFromTemplate(template));
  };

  updateMenu(currentAutoStart);

  const showHandler = () => {
    if (handlers && typeof handlers.onShow === 'function') {
      handlers.onShow();
    }
  };
  tray.on('click', showHandler);
  tray.on('double-click', showHandler);

  return {
    tray,
    updateMenu
  };
}

module.exports = {
  shouldHideInsteadOfQuit,
  buildTrayMenuTemplate,
  createAppTray
};
