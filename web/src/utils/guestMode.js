export const GUEST_MODE_READONLY = 'guest_readonly';
export const GUEST_MODE_AUTHENTICATED = 'authenticated';
export const GUEST_LOGIN_REQUIRED_CODE = 'GUEST_LOGIN_REQUIRED';
export const ROOM_ARCHIVED_CODE = 'ROOM_ARCHIVED';
export const ROOM_NOT_FOUND_CODE = 'ROOM_NOT_FOUND';

export const DEFAULT_GUEST_PERMISSIONS = Object.freeze({
  canReadMessages: true,
  canSendMessages: false,
  canDownloadFiles: false,
  canViewMembers: false
});

export const GUEST_BANNER_TEXT =
  '当前为临时只读浏览，仅可查看公开消息；登录后可发消息和打开文件';

const GUEST_LOGIN_PROMPTS = Object.freeze({
  send: '请先登录后再发送消息',
  attachment: '请先登录后再发送图片、视频或文件',
  image: '请先登录后再查看图片',
  video: '请先登录后再播放视频',
  file_preview: '请先登录后再预览文件',
  file_download: '请先登录后再下载文件',
  file: '请先登录后再打开或下载文件',
  reply: '请先登录后再引用回复消息',
  choice: '请先登录后再提交选项回复',
  members: '请先登录后再查看聊天室信息与成员',
  expired: '临时浏览授权已过期，请登录后继续',
  manual: '登录后可发消息、查看图片和下载文件'
});

export function createDefaultGuestState() {
  return {
    active: false,
    roomToken: '',
    expiresAt: '',
    permissions: { ...DEFAULT_GUEST_PERMISSIONS }
  };
}

export function shouldEnterGuestPreview({
  authenticated = false,
  offlineMode = false,
  routeRoomToken = '',
  isDesktopApp = false
} = {}) {
  if (authenticated || offlineMode || isDesktopApp) {
    return false;
  }
  return String(routeRoomToken || '').trim().length > 0;
}

export function normalizeGuestPermissions(raw) {
  if (!raw || typeof raw !== 'object') {
    return { ...DEFAULT_GUEST_PERMISSIONS };
  }
  const canRead =
    raw.can_read_messages !== undefined
      ? Boolean(raw.can_read_messages)
      : raw.canReadMessages !== undefined
        ? Boolean(raw.canReadMessages)
        : true;
  const canSend =
    raw.can_send_messages !== undefined
      ? Boolean(raw.can_send_messages)
      : raw.canSendMessages !== undefined
        ? Boolean(raw.canSendMessages)
        : false;
  const canDownload =
    raw.can_download_files !== undefined
      ? Boolean(raw.can_download_files)
      : raw.canDownloadFiles !== undefined
        ? Boolean(raw.canDownloadFiles)
        : false;
  const canViewMembers =
    raw.can_view_members !== undefined
      ? Boolean(raw.can_view_members)
      : raw.canViewMembers !== undefined
        ? Boolean(raw.canViewMembers)
        : false;

  return {
    canReadMessages: canRead,
    canSendMessages: canSend,
    canDownloadFiles: canDownload,
    canViewMembers
  };
}

export function isGuestLoginRequiredCode(code) {
  return String(code || '').trim().toUpperCase() === GUEST_LOGIN_REQUIRED_CODE;
}

export function isGuestLoginRequiredError(err) {
  if (!err || typeof err !== 'object') return false;
  return Number(err.status) === 401 && isGuestLoginRequiredCode(err.code);
}

export function isRoomArchivedCode(code) {
  return String(code || '').trim().toUpperCase() === ROOM_ARCHIVED_CODE;
}

export function isRoomArchivedError(err) {
  if (!err || typeof err !== 'object') return false;
  return isRoomArchivedCode(err.code);
}

export function parseGuestSessionResponse({
  status = 0,
  ok = false,
  data = null,
  networkError = false
} = {}) {
  const httpStatus = Number(status) || 0;
  if (networkError || httpStatus === 0) {
    return {
      outcome: 'fallback_login',
      mode: '',
      roomToken: '',
      expiresAt: '',
      permissions: null,
      code: 'NETWORK_ERROR',
      error: '网络连接异常，请稍后重试或直接登录',
      httpStatus: 0,
      notFound: false,
      networkError: true
    };
  }

  const d = data && typeof data === 'object' ? data : null;
  const mode = String(d?.mode || '').trim().toLowerCase();
  const code = String(d?.code || '').trim().toUpperCase();
  const serverMsg = String(d?.error || d?.message || '').trim();

  if (ok && d && d.ok !== false && mode === GUEST_MODE_READONLY) {
    return {
      outcome: 'guest_readonly',
      mode: GUEST_MODE_READONLY,
      roomToken: String(d.room_token || '').trim(),
      expiresAt: String(d.expires_at || '').trim(),
      permissions: normalizeGuestPermissions(d.permissions),
      code: '',
      error: '',
      httpStatus,
      notFound: false,
      networkError: false
    };
  }

  if (ok && d && d.ok !== false && mode === GUEST_MODE_AUTHENTICATED) {
    return {
      outcome: 'authenticated',
      mode: GUEST_MODE_AUTHENTICATED,
      roomToken: String(d.room_token || '').trim(),
      expiresAt: '',
      permissions: null,
      code: '',
      error: '',
      httpStatus,
      notFound: false,
      networkError: false
    };
  }

  if (httpStatus === 403 && isRoomArchivedCode(code)) {
    return {
      outcome: 'fallback_login',
      mode: '',
      roomToken: '',
      expiresAt: '',
      permissions: null,
      code: ROOM_ARCHIVED_CODE,
      error: serverMsg || '该房间已归档，无法临时浏览，请登录后查看',
      httpStatus: 403,
      notFound: false,
      networkError: false
    };
  }

  if (httpStatus === 404) {
    // When backend endpoint is not deployed yet, Go returns plain text 404 (d === null):
    // silently fall back to original full-screen LoginScreen with empty error text.
    const fallbackNotFoundMsg =
      serverMsg ||
      (code === ROOM_NOT_FOUND_CODE ? '该房间链接不存在或已失效，请确认链接或直接登录' : '');
    return {
      outcome: 'fallback_login',
      mode: '',
      roomToken: '',
      expiresAt: '',
      permissions: null,
      code: code || (d ? ROOM_NOT_FOUND_CODE : ''),
      error: fallbackNotFoundMsg,
      httpStatus: 404,
      notFound: true,
      networkError: false
    };
  }

  return {
    outcome: 'fallback_login',
    mode: '',
    roomToken: '',
    expiresAt: '',
    permissions: null,
    code,
    error: serverMsg || (httpStatus >= 500 ? '服务暂时不可用，请直接登录或稍后重试' : ''),
    httpStatus,
    notFound: false,
    networkError: false
  };
}

export function getGuestLoginPrompt(reason = 'manual') {
  const key = String(reason || 'manual').trim().toLowerCase();
  return GUEST_LOGIN_PROMPTS[key] || GUEST_LOGIN_PROMPTS.manual;
}

export function resolveGuestLoadFailureAction({
  status = 0,
  code = '',
  error = '',
  alreadyRetried = false
} = {}) {
  const httpStatus = Number(status) || 0;
  const normCode = String(code || '').trim().toUpperCase();
  const msg = String(error || '').trim();

  if (httpStatus === 401) {
    if (!alreadyRetried) {
      return { action: 'retry_guest_session' };
    }
    return { action: 'open_login_modal', reason: 'expired' };
  }

  if (httpStatus === 404 || isRoomArchivedCode(normCode)) {
    return {
      action: 'fallback_fullscreen_login',
      message:
        msg ||
        (isRoomArchivedCode(normCode)
          ? '该房间已归档，无法临时浏览，请登录后查看'
          : '该房间链接不存在或已失效，请确认链接或直接登录')
    };
  }

  return {
    action: 'toast',
    message: msg || '加载房间消息失败，请稍后重试'
  };
}
