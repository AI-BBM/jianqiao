import {
  extractRoomTokenFromInput,
  isFullRoomUrl,
  normalizeEmailInput
} from '../utils/onboarding.js';
import {
  isGuestLoginRequiredCode,
  parseGuestSessionResponse
} from '../utils/guestMode.js';
import {
  CLIENT_TYPE_HEADER,
  detectClientType,
  normalizeRoomMembersPayload
} from '../utils/members.js';
import {
  DEFAULT_MAX_UPLOAD_BYTES,
  DEFAULT_MAX_UPLOAD_MB,
  UPLOAD_TIMEOUT_MS,
  buildUploadErrorMessage,
  computeUploadProgress,
  isSafePresignedUploadUrl,
  normalizeUploadContentType
} from '../utils/upload.js';

async function requestJson(url, options = {}) {
  const headers = {
    Accept: 'application/json',
    [CLIENT_TYPE_HEADER]: detectClientType(),
    ...(options.headers || {})
  };
  let body = options.body;
  if (body && typeof body === 'object' && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(body);
  }
  const resp = await fetch(url, {
    ...options,
    headers,
    body,
    credentials: 'include'
  });
  let data = null;
  try {
    data = await resp.json();
  } catch {
    data = null;
  }
  return { status: resp.status, ok: resp.ok, data };
}

function buildHttpError(res, fallbackMessage) {
  const status = Number(res?.status || 0);
  const code = String(res?.data?.code || '').trim().toUpperCase();
  const serverMsg = String(res?.data?.error || res?.data?.message || '').trim();
  if (status === 401) {
    const msg = isGuestLoginRequiredCode(code)
      ? serverMsg || '请先登录后再操作'
      : '登录状态已过期';
    return Object.assign(new Error(msg), { status: 401, code });
  }
  return Object.assign(new Error(serverMsg || fallbackMessage), { status, code });
}

export async function requestGuestSession(roomToken) {
  const clean = String(roomToken || '').trim();
  if (!clean) {
    return parseGuestSessionResponse({
      status: 400,
      ok: false,
      data: { ok: false, error: '无效的房间链接' }
    });
  }
  let res;
  try {
    res = await requestJson(`/api/rooms/${encodeURIComponent(clean)}/guest-session`, {
      method: 'POST',
      body: {}
    });
  } catch {
    return parseGuestSessionResponse({ networkError: true });
  }
  const parsed = parseGuestSessionResponse({
    status: res.status,
    ok: res.ok,
    data: res.data
  });
  if (parsed.outcome === 'guest_readonly' && !parsed.roomToken) {
    parsed.roomToken = clean;
  }
  return parsed;
}

function attachInviteFields(payload, roomUrlOrToken) {
  const raw = String(roomUrlOrToken || '').trim();
  if (!raw) return payload;
  const tok = extractRoomTokenFromInput(raw);
  if (isFullRoomUrl(raw)) {
    payload.room_url = raw;
  }
  if (tok) {
    payload.room_token = tok;
    payload.current_room_token = tok;
  } else if (!isFullRoomUrl(raw)) {
    payload.room_url = raw;
  }
  return payload;
}

export async function fetchSessionState() {
  // Check admin and user sessions concurrently to eliminate extra serial RTT for regular users
  const [adminRes, userRes] = await Promise.all([
    requestJson('/api/admin/me').catch(() => ({ status: 0, ok: false, data: null })),
    requestJson('/api/users/me').catch(() => ({ status: 0, ok: false, data: null }))
  ]);

  if (adminRes.ok && adminRes.data && adminRes.data.authenticated) {
    return {
      authenticated: true,
      networkError: false,
      isAdmin: true,
      needNickname: false,
      staffName: adminRes.data.staff_name || '小旭',
      workerId: adminRes.data.worker_id || '',
      botNickname: adminRes.data.bot_nickname || '',
      teamsConnected: Boolean(adminRes.data.teams_connected),
      userId: '',
      phoneMasked: '',
      emailMasked: '',
      nickname: '',
      rooms: []
    };
  }

  if (userRes.ok && userRes.data && userRes.data.authenticated) {
    const u = userRes.data.user || {};
    return {
      authenticated: true,
      networkError: false,
      isAdmin: false,
      needNickname: Boolean(userRes.data.need_nickname),
      staffName: '',
      workerId: '',
      botNickname: '',
      teamsConnected: false,
      userId: u.user_id || '',
      phoneMasked: u.phone_masked || '',
      emailMasked: u.email_masked || '',
      nickname: u.nickname || '',
      rooms: Array.isArray(userRes.data.rooms) ? userRes.data.rooms : []
    };
  }

  return {
    authenticated: false,
    networkError: adminRes.status === 0 && userRes.status === 0,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
    emailMasked: '',
    nickname: '',
    rooms: []
  };
}

export async function sendSmsCode({ phone, roomUrlOrToken = '' }) {
  const payload = attachInviteFields({ phone: String(phone || '').trim() }, roomUrlOrToken);
  const res = await requestJson('/api/users/sms/send', { method: 'POST', body: payload });
  const d = res.data || {};
  return {
    httpStatus: res.status,
    ok: Boolean(res.ok && d.ok !== false),
    cooldownSeconds: Number(d.cooldown_seconds || 0),
    expiresIn: Number(d.expires_in || 300),
    retryAfter: Number(d.retry_after || 0),
    phoneMasked: String(d.phone_masked || ''),
    code: String(d.code || ''),
    reason: String(d.reason || ''),
    error: String(d.error || d.message || (res.ok ? '' : `发送验证码失败 (HTTP ${res.status})`))
  };
}

export async function loginWithSms({ phone, code, roomUrlOrToken = '' }) {
  const payload = attachInviteFields(
    {
      phone: String(phone || '').trim(),
      code: String(code || '').trim(),
      local_tokens: []
    },
    roomUrlOrToken
  );
  const res = await requestJson('/api/users/sms/login', { method: 'POST', body: payload });
  const d = res.data || {};
  const ok = Boolean(res.ok && d.ok !== false);
  const isAdmin = String(d.role || '').toLowerCase() === 'admin';
  const u = d.user || {};
  return {
    httpStatus: res.status,
    ok,
    role: d.role || 'user',
    isAdmin,
    needNickname: !isAdmin && Boolean(d.need_nickname),
    staffName: d.staff_name || '',
    phoneMasked: u.phone_masked || d.phone_masked || '',
    emailMasked: u.email_masked || d.email_masked || '',
    code: String(d.code || ''),
    reason: String(d.reason || ''),
    retryAfter: Number(d.retry_after || 0),
    user: u,
    rooms: Array.isArray(d.rooms) ? d.rooms : [],
    error: String(d.error || d.message || (ok ? '' : `登录失败 (HTTP ${res.status})`))
  };
}

export async function sendEmailCode({ email, roomUrlOrToken = '' }) {
  const payload = attachInviteFields(
    {
      email: normalizeEmailInput(email),
      local_tokens: []
    },
    roomUrlOrToken
  );
  const res = await requestJson('/api/users/email/send', { method: 'POST', body: payload });
  const d = res.data || {};
  const ok = Boolean(res.ok && d.ok !== false);
  return {
    httpStatus: res.status,
    ok,
    cooldownSeconds: Number(d.cooldown_seconds || 0),
    expiresIn: Number(d.expires_in || 300),
    retryAfter: Number(d.retry_after || 0),
    emailMasked: String(d.email_masked || ''),
    code: String(d.code || ''),
    reason: String(d.reason || ''),
    error: String(d.error || d.message || (ok ? '' : `发送验证码失败 (HTTP ${res.status})`))
  };
}

export async function loginWithEmail({ email, code, nickname = '', roomUrlOrToken = '' }) {
  const cleanNickname = String(nickname || '').trim();
  const basePayload = {
    email: normalizeEmailInput(email),
    code: String(code || '').trim(),
    local_tokens: []
  };
  if (cleanNickname) {
    basePayload.nickname = cleanNickname;
  }
  const payload = attachInviteFields(basePayload, roomUrlOrToken);
  const res = await requestJson('/api/users/email/login', { method: 'POST', body: payload });
  const d = res.data || {};
  const ok = Boolean(res.ok && d.ok !== false);
  const isAdmin = String(d.role || '').toLowerCase() === 'admin';
  const u = d.user || {};
  return {
    httpStatus: res.status,
    ok,
    role: d.role || 'user',
    isAdmin,
    needNickname: !isAdmin && Boolean(d.need_nickname),
    staffName: d.staff_name || '',
    phoneMasked: u.phone_masked || d.phone_masked || '',
    emailMasked: u.email_masked || d.email_masked || '',
    code: String(d.code || ''),
    reason: String(d.reason || ''),
    retryAfter: Number(d.retry_after || 0),
    user: u,
    rooms: Array.isArray(d.rooms) ? d.rooms : [],
    error: String(d.error || d.message || (ok ? '' : `登录失败 (HTTP ${res.status})`))
  };
}

export async function updateUserNickname(nickname) {
  const clean = String(nickname || '').trim();
  const res = await requestJson('/api/users/nickname', {
    method: 'POST',
    body: { nickname: clean }
  });
  const d = res.data || {};
  const ok = Boolean(res.ok && d.ok !== false);
  return {
    httpStatus: res.status,
    ok,
    needNickname: Boolean(d.need_nickname),
    nickname: String(d.user?.nickname || d.nickname || (ok ? clean : '')),
    user: d.user || null,
    error: String(d.error || d.message || (ok ? '' : `保存昵称失败 (HTTP ${res.status})`))
  };
}

export async function logoutSession(isAdmin) {
  const path = isAdmin ? '/api/admin/logout' : '/api/users/logout';
  try {
    await requestJson(path, { method: 'POST', body: {} });
  } catch {}
}

export async function createQrLogin(clientTypeOrOpts = 'web', roomTokenArg = '') {
  let clientType = 'web';
  let roomToken = '';
  if (clientTypeOrOpts && typeof clientTypeOrOpts === 'object') {
    clientType = clientTypeOrOpts.clientType || 'web';
    roomToken = String(clientTypeOrOpts.roomToken || '').trim();
  } else {
    clientType = clientTypeOrOpts || 'web';
    roomToken = String(roomTokenArg || '').trim();
  }
  const isDesktop = typeof window !== 'undefined' && Boolean(window.jianqiaoDesktop);
  const body = {
    client_type: isDesktop ? 'desktop' : clientType,
    device_name: isDesktop ? '舰桥桌面端' : '舰桥网页端'
  };
  if (roomToken) {
    body.room_token = roomToken;
  }
  const res = await requestJson('/api/auth/qr/create', {
    method: 'POST',
    body
  });
  const d = res.data || {};
  return {
    ok: Boolean(res.ok && d.ok !== false && d.qr_id),
    qrId: String(d.qr_id || ''),
    pollSecret: String(d.poll_secret || ''),
    qrImageUrl:
      d.qr_image_url ||
      (d.qr_id
        ? `/api/auth/qr/image?qr_id=${encodeURIComponent(d.qr_id)}&poll_secret=${encodeURIComponent(d.poll_secret || '')}`
        : ''),
    expiresIn: Number(d.expires_in || 180),
    error: String(d.error || d.message || '获取登录二维码失败')
  };
}

export async function pollQrLoginStatus(qrId, pollSecret) {
  const url = `/api/auth/qr/status?qr_id=${encodeURIComponent(qrId)}&poll_secret=${encodeURIComponent(pollSecret)}`;
  const res = await requestJson(url);
  const d = res.data || {};
  return {
    ok: Boolean(res.ok && d.ok !== false),
    status: String(d.status || 'expired'),
    expiresIn: Number(d.expires_in || 0),
    role: d.role || '',
    displayName: d.display_name || '',
    staffName: d.staff_name || '',
    user: d.user || null,
    rooms: Array.isArray(d.rooms) ? d.rooms : []
  };
}

export async function fetchRooms(isAdmin) {
  if (isAdmin) {
    const res = await requestJson('/api/admin/rooms?include_archived=0');
    if (res.status === 401 || !res.ok) throw buildHttpError(res, '获取会话列表失败');
    return Array.isArray(res.data?.rooms) ? res.data.rooms : [];
  }
  const res = await requestJson('/api/users/me');
  if (res.status === 401 || (res.ok && res.data && !res.data.authenticated)) {
    throw buildHttpError({ status: 401, data: res.data }, '获取会话列表失败');
  }
  if (!res.ok) throw buildHttpError(res, '获取会话列表失败');
  return Array.isArray(res.data?.rooms) ? res.data.rooms : [];
}

export async function markRoomRead(isAdmin, roomToken, lastReadMsgId) {
  const path = isAdmin ? '/api/admin/rooms/read' : '/api/users/rooms/read';
  const res = await requestJson(path, {
    method: 'POST',
    body: {
      room_token: roomToken,
      last_read_msg_id: Number(lastReadMsgId || 0)
    }
  });
  return res.data || { ok: res.ok };
}

export async function removeUserRoom(roomToken) {
  const res = await requestJson(`/api/users/rooms/${encodeURIComponent(roomToken)}`, {
    method: 'DELETE'
  });
  return Boolean(res.ok && res.data?.ok !== false);
}

export async function fetchRoomDetail(roomToken) {
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}`);
  if (res.status === 401 || !res.ok) throw buildHttpError(res, '获取房间信息失败');
  return res.data || {};
}

export async function fetchRoomMembers(roomToken) {
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/members`);
  if (res.status === 401 || !res.ok) {
    throw buildHttpError(res, '获取聊天室成员信息失败');
  }
  return normalizeRoomMembersPayload(res.data);
}

export const ROOM_MESSAGE_PAGE_SIZE = 30;

export async function fetchRoomMessages(
  roomToken,
  { limit = ROOM_MESSAGE_PAGE_SIZE, beforeId = 0, afterId = 0 } = {}
) {
  const safeLimit = Math.max(1, Number(limit) || ROOM_MESSAGE_PAGE_SIZE);
  const params = new URLSearchParams({ limit: String(safeLimit) });
  if (beforeId > 0) params.set('before_id', String(beforeId));
  if (afterId > 0) params.set('after_id', String(afterId));
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/messages?${params.toString()}`);
  if (res.status === 401 || !res.ok) throw buildHttpError(res, '加载消息失败');
  const messages = Array.isArray(res.data?.messages) ? res.data.messages : [];
  const hasMore =
    typeof res.data?.has_more === 'boolean' ? res.data.has_more : messages.length >= safeLimit;
  return {
    messages,
    hasMore
  };
}

function shouldAttachAdminOnlyVisibility(visibility, isAdmin, allowAdminOnly) {
  const canUseAdminOnly = allowAdminOnly !== undefined ? Boolean(allowAdminOnly) : Boolean(isAdmin);
  return canUseAdminOnly && String(visibility || '').trim().toLowerCase() === 'admin_only';
}

export async function sendTextMessage(
  roomToken,
  { content, isAdmin = false, allowAdminOnly, replyToId = 0, senderName = '', visibility = 'public' }
) {
  const payload = {
    content: String(content || ''),
    as_staff: Boolean(isAdmin)
  };
  if (replyToId > 0) payload.reply_to_id = replyToId;
  if (senderName) payload.sender_name = senderName;
  if (shouldAttachAdminOnlyVisibility(visibility, isAdmin, allowAdminOnly)) {
    payload.visibility = 'admin_only';
  }
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/messages`, {
    method: 'POST',
    body: payload
  });
  if (res.status === 401 || !res.ok) throw buildHttpError(res, '发送消息失败');
  return res.data?.message || res.data;
}

export async function deleteRoomMessage(roomToken, messageId) {
  const res = await requestJson(
    `/api/rooms/${encodeURIComponent(roomToken)}/messages/${encodeURIComponent(String(messageId))}`,
    {
      method: 'DELETE'
    }
  );
  if (res.status === 401 || !res.ok) {
    throw buildHttpError(res, '删除消息失败');
  }
  return res.data || { ok: true, room_token: roomToken, message_id: Number(messageId) };
}

export async function fetchUploadCapabilities() {
  try {
    const res = await requestJson('/health');
    if (res.ok && res.data && typeof res.data === 'object') {
      const rawMb = Number(res.data.max_upload_mb);
      const maxUploadMb = Number.isFinite(rawMb) && rawMb > 0 ? rawMb : DEFAULT_MAX_UPLOAD_MB;
      const directUpload = res.data.direct_upload === true;
      return { maxUploadMb, directUpload };
    }
  } catch {}
  return { maxUploadMb: DEFAULT_MAX_UPLOAD_MB, directUpload: false };
}

export async function fetchUploadLimitMb() {
  const caps = await fetchUploadCapabilities();
  return caps.maxUploadMb;
}

function createAbortError() {
  return Object.assign(new Error('已取消上传'), { aborted: true });
}

function isAbortLikeError(err, signal) {
  return Boolean(err?.aborted || err?.name === 'AbortError' || signal?.aborted);
}

function uploadAttachmentMultipart(
  roomToken,
  file,
  {
    caption = '',
    isAdmin = false,
    allowAdminOnly,
    replyToId = 0,
    visibility = 'public',
    maxBytes = DEFAULT_MAX_UPLOAD_BYTES,
    onProgress = null,
    signal = null,
    timeoutMs = UPLOAD_TIMEOUT_MS
  } = {}
) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(createAbortError());
      return;
    }

    const fd = new FormData();
    fd.append('file', file);
    if (caption) fd.append('content', caption);
    fd.append('as_staff', isAdmin ? '1' : '0');
    if (replyToId > 0) fd.append('reply_to_id', String(replyToId));
    if (shouldAttachAdminOnlyVisibility(visibility, isAdmin, allowAdminOnly)) {
      fd.append('visibility', 'admin_only');
    }

    const xhr = new XMLHttpRequest();
    const url = `/api/rooms/${encodeURIComponent(roomToken)}/messages`;
    let settled = false;

    const cleanup = () => {
      if (signal) {
        signal.removeEventListener('abort', handleAbort);
      }
    };

    const fail = (err) => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(err);
    };

    const succeed = (val) => {
      if (settled) return;
      settled = true;
      cleanup();
      resolve(val);
    };

    const handleAbort = () => {
      try {
        xhr.abort();
      } catch {}
      fail(createAbortError());
    };

    if (signal) {
      signal.addEventListener('abort', handleAbort, { once: true });
    }

    xhr.open('POST', url, true);
    xhr.withCredentials = true;
    xhr.setRequestHeader(CLIENT_TYPE_HEADER, detectClientType());
    xhr.timeout = Math.max(30000, Number(timeoutMs) || UPLOAD_TIMEOUT_MS);

    if (xhr.upload) {
      xhr.upload.onprogress = (ev) => {
        if (settled) return;
        const total = ev?.lengthComputable ? ev.total : 0;
        const loaded = Number(ev?.loaded) || 0;
        onProgress?.(computeUploadProgress(loaded, total, 'uploading'));
      };
      xhr.upload.onload = () => {
        if (settled) return;
        const fileSize = Math.max(0, Number(file?.size) || 0);
        onProgress?.(computeUploadProgress(fileSize, fileSize, 'processing'));
      };
    }

    xhr.onload = () => {
      let data = null;
      try {
        data = xhr.responseText ? JSON.parse(xhr.responseText) : null;
      } catch {
        data = null;
      }
      const status = Number(xhr.status) || 0;
      const code = String(data?.code || '').trim().toUpperCase();
      if (status === 401) {
        fail(buildHttpError({ status: 401, data }, '登录状态已过期'));
        return;
      }
      if (status < 200 || status >= 300) {
        const message = buildUploadErrorMessage({
          status,
          serverError: data?.error || data?.message || '',
          file,
          maxBytes
        });
        fail(Object.assign(new Error(message), { status, code }));
        return;
      }
      succeed(data?.message || data);
    };

    xhr.onerror = () => {
      fail(Object.assign(new Error('网络中断，请检查网络后重试'), { status: 0 }));
    };

    xhr.ontimeout = () => {
      fail(Object.assign(new Error('上传超时，请检查网络后重试'), { status: 0, timeout: true }));
    };

    xhr.onabort = () => {
      fail(createAbortError());
    };

    try {
      xhr.send(fd);
    } catch (err) {
      fail(Object.assign(new Error(err?.message || '上传附件失败，请检查网络后重试'), { status: 0 }));
    }
  });
}

async function requestPresignedUpload(roomToken, file, { maxBytes = DEFAULT_MAX_UPLOAD_BYTES, signal = null } = {}) {
  if (signal?.aborted) {
    throw createAbortError();
  }
  let res;
  try {
    res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/uploads/presign`, {
      method: 'POST',
      signal: signal || undefined,
      body: {
        file_name: String(file?.name || 'file'),
        content_type: normalizeUploadContentType(file),
        size_bytes: Math.max(0, Number(file?.size) || 0)
      }
    });
  } catch (err) {
    if (isAbortLikeError(err, signal)) {
      throw createAbortError();
    }
    throw Object.assign(new Error('申请上传地址失败，请检查网络后重试'), { status: 0 });
  }

  if (res.status === 401) {
    throw buildHttpError(res, '登录状态已过期');
  }
  if (res.status === 413) {
    const message = buildUploadErrorMessage({
      status: 413,
      serverError: res.data?.error || res.data?.message || '',
      file,
      maxBytes
    });
    throw Object.assign(new Error(message), { status: 413, code: String(res.data?.code || '').trim().toUpperCase() });
  }
  if (res.status === 501 || res.status === 404) {
    return { fallbackToMultipart: true };
  }
  if (!res.ok) {
    const message = buildUploadErrorMessage({
      status: res.status,
      serverError: res.data?.error || res.data?.message || '',
      file,
      maxBytes
    });
    throw Object.assign(new Error(message), {
      status: res.status,
      code: String(res.data?.code || '').trim().toUpperCase()
    });
  }

  const uploadId = String(res.data?.upload_id || '').trim();
  const uploadUrl = String(res.data?.upload_url || '').trim();
  const method = String(res.data?.method || 'PUT').trim().toUpperCase();
  const headers = res.data?.headers && typeof res.data.headers === 'object' ? res.data.headers : {};

  if (!uploadId || method !== 'PUT' || !isSafePresignedUploadUrl(uploadUrl)) {
    throw Object.assign(new Error('直传地址安全校验失败，请稍后重试'), {
      status: 0,
      unsafeUploadUrl: true
    });
  }

  return {
    fallbackToMultipart: false,
    uploadId,
    uploadUrl,
    method,
    headers
  };
}

function putFileToPresignedUrl(
  file,
  { uploadUrl, method = 'PUT', headers = {}, onProgress = null, signal = null, timeoutMs = UPLOAD_TIMEOUT_MS } = {}
) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(createAbortError());
      return;
    }
    if (!isSafePresignedUploadUrl(uploadUrl)) {
      reject(Object.assign(new Error('直传地址安全校验失败，请稍后重试'), { status: 0, unsafeUploadUrl: true }));
      return;
    }

    const xhr = new XMLHttpRequest();
    let settled = false;

    const cleanup = () => {
      if (signal) {
        signal.removeEventListener('abort', handleAbort);
      }
    };

    const fail = (err) => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(err);
    };

    const succeed = () => {
      if (settled) return;
      settled = true;
      cleanup();
      resolve();
    };

    const handleAbort = () => {
      try {
        xhr.abort();
      } catch {}
      fail(createAbortError());
    };

    if (signal) {
      signal.addEventListener('abort', handleAbort, { once: true });
    }

    xhr.open(method, uploadUrl, true);
    xhr.withCredentials = false;
    xhr.timeout = Math.max(30000, Number(timeoutMs) || UPLOAD_TIMEOUT_MS);

    for (const [k, v] of Object.entries(headers || {})) {
      if (k && v !== undefined && v !== null) {
        xhr.setRequestHeader(k, String(v));
      }
    }

    if (xhr.upload) {
      xhr.upload.onprogress = (ev) => {
        if (settled) return;
        const total = ev?.lengthComputable ? ev.total : 0;
        const loaded = Number(ev?.loaded) || 0;
        onProgress?.(computeUploadProgress(loaded, total, 'uploading'));
      };
      xhr.upload.onload = () => {
        if (settled) return;
        const fileSize = Math.max(0, Number(file?.size) || 0);
        onProgress?.(computeUploadProgress(fileSize, fileSize, 'processing'));
      };
    }

    xhr.onload = () => {
      const status = Number(xhr.status) || 0;
      if (status >= 200 && status < 300) {
        const fileSize = Math.max(0, Number(file?.size) || 0);
        onProgress?.(computeUploadProgress(fileSize, fileSize, 'processing'));
        succeed();
        return;
      }
      const msg =
        status === 403
          ? '云端直传签名校验失败或已过期，请点击重试'
          : `云端直传失败（HTTP ${status}），请点击重试`;
      fail(Object.assign(new Error(msg), { status }));
    };

    xhr.onerror = () => {
      fail(Object.assign(new Error('云端直传网络中断，请检查网络后重试'), { status: 0 }));
    };

    xhr.ontimeout = () => {
      fail(Object.assign(new Error('上传超时，请检查网络后重试'), { status: 0, timeout: true }));
    };

    xhr.onabort = () => {
      fail(createAbortError());
    };

    try {
      xhr.send(file);
    } catch (err) {
      fail(Object.assign(new Error(err?.message || '云端直传失败，请点击重试'), { status: 0 }));
    }
  });
}

async function commitPresignedUploadMessage(
  roomToken,
  { uploadId, caption = '', isAdmin = false, allowAdminOnly, replyToId = 0, visibility = 'public', signal = null } = {}
) {
  if (signal?.aborted) {
    throw createAbortError();
  }
  const payload = {
    content: String(caption || ''),
    as_staff: Boolean(isAdmin),
    upload_id: uploadId
  };
  if (replyToId > 0) {
    payload.reply_to_id = replyToId;
  }
  if (shouldAttachAdminOnlyVisibility(visibility, isAdmin, allowAdminOnly)) {
    payload.visibility = 'admin_only';
  }

  let res;
  try {
    res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/messages`, {
      method: 'POST',
      signal: signal || undefined,
      body: payload
    });
  } catch (err) {
    if (isAbortLikeError(err, signal)) {
      throw createAbortError();
    }
    throw Object.assign(new Error('确认发送附件失败，请点击重试'), { status: 0 });
  }

  if (res.status === 401) {
    throw buildHttpError(res, '登录状态已过期');
  }
  if (!res.ok) {
    throw buildHttpError(res, '确认发送附件失败，请点击重试');
  }
  return res.data?.message || res.data;
}

export async function uploadAttachmentMessage(
  roomToken,
  file,
  {
    caption = '',
    isAdmin = false,
    allowAdminOnly,
    replyToId = 0,
    visibility = 'public',
    maxBytes = DEFAULT_MAX_UPLOAD_BYTES,
    directUpload = false,
    onProgress = null,
    signal = null,
    timeoutMs = UPLOAD_TIMEOUT_MS
  } = {}
) {
  if (directUpload === true) {
    const presign = await requestPresignedUpload(roomToken, file, { maxBytes, signal });
    if (presign.fallbackToMultipart) {
      return uploadAttachmentMultipart(roomToken, file, {
        caption,
        isAdmin,
        allowAdminOnly,
        replyToId,
        visibility,
        maxBytes,
        onProgress,
        signal,
        timeoutMs
      });
    }

    await putFileToPresignedUrl(file, {
      uploadUrl: presign.uploadUrl,
      method: presign.method,
      headers: presign.headers,
      onProgress,
      signal,
      timeoutMs
    });

    const fileSize = Math.max(0, Number(file?.size) || 0);
    onProgress?.(computeUploadProgress(fileSize, fileSize, 'processing'));

    return commitPresignedUploadMessage(roomToken, {
      uploadId: presign.uploadId,
      caption,
      isAdmin,
      allowAdminOnly,
      replyToId,
      visibility,
      signal
    });
  }

  return uploadAttachmentMultipart(roomToken, file, {
    caption,
    isAdmin,
    allowAdminOnly,
    replyToId,
    visibility,
    maxBytes,
    onProgress,
    signal,
    timeoutMs
  });
}

export function buildAttachmentUrl(roomToken, attachmentId, download = false) {
  if (!roomToken || !attachmentId) return '';
  const base = `/api/rooms/${encodeURIComponent(roomToken)}/attachments/${encodeURIComponent(attachmentId)}`;
  return download ? `${base}?download=1` : base;
}
