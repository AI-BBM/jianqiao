'use strict';

function toUint8Array(buf) {
  if (!buf) return new Uint8Array(0);
  if (Buffer.isBuffer(buf)) {
    return new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength);
  }
  if (buf instanceof Uint8Array) {
    return buf;
  }
  if (ArrayBuffer.isView(buf)) {
    return new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength);
  }
  if (buf instanceof ArrayBuffer) {
    return new Uint8Array(buf);
  }
  return new Uint8Array(0);
}

async function verifyClipboardContainsPng(clipboard) {
  const hasPng = await clipboard.has('image/png');
  if (!hasPng) {
    return { ok: false, error: 'clipboard-verify-missing-png' };
  }
  const items = await clipboard.read();
  if (!Array.isArray(items) || items.length === 0) {
    return { ok: false, error: 'clipboard-verify-empty-items' };
  }
  for (const item of items) {
    if (!item || !Array.isArray(item.types) || !item.types.includes('image/png')) continue;
    if (typeof item.getType !== 'function') continue;
    const blob = await item.getType('image/png');
    if (blob && Number(blob.size) > 0) {
      return { ok: true, size: Number(blob.size) };
    }
  }
  return { ok: false, error: 'clipboard-verify-empty-blob' };
}

/**
 * Write a PNG buffer to the system clipboard using Electron 45's async ClipboardItem API
 * with incremental backoff retry and mandatory read-back verification.
 * NEVER falls back to fake success when clipboard APIs are missing or verification fails.
 */
async function writePngToClipboardWithRetry({
  clipboard,
  ClipboardItem,
  pngBuffer,
  maxAttempts = 5,
  retryDelayMs = 50
}) {
  const bytes = toUint8Array(pngBuffer);
  if (!bytes.byteLength) {
    return { ok: false, error: 'empty-image', attempts: 0 };
  }
  if (
    !clipboard ||
    typeof clipboard.write !== 'function' ||
    typeof clipboard.has !== 'function' ||
    typeof clipboard.read !== 'function' ||
    typeof ClipboardItem !== 'function'
  ) {
    return { ok: false, error: 'clipboard-api-unavailable', attempts: 0 };
  }

  const attempts = Math.max(1, Number(maxAttempts) || 5);
  const baseDelay = retryDelayMs === 0 ? 0 : Math.max(0, Number(retryDelayMs) || 50);
  let lastError = 'clipboard-write-failed';

  for (let i = 0; i < attempts; i += 1) {
    try {
      const pngBlob = new Blob([bytes], { type: 'image/png' });
      const item = new ClipboardItem({ 'image/png': pngBlob });
      await clipboard.write([item]);
      const verified = await verifyClipboardContainsPng(clipboard);
      if (verified.ok) {
        return { ok: true, attempts: i + 1, verifiedBytes: verified.size };
      }
      lastError = verified.error || 'clipboard-verify-failed';
    } catch (err) {
      lastError = err && err.message ? err.message : String(err);
    }

    if (i < attempts - 1 && baseDelay > 0) {
      const waitMs = baseDelay * (i + 1); // Incremental backoff: 50, 100, 150, 200ms by default
      await new Promise((resolve) => setTimeout(resolve, waitMs));
    }
  }

  return { ok: false, error: lastError, attempts };
}

/**
 * Read an image from the system clipboard using Electron 45's async clipboard.read() API,
 * validating via nativeImage.createFromBuffer and returning a PNG DataURL + dimensions.
 */
async function readClipboardImageDataUrl({ clipboard, nativeImage }) {
  if (
    !clipboard ||
    typeof clipboard.read !== 'function' ||
    !nativeImage ||
    typeof nativeImage.createFromBuffer !== 'function'
  ) {
    return { ok: false, error: 'clipboard-api-unavailable' };
  }

  try {
    const items = await clipboard.read();
    if (!Array.isArray(items) || items.length === 0) {
      return { ok: false };
    }

    for (const item of items) {
      const types = item && Array.isArray(item.types) ? item.types : [];
      const preferredMime =
        types.find((t) => String(t || '').toLowerCase() === 'image/png') ||
        types.find((t) => String(t || '').toLowerCase().startsWith('image/'));
      if (!preferredMime || typeof item.getType !== 'function') continue;

      const blob = await item.getType(preferredMime);
      if (!blob || typeof blob.arrayBuffer !== 'function') continue;

      const ab = await blob.arrayBuffer();
      const buf = Buffer.from(ab);
      if (!buf.length) continue;

      const img = nativeImage.createFromBuffer(buf);
      if (!img || typeof img.isEmpty !== 'function' || img.isEmpty()) continue;

      const size = typeof img.getSize === 'function' ? img.getSize() : { width: 0, height: 0 };
      const dataUrl =
        typeof img.toDataURL === 'function'
          ? img.toDataURL()
          : `data:${preferredMime};base64,${buf.toString('base64')}`;
      return {
        ok: true,
        dataUrl,
        width: Number(size && size.width ? size.width : 0),
        height: Number(size && size.height ? size.height : 0)
      };
    }

    return { ok: false };
  } catch (err) {
    return { ok: false, error: err && err.message ? err.message : String(err) };
  }
}

module.exports = {
  writePngToClipboardWithRetry,
  readClipboardImageDataUrl
};
