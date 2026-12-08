function pad2(n) {
  return String(Math.max(0, Number(n) || 0)).padStart(2, '0');
}

export function formatScreenshotFileName(date = new Date()) {
  const d = date instanceof Date && !Number.isNaN(date.getTime()) ? date : new Date();
  const y = d.getFullYear();
  const m = pad2(d.getMonth() + 1);
  const day = pad2(d.getDate());
  const hh = pad2(d.getHours());
  const mm = pad2(d.getMinutes());
  const ss = pad2(d.getSeconds());
  return `screenshot-${y}${m}${day}-${hh}${mm}${ss}.png`;
}

function normalizeImageFile(file, date = new Date()) {
  if (!file) return null;
  const rawName = String(file.name || '').trim();
  const rawType = String(file.type || '').trim();
  if (rawName) {
    return file;
  }
  const fallbackName = formatScreenshotFileName(date);
  const mime = rawType || 'image/png';
  try {
    return new File([file], fallbackName, { type: mime });
  } catch {
    return file;
  }
}

export function extractClipboardImageFile(clipboardData, date = new Date()) {
  if (!clipboardData) return null;

  // 1. Standard clipboardData.items (supports kind === 'file' or image/* MIME types)
  const items = clipboardData.items;
  if (items && items.length > 0) {
    for (const item of Array.from(items)) {
      if (!item) continue;
      const isFileOrImage =
        item.kind === 'file' || String(item.type || '').toLowerCase().startsWith('image/');
      if (!isFileOrImage || typeof item.getAsFile !== 'function') continue;
      const file = item.getAsFile();
      if (file) {
        return normalizeImageFile(file, date);
      }
    }
  }

  // 2. Fallback to clipboardData.files (some Chromium/Electron/Windows builds populate files only)
  const files = clipboardData.files;
  if (files && files.length > 0) {
    const list = Array.from(files).filter(Boolean);
    const preferred =
      list.find((f) => String(f.type || '').toLowerCase().startsWith('image/')) || list[0];
    if (preferred) {
      return normalizeImageFile(preferred, date);
    }
  }

  return null;
}

export function clipboardHasPlainText(clipboardData) {
  if (!clipboardData || typeof clipboardData.getData !== 'function') return false;
  try {
    const txt = clipboardData.getData('text/plain');
    return String(txt || '').trim().length > 0;
  } catch {
    return false;
  }
}

export function dataUrlToImageFile(dataUrl, date = new Date()) {
  const raw = String(dataUrl || '').trim();
  const match = raw.match(/^data:(image\/[a-z0-9.+-]+);base64,([A-Za-z0-9+/=\s]+)$/i);
  if (!match) return null;

  const mime = match[1].toLowerCase();
  const base64 = match[2].replace(/\s+/g, '');
  if (!base64) return null;

  try {
    let bytes;
    if (typeof atob === 'function') {
      const bin = atob(base64);
      bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i += 1) {
        bytes[i] = bin.charCodeAt(i);
      }
    } else if (typeof Buffer !== 'undefined') {
      bytes = new Uint8Array(Buffer.from(base64, 'base64'));
    } else {
      return null;
    }
    if (!bytes.length) return null;
    const ext = mime.includes('jpeg') || mime.includes('jpg') ? 'jpg' : mime.includes('webp') ? 'webp' : 'png';
    const baseName = formatScreenshotFileName(date).replace(/\.png$/i, `.${ext}`);
    return new File([bytes], baseName, { type: mime });
  } catch {
    return null;
  }
}

export function isForeignEditableTarget(target, chatTextareaEl) {
  if (!target) return false;
  if (chatTextareaEl && target === chatTextareaEl) return false;
  const tag = String(target.tagName || '').toUpperCase();
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') {
    return true;
  }
  if (Boolean(target.isContentEditable)) {
    return true;
  }
  return false;
}

export function resolveDesktopWindowMode({ bootstrapping = false, authenticated = false } = {}) {
  if (bootstrapping || !authenticated) {
    return 'login';
  }
  return 'main';
}
