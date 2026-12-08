export function isDesktopClient(win = typeof window !== 'undefined' ? window : null) {
  return Boolean(win && win.jianqiaoDesktop);
}

/**
 * Routes incoming message alerts by runtime environment:
 * - Windows Desktop (Electron): invokes `desktopBridge.notifyIncoming(...)` directly
 *   (tray + taskbar icon flashing, independent of browser Notification.permission) and NEVER
 *   constructs an OS bottom-right Toast `Notification`.
 * - Standard Web Browser: preserves native `Notification` popup behavior when granted.
 */
export function dispatchIncomingNotification({
  title = '舰桥新消息',
  body = '收到新消息',
  icon = '/logo.png',
  roomToken = '',
  unreadCount = 0,
  desktopBridge = typeof window !== 'undefined' ? window.jianqiaoDesktop : null,
  NotificationCtor = typeof Notification !== 'undefined' ? Notification : null,
  onNotificationClick = null
} = {}) {
  if (desktopBridge && typeof desktopBridge.notifyIncoming === 'function') {
    try {
      desktopBridge.notifyIncoming({
        roomToken: String(roomToken || '').trim(),
        unreadCount: Math.max(0, Number(unreadCount || 0))
      });
    } catch {}
    return { mode: 'desktop-flash', triggered: true };
  }

  if (typeof NotificationCtor !== 'function' || NotificationCtor.permission !== 'granted') {
    return { mode: 'web-toast', triggered: false };
  }

  try {
    const n = new NotificationCtor(title, { body, icon });
    n.onclick = () => {
      try {
        if (typeof onNotificationClick === 'function') {
          onNotificationClick();
        }
      } catch {}
      try {
        n.close();
      } catch {}
    };
    return { mode: 'web-toast', triggered: true, notification: n };
  } catch {
    return { mode: 'web-toast', triggered: false };
  }
}

export function resolveNotificationSettingsStatus({
  isDesktop = false,
  notificationSupported = typeof Notification !== 'undefined',
  permission = 'default'
} = {}) {
  if (isDesktop) {
    return {
      text: '图标闪动',
      active: true,
      sub: '新消息通过任务栏与托盘图标闪动提醒（不弹右下角窗口）',
      isDesktopFlash: true
    };
  }
  if (!notificationSupported) {
    return {
      text: '不支持',
      active: false,
      sub: '当前浏览器暂不支持系统消息推送',
      isDesktopFlash: false
    };
  }
  if (permission === 'granted') {
    return {
      text: '已开启',
      active: true,
      sub: '系统弹窗消息通知已开启',
      isDesktopFlash: false
    };
  }
  if (permission === 'denied') {
    return {
      text: '权限已关闭',
      active: false,
      sub: '请在浏览器地址栏或系统设置中允许通知',
      isDesktopFlash: false
    };
  }
  return {
    text: '未开启',
    active: false,
    sub: '锁屏与后台实时接收新消息提醒',
    isDesktopFlash: false
  };
}
