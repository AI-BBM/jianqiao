export const MAX_NICKNAME_LENGTH = 32;
export const MAX_EMAIL_LENGTH = 254;
export const CODE_SMS_ACCESS_DENIED = 'SMS_ACCESS_DENIED';
export const CODE_EMAIL_ACCESS_DENIED = 'EMAIL_ACCESS_DENIED';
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
const EMAIL_LOCAL_REGEX = /^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+$/;
const EMAIL_DOMAIN_LABEL_REGEX = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
const EMAIL_TLD_REGEX = /^(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})$/;
const GENERIC_HTTP_ERROR_REGEX = /^(?:发送验证码失败|登录失败)\s*\(HTTP\s+\d+\)$/;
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

export function normalizeEmailInput(raw) {
  return String(raw || '')
    .trim()
    .toLowerCase();
}

export function isValidEmail(raw) {
  const email = normalizeEmailInput(raw);
  if (!email || email.length > MAX_EMAIL_LENGTH) return false;
  if (/\s/.test(email)) return false;

  const atIdx = email.indexOf('@');
  if (atIdx <= 0 || atIdx !== email.lastIndexOf('@')) return false;

  const local = email.slice(0, atIdx);
  const domain = email.slice(atIdx + 1);
  if (!local || local.length > 64) return false;
  if (local.startsWith('.') || local.endsWith('.') || local.includes('..')) return false;
  if (!EMAIL_LOCAL_REGEX.test(local)) return false;

  if (!domain || domain.length < 4 || domain.length > 253) return false;
  if (domain.startsWith('.') || domain.endsWith('.') || domain.includes('..')) return false;

  const labels = domain.split('.');
  if (labels.length < 2) return false;
  for (const label of labels) {
    if (!EMAIL_DOMAIN_LABEL_REGEX.test(label)) return false;
  }
  const tld = labels[labels.length - 1];
  return EMAIL_TLD_REGEX.test(tld);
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
  if (
    (normCode === CODE_SMS_ACCESS_DENIED || normCode === CODE_EMAIL_ACCESS_DENIED) &&
    (!normReason || httpCode === 403)
  ) {
    return SMS_ERROR_NEED_INVITE;
  }
  return SMS_ERROR_NORMAL;
}

export const classifyAuthSendError = classifySmsSendError;

export function formatEmailAuthError(res, fallback = '操作失败，请稍后重试') {
  const rawError = String(res?.error || '').trim();
  if (rawError && !GENERIC_HTTP_ERROR_REGEX.test(rawError)) {
    return rawError;
  }
  const normCode = String(res?.code || '').trim().toUpperCase();
  const retryAfter = Math.max(0, Math.ceil(Number(res?.retryAfter || 0)));
  switch (normCode) {
    case 'INVALID_EMAIL':
      return '请输入正确的邮箱地址';
    case 'INVALID_REQUEST':
      return '请求参数异常，请刷新页面后重试';
    case 'EMAIL_COOLDOWN':
      return retryAfter > 0 ? `发送过于频繁，请 ${retryAfter} 秒后重试` : '发送过于频繁，请稍后再试';
    case 'EMAIL_RATE_LIMITED':
      return retryAfter > 0 ? `请求次数过多，请 ${retryAfter} 秒后重试` : '请求次数过多，请稍后再试';
    case 'EMAIL_SEND_FAILED':
      return '验证码邮件发送失败，请检查邮箱地址或稍后重试';
    case 'EMAIL_NOT_CONFIGURED':
      return '邮箱验证码服务暂未配置，请联系管理员或改用其他登录方式';
    case 'EMAIL_CODE_REQUIRED':
      return '请输入 6 位邮箱验证码';
    case 'INVALID_CODE_FORMAT':
      return '验证码格式不正确，请输入 6 位数字';
    case 'INVALID_NICKNAME':
      return '昵称格式不正确，请重新输入';
    case 'EMAIL_CODE_INVALID':
      return '验证码错误或已过期，请核对后重试';
    case 'EMAIL_VERIFY_LOCKED':
      return retryAfter > 0
        ? `验证失败次数过多，请 ${retryAfter} 秒后重试`
        : '验证失败次数过多，请稍后重新获取验证码';
    case CODE_EMAIL_ACCESS_DENIED:
      return '该邮箱尚未绑定项目，请粘贴专属项目链接后重试';
    default:
      return rawError || fallback;
  }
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
