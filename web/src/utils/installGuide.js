export const INSTALL_GUIDE_DISMISS_KEY = 'jianqiao_install_guide_dismissed_until_v1';
export const INSTALL_GUIDE_COOLDOWN_MS = 7 * 24 * 60 * 60 * 1000; // 7 days

export function isStandalonePwaRuntime(
  win = typeof window !== 'undefined' ? window : null,
  nav = typeof navigator !== 'undefined' ? navigator : null
) {
  try {
    if (win?.matchMedia?.('(display-mode: standalone)')?.matches) {
      return true;
    }
    if (nav?.standalone === true) {
      return true;
    }
  } catch {}
  return false;
}

/**
 * Detects whether the current Web browser environment should display a gentle,
 * non-forced client installation banner:
 * - Windows PC browsers -> desktop exe (/download/desktop)
 * - Android mobile browsers -> Android apk (/download/android)
 * - Electron desktop client, Standalone PWA, iOS, macOS, Linux -> strictly null
 */
export function detectClientInstallGuide({
  userAgent = typeof navigator !== 'undefined' ? navigator.userAgent : '',
  isDesktopClient = typeof window !== 'undefined' ? Boolean(window.jianqiaoDesktop) : false,
  isStandalonePwa = isStandalonePwaRuntime()
} = {}) {
  const ua = String(userAgent || '').trim();
  if (isDesktopClient || isStandalonePwa || !ua || /\belectron\b/i.test(ua)) {
    return null;
  }

  if (/android/i.test(ua)) {
    return {
      kind: 'android',
      badge: '安卓版',
      text: '网页版切后台容易漏看回复，推荐安装舰桥安卓 App（消息实时推送、打开秒看）',
      ctaLabel: '下载安卓版',
      downloadUrl: '/download/android'
    };
  }

  if (/windows/i.test(ua) && !/(windows phone|iemobile|mobile)/i.test(ua)) {
    return {
      kind: 'desktop',
      badge: '桌面版',
      text: '网页版关闭标签页容易漏看回复，推荐安装舰桥 Windows 桌面版（托盘常驻、图标闪动提醒、聊天记录秒开）',
      ctaLabel: '下载桌面版',
      downloadUrl: '/download/desktop'
    };
  }

  return null;
}

function readDismissMap(storage) {
  if (!storage || typeof storage.getItem !== 'function') return {};
  try {
    const raw = storage.getItem(INSTALL_GUIDE_DISMISS_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

export function isInstallGuideDismissed(
  kind,
  storage = typeof globalThis !== 'undefined' ? globalThis.localStorage : null,
  nowMs = Date.now()
) {
  const cleanKind = String(kind || '').trim();
  if (!cleanKind) return false;
  const map = readDismissMap(storage);
  const until = Number(map[cleanKind] || 0);
  return Number.isFinite(until) && until > Number(nowMs);
}

export function dismissInstallGuide(
  kind,
  storage = typeof globalThis !== 'undefined' ? globalThis.localStorage : null,
  nowMs = Date.now()
) {
  const cleanKind = String(kind || '').trim();
  const baseNow = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();
  const until = baseNow + INSTALL_GUIDE_COOLDOWN_MS;
  if (!cleanKind || !storage || typeof storage.setItem !== 'function') {
    return until;
  }
  try {
    const map = readDismissMap(storage);
    map[cleanKind] = until;
    storage.setItem(INSTALL_GUIDE_DISMISS_KEY, JSON.stringify(map));
  } catch {}
  return until;
}
