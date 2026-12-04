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

    config.saveConfig(filePath, { serverUrl: 'https://chat.aibbm.cn/', autoStart: true });
    const reloaded = config.loadConfig(filePath);
    assert.equal(reloaded.serverUrl, 'https://chat.aibbm.cn');
    assert.equal(reloaded.autoStart, true);

    fs.writeFileSync(filePath, 'not-json', 'utf8');
    assert.equal(config.loadConfig(filePath).serverUrl, 'https://chat.aibbm.cn');
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('tray menu template includes all required Chinese items and lifecycle close policy', () => {
  const calls = [];
  const template = tray.buildTrayMenuTemplate({
    version: '2.4.0',
    autoStart: true,
    handlers: {
      onShow: () => calls.push('show'),
      onCheckUpdate: () => calls.push('update'),
      onToggleAutoStart: (checked) => calls.push(`autostart:${checked}`),
      onQuit: () => calls.push('quit')
    }
  });

  assert.equal(template.length, 5);
  assert.equal(template[0].label, '打开舰桥');
  assert.equal(template[1].label, '检查更新 (v2.4.0)');
  assert.equal(template[2].label, '开机自启动');
  assert.equal(template[2].type, 'checkbox');
  assert.equal(template[2].checked, true);
  assert.equal(template[3].type, 'separator');
  assert.equal(template[4].label, '退出舰桥');

  template[0].click();
  template[1].click();
  template[2].click({ checked: false });
  template[4].click();
  assert.deepEqual(calls, ['show', 'update', 'autostart:false', 'quit']);

  // Window close-to-tray policy
  assert.equal(tray.shouldHideInsteadOfQuit({ isQuitting: false }), true);
  assert.equal(tray.shouldHideInsteadOfQuit({ isQuitting: true }), false);
});
