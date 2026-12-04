'use strict';

function shouldHideInsteadOfQuit({ isQuitting }) {
  return !Boolean(isQuitting);
}

function buildTrayMenuTemplate({ version, autoStart, handlers }) {
  const h = handlers || {};
  const verLabel = version ? ` (v${version})` : '';
  return [
    {
      label: '打开舰桥',
      click: () => {
        if (typeof h.onShow === 'function') h.onShow();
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

function createAppTray({ Tray, Menu, nativeImage, iconPath, version, autoStart, handlers }) {
  const image = nativeImage.createFromPath(iconPath);
  const tray = new Tray(image);
  tray.setToolTip(`舰桥 (Jianqiao Desktop) v${version}`);

  const updateMenu = (nextAutoStart) => {
    const template = buildTrayMenuTemplate({
      version,
      autoStart: nextAutoStart,
      handlers
    });
    tray.setContextMenu(Menu.buildFromTemplate(template));
  };

  updateMenu(autoStart);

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
