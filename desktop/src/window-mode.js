'use strict';

const windowStateMod = require('./window-state');

const MODE_LOGIN = 'login';
const MODE_MAIN = 'main';

const LOGIN_WINDOW_WIDTH = 430;
const LOGIN_WINDOW_HEIGHT = 590;
const LOGIN_MIN_WIDTH = 400;
const LOGIN_MIN_HEIGHT = 540;

const MAIN_DEFAULT_WIDTH = 1180;
const MAIN_DEFAULT_HEIGHT = 780;
const MAIN_MIN_WIDTH = 880;
const MAIN_MIN_HEIGHT = 600;

function extractPathname(rawUrl) {
  const s = String(rawUrl || '').trim();
  if (!s) return '';
  try {
    return new URL(s).pathname || '/';
  } catch {
    return '';
  }
}

/**
 * Fast URL-level mode heuristic:
 * - `/r/<token>` and `/admin...` are ALWAYS widescreen `main` workspace views.
 * - `/app` requires DOM inspection (returns null so caller inspects DOM).
 */
function detectWindowModeFromUrl(rawUrl) {
  const pathname = extractPathname(rawUrl).toLowerCase();
  if (!pathname) return null;
  if (pathname.startsWith('/r/') || pathname === '/admin' || pathname.startsWith('/admin/')) {
    return MODE_MAIN;
  }
  return null;
}

/**
 * Full mode detector combining URL heuristics and safe DOM inspection signals.
 */
function detectWindowMode({ url = '', hasLoginCard = false, hasChatWorkspace = false } = {}) {
  const urlHint = detectWindowModeFromUrl(url);
  if (urlHint) {
    return urlHint;
  }
  if (hasChatWorkspace) {
    return MODE_MAIN;
  }
  if (hasLoginCard) {
    return MODE_LOGIN;
  }
  // Default to compact MODE_LOGIN while /app SPA is bootstrapping (neither login card nor chat workspace mounted yet)
  return MODE_LOGIN;
}

function shouldPersistWindowState(mode) {
  return mode === MODE_MAIN;
}

function computeLoginBounds(displays) {
  const primaryWorkArea = (Array.isArray(displays) && displays.length > 0 && displays[0] && displays[0].workArea)
    ? displays[0].workArea
    : { x: 0, y: 0, width: 1280, height: 800 };
  const centered = windowStateMod.centerOnWorkArea(LOGIN_WINDOW_WIDTH, LOGIN_WINDOW_HEIGHT, primaryWorkArea);
  return {
    x: centered.x,
    y: centered.y,
    width: centered.width,
    height: centered.height,
    minWidth: Math.min(LOGIN_MIN_WIDTH, centered.width),
    minHeight: Math.min(LOGIN_MIN_HEIGHT, centered.height),
    isMaximized: false
  };
}

function computeMainBounds(savedMainState, displays) {
  const sanitized = windowStateMod.sanitizeWindowState(savedMainState, displays, {
    defaultWidth: MAIN_DEFAULT_WIDTH,
    defaultHeight: MAIN_DEFAULT_HEIGHT,
    minWidth: MAIN_MIN_WIDTH,
    minHeight: MAIN_MIN_HEIGHT
  });
  return {
    x: sanitized.x,
    y: sanitized.y,
    width: sanitized.width,
    height: sanitized.height,
    minWidth: Math.min(MAIN_MIN_WIDTH, sanitized.width),
    minHeight: Math.min(MAIN_MIN_HEIGHT, sanitized.height),
    isMaximized: sanitized.isMaximized
  };
}

function computeBoundsForMode(mode, savedMainState, displays) {
  if (mode === MODE_LOGIN) {
    return computeLoginBounds(displays);
  }
  return computeMainBounds(savedMainState, displays);
}

/**
 * Stateful controller managing transitions between compact `login` mode and widescreen `main` mode.
 * Guarantees entering or resizing `login` mode NEVER overwrites persisted `main` bounds.
 */
function createWindowModeController({ loadMainState, saveMainState, getDisplays }) {
  let currentMode = null;
  let cachedMainState = null;

  function readMainState(displays) {
    if (cachedMainState) {
      return cachedMainState;
    }
    const loaded = typeof loadMainState === 'function' ? loadMainState(displays) : null;
    if (loaded) {
      cachedMainState = { ...loaded };
    }
    return cachedMainState;
  }

  function recordMainBounds(state) {
    if (!shouldPersistWindowState(currentMode) || !state) {
      return false;
    }
    const next = {
      x: state.x,
      y: state.y,
      width: Math.max(MAIN_MIN_WIDTH, Math.round(Number(state.width) || MAIN_DEFAULT_WIDTH)),
      height: Math.max(MAIN_MIN_HEIGHT, Math.round(Number(state.height) || MAIN_DEFAULT_HEIGHT)),
      isMaximized: Boolean(state.isMaximized)
    };
    cachedMainState = next;
    if (typeof saveMainState === 'function') {
      saveMainState(next);
    }
    return true;
  }

  function transitionTo(nextMode, currentMainSnapshot = null) {
    const normalizedMode = nextMode === MODE_LOGIN ? MODE_LOGIN : MODE_MAIN;
    const displays = typeof getDisplays === 'function' ? getDisplays() : [];
    const changed = currentMode !== normalizedMode;

    // If leaving `main` mode (e.g. user logged out), snapshot current main bounds BEFORE shrinking
    if (currentMode === MODE_MAIN && normalizedMode === MODE_LOGIN && currentMainSnapshot) {
      recordMainBounds(currentMainSnapshot);
    }

    currentMode = normalizedMode;
    const targetBounds = computeBoundsForMode(normalizedMode, readMainState(displays), displays);
    return {
      mode: currentMode,
      changed,
      bounds: targetBounds
    };
  }

  return {
    getMode: () => currentMode,
    getCachedMainState: () => (cachedMainState ? { ...cachedMainState } : null),
    recordMainBounds,
    transitionTo
  };
}

module.exports = {
  MODE_LOGIN,
  MODE_MAIN,
  LOGIN_WINDOW_WIDTH,
  LOGIN_WINDOW_HEIGHT,
  LOGIN_MIN_WIDTH,
  LOGIN_MIN_HEIGHT,
  MAIN_DEFAULT_WIDTH,
  MAIN_DEFAULT_HEIGHT,
  MAIN_MIN_WIDTH,
  MAIN_MIN_HEIGHT,
  detectWindowModeFromUrl,
  detectWindowMode,
  shouldPersistWindowState,
  computeLoginBounds,
  computeMainBounds,
  computeBoundsForMode,
  createWindowModeController
};
