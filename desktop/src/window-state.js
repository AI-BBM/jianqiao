'use strict';

const fs = require('node:fs');
const path = require('node:path');

const DEFAULT_WINDOW_WIDTH = 1180;
const DEFAULT_WINDOW_HEIGHT = 780;
const MIN_WINDOW_WIDTH = 420;
const MIN_WINDOW_HEIGHT = 560;
const MIN_VISIBLE_OVERLAP_W = 120;
const MIN_VISIBLE_OVERLAP_H = 80;

function hasVisibleOverlap(rect, workArea) {
  const overlapW = Math.min(rect.x + rect.width, workArea.x + workArea.width) - Math.max(rect.x, workArea.x);
  const overlapH = Math.min(rect.y + rect.height, workArea.y + workArea.height) - Math.max(rect.y, workArea.y);
  return overlapW >= MIN_VISIBLE_OVERLAP_W && overlapH >= MIN_VISIBLE_OVERLAP_H;
}

function centerOnWorkArea(width, height, workArea) {
  const clampedW = Math.min(width, workArea.width);
  const clampedH = Math.min(height, workArea.height);
  const x = Math.round(workArea.x + (workArea.width - clampedW) / 2);
  const y = Math.round(workArea.y + (workArea.height - clampedH) / 2);
  return { x, y, width: clampedW, height: clampedH };
}

function sanitizeWindowState(saved, displays, options = {}) {
  const defaultW = Number.isFinite(options.defaultWidth) ? options.defaultWidth : DEFAULT_WINDOW_WIDTH;
  const defaultH = Number.isFinite(options.defaultHeight) ? options.defaultHeight : DEFAULT_WINDOW_HEIGHT;
  const minW = Number.isFinite(options.minWidth) ? options.minWidth : MIN_WINDOW_WIDTH;
  const minH = Number.isFinite(options.minHeight) ? options.minHeight : MIN_WINDOW_HEIGHT;

  const primaryWorkArea = (Array.isArray(displays) && displays.length > 0 && displays[0].workArea)
    ? displays[0].workArea
    : { x: 0, y: 0, width: 1280, height: 800 };

  const effectiveMinW = Math.min(minW, primaryWorkArea.width);
  const effectiveMinH = Math.min(minH, primaryWorkArea.height);
  const rawW = Number(saved && saved.width);
  const rawH = Number(saved && saved.height);
  const width = Math.max(
    effectiveMinW,
    Math.min(Number.isFinite(rawW) && rawW > 0 ? Math.round(rawW) : defaultW, primaryWorkArea.width)
  );
  const height = Math.max(
    effectiveMinH,
    Math.min(Number.isFinite(rawH) && rawH > 0 ? Math.round(rawH) : defaultH, primaryWorkArea.height)
  );
  const isMaximized = Boolean(saved && saved.isMaximized);

  const rawX = saved && saved.x;
  const rawY = saved && saved.y;
  if (typeof rawX === 'number' && Number.isFinite(rawX) && typeof rawY === 'number' && Number.isFinite(rawY)) {
    const candidate = { x: Math.round(rawX), y: Math.round(rawY), width, height };
    const visibleOnAny = Array.isArray(displays) && displays.some(
      (d) => d && d.workArea && hasVisibleOverlap(candidate, d.workArea)
    );
    if (visibleOnAny) {
      return { ...candidate, isMaximized };
    }
  }

  const centered = centerOnWorkArea(width, height, primaryWorkArea);
  return { ...centered, isMaximized };
}

function loadWindowState(filePath, displays, options = {}) {
  let saved = null;
  if (filePath) {
    try {
      const raw = fs.readFileSync(filePath, 'utf8');
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed === 'object') {
        saved = parsed;
      }
    } catch {
      saved = null;
    }
  }
  return sanitizeWindowState(saved, displays, options);
}

function saveWindowState(filePath, state) {
  if (!filePath || !state) return;
  const payload = {
    x: Number.isFinite(state.x) ? Math.round(state.x) : undefined,
    y: Number.isFinite(state.y) ? Math.round(state.y) : undefined,
    width: Math.max(MIN_WINDOW_WIDTH, Math.round(Number(state.width) || DEFAULT_WINDOW_WIDTH)),
    height: Math.max(MIN_WINDOW_HEIGHT, Math.round(Number(state.height) || DEFAULT_WINDOW_HEIGHT)),
    isMaximized: Boolean(state.isMaximized)
  };
  fs.mkdirSync(path.dirname(filePath), { recursive: true });
  const tmpPath = `${filePath}.tmp`;
  fs.writeFileSync(tmpPath, `${JSON.stringify(payload, null, 2)}\n`, 'utf8');
  fs.renameSync(tmpPath, filePath);
}

module.exports = {
  DEFAULT_WINDOW_WIDTH,
  DEFAULT_WINDOW_HEIGHT,
  MIN_WINDOW_WIDTH,
  MIN_WINDOW_HEIGHT,
  centerOnWorkArea,
  sanitizeWindowState,
  loadWindowState,
  saveWindowState
};
