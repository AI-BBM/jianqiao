export const SAFE_VIDEO_ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,255}$/;
export const VIDEO_PLAYBACK_RATES = Object.freeze([0.75, 1, 1.25, 1.5, 2]);

export const FLOATING_MIN_WIDTH = 440;
export const FLOATING_MIN_HEIGHT = 320;
export const FLOATING_MAX_WIDTH = 1080;
export const FLOATING_MAX_HEIGHT = 720;
export const FLOATING_EDGE_MARGIN = 8;
export const MOBILE_VIDEO_BREAKPOINT = 768;
export const MAX_VIDEO_FILENAME_LEN = 120;
export const VIDEO_LOAD_TIMEOUT_MS = 15000;

export function isSafeVideoId(raw) {
  if (typeof raw !== 'string') return false;
  const trimmed = raw.trim();
  if (
    !trimmed ||
    trimmed.includes('..') ||
    trimmed.includes('/') ||
    trimmed.includes('\\') ||
    trimmed.includes('\0')
  ) {
    return false;
  }
  return SAFE_VIDEO_ID_RE.test(trimmed);
}

export function sanitizeVideoFileName(raw, fallback = '视频播放') {
  const cleaned = String(raw || '')
    .replace(/[\x00-\x1f\x7f]/g, '')
    .trim();
  if (!cleaned) return fallback;
  return cleaned.length > MAX_VIDEO_FILENAME_LEN
    ? cleaned.slice(0, MAX_VIDEO_FILENAME_LEN)
    : cleaned;
}

export function formatVideoDuration(rawSeconds) {
  const sec = Number(rawSeconds);
  if (!Number.isFinite(sec) || sec <= 0) return '';
  const totalSec = Math.floor(sec);
  const hours = Math.floor(totalSec / 3600);
  const minutes = Math.floor((totalSec % 3600) / 60);
  const seconds = totalSec % 60;
  const pad2 = (n) => String(n).padStart(2, '0');
  if (hours > 0) {
    return `${hours}:${pad2(minutes)}:${pad2(seconds)}`;
  }
  return `${pad2(minutes)}:${pad2(seconds)}`;
}

function readSingleQueryParam(query, key) {
  if (!query || typeof query !== 'object') return '';
  const val = query[key];
  if (Array.isArray(val)) return String(val[0] ?? '').trim();
  if (val === null || val === undefined) return '';
  return String(val).trim();
}

export function parseStandaloneVideoRoute(route) {
  if (!route || route.name !== 'app') return null;
  if (readSingleQueryParam(route.query, 'video_window') !== '1') return null;
  const roomToken = readSingleQueryParam(route.query, 'room');
  const attachmentId = readSingleQueryParam(route.query, 'att');
  if (!isSafeVideoId(roomToken) || !isSafeVideoId(attachmentId)) {
    return null;
  }
  const fileName = sanitizeVideoFileName(readSingleQueryParam(route.query, 'name'), '视频播放');
  const base = `/api/rooms/${encodeURIComponent(roomToken)}/attachments/${encodeURIComponent(attachmentId)}`;
  return {
    roomToken,
    attachmentId,
    fileName,
    src: base,
    downloadUrl: `${base}?download=1`
  };
}

export function parseStandaloneVideoLocation(locationLike) {
  if (!locationLike || typeof locationLike !== 'object') return null;
  const pathname = String(locationLike.pathname || '').trim();
  if (pathname !== '/app') return null;
  let params;
  try {
    params = new URLSearchParams(String(locationLike.search || ''));
  } catch {
    return null;
  }
  if (String(params.get('video_window') || '').trim() !== '1') return null;
  const roomToken = String(params.get('room') || '').trim();
  const attachmentId = String(params.get('att') || '').trim();
  if (!isSafeVideoId(roomToken) || !isSafeVideoId(attachmentId)) {
    return null;
  }
  const fileName = sanitizeVideoFileName(params.get('name') || '', '视频播放');
  const base = `/api/rooms/${encodeURIComponent(roomToken)}/attachments/${encodeURIComponent(attachmentId)}`;
  return {
    roomToken,
    attachmentId,
    fileName,
    src: base,
    downloadUrl: `${base}?download=1`
  };
}

export function resolveAppShellView(route, locationLike = null) {
  const fromRoute = parseStandaloneVideoRoute(route);
  if (fromRoute) {
    return { view: 'video', video: fromRoute };
  }
  // Before vue-router finishes initial navigation (START_LOCATION has no route.name),
  // NEVER fall through to ChatShellApp — resolve standalone video from location or stay pending.
  if (!route || !route.name) {
    const fromLocation = parseStandaloneVideoLocation(locationLike);
    if (fromLocation) {
      return { view: 'video', video: fromLocation };
    }
    return { view: 'pending', video: null };
  }
  if (route.name === 'home') {
    return { view: 'landing', video: null };
  }
  return { view: 'chat', video: null };
}

export function isVideoElementReady(el) {
  return Boolean(el && Number(el.readyState) >= 2);
}

export function classifyVideoMediaError(errorCode) {
  if (errorCode === 'timeout') {
    return '视频加载超时，可能是网络较慢、文件较大或编码暂不支持在线解码，请点击「重试加载」或下载后使用本机播放器打开。';
  }
  switch (Number(errorCode || 0)) {
    case 1:
      return '视频加载被中断，请点击「重试加载」或下载后使用本机播放器打开。';
    case 2:
      return '网络异常导致视频加载中断，请检查网络后重试，或点击「下载」使用本机播放器打开。';
    case 3:
      return '视频解码失败（可能包含当前环境不支持的音视频编码），建议点击「下载」使用本机播放器打开。';
    case 4:
      return '暂不支持该视频格式或访问已失效，请重试加载，或点击「下载」使用本机播放器打开。';
    default:
      return '视频加载或解码失败，建议点击「下载」使用本机播放器打开。';
  }
}

export function isCompactVideoViewport(viewportWidth) {
  const vw = Number(viewportWidth);
  return Number.isFinite(vw) && vw > 0 && vw <= MOBILE_VIDEO_BREAKPOINT;
}

function safeViewport(viewportWidth, viewportHeight) {
  const vw = Math.max(320, Math.round(Number(viewportWidth) || 1280));
  const vh = Math.max(240, Math.round(Number(viewportHeight) || 800));
  return { vw, vh };
}

export function clampFloatingRect(rect, viewportWidth, viewportHeight) {
  const { vw, vh } = safeViewport(viewportWidth, viewportHeight);
  const margin = FLOATING_EDGE_MARGIN;
  const maxAvailW = Math.max(240, vw - margin * 2);
  const maxAvailH = Math.max(200, vh - margin * 2);
  const minW = Math.min(FLOATING_MIN_WIDTH, maxAvailW);
  const minH = Math.min(FLOATING_MIN_HEIGHT, maxAvailH);
  const maxW = Math.max(minW, Math.min(FLOATING_MAX_WIDTH, maxAvailW));
  const maxH = Math.max(minH, Math.min(FLOATING_MAX_HEIGHT, maxAvailH));

  const rawW = Number(rect?.width);
  const rawH = Number(rect?.height);
  const width = Math.round(Math.min(maxW, Math.max(minW, Number.isFinite(rawW) ? rawW : maxW)));
  const height = Math.round(Math.min(maxH, Math.max(minH, Number.isFinite(rawH) ? rawH : maxH)));

  const maxX = Math.max(margin, vw - width - margin);
  const maxY = Math.max(margin, vh - height - margin);
  const rawX = Number(rect?.x);
  const rawY = Number(rect?.y);
  const x = Math.round(
    Math.min(maxX, Math.max(margin, Number.isFinite(rawX) ? rawX : (vw - width) / 2))
  );
  const y = Math.round(
    Math.min(maxY, Math.max(margin, Number.isFinite(rawY) ? rawY : (vh - height) / 2))
  );

  return { x, y, width, height };
}

export function computeInitialFloatingRect(viewportWidth, viewportHeight) {
  const { vw, vh } = safeViewport(viewportWidth, viewportHeight);
  const targetW = Math.round(vw * 0.78);
  const targetH = Math.round(vh * 0.78);
  const clampedSize = clampFloatingRect(
    { x: 0, y: 0, width: targetW, height: targetH },
    vw,
    vh
  );
  return clampFloatingRect(
    {
      x: Math.round((vw - clampedSize.width) / 2),
      y: Math.round((vh - clampedSize.height) / 2),
      width: clampedSize.width,
      height: clampedSize.height
    },
    vw,
    vh
  );
}

export function applyFloatingDrag(startRect, dx, dy, viewportWidth, viewportHeight) {
  return clampFloatingRect(
    {
      x: (Number(startRect?.x) || 0) + (Number(dx) || 0),
      y: (Number(startRect?.y) || 0) + (Number(dy) || 0),
      width: Number(startRect?.width) || FLOATING_MIN_WIDTH,
      height: Number(startRect?.height) || FLOATING_MIN_HEIGHT
    },
    viewportWidth,
    viewportHeight
  );
}

export function applyFloatingResize(startRect, handle, dx, dy, viewportWidth, viewportHeight) {
  const { vw, vh } = safeViewport(viewportWidth, viewportHeight);
  const margin = FLOATING_EDGE_MARGIN;
  const maxAvailW = Math.max(240, vw - margin * 2);
  const maxAvailH = Math.max(200, vh - margin * 2);
  const minW = Math.min(FLOATING_MIN_WIDTH, maxAvailW);
  const minH = Math.min(FLOATING_MIN_HEIGHT, maxAvailH);
  const maxW = Math.max(minW, Math.min(FLOATING_MAX_WIDTH, maxAvailW));
  const maxH = Math.max(minH, Math.min(FLOATING_MAX_HEIGHT, maxAvailH));

  const dir = String(handle || 'se').toLowerCase();
  const deltaX = Number(dx) || 0;
  const deltaY = Number(dy) || 0;

  let left = Number(startRect?.x) || margin;
  let top = Number(startRect?.y) || margin;
  let right = left + (Number(startRect?.width) || minW);
  let bottom = top + (Number(startRect?.height) || minH);

  if (dir.includes('e')) {
    const nextW = Math.min(maxW, Math.max(minW, right - left + deltaX));
    right = Math.min(vw - margin, left + nextW);
  }
  if (dir.includes('s')) {
    const nextH = Math.min(maxH, Math.max(minH, bottom - top + deltaY));
    bottom = Math.min(vh - margin, top + nextH);
  }
  if (dir.includes('w')) {
    const rawLeft = Math.max(margin, left + deltaX);
    const nextW = Math.min(maxW, Math.max(minW, right - rawLeft));
    left = right - nextW;
  }
  if (dir.includes('n')) {
    const rawTop = Math.max(margin, top + deltaY);
    const nextH = Math.min(maxH, Math.max(minH, bottom - rawTop));
    top = bottom - nextH;
  }

  return clampFloatingRect(
    {
      x: left,
      y: top,
      width: right - left,
      height: bottom - top
    },
    vw,
    vh
  );
}

export async function openVideoWithDesktopFallback({
  roomToken,
  attachmentId,
  fileName = '视频播放',
  desktopBridge = typeof window !== 'undefined' ? window.jianqiaoDesktop : null,
  onOpenWebFloating = null
}) {
  const tok = String(roomToken || '').trim();
  const att = String(attachmentId || '').trim();
  const safeName = sanitizeVideoFileName(fileName, '视频播放');

  if (desktopBridge && typeof desktopBridge.openVideoPlayer === 'function') {
    try {
      const res = await desktopBridge.openVideoPlayer({
        roomToken: tok,
        attachmentId: att,
        fileName: safeName
      });
      if (res && res.ok === true) {
        return { mode: 'desktop', ok: true };
      }
    } catch {
      // Fall through to Web floating player seamlessly
    }
    if (typeof onOpenWebFloating === 'function') {
      onOpenWebFloating({ roomToken: tok, attachmentId: att, fileName: safeName });
    }
    return { mode: 'web', ok: true, fallback: true };
  }

  if (typeof onOpenWebFloating === 'function') {
    onOpenWebFloating({ roomToken: tok, attachmentId: att, fileName: safeName });
  }
  return { mode: 'web', ok: true, fallback: false };
}
