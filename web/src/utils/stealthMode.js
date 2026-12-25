export const STEALTH_ROOMS_STORAGE_KEY = 'jianqiao_stealth_rooms_v1';

const FORBIDDEN_KEYS = new Set(['__proto__', 'constructor', 'prototype']);

function normalizeRoomToken(roomToken) {
  if (typeof roomToken !== 'string') {
    if (roomToken === null || roomToken === undefined) return '';
    return String(roomToken).trim();
  }
  return roomToken.trim();
}

function sanitizeStealthRoomMap(raw) {
  const clean = {};
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return clean;
  }
  for (const [key, value] of Object.entries(raw)) {
    const token = normalizeRoomToken(key);
    if (!token || FORBIDDEN_KEYS.has(token)) continue;
    if (value === true) {
      clean[token] = true;
    }
  }
  return clean;
}

function persistStealthRoomMap(map, storage = globalThis.localStorage) {
  try {
    if (!storage) return;
    if (Object.keys(map).length === 0) {
      if (typeof storage.removeItem === 'function') {
        storage.removeItem(STEALTH_ROOMS_STORAGE_KEY);
      } else if (typeof storage.setItem === 'function') {
        storage.setItem(STEALTH_ROOMS_STORAGE_KEY, '{}');
      }
      return;
    }
    if (typeof storage.setItem === 'function') {
      storage.setItem(STEALTH_ROOMS_STORAGE_KEY, JSON.stringify(map));
    }
  } catch {}
}

export function loadStealthRoomMap(storage = globalThis.localStorage) {
  try {
    const raw = storage?.getItem?.(STEALTH_ROOMS_STORAGE_KEY);
    if (typeof raw !== 'string' || !raw.trim()) {
      return {};
    }
    const parsed = JSON.parse(raw);
    return sanitizeStealthRoomMap(parsed);
  } catch {
    return {};
  }
}

export function isRoomStealthEnabled(map, roomToken, isAdmin) {
  if (isAdmin !== true) return false;
  const token = normalizeRoomToken(roomToken);
  if (!token || FORBIDDEN_KEYS.has(token) || !map || typeof map !== 'object') {
    return false;
  }
  return Object.prototype.hasOwnProperty.call(map, token) && map[token] === true;
}

export function setRoomStealthEnabled(map, roomToken, enabled, storage = globalThis.localStorage) {
  const next = sanitizeStealthRoomMap(map);
  const token = normalizeRoomToken(roomToken);
  if (!token || FORBIDDEN_KEYS.has(token)) {
    return next;
  }
  if (Boolean(enabled)) {
    next[token] = true;
  } else {
    delete next[token];
  }
  persistStealthRoomMap(next, storage);
  return next;
}

export function clearStealthRooms(storage = globalThis.localStorage) {
  try {
    if (!storage) return {};
    if (typeof storage.removeItem === 'function') {
      storage.removeItem(STEALTH_ROOMS_STORAGE_KEY);
    } else if (typeof storage.setItem === 'function') {
      storage.setItem(STEALTH_ROOMS_STORAGE_KEY, '{}');
    }
  } catch {}
  return {};
}
