import { extractRoomTokenFromInput, isFullRoomUrl } from '../utils/onboarding.js';
import { normalizeRoomMembersPayload } from '../utils/members.js';
import {
  DEFAULT_MAX_UPLOAD_BYTES,
  DEFAULT_MAX_UPLOAD_MB,
  UPLOAD_TIMEOUT_MS,
  buildUploadErrorMessage,
  computeUploadProgress
} from '../utils/upload.js';

async function requestJson(url, options = {}) {
  const headers = {
    Accept: 'application/json',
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
      isAdmin: true,
      needNickname: false,
      staffName: adminRes.data.staff_name || '小旭',
      workerId: adminRes.data.worker_id || '',
      botNickname: adminRes.data.bot_nickname || '',
      teamsConnected: Boolean(adminRes.data.teams_connected),
      userId: '',
      phoneMasked: '',
      nickname: '',
      rooms: []
    };
  }

  if (userRes.ok && userRes.data && userRes.data.authenticated) {
    const u = userRes.data.user || {};
    return {
      authenticated: true,
      isAdmin: false,
      needNickname: Boolean(userRes.data.need_nickname),
      staffName: '',
      workerId: '',
      botNickname: '',
      teamsConnected: false,
      userId: u.user_id || '',
      phoneMasked: u.phone_masked || '',
      nickname: u.nickname || '',
      rooms: Array.isArray(userRes.data.rooms) ? userRes.data.rooms : []
    };
  }

  return {
    authenticated: false,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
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

export async function createQrLogin(clientType = 'web') {
  const isDesktop = typeof window !== 'undefined' && Boolean(window.jianqiaoDesktop);
  const res = await requestJson('/api/auth/qr/create', {
    method: 'POST',
    body: {
      client_type: isDesktop ? 'desktop' : clientType,
      device_name: isDesktop ? '舰桥桌面端' : '舰桥网页端'
    }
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
    if (res.status === 401) throw Object.assign(new Error('登录状态已过期'), { status: 401 });
    if (!res.ok) throw new Error(res.data?.error || '获取会话列表失败');
    return Array.isArray(res.data?.rooms) ? res.data.rooms : [];
  }
  const res = await requestJson('/api/users/me');
  if (res.status === 401 || (res.ok && res.data && !res.data.authenticated)) {
    throw Object.assign(new Error('登录状态已过期'), { status: 401 });
  }
  if (!res.ok) throw new Error(res.data?.error || '获取会话列表失败');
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
  if (res.status === 401) throw Object.assign(new Error('登录状态已过期'), { status: 401 });
  if (!res.ok) throw new Error(res.data?.error || '获取房间信息失败');
  return res.data || {};
}

export async function fetchRoomMembers(roomToken) {
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/members`);
  if (res.status === 401) throw Object.assign(new Error('登录状态已过期'), { status: 401 });
  if (!res.ok) {
    throw Object.assign(new Error(res.data?.error || '获取聊天室成员信息失败'), {
      status: res.status
    });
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
  if (res.status === 401) throw Object.assign(new Error('登录状态已过期'), { status: 401 });
  if (!res.ok) throw new Error(res.data?.error || '加载消息失败');
  const messages = Array.isArray(res.data?.messages) ? res.data.messages : [];
  const hasMore =
    typeof res.data?.has_more === 'boolean' ? res.data.has_more : messages.length >= safeLimit;
  return {
    messages,
    hasMore
  };
}

export async function sendTextMessage(roomToken, { content, isAdmin = false, replyToId = 0, senderName = '' }) {
  const payload = {
    content: String(content || ''),
    as_staff: Boolean(isAdmin)
  };
  if (replyToId > 0) payload.reply_to_id = replyToId;
  if (senderName) payload.sender_name = senderName;
  const res = await requestJson(`/api/rooms/${encodeURIComponent(roomToken)}/messages`, {
    method: 'POST',
    body: payload
  });
  if (res.status === 401) throw Object.assign(new Error('登录状态已过期'), { status: 401 });
  if (!res.ok) throw new Error(res.data?.error || '发送消息失败');
  return res.data?.message || res.data;
}

export async function fetchUploadLimitMb() {
  try {
    const res = await requestJson('/health');
    const rawMb = Number(res.ok ? res.data?.max_upload_mb : NaN);
    if (Number.isFinite(rawMb) && rawMb > 0) {
      return rawMb;
    }
  } catch {}
  return DEFAULT_MAX_UPLOAD_MB;
}

export function uploadAttachmentMessage(
  roomToken,
  file,
  {
    caption = '',
    isAdmin = false,
    replyToId = 0,
    maxBytes = DEFAULT_MAX_UPLOAD_BYTES,
    onProgress = null,
    signal = null,
    timeoutMs = UPLOAD_TIMEOUT_MS
  } = {}
) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(Object.assign(new Error('已取消上传'), { aborted: true }));
      return;
    }

    const fd = new FormData();
    fd.append('file', file);
    if (caption) fd.append('content', caption);
    fd.append('as_staff', isAdmin ? '1' : '0');
    if (replyToId > 0) fd.append('reply_to_id', String(replyToId));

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
      fail(Object.assign(new Error('已取消上传'), { aborted: true }));
    };

    if (signal) {
      signal.addEventListener('abort', handleAbort, { once: true });
    }

    xhr.open('POST', url, true);
    xhr.withCredentials = true;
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
      if (status === 401) {
        fail(Object.assign(new Error('登录状态已过期'), { status: 401 }));
        return;
      }
      if (status < 200 || status >= 300) {
        const message = buildUploadErrorMessage({
          status,
          serverError: data?.error || data?.message || '',
          file,
          maxBytes
        });
        fail(Object.assign(new Error(message), { status }));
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
      fail(Object.assign(new Error('已取消上传'), { aborted: true }));
    };

    try {
      xhr.send(fd);
    } catch (err) {
      fail(Object.assign(new Error(err?.message || '上传附件失败，请检查网络后重试'), { status: 0 }));
    }
  });
}

export function buildAttachmentUrl(roomToken, attachmentId, download = false) {
  if (!roomToken || !attachmentId) return '';
  const base = `/api/rooms/${encodeURIComponent(roomToken)}/attachments/${encodeURIComponent(attachmentId)}`;
  return download ? `${base}?download=1` : base;
}
