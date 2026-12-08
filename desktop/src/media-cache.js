'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const CACHE_SCHEME = 'jianqiao-cache';
const DEFAULT_MAX_IMAGE_BYTES = 500 * 1024 * 1024; // 500 MB
const DEFAULT_MAX_FILE_BYTES = 1024 * 1024 * 1024; // 1024 MB
const ORPHAN_TMP_MAX_AGE_MS = 5 * 60 * 1000;

const SAFE_ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,255}$/;
const SAFE_EXT_RE = /^\.[a-z0-9]{1,12}$/i;
const WINDOWS_RESERVED_RE = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i;

const MIME_TO_EXT = {
  'image/png': '.png',
  'image/jpeg': '.jpg',
  'image/jpg': '.jpg',
  'image/gif': '.gif',
  'image/webp': '.webp',
  'image/bmp': '.bmp',
  'image/svg+xml': '.svg',
  'image/avif': '.avif',
  'image/heic': '.heic',
  'image/heif': '.heif',
  'application/pdf': '.pdf',
  'application/zip': '.zip',
  'text/plain': '.txt',
  'text/markdown': '.md',
  'application/json': '.json'
};

function isValidCacheId(raw) {
  if (typeof raw !== 'string') return false;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.includes('..') || trimmed.includes('/') || trimmed.includes('\\') || trimmed.includes('\0')) {
    return false;
  }
  return SAFE_ID_RE.test(trimmed);
}

function normalizeMime(contentType) {
  return String(contentType || '').split(';')[0].trim().toLowerCase();
}

function isImageContentType(contentType) {
  const mime = normalizeMime(contentType);
  return mime.startsWith('image/') && mime.length > 'image/'.length;
}

function sanitizeFileName(rawName, fallbackName = 'attachment') {
  const raw = String(rawName || '').trim();
  // Strip any Unix or Windows path segments
  const baseSegment = raw.split(/[\\/]/).pop() || '';
  let cleaned = baseSegment
    .replace(/[\x00-\x1f<>:"/\\|?*]/g, '_')
    .replace(/^\.+/, '')
    .replace(/[. ]+$/, '')
    .trim();

  if (!cleaned) {
    cleaned = String(fallbackName || 'attachment');
  }

  const dotIdx = cleaned.indexOf('.');
  const stem = dotIdx >= 0 ? cleaned.slice(0, dotIdx) : cleaned;
  if (WINDOWS_RESERVED_RE.test(stem)) {
    cleaned = `_${cleaned}`;
  }

  if (cleaned.length > 180) {
    const ext = path.extname(cleaned);
    const safeExt = SAFE_EXT_RE.test(ext) ? ext : '';
    cleaned = `${cleaned.slice(0, 180 - safeExt.length)}${safeExt}`;
  }

  return cleaned;
}

function extractSafeExtension(fileName, contentType) {
  const safeName = sanitizeFileName(fileName || '', '');
  const ext = path.extname(safeName).toLowerCase();
  if (SAFE_EXT_RE.test(ext)) {
    return ext;
  }
  const mime = normalizeMime(contentType);
  if (MIME_TO_EXT[mime]) {
    return MIME_TO_EXT[mime];
  }
  return '.bin';
}

function buildCacheImageUrl(roomToken, attachmentId) {
  if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) return '';
  return `${CACHE_SCHEME}://image/${encodeURIComponent(roomToken.trim())}/${encodeURIComponent(attachmentId.trim())}`;
}

function parseCacheImageUrl(rawUrl) {
  const raw = String(rawUrl || '').trim();
  if (!raw) return null;

  // Reject encoded/raw path traversal or backslashes BEFORE URL normalization can collapse them
  const lowerRaw = raw.toLowerCase();
  if (
    !lowerRaw.startsWith(`${CACHE_SCHEME}://image/`) ||
    lowerRaw.includes('..') ||
    lowerRaw.includes('%2e') ||
    lowerRaw.includes('%2f') ||
    lowerRaw.includes('%5c') ||
    raw.includes('\\') ||
    raw.includes('\0')
  ) {
    return null;
  }

  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    return null;
  }

  if (parsed.protocol !== `${CACHE_SCHEME}:` || parsed.hostname.toLowerCase() !== 'image') {
    return null;
  }

  const segments = parsed.pathname.split('/').filter((s) => s.length > 0);
  if (segments.length !== 2) {
    return null;
  }

  let roomToken;
  let attachmentId;
  try {
    roomToken = decodeURIComponent(segments[0]);
    attachmentId = decodeURIComponent(segments[1]);
  } catch {
    return null;
  }

  if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
    return null;
  }

  return { roomToken, attachmentId };
}

function computeCacheHash(roomToken, attachmentId, accountScope = '') {
  const scopePrefix = String(accountScope || '').trim();
  const material = scopePrefix
    ? `${scopePrefix}:${roomToken}:${attachmentId}`
    : `${roomToken}:${attachmentId}`;
  return crypto.createHash('sha256').update(material).digest('hex');
}

async function safeUnlink(filePath) {
  try {
    await fs.promises.unlink(filePath);
  } catch {}
}

async function writeFileAtomic(targetPath, data) {
  const dir = path.dirname(targetPath);
  await fs.promises.mkdir(dir, { recursive: true });
  const tmpPath = `${targetPath}.${process.pid}.${Date.now()}.${crypto.randomBytes(4).toString('hex')}.tmp`;
  try {
    await fs.promises.writeFile(tmpPath, data);
    await fs.promises.rename(tmpPath, targetPath);
  } catch (err) {
    await safeUnlink(tmpPath);
    throw err;
  }
}

function createMediaCache({
  cacheRoot,
  maxImageBytes = DEFAULT_MAX_IMAGE_BYTES,
  maxFileBytes = DEFAULT_MAX_FILE_BYTES,
  accountScope = '',
  now = () => Date.now()
} = {}) {
  if (!cacheRoot || typeof cacheRoot !== 'string') {
    throw new Error('media-cache requires a valid cacheRoot path');
  }

  const resolvedRoot = path.resolve(cacheRoot);
  const dirs = {
    image: path.join(resolvedRoot, 'images'),
    file: path.join(resolvedRoot, 'files')
  };
  const limits = {
    image: Math.max(1, Number(maxImageBytes) || DEFAULT_MAX_IMAGE_BYTES),
    file: Math.max(1, Number(maxFileBytes) || DEFAULT_MAX_FILE_BYTES)
  };

  const inFlightImages = new Map();
  const inFlightFiles = new Map();
  const pruneTimers = { image: null, file: null };

  function getCategoryDir(kind) {
    return kind === 'image' ? dirs.image : dirs.file;
  }

  function getMetaPath(kind, keyHash) {
    return path.join(getCategoryDir(kind), `${keyHash}.meta.json`);
  }

  function resolveSafeDataPath(categoryDir, dataFile) {
    if (typeof dataFile !== 'string' || !dataFile || path.basename(dataFile) !== dataFile || dataFile.includes('..')) {
      return null;
    }
    const resolvedDir = path.resolve(categoryDir);
    const resolvedData = path.resolve(resolvedDir, dataFile);
    if (!resolvedData.startsWith(`${resolvedDir}${path.sep}`)) {
      return null;
    }
    return resolvedData;
  }

  async function readValidEntry(kind, keyHash) {
    const categoryDir = getCategoryDir(kind);
    const metaPath = getMetaPath(kind, keyHash);
    let rawMeta;
    try {
      rawMeta = await fs.promises.readFile(metaPath, 'utf8');
    } catch {
      return null;
    }

    let meta;
    try {
      meta = JSON.parse(rawMeta);
    } catch {
      await safeUnlink(metaPath);
      return null;
    }

    if (!meta || typeof meta !== 'object' || meta.key !== keyHash || meta.kind !== kind) {
      await safeUnlink(metaPath);
      return null;
    }

    const dataPath = resolveSafeDataPath(categoryDir, meta.dataFile);
    if (!dataPath) {
      await safeUnlink(metaPath);
      return null;
    }

    let stat;
    try {
      stat = await fs.promises.stat(dataPath);
    } catch {
      await safeUnlink(metaPath);
      return null;
    }

    if (!stat.isFile() || stat.size <= 0 || (Number(meta.size) > 0 && stat.size !== Number(meta.size))) {
      await safeUnlink(metaPath);
      await safeUnlink(dataPath);
      return null;
    }

    return {
      meta,
      metaPath,
      filePath: dataPath,
      size: stat.size
    };
  }

  async function touchEntry(entry) {
    try {
      const updated = {
        ...entry.meta,
        lastAccessedAt: Number(now())
      };
      await writeFileAtomic(entry.metaPath, JSON.stringify(updated));
    } catch {}
  }

  function schedulePrune(kind) {
    if (pruneTimers[kind]) return;
    const timer = setTimeout(() => {
      pruneTimers[kind] = null;
      prune(kind).catch(() => {});
    }, 1500);
    if (typeof timer.unref === 'function') {
      timer.unref();
    }
    pruneTimers[kind] = timer;
  }

  async function getImage(roomToken, attachmentId) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) return null;
    const keyHash = computeCacheHash(roomToken.trim(), attachmentId.trim(), accountScope);
    const entry = await readValidEntry('image', keyHash);
    if (!entry) return null;

    let buffer;
    try {
      buffer = await fs.promises.readFile(entry.filePath);
    } catch {
      await safeUnlink(entry.metaPath);
      return null;
    }

    await touchEntry(entry);
    return {
      buffer,
      contentType: entry.meta.contentType || 'image/png',
      filePath: entry.filePath,
      size: buffer.length,
      meta: entry.meta
    };
  }

  async function putImage(roomToken, attachmentId, { buffer, contentType, fileName = '' } = {}) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
      return { cached: false, reason: 'invalid-key' };
    }
    if (!isImageContentType(contentType)) {
      return { cached: false, reason: 'non-image-content-type' };
    }
    const buf = Buffer.isBuffer(buffer) ? buffer : buffer instanceof Uint8Array ? Buffer.from(buffer) : null;
    if (!buf || buf.length === 0) {
      return { cached: false, reason: 'empty-buffer' };
    }

    const tok = roomToken.trim();
    const attId = attachmentId.trim();
    const keyHash = computeCacheHash(tok, attId, accountScope);
    const ext = extractSafeExtension(fileName, contentType);
    const dataFile = `${keyHash}${ext}`;
    const dataPath = path.join(dirs.image, dataFile);
    const metaPath = getMetaPath('image', keyHash);
    const ts = Number(now());
    const meta = {
      version: 1,
      kind: 'image',
      key: keyHash,
      roomToken: tok,
      attachmentId: attId,
      fileName: sanitizeFileName(fileName, `image${ext}`),
      contentType: normalizeMime(contentType),
      dataFile,
      size: buf.length,
      createdAt: ts,
      lastAccessedAt: ts
    };

    await writeFileAtomic(dataPath, buf);
    await writeFileAtomic(metaPath, JSON.stringify(meta));
    schedulePrune('image');

    return {
      cached: true,
      filePath: dataPath,
      metaPath,
      size: buf.length,
      meta
    };
  }

  async function getOrFetchImage({ roomToken, attachmentId, fetcher }) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
      return { hit: false, cached: false, status: 400, contentType: '', buffer: null };
    }
    const tok = roomToken.trim();
    const attId = attachmentId.trim();

    const cached = await getImage(tok, attId);
    if (cached) {
      return {
        hit: true,
        cached: true,
        status: 200,
        contentType: cached.contentType,
        buffer: cached.buffer,
        size: cached.size
      };
    }

    const dedupKey = `${tok}:${attId}`;
    if (inFlightImages.has(dedupKey)) {
      return inFlightImages.get(dedupKey);
    }

    const promise = (async () => {
      const fetched = await fetcher();
      const status = Number(fetched?.status || 0);
      const contentType = String(fetched?.contentType || '');
      const buf = Buffer.isBuffer(fetched?.buffer)
        ? fetched.buffer
        : fetched?.buffer instanceof Uint8Array
          ? Buffer.from(fetched.buffer)
          : null;

      if (status === 200 && isImageContentType(contentType) && buf && buf.length > 0) {
        const stored = await putImage(tok, attId, {
          buffer: buf,
          contentType,
          fileName: fetched?.fileName || ''
        });
        return {
          hit: false,
          cached: Boolean(stored.cached),
          status: 200,
          contentType: normalizeMime(contentType),
          buffer: buf,
          size: buf.length
        };
      }

      return {
        hit: false,
        cached: false,
        status: status || 502,
        contentType,
        buffer: buf
      };
    })().finally(() => {
      inFlightImages.delete(dedupKey);
    });

    inFlightImages.set(dedupKey, promise);
    return promise;
  }

  async function getCachedFileStatus(roomToken, attachmentId) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
      return { cached: false };
    }
    const keyHash = computeCacheHash(roomToken.trim(), attachmentId.trim(), accountScope);
    const entry = await readValidEntry('file', keyHash);
    if (!entry) {
      return { cached: false };
    }
    return {
      cached: true,
      fileName: entry.meta.fileName || '',
      size: entry.size
    };
  }

  async function hasCachedFile(roomToken, attachmentId) {
    const st = await getCachedFileStatus(roomToken, attachmentId);
    return Boolean(st.cached);
  }

  async function getCachedFile(roomToken, attachmentId) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) return null;
    const keyHash = computeCacheHash(roomToken.trim(), attachmentId.trim(), accountScope);
    const entry = await readValidEntry('file', keyHash);
    if (!entry) return null;
    await touchEntry(entry);
    return {
      filePath: entry.filePath,
      fileName: entry.meta.fileName || '',
      contentType: entry.meta.contentType || 'application/octet-stream',
      size: entry.size,
      meta: entry.meta
    };
  }

  async function putFile(roomToken, attachmentId, { buffer, contentType = 'application/octet-stream', fileName = '' } = {}) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
      return { cached: false, reason: 'invalid-key' };
    }
    const buf = Buffer.isBuffer(buffer) ? buffer : buffer instanceof Uint8Array ? Buffer.from(buffer) : null;
    if (!buf || buf.length === 0) {
      return { cached: false, reason: 'empty-buffer' };
    }

    const tok = roomToken.trim();
    const attId = attachmentId.trim();
    const keyHash = computeCacheHash(tok, attId, accountScope);
    const safeName = sanitizeFileName(fileName, 'attachment');
    const ext = extractSafeExtension(safeName, contentType);
    const dataFile = `${keyHash}${ext}`;
    const dataPath = path.join(dirs.file, dataFile);
    const metaPath = getMetaPath('file', keyHash);
    const ts = Number(now());
    const meta = {
      version: 1,
      kind: 'file',
      key: keyHash,
      roomToken: tok,
      attachmentId: attId,
      fileName: safeName,
      contentType: normalizeMime(contentType) || 'application/octet-stream',
      dataFile,
      size: buf.length,
      createdAt: ts,
      lastAccessedAt: ts
    };

    await writeFileAtomic(dataPath, buf);
    await writeFileAtomic(metaPath, JSON.stringify(meta));
    schedulePrune('file');

    return {
      cached: true,
      filePath: dataPath,
      metaPath,
      fileName: safeName,
      contentType: meta.contentType,
      size: buf.length,
      meta
    };
  }

  async function getOrFetchFile({ roomToken, attachmentId, fileName = '', fetcher }) {
    if (!isValidCacheId(roomToken) || !isValidCacheId(attachmentId)) {
      return { hit: false, cached: false, status: 400 };
    }
    const tok = roomToken.trim();
    const attId = attachmentId.trim();

    const existing = await getCachedFile(tok, attId);
    if (existing) {
      return {
        hit: true,
        cached: true,
        status: 200,
        filePath: existing.filePath,
        fileName: existing.fileName || sanitizeFileName(fileName, 'attachment'),
        contentType: existing.contentType,
        size: existing.size
      };
    }

    const dedupKey = `${tok}:${attId}`;
    if (inFlightFiles.has(dedupKey)) {
      return inFlightFiles.get(dedupKey);
    }

    const promise = (async () => {
      const fetched = await fetcher();
      const status = Number(fetched?.status || 0);
      const contentType = String(fetched?.contentType || 'application/octet-stream');
      const buf = Buffer.isBuffer(fetched?.buffer)
        ? fetched.buffer
        : fetched?.buffer instanceof Uint8Array
          ? Buffer.from(fetched.buffer)
          : null;

      if (status !== 200 || !buf || buf.length === 0) {
        return {
          hit: false,
          cached: false,
          status: status || 502
        };
      }

      const resolvedName = sanitizeFileName(fileName || fetched?.fileName || '', 'attachment');
      const stored = await putFile(tok, attId, {
        buffer: buf,
        contentType,
        fileName: resolvedName
      });

      return {
        hit: false,
        cached: Boolean(stored.cached),
        status: 200,
        filePath: stored.filePath,
        fileName: stored.fileName,
        contentType: stored.contentType,
        size: stored.size
      };
    })().finally(() => {
      inFlightFiles.delete(dedupKey);
    });

    inFlightFiles.set(dedupKey, promise);
    return promise;
  }

  async function prune(kind = 'image') {
    const categoryDir = getCategoryDir(kind);
    const maxBytes = kind === 'image' ? limits.image : limits.file;
    let names;
    try {
      names = await fs.promises.readdir(categoryDir);
    } catch {
      return { evictedCount: 0, remainingBytes: 0 };
    }

    const currentMs = Number(now());
    const validEntries = [];
    const referencedDataFiles = new Set();

    for (const name of names) {
      const fullPath = path.join(categoryDir, name);
      if (name.endsWith('.tmp')) {
        try {
          const st = await fs.promises.stat(fullPath);
          if (currentMs - st.mtimeMs > ORPHAN_TMP_MAX_AGE_MS) {
            await safeUnlink(fullPath);
          }
        } catch {}
        continue;
      }
      if (!name.endsWith('.meta.json')) continue;

      const keyHash = name.slice(0, -'.meta.json'.length);
      const entry = await readValidEntry(kind, keyHash);
      if (!entry) continue;
      referencedDataFiles.add(entry.meta.dataFile);
      validEntries.push({
        ...entry,
        lastAccessedAt: Number(entry.meta.lastAccessedAt || entry.meta.createdAt || 0),
        createdAt: Number(entry.meta.createdAt || 0)
      });
    }

    // Remove orphaned data files that no longer have a valid .meta.json
    for (const name of names) {
      if (name.endsWith('.meta.json') || name.endsWith('.tmp')) continue;
      if (!referencedDataFiles.has(name)) {
        await safeUnlink(path.join(categoryDir, name));
      }
    }

    let totalBytes = validEntries.reduce((sum, item) => sum + item.size, 0);
    if (totalBytes <= maxBytes) {
      return { evictedCount: 0, remainingBytes: totalBytes };
    }

    validEntries.sort((a, b) => {
      if (a.lastAccessedAt !== b.lastAccessedAt) return a.lastAccessedAt - b.lastAccessedAt;
      return a.createdAt - b.createdAt;
    });

    let evictedCount = 0;
    for (const item of validEntries) {
      if (totalBytes <= maxBytes) break;
      await safeUnlink(item.filePath);
      await safeUnlink(item.metaPath);
      totalBytes = Math.max(0, totalBytes - item.size);
      evictedCount += 1;
    }

    return { evictedCount, remainingBytes: totalBytes };
  }

  return {
    cacheRoot: resolvedRoot,
    getImage,
    putImage,
    getOrFetchImage,
    hasCachedFile,
    getCachedFileStatus,
    getCachedFile,
    putFile,
    getOrFetchFile,
    prune
  };
}

module.exports = {
  CACHE_SCHEME,
  DEFAULT_MAX_IMAGE_BYTES,
  DEFAULT_MAX_FILE_BYTES,
  isValidCacheId,
  isImageContentType,
  sanitizeFileName,
  extractSafeExtension,
  buildCacheImageUrl,
  parseCacheImageUrl,
  createMediaCache
};
