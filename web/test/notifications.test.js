import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it, vi } from 'vitest';
import {
  dispatchIncomingNotification,
  resolveNotificationSettingsStatus
} from '../src/utils/notifications.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Desktop Flash Notification & Web Toast Compatibility (Issue #178)', () => {
  it('routes desktop incoming alerts strictly to notifyIncoming without constructing OS Notification or checking permission', () => {
    const notifyIncoming = vi.fn();
    const NotificationCtor = vi.fn();
    NotificationCtor.permission = 'denied';

    // Works out of the box even when browser Notification.permission is denied
    const resDenied = dispatchIncomingNotification({
      title: '小旭',
      body: '你好，测试消息',
      roomToken: 'room_demo',
      unreadCount: 3,
      desktopBridge: { notifyIncoming },
      NotificationCtor
    });
    expect(resDenied).toEqual({ mode: 'desktop-flash', triggered: true });
    expect(notifyIncoming).toHaveBeenCalledTimes(1);
    expect(notifyIncoming).toHaveBeenCalledWith({ roomToken: 'room_demo', unreadCount: 3 });
    expect(NotificationCtor).not.toHaveBeenCalled();

    // Even when Notification.permission is granted, desktop MUST NEVER construct Notification (zero OS Toast)
    NotificationCtor.permission = 'granted';
    const resGranted = dispatchIncomingNotification({
      title: '小旭',
      body: '第二条消息',
      roomToken: 'room_demo',
      unreadCount: 4,
      desktopBridge: { notifyIncoming },
      NotificationCtor
    });
    expect(resGranted).toEqual({ mode: 'desktop-flash', triggered: true });
    expect(notifyIncoming).toHaveBeenCalledTimes(2);
    expect(NotificationCtor).not.toHaveBeenCalled();
  });

  it('preserves standard browser Notification behavior when not running inside desktop shell', () => {
    const instances = [];
    function FakeNotification(title, options) {
      this.title = title;
      this.options = options;
      this.onclick = null;
      this.close = vi.fn();
      instances.push(this);
    }
    FakeNotification.permission = 'granted';

    const onClick = vi.fn();
    const res = dispatchIncomingNotification({
      title: '项目助手',
      body: '新消息内容',
      icon: '/logo.png',
      roomToken: 'room_web',
      unreadCount: 1,
      desktopBridge: null,
      NotificationCtor: FakeNotification,
      onNotificationClick: onClick
    });

    expect(res.mode).toBe('web-toast');
    expect(res.triggered).toBe(true);
    expect(instances).toHaveLength(1);
    expect(instances[0].title).toBe('项目助手');
    expect(instances[0].options).toEqual({ body: '新消息内容', icon: '/logo.png' });

    instances[0].onclick();
    expect(onClick).toHaveBeenCalledTimes(1);
    expect(instances[0].close).toHaveBeenCalledTimes(1);

    // Non-granted browser permission does not trigger Notification
    FakeNotification.permission = 'default';
    const skipped = dispatchIncomingNotification({
      title: '项目助手',
      body: '未授权消息',
      desktopBridge: null,
      NotificationCtor: FakeNotification
    });
    expect(skipped).toEqual({ mode: 'web-toast', triggered: false });
    expect(instances).toHaveLength(1);
  });

  it('resolves SettingsView notification copy for desktop flash mode vs web browser states', () => {
    const desktopStatus = resolveNotificationSettingsStatus({
      isDesktop: true,
      notificationSupported: false,
      permission: 'denied'
    });
    expect(desktopStatus).toEqual({
      text: '图标闪动',
      active: true,
      sub: '新消息通过任务栏与托盘图标闪动提醒（不弹右下角窗口）',
      isDesktopFlash: true
    });

    expect(
      resolveNotificationSettingsStatus({
        isDesktop: false,
        notificationSupported: false,
        permission: 'default'
      })
    ).toMatchObject({ text: '不支持', active: false, isDesktopFlash: false });

    expect(
      resolveNotificationSettingsStatus({
        isDesktop: false,
        notificationSupported: true,
        permission: 'granted'
      })
    ).toMatchObject({ text: '已开启', active: true, isDesktopFlash: false });

    expect(
      resolveNotificationSettingsStatus({
        isDesktop: false,
        notificationSupported: true,
        permission: 'denied'
      })
    ).toMatchObject({ text: '权限已关闭', active: false, isDesktopFlash: false });

    expect(
      resolveNotificationSettingsStatus({
        isDesktop: false,
        notificationSupported: true,
        permission: 'default'
      })
    ).toMatchObject({ text: '未开启', active: false, isDesktopFlash: false });
  });

  it('wires desktop flash dispatch, alert clearing, and SettingsView copy in Vue components', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('dispatchIncomingNotification');
    expect(shell).toContain('clearIncomingAlert');

    const settings = fs.readFileSync(path.join(webSrc, 'components', 'SettingsView.vue'), 'utf8');
    expect(settings).toContain('resolveNotificationSettingsStatus');
  });
});
