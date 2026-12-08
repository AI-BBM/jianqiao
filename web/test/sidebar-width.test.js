import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  CHAT_MAIN_MIN_WIDTH,
  SIDEBAR_DEFAULT_WIDTH,
  SIDEBAR_MAX_WIDTH,
  SIDEBAR_MIN_WIDTH,
  SIDEBAR_WIDTH_STORAGE_KEY,
  clampSidebarWidth,
  loadSavedSidebarWidth,
  resolveSidebarMaxWidth,
  saveSidebarWidth
} from '../src/utils/sidebarWidth.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    }
  };
}

describe('Resizable Desktop Sidebar Width Policy & Persistence (Issue #185)', () => {
  it('exports expected width constants and storage key', () => {
    expect(SIDEBAR_WIDTH_STORAGE_KEY).toBe('jianqiao_sidebar_width_v1');
    expect(SIDEBAR_DEFAULT_WIDTH).toBe(304);
    expect(SIDEBAR_MIN_WIDTH).toBe(220);
    expect(SIDEBAR_MAX_WIDTH).toBe(520);
    expect(CHAT_MAIN_MIN_WIDTH).toBe(420);
  });

  it('clampSidebarWidth enforces min/max bounds, protects right pane min width, and handles invalid values', () => {
    // Normal wide desktop (1920px -> max 520px)
    expect(resolveSidebarMaxWidth(1920)).toBe(520);
    expect(clampSidebarWidth(360, 1920)).toBe(360);
    expect(clampSidebarWidth(360.4, 1920)).toBe(360);
    expect(clampSidebarWidth(120, 1920)).toBe(220);
    expect(clampSidebarWidth(700, 1920)).toBe(520);

    // Narrow desktop viewport (800px -> right pane needs >= 420px => sidebar max 380px)
    expect(resolveSidebarMaxWidth(800)).toBe(380);
    expect(clampSidebarWidth(450, 800)).toBe(380);
    expect(clampSidebarWidth(304, 800)).toBe(304);

    // Very narrow viewport (< 640px -> never drops below SIDEBAR_MIN_WIDTH 220px)
    expect(resolveSidebarMaxWidth(580)).toBe(220);
    expect(clampSidebarWidth(304, 580)).toBe(220);

    // Omitted viewport defaults to full 520px max
    expect(clampSidebarWidth(480)).toBe(480);
    expect(clampSidebarWidth(600)).toBe(520);

    // Invalid / NaN / null / empty values fall back safely to default (304px, clamped to viewport)
    expect(clampSidebarWidth(NaN, 1920)).toBe(304);
    expect(clampSidebarWidth(undefined, 1920)).toBe(304);
    expect(clampSidebarWidth(null, 1920)).toBe(304);
    expect(clampSidebarWidth('', 1920)).toBe(304);
    expect(clampSidebarWidth('abc', 1920)).toBe(304);
    expect(clampSidebarWidth(Infinity, 1920)).toBe(304);
    expect(clampSidebarWidth(NaN, 600)).toBe(220);
  });

  it('loadSavedSidebarWidth and saveSidebarWidth persist cleanly and tolerate storage errors', () => {
    const storage = createMemoryStorage();
    expect(loadSavedSidebarWidth(storage, 1440)).toBe(304);

    const saved = saveSidebarWidth(412, storage);
    expect(saved).toBe(412);
    expect(storage.getItem(SIDEBAR_WIDTH_STORAGE_KEY)).toBe('412');
    expect(loadSavedSidebarWidth(storage, 1440)).toBe(412);
    // Clamps persisted width when reopened in a narrower desktop window
    expect(loadSavedSidebarWidth(storage, 800)).toBe(380);

    // Corrupt storage value falls back safely
    storage.setItem(SIDEBAR_WIDTH_STORAGE_KEY, 'corrupt-value');
    expect(loadSavedSidebarWidth(storage, 1440)).toBe(304);

    // Throwing storage (private mode / quota exceeded) never throws
    const brokenStorage = {
      getItem() {
        throw new Error('SecurityError');
      },
      setItem() {
        throw new Error('QuotaExceededError');
      }
    };
    expect(loadSavedSidebarWidth(brokenStorage, 1440)).toBe(304);
    expect(() => saveSidebarWidth(350, brokenStorage)).not.toThrow();
    expect(loadSavedSidebarWidth(null, 1440)).toBe(304);
  });

  it('wires resizable divider handle, Pointer Events, dblclick reset, and CSS variable width in ChatShellApp & legacy.css', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('id="sidebarResizeHandle"');
    expect(shell).toContain('role="separator"');
    expect(shell).toContain('aria-orientation="vertical"');
    expect(shell).toContain('--sidebar-width');
    expect(shell).toContain('@pointerdown="handleSidebarResizeStart"');
    expect(shell).toContain('@dblclick="handleSidebarResizeReset"');
    expect(shell).toContain('is-resizing-sidebar');
    expect(shell).toContain('saveSidebarWidth');
    expect(shell).toContain('clampSidebarWidth');
    // Regression guard: keep preferredSidebarWidth intact across compact login window (430x590) -> main expansion
    expect(shell).toContain('preferredSidebarWidth');
    expect(shell).toContain('loadSavedSidebarWidth()');

    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
    expect(css).toMatch(/\.chat-sidebar\s*\{[\s\S]*?width:\s*var\(--sidebar-width,\s*304px\)/);
    expect(css).toContain('.sidebar-resize-handle');
    expect(css).toMatch(/\.sidebar-resize-handle[\s\S]*?cursor:\s*col-resize/);
    expect(css).toContain('.is-resizing-sidebar');
    expect(css).toMatch(/@media\s*\(max-width:\s*768px\)[\s\S]*?\.sidebar-resize-handle\s*\{[\s\S]*?display:\s*none/);
  });
});
