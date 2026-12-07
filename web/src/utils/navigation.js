export const THEME_STORAGE_KEY = 'webchat_theme_v1';
export const SOUND_STORAGE_KEY = 'webchat_sound';

export function isDesktopViewport(viewportWidth) {
  return Number(viewportWidth || 0) >= 769;
}

export function resolveTheme(preference, systemPrefersDark = false) {
  let pref = String(preference || 'system').trim().toLowerCase();
  if (pref !== 'light' && pref !== 'dark' && pref !== 'system') {
    pref = 'system';
  }
  const isDark = pref === 'dark' || (pref === 'system' && Boolean(systemPrefersDark));
  return {
    preference: pref,
    effective: isDark ? 'dark' : 'light',
    isDark,
    themeColor: isDark ? '#111111' : '#ededed'
  };
}

export function getComposerActionMode(inputText, hasPendingChoice = false) {
  return Boolean(hasPendingChoice) || String(inputText || '').trim().length > 0 ? 'send' : 'plus';
}

export function computeTotalUnread(rooms, activeToken, currentView, isDesktop) {
  const list = Array.isArray(rooms) ? rooms : [];
  const viewingActiveChat = Boolean(activeToken) && currentView === 'chat';
  let total = 0;
  let otherRooms = 0;
  for (const room of list) {
    if (!room || !room.token) continue;
    const n = Math.max(0, Number(room.unread_count) || 0);
    if (n <= 0) continue;
    if (room.token !== activeToken) {
      otherRooms += n;
      total += n;
    } else if (!viewingActiveChat && !isDesktop) {
      total += n;
    } else if (!viewingActiveChat && isDesktop && currentView === 'settings') {
      total += n;
    }
  }
  return { total, otherRooms };
}

/**
 * Determines whether the Settings header left `< 返回` button should be shown:
 * - Mobile entering settings from chat (`settingsSource === 'chat'`): show `< 返回` (bottom tabbar hidden)
 * - Mobile entering settings from bottom tab (`settingsSource === 'tab'`): hide `< 返回` (bottom tabbar visible)
 * - Desktop single-room mode (`!desktopSidebarVisible`): always show `< 返回` so user can return to chat
 * - Desktop multi-room mode with active room (`activeToken`): show `< 返回`
 */
export function shouldShowSettingsBackButton({
  isDesktop = false,
  settingsSource = 'tab',
  desktopSidebarVisible = true,
  activeToken = ''
} = {}) {
  if (!isDesktop) {
    return settingsSource === 'chat';
  }
  if (!desktopSidebarVisible) {
    return true;
  }
  return Boolean(String(activeToken || '').trim());
}

/**
 * Pure 3-view state machine mirroring legacy bridge_nav.js (`list` | `chat` | `settings`).
 */
export function createViewRouter(options = {}) {
  let isDesktop = Boolean(options.isDesktop);
  let activeToken = String(options.initialToken || '').trim();
  let view = activeToken ? 'chat' : isDesktop ? 'chat' : 'list';
  let activeTab = 'messages';
  let settingsSource = 'tab';

  function getState() {
    return {
      isDesktop,
      view,
      activeTab,
      activeToken,
      settingsSource
    };
  }

  function setDesktop(nextDesktop) {
    const next = Boolean(nextDesktop);
    if (isDesktop !== next) {
      isDesktop = next;
      if (isDesktop && view === 'list') {
        view = 'chat';
      } else if (!isDesktop && view === 'chat' && !activeToken) {
        view = 'list';
        activeTab = 'messages';
      }
    }
    return getState();
  }

  function openList() {
    view = isDesktop ? 'chat' : 'list';
    activeTab = 'messages';
    return getState();
  }

  function openChat(token) {
    const tok = String(token || '').trim();
    if (tok) activeToken = tok;
    view = 'chat';
    activeTab = 'messages';
    return getState();
  }

  function openSettings(source) {
    if (source === 'chat' || source === 'tab' || source === 'desktop') {
      settingsSource = source;
    } else {
      settingsSource = isDesktop ? 'desktop' : view === 'chat' ? 'chat' : 'tab';
    }
    view = 'settings';
    if (settingsSource === 'tab') {
      activeTab = 'settings';
    }
    return getState();
  }

  function goBackFromSettings() {
    if (isDesktop) {
      view = 'chat';
      activeTab = 'messages';
      return getState();
    }
    if (settingsSource === 'chat' && activeToken) {
      view = 'chat';
      activeTab = 'messages';
      return getState();
    }
    view = 'list';
    activeTab = 'messages';
    return getState();
  }

  return {
    getState,
    setDesktop,
    openList,
    openChat,
    openSettings,
    goBackFromSettings
  };
}
