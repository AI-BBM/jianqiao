export const MAX_NICKNAME_LENGTH = 32;
export const CODE_SMS_ACCESS_DENIED = 'SMS_ACCESS_DENIED';
export const REASON_MISSING_INVITE = 'missing_invite';
export const REASON_INVALID_INVITE = 'invalid_invite';

export const SMS_ERROR_NEED_INVITE = 'NEED_INVITE_URL';
export const SMS_ERROR_INVALID_INVITE = 'INVALID_INVITE_URL';
export const SMS_ERROR_NORMAL = 'NORMAL_ERROR';

export const LANDING_PROMPT_NICKNAME = 'PROMPT_NICKNAME';
export const LANDING_OPEN_SINGLE_ROOM = 'OPEN_SINGLE_ROOM';
export const LANDING_OPEN_ROOM_LIST = 'OPEN_ROOM_LIST';

const CHINA_MOBILE_EXACT = /^1[3-9]\d{9}$/;
const CHINA_MOBILE_EMBEDDED = /1[3-9]\d{9}/;
const ROOM_URL_TOKEN_REGEX = /\/r\/([A-Za-z0-9_-]{4,64})/;
const RAW_TOKEN_REGEX = /^[A-Za-z0-9_-]{8,64}$/;

export function normalizePhoneInput(raw) {
  return String(raw || '')
    .replace(/[\s\-()]/g, '')
    .replace(/^\+86/, '');
}

export function isValidChinaMobile(raw) {
  return CHINA_MOBILE_EXACT.test(normalizePhoneInput(raw));
}

export function classifySmsSendError(httpCode, code, reason) {
  const normCode = String(code || '').trim().toUpperCase();
  const normReason = String(reason || '').trim().toLowerCase();
  if (normReason === REASON_INVALID_INVITE) {
    return SMS_ERROR_INVALID_INVITE;
  }
  if (normReason === REASON_MISSING_INVITE) {
    return SMS_ERROR_NEED_INVITE;
  }
  if (normCode === CODE_SMS_ACCESS_DENIED && (!normReason || httpCode === 403)) {
    return SMS_ERROR_NEED_INVITE;
  }
  return SMS_ERROR_NORMAL;
}

export function extractRoomTokenFromInput(raw) {
  const s = String(raw || '').trim();
  if (!s) return '';
  const m = s.match(ROOM_URL_TOKEN_REGEX);
  if (m && m[1]) return m[1];
  if (RAW_TOKEN_REGEX.test(s)) return s;
  return '';
}

export function isFullRoomUrl(raw) {
  const s = String(raw || '').trim();
  return /^https?:\/\//i.test(s) || s.includes('/r/');
}

export function validateNicknameInput(raw) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) {
    return { valid: false, normalized: '', errorMessage: '请输入您的称呼或昵称' };
  }
  if (trimmed.length > MAX_NICKNAME_LENGTH) {
    return {
      valid: false,
      normalized: trimmed,
      errorMessage: `昵称长度不能超过 ${MAX_NICKNAME_LENGTH} 个字符`
    };
  }
  if (CHINA_MOBILE_EMBEDDED.test(trimmed)) {
    return {
      valid: false,
      normalized: trimmed,
      errorMessage: '昵称不能包含完整的 11 位手机号'
    };
  }
  return { valid: true, normalized: trimmed, errorMessage: '' };
}

export function getActiveRooms(rooms) {
  if (!Array.isArray(rooms)) return [];
  return rooms.filter((r) => r && !r.archived && String(r.token || '').trim().length > 0);
}

/**
 * Resolves post-login / session-restore destination:
 * - Non-admin with `needNickname === true` -> prompt nickname modal
 * - Non-admin with exactly 1 active room -> open single room directly
 * - Admin or user with 0 / >=2 rooms -> open room list
 */
export function resolvePostLoginLanding({ isAdmin = false, needNickname = false, rooms = [] } = {}) {
  if (!isAdmin && needNickname) {
    return { action: LANDING_PROMPT_NICKNAME, singleRoom: null };
  }
  const active = getActiveRooms(rooms);
  if (!isAdmin && active.length === 1) {
    return { action: LANDING_OPEN_SINGLE_ROOM, singleRoom: active[0] };
  }
  return { action: LANDING_OPEN_ROOM_LIST, singleRoom: null };
}

/**
 * Determines whether the desktop left room sidebar should be visible.
 * - PC widescreen (`viewportWidth >= 768`):
 *   - Single-room regular user (`!isAdmin && activeRooms.length === 1`) -> HIDE sidebar for immersive full-width chat!
 *   - Multi-room regular user or admin -> SHOW sidebar!
 */
export function shouldShowDesktopSidebar({ isAdmin = false, rooms = [], viewportWidth = 1200 } = {}) {
  if (viewportWidth < 768) {
    return false;
  }
  if (isAdmin) {
    return true;
  }
  const active = getActiveRooms(rooms);
  return active.length !== 1;
}

export function isSingleRoomImmersion({ isAdmin = false, rooms = [] } = {}) {
  if (isAdmin) return false;
  return getActiveRooms(rooms).length === 1;
}

export function buildSelfMentionNames(auth) {
  if (!auth || !auth.authenticated) return [];
  const names = [];
  if (auth.isAdmin) {
    const staff = String(auth.staffName || '').trim();
    names.push(staff || '小旭');
  } else {
    const nick = String(auth.nickname || '').trim();
    if (nick) names.push(nick);
  }
  return names;
}
