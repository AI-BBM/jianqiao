export const BYTES_PER_MB = 1024 * 1024;
export const DEFAULT_MAX_UPLOAD_MB = 200;
export const DEFAULT_MAX_UPLOAD_BYTES = DEFAULT_MAX_UPLOAD_MB * BYTES_PER_MB;

export function formatUploadSizeMb(bytes) {
  const num = Number(bytes);
  if (!Number.isFinite(num) || num <= 0) return '0.0';
  const mb = num / BYTES_PER_MB;
  if (mb < 0.1) {
    return mb.toFixed(2);
  }
  return mb.toFixed(1);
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
