'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');

const utils = require('../src/screenshot-utils');

test('DEFAULT_SCREENSHOT_SHORTCUT and normalizeShortcut handle valid, messy, and invalid values', () => {
  assert.equal(utils.DEFAULT_SCREENSHOT_SHORTCUT, 'Alt+A');
  assert.equal(utils.normalizeShortcut('alt+a'), 'Alt+A');
  assert.equal(utils.normalizeShortcut('  ctrl + shift + s '), 'Ctrl+Shift+S');
  assert.equal(utils.normalizeShortcut('CommandOrControl+Alt+X'), 'CommandOrControl+Alt+X');
  assert.equal(utils.normalizeShortcut('Alt+F1'), 'Alt+F1');

  // Empty, whitespace, single unmodified key, or malformed values fall back to Alt+A
  assert.equal(utils.normalizeShortcut(''), 'Alt+A');
  assert.equal(utils.normalizeShortcut('   '), 'Alt+A');
  assert.equal(utils.normalizeShortcut(null), 'Alt+A');
  assert.equal(utils.normalizeShortcut('A'), 'Alt+A');
  assert.equal(utils.normalizeShortcut('Alt+'), 'Alt+A');
  assert.equal(utils.normalizeShortcut('Alt+\nA'), 'Alt+A');
});

test('normalizeSelectionRect supports all 4 drag quadrants and clamps to viewport bounds', () => {
  // Top-left to bottom-right
  assert.deepEqual(utils.normalizeSelectionRect(100, 120, 420, 360, 1920, 1080), {
    x: 100,
    y: 120,
    width: 320,
    height: 240
  });

  // Bottom-right to top-left
  assert.deepEqual(utils.normalizeSelectionRect(420, 360, 100, 120, 1920, 1080), {
    x: 100,
    y: 120,
    width: 320,
    height: 240
  });

  // Top-right to bottom-left
  assert.deepEqual(utils.normalizeSelectionRect(400, 50, 150, 250, 1920, 1080), {
    x: 150,
    y: 50,
    width: 250,
    height: 200
  });

  // Bottom-left to top-right with out-of-bounds clamping
  assert.deepEqual(utils.normalizeSelectionRect(-40, 1200, 2100, -30, 1920, 1080), {
    x: 0,
    y: 0,
    width: 1920,
    height: 1080
  });
});

test('applyHandleResize supports all 8 handles, edge clamping, and reverse-flip', () => {
  const base = { x: 200, y: 150, width: 300, height: 200 };

  assert.deepEqual(utils.applyHandleResize(base, 'nw', -30, -20, 1920, 1080), {
    x: 170,
    y: 130,
    width: 330,
    height: 220
  });
  assert.deepEqual(utils.applyHandleResize(base, 'n', 50, 40, 1920, 1080), {
    x: 200,
    y: 190,
    width: 300,
    height: 160
  });
  assert.deepEqual(utils.applyHandleResize(base, 'ne', 60, -30, 1920, 1080), {
    x: 200,
    y: 120,
    width: 360,
    height: 230
  });
  assert.deepEqual(utils.applyHandleResize(base, 'e', -50, 99, 1920, 1080), {
    x: 200,
    y: 150,
    width: 250,
    height: 200
  });
  assert.deepEqual(utils.applyHandleResize(base, 'se', 80, 90, 1920, 1080), {
    x: 200,
    y: 150,
    width: 380,
    height: 290
  });
  assert.deepEqual(utils.applyHandleResize(base, 's', 12, -40, 1920, 1080), {
    x: 200,
    y: 150,
    width: 300,
    height: 160
  });
  assert.deepEqual(utils.applyHandleResize(base, 'sw', 40, 60, 1920, 1080), {
    x: 240,
    y: 150,
    width: 260,
    height: 260
  });
  assert.deepEqual(utils.applyHandleResize(base, 'w', -250, 10, 1920, 1080), {
    x: 0,
    y: 150,
    width: 500,
    height: 200
  });

  // Reverse drag across opposite edges flips cleanly
  assert.deepEqual(utils.applyHandleResize(base, 'se', -400, -300, 1920, 1080), {
    x: 100,
    y: 50,
    width: 100,
    height: 100
  });
});

test('moveSelectionRect translates selection and clamps cleanly within viewport', () => {
  const base = { x: 100, y: 100, width: 400, height: 300 };

  assert.deepEqual(utils.moveSelectionRect(base, 50, -40, 1920, 1080), {
    x: 150,
    y: 60,
    width: 400,
    height: 300
  });

  // Clamp top-left
  assert.deepEqual(utils.moveSelectionRect(base, -500, -500, 1920, 1080), {
    x: 0,
    y: 0,
    width: 400,
    height: 300
  });

  // Clamp bottom-right
  assert.deepEqual(utils.moveSelectionRect(base, 2000, 2000, 1920, 1080), {
    x: 1520,
    y: 780,
    width: 400,
    height: 300
  });
});

test('computeCropPhysicalRect maps CSS rect accurately across HiDPI scale factors without overflow', () => {
  // 150% DPI scaling on 2560x1440 physical display
  assert.deepEqual(
    utils.computeCropPhysicalRect({ x: 100, y: 200, width: 400, height: 300 }, 1.5, 2560, 1440),
    { x: 150, y: 300, width: 600, height: 450 }
  );

  // 200% DPI scaling clamped to image edge
  assert.deepEqual(
    utils.computeCropPhysicalRect({ x: 900, y: 500, width: 100, height: 80 }, 2, 1920, 1080),
    { x: 1800, y: 1000, width: 120, height: 80 }
  );

  // Tiny / zero-size edge guarantees at least 1x1 inside bounds
  assert.deepEqual(
    utils.computeCropPhysicalRect({ x: 1920, y: 1080, width: 0, height: 0 }, 1, 1920, 1080),
    { x: 1919, y: 1079, width: 1, height: 1 }
  );
});

test('computeToolbarPosition flips cleanly at bottom/top/fullscreen and clamps horizontally', () => {
  const tb = { width: 340, height: 40 };
  const vp = { width: 1280, height: 720 };

  // Normal: below selection, right-aligned to selection
  const normal = utils.computeToolbarPosition({ x: 200, y: 120, width: 500, height: 300 }, tb, vp);
  assert.equal(normal.placement, 'bottom');
  assert.equal(normal.left, 360);
  assert.equal(normal.top, 428);

  // Near bottom edge: flips above selection
  const nearBottom = utils.computeToolbarPosition({ x: 400, y: 400, width: 400, height: 300 }, tb, vp);
  assert.equal(nearBottom.placement, 'top');
  assert.equal(nearBottom.left, 460);
  assert.equal(nearBottom.top, 352);

  // Fullscreen selection: neither below nor above fits -> inside bottom
  const full = utils.computeToolbarPosition({ x: 0, y: 0, width: 1280, height: 720 }, tb, vp);
  assert.equal(full.placement, 'inside-bottom');
  assert.ok(full.top >= 8 && full.top + tb.height <= vp.height - 8);
  assert.ok(full.left >= 8 && full.left + tb.width <= vp.width - 8);

  // Narrow selection near left edge: horizontal clamp prevents left clipping
  const leftEdge = utils.computeToolbarPosition({ x: 10, y: 100, width: 60, height: 80 }, tb, vp);
  assert.equal(leftEdge.left, 8);
});

test('computeSizeBadgePosition places above selection and flips inside when near top edge', () => {
  const badge = { width: 88, height: 24 };
  const vp = { width: 1280, height: 720 };

  const normal = utils.computeSizeBadgePosition({ x: 200, y: 100, width: 300, height: 200 }, badge, vp);
  assert.equal(normal.placement, 'top');
  assert.equal(normal.left, 200);
  assert.equal(normal.top, 70);

  const topEdge = utils.computeSizeBadgePosition({ x: 20, y: 5, width: 300, height: 200 }, badge, vp);
  assert.equal(topEdge.placement, 'inside-top');
  assert.ok(topEdge.top >= 6);
  assert.ok(topEdge.left >= 6);
});

test('formatScreenshotFilename formats deterministic local timestamp PNG name', () => {
  const sample = new Date(2026, 11, 7, 9, 5, 3); // 2026-12-07 09:05:03
  assert.equal(utils.formatScreenshotFilename(sample), 'jianqiao-screenshot-20261207-090503.png');
});

test('matchSourceToDisplay matches by display_id first and falls back safely', () => {
  const sources = [
    { id: 'screen:1:0', display_id: '1001', name: 'Primary' },
    { id: 'screen:2:0', display_id: '2002', name: 'Secondary' }
  ];

  // Exact display_id match (even when order differs)
  assert.equal(utils.matchSourceToDisplay(sources, { id: 2002 }, 0).id, 'screen:2:0');
  assert.equal(utils.matchSourceToDisplay(sources, { id: '1001' }, 1).id, 'screen:1:0');

  // Missing display_id falls back to fallbackIndex
  const noDisplayIdSources = [
    { id: 'screen:a', display_id: '' },
    { id: 'screen:b', display_id: '' }
  ];
  assert.equal(utils.matchSourceToDisplay(noDisplayIdSources, { id: 9999 }, 1).id, 'screen:b');

  // Out-of-range fallbackIndex falls back to primary source[0]
  assert.equal(utils.matchSourceToDisplay(noDisplayIdSources, { id: 9999 }, 5).id, 'screen:a');

  // Empty sources returns null
  assert.equal(utils.matchSourceToDisplay([], { id: 1001 }, 0), null);
});

test('screenshot-controller enforces Electron 45 async ClipboardItem write/verify, 5-attempt backoff retry, explicit failure event, and full cleanup', async () => {
  const { createScreenshotController } = require('../src/screenshot-controller');
  const fs = require('node:fs');
  const os = require('node:os');
  const path = require('node:path');

  const ipcOnHandlers = new Map();
  const ipcInvokeHandlers = new Map();
  const createdWindows = [];
  let mainFocusCount = 0;

  class FakeBrowserWindow {
    constructor(opts) {
      this.opts = opts;
      this._destroyed = false;
      this._visible = false;
      this._focusCount = 0;
      this._listeners = new Map();
      const wcListeners = new Map();
      this.webContents = {
        id: createdWindows.length + 100,
        sent: [],
        once: (ev, fn) => wcListeners.set(ev, fn),
        on: () => {},
        setWindowOpenHandler: () => {},
        send: (ch, payload) => this.webContents.sent.push({ ch, payload })
      };
      this._wcListeners = wcListeners;
      createdWindows.push(this);
    }
    setAlwaysOnTop() {}
    setVisibleOnAllWorkspaces() {}
    setBounds() {}
    isDestroyed() { return this._destroyed; }
    isVisible() { return this._visible; }
    show() { this._visible = true; }
    focus() { this._focusCount += 1; }
    on(ev, fn) { this._listeners.set(ev, fn); }
    loadFile() {
      const fn = this._wcListeners.get('did-finish-load');
      if (fn) fn();
      return Promise.resolve();
    }
    destroy() {
      this._destroyed = true;
      this._visible = false;
      const fn = this._listeners.get('closed');
      if (fn) fn();
    }
  }

  class FakeClipboardItem {
    constructor(items) {
      this._items = { ...items };
      this.types = Object.keys(this._items);
    }
    async getType(mime) {
      if (!(mime in this._items)) {
        throw new Error(`Missing type ${mime}`);
      }
      return this._items[mime];
    }
  }

  const mainSentMessages = [];
  const fakeMainWindow = {
    isDestroyed: () => false,
    isVisible: () => true,
    isMinimized: () => false,
    focus: () => { mainFocusCount += 1; },
    webContents: {
      send: (ch, payload) => mainSentMessages.push({ ch, payload })
    }
  };

  const fakePng = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13]);
  const fakePngDataUrl = `data:image/png;base64,${fakePng.toString('base64')}`;
  const saveEvents = [];
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-shot-test-'));
  const saveTarget = path.join(tmpDir, 'saved.png');

  let writeCalls = [];
  let storedClipboardItems = [];
  let writeThrowCountdown = 0;
  let verifyEmptyCountdown = 0;
  let forceAllWritesFail = false;

  // Strictly mirrors Electron 45 clipboard API: NO writeImage / readImage / availableFormats
  const fakeElectron45Clipboard = {
    clear: () => { storedClipboardItems = []; },
    write: async (items) => {
      if (!Array.isArray(items) || items.some((it) => !(it instanceof FakeClipboardItem))) {
        throw new TypeError('clipboard.write expects an array of ClipboardItem');
      }
      writeCalls.push(items);
      if (forceAllWritesFail) {
        throw new Error('Windows clipboard locked');
      }
      if (writeThrowCountdown > 0) {
        writeThrowCountdown -= 1;
        throw new Error('Transient clipboard lock');
      }
      storedClipboardItems = items;
    },
    has: async (mime) => {
      if (verifyEmptyCountdown > 0) {
        verifyEmptyCountdown -= 1;
        return false;
      }
      return storedClipboardItems.some((it) => Array.isArray(it.types) && it.types.includes(mime));
    },
    read: async () => storedClipboardItems,
    readText: async () => '',
    writeText: async () => {}
  };

  const ctrl = createScreenshotController({
    app: { getPath: () => tmpDir },
    BrowserWindow: FakeBrowserWindow,
    clipboard: fakeElectron45Clipboard,
    ClipboardItem: FakeClipboardItem,
    desktopCapturer: {
      getSources: async () => [
        {
          id: 'screen:1',
          display_id: '10',
          thumbnail: {
            isEmpty: () => false,
            getSize: () => ({ width: 2560, height: 1440 }),
            toPNG: () => fakePng
          }
        },
        {
          id: 'screen:2',
          display_id: '20',
          thumbnail: {
            isEmpty: () => false,
            getSize: () => ({ width: 1920, height: 1080 }),
            toPNG: () => fakePng
          }
        }
      ]
    },
    dialog: {
      showSaveDialog: async () => {
        saveEvents.push({ overlaysStillOpen: createdWindows.some((w) => !w.isDestroyed()) });
        return { canceled: false, filePath: saveTarget };
      }
    },
    ipcMain: {
      on: (ch, fn) => ipcOnHandlers.set(ch, fn),
      removeListener: (ch) => ipcOnHandlers.delete(ch),
      handle: (ch, fn) => ipcInvokeHandlers.set(ch, fn),
      removeHandler: (ch) => ipcInvokeHandlers.delete(ch)
    },
    nativeImage: {
      createFromBuffer: (buf) => ({
        buf,
        isEmpty: () => !buf || buf.length === 0,
        getSize: () => ({ width: 320, height: 240 })
      })
    },
    screen: {
      getAllDisplays: () => [
        { id: 10, scaleFactor: 1.5, bounds: { x: 0, y: 0, width: 1707, height: 960 } },
        { id: 20, scaleFactor: 1, bounds: { x: 1707, y: 0, width: 1920, height: 1080 } }
      ],
      getCursorScreenPoint: () => ({ x: 500, y: 300 }),
      getDisplayNearestPoint: () => ({ id: 10 })
    },
    getMainWindow: () => fakeMainWindow,
    clipboardRetryDelayMs: 5
  });

  try {
    // 1. Capture opens 2 securely isolated overlay windows (one per display)
    assert.equal(await ctrl.startCapture(), true);
    assert.equal(createdWindows.length, 2);
    for (const win of createdWindows) {
      assert.equal(win.opts.webPreferences.contextIsolation, true);
      assert.equal(win.opts.webPreferences.nodeIntegration, false);
      assert.equal(win.opts.webPreferences.sandbox, true);
      assert.equal(win.opts.webPreferences.webSecurity, true);
    }

    // 2. Re-entry while active does NOT stack new overlay windows
    assert.equal(await ctrl.startCapture(), false);
    assert.equal(createdWindows.length, 2);

    // 3. First-attempt success writes image/png ClipboardItem, verifies read-back, defers destroy, and notifies copied
    const confirmFn = ipcInvokeHandlers.get('jianqiao:screenshot-confirm');
    const firstRes = await confirmFn({ sender: createdWindows[0].webContents }, fakePngDataUrl);
    assert.equal(firstRes.ok, true);
    assert.equal(writeCalls.length, 1);
    const writtenBlob = await storedClipboardItems[0].getType('image/png');
    assert.equal(Buffer.compare(Buffer.from(await writtenBlob.arrayBuffer()), fakePng), 0);
    assert.equal(createdWindows[0].isDestroyed(), false);

    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(ctrl.isActive(), false);
    assert.equal(createdWindows.every((w) => w.isDestroyed()), true);
    assert.equal(mainFocusCount, 1);
    assert.equal(mainSentMessages.length, 1);
    assert.equal(mainSentMessages[0].ch, 'jianqiao:screenshot-copied');
    assert.deepEqual(mainSentMessages[0].payload, { width: 320, height: 240 });

    // 4. Transient lock + verify miss retries up to 5 attempts and succeeds when lock clears (also accepts Uint8Array)
    writeCalls = [];
    storedClipboardItems = [];
    writeThrowCountdown = 2; // Fail attempts 1-2 via throw
    verifyEmptyCountdown = 1; // Fail attempt 3 via has('image/png') === false, succeed on attempt 4
    assert.equal(await ctrl.startCapture(), true);
    const retryWin = createdWindows[createdWindows.length - 1];
    const retryRes = await confirmFn({ sender: retryWin.webContents }, new Uint8Array(fakePng));
    assert.equal(retryRes.ok, true);
    assert.equal(writeCalls.length, 4);
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(ctrl.isActive(), false);
    assert.equal(mainSentMessages[mainSentMessages.length - 1].ch, 'jianqiao:screenshot-copied');

    // 5. All 5 attempts failing MUST return { ok: false, error: 'clipboard-write-failed' } and emit ONLY jianqiao:screenshot-failed (NEVER copied)
    writeCalls = [];
    storedClipboardItems = [];
    forceAllWritesFail = true;
    const msgCountBeforeFail = mainSentMessages.length;
    assert.equal(await ctrl.startCapture(), true);
    const failWin = createdWindows[createdWindows.length - 1];
    const failRes = await confirmFn({ sender: failWin.webContents }, fakePngDataUrl);
    assert.equal(failRes.ok, false);
    assert.equal(failRes.error, 'clipboard-write-failed');
    assert.equal(writeCalls.length, 5);
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(ctrl.isActive(), false);
    const emittedOnFail = mainSentMessages.slice(msgCountBeforeFail);
    assert.equal(emittedOnFail.length, 1);
    assert.equal(emittedOnFail[0].ch, 'jianqiao:screenshot-failed');
    assert.ok(String(emittedOnFail[0].payload.message || '').includes('剪贴板'));
    assert.equal(emittedOnFail.some((m) => m.ch === 'jianqiao:screenshot-copied'), false);
    forceAllWritesFail = false;

    // 6. Save closes overlays BEFORE opening native save dialog and writes PNG file
    assert.equal(await ctrl.startCapture(), true);
    const activeWin = createdWindows[createdWindows.length - 1];
    const saveFn = ipcInvokeHandlers.get('jianqiao:screenshot-save');
    const saveRes = await saveFn({ sender: activeWin.webContents }, fakePngDataUrl);
    assert.equal(saveRes.ok, true);
    assert.deepEqual(saveEvents, [{ overlaysStillOpen: false }]);
    assert.equal(fs.existsSync(saveTarget), true);
    assert.equal(Buffer.compare(fs.readFileSync(saveTarget), fakePng), 0);
    assert.equal(ctrl.isActive(), false);
  } finally {
    ctrl.dispose();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('clipboard-image helper reads Electron 45 async ClipboardItem image/* blobs cleanly and handles empty/error clipboards', async () => {
  const { readClipboardImageDataUrl, writePngToClipboardWithRetry } = require('../src/clipboard-image');
  const fakePng = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4]);

  const fakeNativeImage = {
    createFromBuffer: (buf) => ({
      isEmpty: () => !buf || buf.length === 0,
      getSize: () => ({ width: 400, height: 300 }),
      toDataURL: () => `data:image/png;base64,${buf.toString('base64')}`
    })
  };

  // Reads image/png from clipboard.read()
  const okRes = await readClipboardImageDataUrl({
    clipboard: {
      read: async () => [
        {
          types: ['text/plain', 'image/png'],
          getType: async (t) => (t === 'image/png' ? new Blob([fakePng], { type: 'image/png' }) : new Blob(['hi']))
        }
      ]
    },
    nativeImage: fakeNativeImage
  });
  assert.equal(okRes.ok, true);
  assert.equal(okRes.width, 400);
  assert.equal(okRes.height, 300);
  assert.equal(okRes.dataUrl, `data:image/png;base64,${fakePng.toString('base64')}`);

  // Returns { ok: false } when clipboard contains only text
  const textOnlyRes = await readClipboardImageDataUrl({
    clipboard: {
      read: async () => [{ types: ['text/plain'], getType: async () => new Blob(['hello']) }]
    },
    nativeImage: fakeNativeImage
  });
  assert.equal(textOnlyRes.ok, false);

  // Returns { ok: false } when clipboard API is unavailable (NEVER fake-succeeds on write)
  const missingApiRes = await writePngToClipboardWithRetry({
    clipboard: {},
    ClipboardItem: undefined,
    pngBuffer: fakePng,
    maxAttempts: 2,
    retryDelayMs: 0
  });
  assert.equal(missingApiRes.ok, false);
});

test('Electron 45 contract guard: desktop/src/*.js must NEVER call removed sync clipboard APIs and must wire Ctrl+C + failure IPC', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const srcDir = path.resolve(__dirname, '../src');
  const jsFiles = fs.readdirSync(srcDir).filter((f) => f.endsWith('.js'));

  const forbiddenPatterns = [
    /\bclipboard\.writeImage\b/,
    /\bclipboard\.readImage\b/,
    /\bclipboard\.availableFormats\b/
  ];

  for (const file of jsFiles) {
    const content = fs.readFileSync(path.join(srcDir, file), 'utf8');
    for (const re of forbiddenPatterns) {
      assert.doesNotMatch(content, re, `${file} must not use removed Electron 45 sync API ${re}`);
    }
  }

  const mainSrc = fs.readFileSync(path.join(srcDir, 'main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.join(srcDir, 'preload.js'), 'utf8');
  const rendererSrc = fs.readFileSync(path.join(srcDir, 'screenshot-renderer.js'), 'utf8');

  assert.match(mainSrc, /\bClipboardItem\b/);
  assert.match(mainSrc, /ipcMain\.handle\('jianqiao:read-clipboard-image',\s*async\s*\(/);
  assert.match(mainSrc, /Promise\.resolve\(clipboard\.writeText\(/);
  assert.match(preloadSrc, /onScreenshotFailed:/);
  assert.match(preloadSrc, /jianqiao:screenshot-failed/);
  assert.match(rendererSrc, /ev\.key\.toLowerCase\(\)\s*===\s*'c'/);
});
