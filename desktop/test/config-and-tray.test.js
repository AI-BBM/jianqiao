'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const config = require('../src/config');
const tray = require('../src/tray');

test('config normalizes URLs, AppUserModelId, and prefers PORTABLE_EXECUTABLE_FILE', () => {
  assert.equal(config.APP_ID, 'cn.aibbm.jianqiao.desktop');
  assert.equal(config.normalizeServerUrl('https://chat.aibbm.cn///'), 'https://chat.aibbm.cn');
  assert.equal(config.normalizeServerUrl('  '), 'https://chat.aibbm.cn');
  assert.equal(config.buildAppUrl('https://chat.aibbm.cn/'), 'https://chat.aibbm.cn/app');

  assert.equal(
    config.resolveLaunchExecutable(
      { PORTABLE_EXECUTABLE_FILE: 'D:\\Tools\\jianqiao-desktop.exe' },
      'C:\\Temp\\app\\jianqiao-desktop.exe'
    ),
    'D:\\Tools\\jianqiao-desktop.exe'
  );
  assert.equal(
    config.resolveLaunchExecutable({}, 'C:\\App\\jianqiao-desktop.exe'),
    'C:\\App\\jianqiao-desktop.exe'
  );
});

test('config loadConfig and saveConfig persist user preferences safely', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-cfg-test-'));
  const filePath = path.join(tmpDir, 'config.json');
  try {
    const def = config.loadConfig(filePath);
    assert.equal(def.serverUrl, 'https://chat.aibbm.cn');
    assert.equal(def.autoStart, false);
    assert.equal(def.screenshotShortcut, 'Alt+A');

    config.saveConfig(filePath, {
      serverUrl: 'https://chat.aibbm.cn/',
      autoStart: true,
      screenshotShortcut: 'ctrl+shift+a'
    });
    const reloaded = config.loadConfig(filePath);
    assert.equal(reloaded.serverUrl, 'https://chat.aibbm.cn');
    assert.equal(reloaded.autoStart, true);
    assert.equal(reloaded.screenshotShortcut, 'Ctrl+Shift+A');

    fs.writeFileSync(filePath, 'not-json', 'utf8');
    const recovered = config.loadConfig(filePath);
    assert.equal(recovered.serverUrl, 'https://chat.aibbm.cn');
    assert.equal(recovered.screenshotShortcut, 'Alt+A');
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('tray menu template includes screenshot entry, conflict hint, required Chinese items, and close policy', () => {
  const calls = [];
  const template = tray.buildTrayMenuTemplate({
    version: '2.5.5',
    autoStart: true,
    screenshotShortcut: 'Alt+A',
    shortcutRegistered: true,
    handlers: {
      onShow: () => calls.push('show'),
      onScreenshot: () => calls.push('screenshot'),
      onCheckUpdate: () => calls.push('update'),
      onToggleAutoStart: (checked) => calls.push(`autostart:${checked}`),
      onQuit: () => calls.push('quit')
    }
  });

  assert.equal(template.length, 6);
  assert.equal(template[0].label, '打开舰桥');
  assert.equal(template[1].label, '截图 (Alt+A)');
  assert.equal(template[2].label, '检查更新 (v2.5.5)');
  assert.equal(template[3].label, '开机自启动');
  assert.equal(template[3].type, 'checkbox');
  assert.equal(template[3].checked, true);
  assert.equal(template[4].type, 'separator');
  assert.equal(template[5].label, '退出舰桥');

  template[0].click();
  template[1].click();
  template[2].click();
  template[3].click({ checked: false });
  template[5].click();
  assert.deepEqual(calls, ['show', 'screenshot', 'update', 'autostart:false', 'quit']);

  // Conflict state shows occupied hint while still remaining clickable
  const conflictCalls = [];
  const conflictTpl = tray.buildTrayMenuTemplate({
    version: '2.5.5',
    autoStart: false,
    screenshotShortcut: 'Alt+A',
    shortcutRegistered: false,
    handlers: {
      onScreenshot: () => conflictCalls.push('screenshot-fallback')
    }
  });
  assert.equal(conflictTpl[1].label, '截图 (Alt+A 已被占用)');
  conflictTpl[1].click();
  assert.deepEqual(conflictCalls, ['screenshot-fallback']);

  // Window close-to-tray policy
  assert.equal(tray.shouldHideInsteadOfQuit({ isQuitting: false }), true);
  assert.equal(tray.shouldHideInsteadOfQuit({ isQuitting: true }), false);
});

test('tray flashing alternates normal icon with genuine 16x16 transparent PNG, is idempotent, and cleans up cleanly', async () => {
  // Verify genuine 16x16 RGBA PNG signature and IHDR dimensions
  const png = tray.TRANSPARENT_16X16_PNG;
  assert.ok(Buffer.isBuffer(png));
  assert.equal(png.subarray(0, 8).toString('hex'), '89504e470d0a1a0a');
  assert.equal(png.subarray(12, 16).toString('ascii'), 'IHDR');
  assert.equal(png.readUInt32BE(16), 16);
  assert.equal(png.readUInt32BE(20), 16);
  assert.equal(png[24], 8); // bit depth 8
  assert.equal(png[25], 6); // RGBA color type
  assert.equal(tray.FLASH_INTERVAL_MS, 450);

  const normalImg = { kind: 'normal' };
  const blankImg = { kind: 'blank' };
  const setImageCalls = [];
  const tooltipCalls = [];

  class FakeTray {
    constructor(img) {
      this.initialImg = img;
      this.listeners = new Map();
    }
    setToolTip(tip) {
      tooltipCalls.push(tip);
    }
    setContextMenu() {}
    setImage(img) {
      setImageCalls.push(img);
    }
    on(ev, fn) {
      this.listeners.set(ev, fn);
    }
  }

  let blankBufReceived = null;
  const ctrl = tray.createAppTray({
    Tray: FakeTray,
    Menu: { buildFromTemplate: (t) => t },
    nativeImage: {
      createFromPath: () => normalImg,
      createFromBuffer: (buf) => {
        blankBufReceived = buf;
        return blankImg;
      }
    },
    iconPath: 'assets/jianqiao.ico',
    version: '2.5.13',
    autoStart: false,
    handlers: {},
    flashIntervalMs: 25
  });

  try {
    assert.equal(blankBufReceived, tray.TRANSPARENT_16X16_PNG);
    assert.equal(ctrl.isFlashing(), false);
    assert.equal(tooltipCalls[tooltipCalls.length - 1], '舰桥 (Jianqiao Desktop) v2.5.13');

    // Start flashing: immediate blank frame + alternating ticks
    assert.equal(ctrl.startFlashing({ tooltip: '舰桥 - 有 1 条未读消息' }), true);
    assert.equal(ctrl.isFlashing(), true);
    assert.equal(tooltipCalls[tooltipCalls.length - 1], '舰桥 - 有 1 条未读消息');
    assert.equal(setImageCalls[0], blankImg);

    // Calling startFlashing again is strictly idempotent (updates tooltip, does NOT stack timers)
    const countBeforeRepeat = setImageCalls.length;
    assert.equal(ctrl.startFlashing({ tooltip: '舰桥 - 有 2 条未读消息' }), true);
    assert.equal(ctrl.isFlashing(), true);
    assert.equal(tooltipCalls[tooltipCalls.length - 1], '舰桥 - 有 2 条未读消息');
    assert.equal(setImageCalls.length, countBeforeRepeat);

    // Wait for >= 2 alternation ticks to verify normal <-> blank toggling
    await new Promise((r) => setTimeout(r, 95));
    assert.ok(setImageCalls.includes(blankImg));
    assert.ok(setImageCalls.includes(normalImg));

    // Stop flashing restores normal icon and default tooltip, and halts all ticks
    ctrl.stopFlashing();
    assert.equal(ctrl.isFlashing(), false);
    assert.equal(setImageCalls[setImageCalls.length - 1], normalImg);
    assert.equal(tooltipCalls[tooltipCalls.length - 1], '舰桥 (Jianqiao Desktop) v2.5.13');

    const countAfterStop = setImageCalls.length;
    await new Promise((r) => setTimeout(r, 70));
    assert.equal(setImageCalls.length, countAfterStop);

    // Dispose stops active flashing and prevents re-starting
    ctrl.startFlashing();
    assert.equal(ctrl.isFlashing(), true);
    ctrl.dispose();
    assert.equal(ctrl.isFlashing(), false);
    assert.equal(ctrl.startFlashing(), false);
    assert.equal(ctrl.isFlashing(), false);
  } finally {
    ctrl.dispose();
  }
});

test('main.js blocks OS Toast notifications, wires tray flash + clear-incoming IPC, and bumps v2.5.13', () => {
  const mainSrc = fs.readFileSync(path.resolve(__dirname, '../src/main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.resolve(__dirname, '../src/preload.js'), 'utf8');

  // Must NEVER instantiate NativeNotification inside installNotificationBridge (zero OS Toast)
  assert.doesNotMatch(mainSrc, /new\s+NativeNotification\s*\(/);
  assert.match(mainSrc, /trayController\.startFlashing\(/);
  assert.match(mainSrc, /trayController\.stopFlashing\(/);
  assert.match(mainSrc, /trayController\.dispose\(/);
  assert.match(mainSrc, /jianqiao:clear-incoming/);
  assert.match(mainSrc, /2\.5\.13/);

  assert.match(preloadSrc, /clearIncomingAlert/);
  assert.match(preloadSrc, /jianqiao:clear-incoming/);
  assert.match(preloadSrc, /2\.5\.13/);
});
