'use strict';

(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  }
  if (root && typeof root === 'object') {
    root.JianqiaoScreenshotUtils = api;
  }
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  const DEFAULT_SCREENSHOT_SHORTCUT = 'Alt+A';

  const MODIFIER_CANONICAL = new Map([
    ['ctrl', 'Ctrl'],
    ['control', 'Control'],
    ['alt', 'Alt'],
    ['option', 'Alt'],
    ['altgr', 'AltGr'],
    ['shift', 'Shift'],
    ['cmd', 'Command'],
    ['command', 'Command'],
    ['cmdorctrl', 'CommandOrControl'],
    ['commandorcontrol', 'CommandOrControl'],
    ['super', 'Super'],
    ['meta', 'Super']
  ]);

  const SPECIAL_KEY_CANONICAL = new Map([
    ['space', 'Space'],
    ['tab', 'Tab'],
    ['enter', 'Enter'],
    ['return', 'Return'],
    ['esc', 'Escape'],
    ['escape', 'Escape'],
    ['backspace', 'Backspace'],
    ['delete', 'Delete'],
    ['insert', 'Insert'],
    ['home', 'Home'],
    ['end', 'End'],
    ['pageup', 'PageUp'],
    ['pagedown', 'PageDown'],
    ['up', 'Up'],
    ['down', 'Down'],
    ['left', 'Left'],
    ['right', 'Right'],
    ['printscreen', 'PrintScreen']
  ]);

  function clamp(value, min, max) {
    const n = Number(value);
    if (!Number.isFinite(n)) return min;
    if (max < min) return min;
    if (n < min) return min;
    if (n > max) return max;
    return n;
  }

  function normalizeShortcut(raw) {
    if (typeof raw !== 'string') return DEFAULT_SCREENSHOT_SHORTCUT;
    const trimmed = raw.trim();
    if (!trimmed || /[\r\n\t]/.test(trimmed)) return DEFAULT_SCREENSHOT_SHORTCUT;
    const parts = trimmed.split('+').map((p) => p.trim());
    if (parts.length < 2 || parts.some((p) => !p)) {
      return DEFAULT_SCREENSHOT_SHORTCUT;
    }

    const modifiers = [];
    const seenModifiers = new Set();
    let mainKey = '';

    for (let i = 0; i < parts.length; i += 1) {
      const part = parts[i];
      const lower = part.toLowerCase();
      if (i < parts.length - 1) {
        const canonicalMod = MODIFIER_CANONICAL.get(lower);
        if (!canonicalMod) return DEFAULT_SCREENSHOT_SHORTCUT;
        if (!seenModifiers.has(canonicalMod)) {
          seenModifiers.add(canonicalMod);
          modifiers.push(canonicalMod);
        }
      } else {
        if (MODIFIER_CANONICAL.has(lower)) return DEFAULT_SCREENSHOT_SHORTCUT;
        if (/^[a-z0-9]$/i.test(part)) {
          mainKey = part.toUpperCase();
        } else if (/^f([1-9]|1[0-9]|2[0-4])$/i.test(part)) {
          mainKey = part.toUpperCase();
        } else if (SPECIAL_KEY_CANONICAL.has(lower)) {
          mainKey = SPECIAL_KEY_CANONICAL.get(lower);
        } else {
          return DEFAULT_SCREENSHOT_SHORTCUT;
        }
      }
    }

    if (modifiers.length === 0 || !mainKey) {
      return DEFAULT_SCREENSHOT_SHORTCUT;
    }
    return `${modifiers.join('+')}+${mainKey}`;
  }

  function normalizeSelectionRect(startX, startY, endX, endY, boundsWidth, boundsHeight) {
    const maxW = Math.max(0, Math.round(Number(boundsWidth) || 0));
    const maxH = Math.max(0, Math.round(Number(boundsHeight) || 0));
    const x1 = clamp(Math.round(Number(startX) || 0), 0, maxW);
    const y1 = clamp(Math.round(Number(startY) || 0), 0, maxH);
    const x2 = clamp(Math.round(Number(endX) || 0), 0, maxW);
    const y2 = clamp(Math.round(Number(endY) || 0), 0, maxH);
    const x = Math.min(x1, x2);
    const y = Math.min(y1, y2);
    return {
      x,
      y,
      width: Math.abs(x2 - x1),
      height: Math.abs(y2 - y1)
    };
  }

  function applyHandleResize(rect, handle, dx, dy, boundsWidth, boundsHeight) {
    const maxW = Math.max(0, Math.round(Number(boundsWidth) || 0));
    const maxH = Math.max(0, Math.round(Number(boundsHeight) || 0));
    const baseX = clamp(Math.round(Number(rect && rect.x) || 0), 0, maxW);
    const baseY = clamp(Math.round(Number(rect && rect.y) || 0), 0, maxH);
    const baseW = clamp(Math.round(Number(rect && rect.width) || 0), 0, maxW - baseX);
    const baseH = clamp(Math.round(Number(rect && rect.height) || 0), 0, maxH - baseY);

    let left = baseX;
    let right = baseX + baseW;
    let top = baseY;
    let bottom = baseY + baseH;

    const deltaX = Math.round(Number(dx) || 0);
    const deltaY = Math.round(Number(dy) || 0);
    const h = String(handle || '').toLowerCase();

    if (h.includes('w')) left = clamp(left + deltaX, 0, maxW);
    if (h.includes('e')) right = clamp(right + deltaX, 0, maxW);
    if (h.includes('n')) top = clamp(top + deltaY, 0, maxH);
    if (h.includes('s')) bottom = clamp(bottom + deltaY, 0, maxH);

    const nextLeft = Math.min(left, right);
    const nextRight = Math.max(left, right);
    const nextTop = Math.min(top, bottom);
    const nextBottom = Math.max(top, bottom);

    let width = nextRight - nextLeft;
    let height = nextBottom - nextTop;
    let x = nextLeft;
    let y = nextTop;

    if (width === 0 && maxW > 0) {
      width = 1;
      if (x + width > maxW) x = maxW - 1;
    }
    if (height === 0 && maxH > 0) {
      height = 1;
      if (y + height > maxH) y = maxH - 1;
    }

    return { x, y, width, height };
  }

  function moveSelectionRect(rect, dx, dy, boundsWidth, boundsHeight) {
    const maxW = Math.max(0, Math.round(Number(boundsWidth) || 0));
    const maxH = Math.max(0, Math.round(Number(boundsHeight) || 0));
    const width = clamp(Math.round(Number(rect && rect.width) || 0), 0, maxW);
    const height = clamp(Math.round(Number(rect && rect.height) || 0), 0, maxH);
    const rawX = Math.round((Number(rect && rect.x) || 0) + (Number(dx) || 0));
    const rawY = Math.round((Number(rect && rect.y) || 0) + (Number(dy) || 0));
    return {
      x: clamp(rawX, 0, Math.max(0, maxW - width)),
      y: clamp(rawY, 0, Math.max(0, maxH - height)),
      width,
      height
    };
  }

  function computeCropPhysicalRect(rectCss, scaleFactor, imageWidth, imageHeight) {
    const sf = Number(scaleFactor) > 0 ? Number(scaleFactor) : 1;
    const imgW = Math.max(1, Math.floor(Number(imageWidth) || 1));
    const imgH = Math.max(1, Math.floor(Number(imageHeight) || 1));

    const cssX = Number(rectCss && rectCss.x) || 0;
    const cssY = Number(rectCss && rectCss.y) || 0;
    const cssW = Math.max(0, Number(rectCss && rectCss.width) || 0);
    const cssH = Math.max(0, Number(rectCss && rectCss.height) || 0);

    const x = clamp(Math.round(cssX * sf), 0, imgW - 1);
    const y = clamp(Math.round(cssY * sf), 0, imgH - 1);
    const rawRight = Math.round((cssX + cssW) * sf);
    const rawBottom = Math.round((cssY + cssH) * sf);
    const right = clamp(Math.max(x + 1, rawRight), x + 1, imgW);
    const bottom = clamp(Math.max(y + 1, rawBottom), y + 1, imgH);

    return {
      x,
      y,
      width: right - x,
      height: bottom - y
    };
  }

  function computeToolbarPosition(rect, toolbarSize, viewportSize) {
    const gap = 8;
    const margin = 8;
    const vpW = Math.max(0, Math.round(Number(viewportSize && viewportSize.width) || 0));
    const vpH = Math.max(0, Math.round(Number(viewportSize && viewportSize.height) || 0));
    const tbW = Math.max(0, Math.round(Number(toolbarSize && toolbarSize.width) || 0));
    const tbH = Math.max(0, Math.round(Number(toolbarSize && toolbarSize.height) || 0));
    const rx = Number(rect && rect.x) || 0;
    const ry = Number(rect && rect.y) || 0;
    const rw = Math.max(0, Number(rect && rect.width) || 0);
    const rh = Math.max(0, Number(rect && rect.height) || 0);

    const maxLeft = Math.max(margin, vpW - tbW - margin);
    const left = Math.round(clamp(rx + rw - tbW, margin, maxLeft));

    const belowTop = Math.round(ry + rh + gap);
    if (belowTop + tbH + margin <= vpH) {
      return { left, top: belowTop, placement: 'bottom' };
    }

    const aboveTop = Math.round(ry - gap - tbH);
    if (aboveTop >= margin) {
      return { left, top: aboveTop, placement: 'top' };
    }

    const maxTop = Math.max(margin, vpH - tbH - margin);
    const insideTop = Math.round(clamp(ry + rh - tbH - gap, margin, maxTop));
    return { left, top: insideTop, placement: 'inside-bottom' };
  }

  function computeSizeBadgePosition(rect, badgeSize, viewportSize) {
    const gap = 6;
    const margin = 6;
    const vpW = Math.max(0, Math.round(Number(viewportSize && viewportSize.width) || 0));
    const vpH = Math.max(0, Math.round(Number(viewportSize && viewportSize.height) || 0));
    const bW = Math.max(0, Math.round(Number(badgeSize && badgeSize.width) || 0));
    const bH = Math.max(0, Math.round(Number(badgeSize && badgeSize.height) || 0));
    const rx = Number(rect && rect.x) || 0;
    const ry = Number(rect && rect.y) || 0;

    const maxLeft = Math.max(margin, vpW - bW - margin);
    const maxTop = Math.max(margin, vpH - bH - margin);

    const aboveTop = Math.round(ry - gap - bH);
    if (aboveTop >= margin) {
      return {
        left: Math.round(clamp(rx, margin, maxLeft)),
        top: aboveTop,
        placement: 'top'
      };
    }

    return {
      left: Math.round(clamp(rx + gap, margin, maxLeft)),
      top: Math.round(clamp(ry + gap, margin, maxTop)),
      placement: 'inside-top'
    };
  }

  function pad2(n) {
    return String(n).padStart(2, '0');
  }

  function formatScreenshotFilename(dateInput) {
    const d = dateInput instanceof Date && !Number.isNaN(dateInput.getTime())
      ? dateInput
      : new Date();
    const yyyy = d.getFullYear();
    const mm = pad2(d.getMonth() + 1);
    const dd = pad2(d.getDate());
    const hh = pad2(d.getHours());
    const mi = pad2(d.getMinutes());
    const ss = pad2(d.getSeconds());
    return `jianqiao-screenshot-${yyyy}${mm}${dd}-${hh}${mi}${ss}.png`;
  }

  function matchSourceToDisplay(sources, display, fallbackIndex = 0) {
    if (!Array.isArray(sources) || sources.length === 0) return null;
    if (display && display.id !== undefined && display.id !== null) {
      const targetId = String(display.id);
      const exact = sources.find((s) => s && s.display_id !== undefined && String(s.display_id) === targetId);
      if (exact) return exact;
    }
    const idx = Number(fallbackIndex);
    if (Number.isInteger(idx) && idx >= 0 && idx < sources.length && sources[idx]) {
      return sources[idx];
    }
    return sources[0] || null;
  }

  return {
    DEFAULT_SCREENSHOT_SHORTCUT,
    normalizeShortcut,
    normalizeSelectionRect,
    applyHandleResize,
    moveSelectionRect,
    computeCropPhysicalRect,
    computeToolbarPosition,
    computeSizeBadgePosition,
    formatScreenshotFilename,
    matchSourceToDisplay
  };
});
