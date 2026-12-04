import { describe, expect, it } from 'vitest';
import {
  computeTotalUnread,
  createViewRouter,
  getComposerActionMode,
  isDesktopViewport,
  resolveTheme,
  shouldShowSettingsBackButton
} from '../src/utils/navigation.js';

describe('Legacy 3-View Navigation, Theme & Composer State', () => {
  it('resolves 3-way theme preference (system / light / dark) with authentic WeChat theme-color', () => {
    expect(resolveTheme('system', false)).toEqual({
      preference: 'system',
      effective: 'light',
      isDark: false,
      themeColor: '#ededed'
    });
    expect(resolveTheme('system', true)).toEqual({
      preference: 'system',
      effective: 'dark',
      isDark: true,
      themeColor: '#111111'
    });
    expect(resolveTheme('light', true).effective).toBe('light');
    expect(resolveTheme('dark', false).effective).toBe('dark');
    expect(resolveTheme('unknown', false).preference).toBe('system');
  });

  it('switches composer right button dynamically between plus and send', () => {
    expect(getComposerActionMode('')).toBe('plus');
    expect(getComposerActionMode('   \n\t  ')).toBe('plus');
    expect(getComposerActionMode('你好')).toBe('send');
  });

  it('orchestrates mobile 3-page stack (list <-> chat <-> settings) and bottom tabbar source', () => {
    const nav = createViewRouter({ isDesktop: false, initialToken: '' });
    expect(nav.getState().view).toBe('list');
    expect(nav.getState().activeTab).toBe('messages');

    // Bottom tab "配置" enters settings with source='tab' -> no back button (tabbar stays visible)
    nav.openSettings('tab');
    expect(nav.getState().view).toBe('settings');
    expect(nav.getState().activeTab).toBe('settings');
    expect(
      shouldShowSettingsBackButton({
        isDesktop: false,
        settingsSource: nav.getState().settingsSource,
        desktopSidebarVisible: false,
        activeToken: ''
      })
    ).toBe(false);

    // Tap "消息" tab returns to list
    nav.openList();
    expect(nav.getState().view).toBe('list');
    expect(nav.getState().activeTab).toBe('messages');

    // Open room -> enter chat view -> tap top-right "..." -> settings with source='chat' -> shows back button
    nav.openChat('room_alpha');
    expect(nav.getState().view).toBe('chat');
    nav.openSettings('chat');
    expect(nav.getState().view).toBe('settings');
    expect(nav.getState().settingsSource).toBe('chat');
    expect(
      shouldShowSettingsBackButton({
        isDesktop: false,
        settingsSource: nav.getState().settingsSource,
        desktopSidebarVisible: false,
        activeToken: 'room_alpha'
      })
    ).toBe(true);

    // Going back from chat-entered settings returns directly to chat
    nav.goBackFromSettings();
    expect(nav.getState().view).toBe('chat');
    expect(nav.getState().activeToken).toBe('room_alpha');
  });

  it('supports desktop single-room immersion entering and returning from settings via header "..."', () => {
    expect(isDesktopViewport(768)).toBe(false);
    expect(isDesktopViewport(769)).toBe(true);

    const nav = createViewRouter({ isDesktop: true, initialToken: 'only_room' });
    expect(nav.getState().view).toBe('chat');

    nav.openSettings('desktop');
    expect(nav.getState().view).toBe('settings');
    expect(
      shouldShowSettingsBackButton({
        isDesktop: true,
        settingsSource: 'desktop',
        desktopSidebarVisible: false,
        activeToken: 'only_room'
      })
    ).toBe(true);

    nav.goBackFromSettings();
    expect(nav.getState().view).toBe('chat');
  });

  it('computes total and other-room unread counts for tabbar & chat back badge', () => {
    const rooms = [
      { token: 'r1', unread_count: 2 },
      { token: 'r2', unread_count: 5 },
      { token: 'r3', unread_count: 0 }
    ];
    // Viewing r1 in chat -> otherRooms=5, total=5
    expect(computeTotalUnread(rooms, 'r1', 'chat', false)).toEqual({ total: 5, otherRooms: 5 });
    // On mobile list -> all unread counted (total=7)
    expect(computeTotalUnread(rooms, 'r1', 'list', false)).toEqual({ total: 7, otherRooms: 5 });
  });
});
