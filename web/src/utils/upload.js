export const BYTES_PER_MB = 1024 * 1024;
export const DEFAULT_MAX_UPLOAD_MB = 200;
export const DEFAULT_MAX_UPLOAD_BYTES = DEFAULT_MAX_UPLOAD_MB * BYTES_PER_MB;
export const UPLOAD_TIMEOUT_MS = 10 * 60 * 1000; // 10 minutes for large files on slow networks

export function formatUploadSizeMb(bytes) {
  const num = Number(bytes);
  if (!Number.isFinite(num) || num <= 0) return '0.0';
  const mb = num / BYTES_PER_MB;
  if (mb < 0.1) {
    return mb.toFixed(2);
  }
  return mb.toFixed(1);
}

export function formatFileBytes(bytes) {
  const num = Number(bytes);
  if (!Number.isFinite(num) || num <= 0) return '0 B';
  if (num < 1024) return `${Math.round(num)} B`;
  if (num < BYTES_PER_MB) return `${(num / 1024).toFixed(1)} KB`;
  if (num < 1024 * BYTES_PER_MB) return `${(num / BYTES_PER_MB).toFixed(1)} MB`;
  return `${(num / (1024 * BYTES_PER_MB)).toFixed(2)} GB`;
}

function formatLimitMbLabel(maxBytes) {
  const mb = Number(maxBytes) / BYTES_PER_MB;
  return Number.isInteger(mb) ? String(mb) : mb.toFixed(1);
}

function resolveLimitBytes(maxBytes) {
  const n = Number(maxBytes);
  return Number.isFinite(n) && n > 0 ? n : DEFAULT_MAX_UPLOAD_BYTES;
}

export function validateUploadFileSize(file, { maxBytes = DEFAULT_MAX_UPLOAD_BYTES } = {}) {
  const limitBytes = resolveLimitBytes(maxBytes);
  const fileSize = Number(file?.size || 0);
  if (fileSize > limitBytes) {
    const maxMb = formatLimitMbLabel(limitBytes);
    let fileMb = formatUploadSizeMb(fileSize);
    if (Number(fileMb) <= Number(maxMb)) {
      fileMb = (Math.ceil((fileSize / BYTES_PER_MB) * 10) / 10).toFixed(1);
    }
    return {
      ok: false,
      maxBytes: limitBytes,
      maxMb,
      fileSize,
      fileMb,
      message: `单文件最大支持 ${maxMb} MB，当前文件（${fileMb} MB）超出限制，请压缩或拆分后重试`
    };
  }
  return {
    ok: true,
    maxBytes: limitBytes
  };
}

export function buildUploadErrorMessage({
  status = 0,
  serverError = '',
  file = null,
  maxBytes = DEFAULT_MAX_UPLOAD_BYTES
} = {}) {
  const limitBytes = resolveLimitBytes(maxBytes);
  const maxMb = formatLimitMbLabel(limitBytes);

  if (Number(status) === 413) {
    const fileSize = Number(file?.size || 0);
    if (fileSize > 0) {
      const fileMb = formatUploadSizeMb(fileSize);
      return `单文件最大支持 ${maxMb} MB，当前文件（${fileMb} MB）超出限制，请压缩或拆分后重试`;
    }
    return `单文件最大支持 ${maxMb} MB，当前文件超出限制，请压缩或拆分后重试`;
  }

  const cleanServer = String(serverError || '').trim();
  if (cleanServer) {
    return cleanServer;
  }

  return '上传附件失败，请检查网络后重试';
}

export function computeUploadProgress(loaded, total, phase = 'uploading') {
  const safeLoaded = Math.max(0, Number(loaded) || 0);
  const safeTotal = Math.max(0, Number(total) || 0);

  if (phase === 'processing') {
    return {
      loaded: safeTotal > 0 ? safeTotal : safeLoaded,
      total: safeTotal,
      percent: 99,
      indeterminate: false,
      phase: 'processing'
    };
  }

  if (safeTotal <= 0) {
    return {
      loaded: safeLoaded,
      total: 0,
      percent: 0,
      indeterminate: true,
      phase: 'uploading'
    };
  }

  if (safeLoaded >= safeTotal) {
    return {
      loaded: safeTotal,
      total: safeTotal,
      percent: 99,
      indeterminate: false,
      phase: 'processing'
    };
  }

  const percent = Math.min(99, Math.max(0, Math.floor((safeLoaded / safeTotal) * 100)));
  return {
    loaded: safeLoaded,
    total: safeTotal,
    percent,
    indeterminate: false,
    phase: 'uploading'
  };
}

export function formatUploadStatusText(item) {
  if (!item || typeof item !== 'object') return '上传中…';
  if (item.uploadStatus === 'failed') {
    const reason = String(item.uploadError || '').trim() || '请检查网络后重试';
    return `上传失败：${reason}`;
  }
  if (item.uploadPhase === 'processing') {
    return '上传中 99% · 服务端处理中…';
  }
  const total = Math.max(0, Number(item.uploadTotal) || 0);
  if (item.uploadIndeterminate || total <= 0) {
    return '上传中…';
  }
  const pct = Math.min(99, Math.max(0, Math.round(Number(item.uploadPercent) || 0)));
  const loaded = Math.min(total, Math.max(0, Number(item.uploadLoaded) || 0));
  return `上传中 ${pct}% · ${formatFileBytes(loaded)} / ${formatFileBytes(total)}`;
}

export function normalizeUploadContentType(fileOrType) {
  const raw =
    typeof fileOrType === 'string'
      ? fileOrType
      : typeof fileOrType === 'object' && fileOrType !== null
        ? fileOrType.type
        : '';
  const clean = String(raw || '').trim();
  return clean || 'application/octet-stream';
}

export function isSafePresignedUploadUrl(rawUrl) {
  const str = String(rawUrl || '').trim();
  if (!str) return false;
  try {
    const parsed = new URL(str);
    return parsed.protocol === 'https:' && Boolean(parsed.hostname);
  } catch {
    return false;
  }
}

export function isImageUploadFile(file) {
  if (!file) return false;
  const mime = String(file.type || '').toLowerCase();
  if (mime.startsWith('image/')) return true;
  const name = String(file.name || '').toLowerCase();
  return /\.(png|jpe?g|gif|webp|bmp|svg|avif)$/i.test(name);
}

export function createOptimisticUploadMessage({
  clientTempId,
  roomToken,
  file,
  auth = null,
  asStaff = true,
  replyToId = 0,
  visibility = 'public',
  previewUrl = '',
  createdAt = new Date().toISOString()
}) {
  const size = Math.max(0, Number(file?.size) || 0);
  const isStaffSender = Boolean(auth?.isAdmin && asStaff);
  const senderName = auth?.isAdmin
    ? String(auth.staffName || '').trim() || '官方客服'
    : String(auth?.nickname || auth?.phoneMasked || auth?.emailMasked || '').trim() || '我';
  const normalizedVisibility =
    Boolean(auth?.isAdmin) && String(visibility || '').trim().toLowerCase() === 'admin_only'
      ? 'admin_only'
      : 'public';

  return {
    id: 0,
    clientTempId: String(clientTempId || ''),
    room_token: String(roomToken || ''),
    localUpload: true,
    uploadStatus: 'uploading',
    uploadPhase: 'uploading',
    uploadPercent: 0,
    uploadLoaded: 0,
    uploadTotal: size,
    uploadIndeterminate: size <= 0,
    uploadError: '',
    localPreviewUrl: String(previewUrl || ''),
    sender_role: isStaffSender ? 'staff' : 'customer',
    sender_name: senderName,
    sender_id: auth?.isAdmin ? '' : String(auth?.userId || ''),
    content: '',
    visibility: normalizedVisibility,
    attachment_id: '',
    attachment_name: String(file?.name || '附件文件'),
    attachment_mime: String(file?.type || ''),
    attachment_size: size,
    reply_to_id: Number(replyToId) > 0 ? Number(replyToId) : 0,
    created_at: createdAt
  };
}

export function mergeMessagesWithPendingUploads(serverMessages, pendingUploads) {
  const base = Array.isArray(serverMessages) ? serverMessages : [];
  const pending = Array.isArray(pendingUploads) ? pendingUploads : [];
  if (pending.length === 0) return base;

  const existingIds = new Set();
  for (const m of base) {
    if (m && Number(m.id) > 0) {
      existingIds.add(Number(m.id));
    }
  }

  const activePending = pending.filter((p) => {
    if (!p || typeof p !== 'object') return false;
    const resolvedId = Number(p.resolvedServerId || 0);
    if (resolvedId > 0 && existingIds.has(resolvedId)) {
      return false;
    }
    return true;
  });

  if (activePending.length === 0) return base;
  return [...base, ...activePending];
}
