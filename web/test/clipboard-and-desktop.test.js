import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  clipboardHasPlainText,
  dataUrlToImageFile,
  extractClipboardImageFile,
  formatScreenshotFileName,
  isForeignEditableTarget,
  resolveDesktopWindowMode
} from '../src/utils/clipboard.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Clipboard Image Extraction & Native DataURL Fallback', () => {
  const sampleDate = new Date(2026, 11, 8, 9, 5, 3); // 2026-12-08 09:05:03

  it('extracts image from clipboardData.items and auto-names unnamed screenshots', () => {
    const unnamedFile = new File([new Uint8Array([137, 80, 78, 71])], '', { type: 'image/png' });
    const cd = {
      items: [
        { kind: 'string', type: 'text/plain', getAsFile: () => null },
        { kind: 'file', type: 'image/png', getAsFile: () => unnamedFile }
      ],
      files: []
    };

    const file = extractClipboardImageFile(cd, sampleDate);
    expect(file).not.toBeNull();
    expect(file.name).toBe('screenshot-20261208-090503.png');
    expect(file.type).toBe('image/png');
  });

  it('falls back to clipboardData.files when items is empty and preserves valid filenames', () => {
    const namedImg = new File([new Uint8Array([1, 2, 3])], 'capture.webp', { type: 'image/webp' });
    const cd = {
      items: [],
      files: [namedImg]
    };

    const file = extractClipboardImageFile(cd, sampleDate);
    expect(file).not.toBeNull();
    expect(file.name).toBe('capture.webp');
    expect(file.type).toBe('image/webp');
  });

  it('returns null for plain text clipboards and detects plain text presence cleanly', () => {
    const textOnlyCd = {
      items: [{ kind: 'string', type: 'text/plain', getAsFile: () => null }],
      files: [],
      getData: (t) => (t === 'text/plain' ? 'hello world' : '')
    };

    expect(extractClipboardImageFile(textOnlyCd, sampleDate)).toBeNull();
    expect(clipboardHasPlainText(textOnlyCd)).toBe(true);
    expect(clipboardHasPlainText({ getData: () => '   ' })).toBe(false);
  });

  it('converts Electron native clipboard PNG DataURL to uploadable File', async () => {
    const bytes = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10]);
    const b64 = Buffer.from(bytes).toString('base64');
    const dataUrl = `data:image/png;base64,${b64}`;

    const file = dataUrlToImageFile(dataUrl, sampleDate);
    expect(file).not.toBeNull();
    expect(file.name).toBe(formatScreenshotFileName(sampleDate));
    expect(file.type).toBe('image/png');
    const outBytes = new Uint8Array(await file.arrayBuffer());
    expect(Array.from(outBytes)).toEqual(Array.from(bytes));

    expect(dataUrlToImageFile('')).toBeNull();
    expect(dataUrlToImageFile('not-a-data-url')).toBeNull();
  });

  it('protects foreign inputs/search boxes while permitting chat textarea and non-editable chat area', () => {
    const chatTextarea = { tagName: 'TEXTAREA', isContentEditable: false };
    const searchInput = { tagName: 'INPUT', isContentEditable: false };
    const modalTextarea = { tagName: 'TEXTAREA', isContentEditable: false };
    const editableDiv = { tagName: 'DIV', isContentEditable: true };
    const msgBubbleDiv = { tagName: 'DIV', isContentEditable: false };

    expect(isForeignEditableTarget(chatTextarea, chatTextarea)).toBe(false);
    expect(isForeignEditableTarget(msgBubbleDiv, chatTextarea)).toBe(false);
    expect(isForeignEditableTarget(null, chatTextarea)).toBe(false);
    expect(isForeignEditableTarget(searchInput, chatTextarea)).toBe(true);
    expect(isForeignEditableTarget(modalTextarea, chatTextarea)).toBe(true);
    expect(isForeignEditableTarget(editableDiv, chatTextarea)).toBe(true);
  });

  it('computes desktop window mode deterministically from bootstrapping and authentication state', () => {
    expect(resolveDesktopWindowMode({ bootstrapping: true, authenticated: false })).toBe('login');
    expect(resolveDesktopWindowMode({ bootstrapping: true, authenticated: true })).toBe('login');
    expect(resolveDesktopWindowMode({ bootstrapping: false, authenticated: false })).toBe('login');
    expect(resolveDesktopWindowMode({ bootstrapping: false, authenticated: true })).toBe('main');
  });

  it('wires global paste fallback, screenshot-copied/failed notifications, and desktop window mode sync in Vue components', () => {
    const ws = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(ws).toContain('extractClipboardImageFile');
    expect(ws).toContain('readClipboardImage');
    expect(ws).toContain('focusInput');
    expect(ws).toContain("window.addEventListener('paste'");
    expect(ws).toContain('!fromTextarea || !clipboardHasPlainText(ev.clipboardData)');

    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('setWindowMode');
    expect(shell).toContain('onScreenshotCopied');
    expect(shell).toContain('onScreenshotFailed');
    expect(shell).toContain('unsubscribeScreenshotFailed');
    expect(shell).toContain('截图已复制到剪贴板');
    expect(shell).toContain('截图复制到剪贴板失败');
  });
});
