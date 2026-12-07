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
