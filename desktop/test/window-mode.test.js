'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const windowMode = require('../src/window-mode');
const desktopStyles = require('../src/desktop-styles');

const primaryDisplay = { workArea: { x: 0, y: 0, width: 1920, height: 1040 } };

test('detectWindowMode classifies /app login, /app logged-in, /r/<token>, and /admin accurately', () => {
  assert.equal(windowMode.detectWindowModeFromUrl('https://chat.aibbm.cn/r/room123'), windowMode.MODE_MAIN);
  assert.equal(windowMode.detectWindowModeFromUrl('https://chat.aibbm.cn/admin'), windowMode.MODE_MAIN);
  assert.equal(windowMode.detectWindowModeFromUrl('https://chat.aibbm.cn/admin/rooms'), windowMode.MODE_MAIN);
  assert.equal(windowMode.detectWindowModeFromUrl('https://chat.aibbm.cn/app'), null);

  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/app', hasLoginCard: true, hasChatWorkspace: false }),
    windowMode.MODE_LOGIN
  );
  // Core regression fix: SPA bootstrapping/loading state on /app or / MUST stay compact MODE_LOGIN
  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/app', hasLoginCard: false, hasChatWorkspace: false }),
    windowMode.MODE_LOGIN
  );
  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/', hasLoginCard: false, hasChatWorkspace: false }),
    windowMode.MODE_LOGIN
  );
  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/app', hasLoginCard: false, hasChatWorkspace: true }),
    windowMode.MODE_MAIN
  );
  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/r/abc', hasLoginCard: true, hasChatWorkspace: false }),
    windowMode.MODE_MAIN
  );
  assert.equal(
    windowMode.detectWindowMode({ url: 'https://chat.aibbm.cn/admin', hasLoginCard: false, hasChatWorkspace: false }),
    windowMode.MODE_MAIN
  );
});

test('windowModeController restores saved main bounds on login->main and never clobbers them in login mode', () => {
  let persisted = { x: 180, y: 90, width: 1320, height: 840, isMaximized: true };
  let saveCalls = 0;

  const ctrl = windowMode.createWindowModeController({
    loadMainState: () => persisted,
    saveMainState: (next) => {
      saveCalls++;
      persisted = { ...next };
    },
    getDisplays: () => [primaryDisplay]
  });

  // 1. Startup in login mode: compact centered window (~430x590), never overwrites saved main bounds
  const toLogin = ctrl.transitionTo(windowMode.MODE_LOGIN);
  assert.equal(toLogin.mode, windowMode.MODE_LOGIN);
  assert.equal(toLogin.changed, true);
  assert.equal(toLogin.bounds.width, windowMode.LOGIN_WINDOW_WIDTH);
  assert.equal(toLogin.bounds.height, windowMode.LOGIN_WINDOW_HEIGHT);
  assert.equal(toLogin.bounds.isMaximized, false);
  assert.equal(saveCalls, 0);

  // Resizing while in login mode MUST NOT overwrite persisted main bounds
  const wroteInLogin = ctrl.recordMainBounds({ x: 10, y: 10, width: 430, height: 590, isMaximized: false });
  assert.equal(wroteInLogin, false);
  assert.equal(saveCalls, 0);
  assert.equal(persisted.width, 1320);

  // 2. Login succeeds -> expands to restored widescreen main bounds (including maximized flag)
  const toMain = ctrl.transitionTo(windowMode.MODE_MAIN);
  assert.equal(toMain.mode, windowMode.MODE_MAIN);
  assert.equal(toMain.changed, true);
  assert.equal(toMain.bounds.width, 1320);
  assert.equal(toMain.bounds.height, 840);
  assert.equal(toMain.bounds.isMaximized, true);
  assert.equal(toMain.bounds.minWidth, windowMode.MAIN_MIN_WIDTH);
  assert.equal(toMain.bounds.minHeight, windowMode.MAIN_MIN_HEIGHT);

  // Resizing in main mode persists normally
  const wroteInMain = ctrl.recordMainBounds({ x: 200, y: 100, width: 1400, height: 880, isMaximized: false });
  assert.equal(wroteInMain, true);
  assert.equal(saveCalls, 1);
  assert.equal(persisted.width, 1400);

  // 3. Logout -> returns to compact login window while snapshotting latest main bounds cleanly
  const backToLogin = ctrl.transitionTo(windowMode.MODE_LOGIN, { x: 240, y: 110, width: 1440, height: 900, isMaximized: false });
  assert.equal(backToLogin.mode, windowMode.MODE_LOGIN);
  assert.equal(backToLogin.bounds.width, windowMode.LOGIN_WINDOW_WIDTH);
  assert.equal(backToLogin.bounds.height, windowMode.LOGIN_WINDOW_HEIGHT);
  assert.equal(persisted.width, 1440);
  assert.equal(persisted.height, 900);
});

test('desktop login CSS hides mobile clutter and scopes injection strictly to Jianqiao origin', () => {
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /#iosGuideCard/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /\.ios-guide-card/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /#otherClientsRow/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /display:\s*none\s*!important/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /\.app-entry-card/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /max-width:\s*430px\s*!important/);
  assert.match(desktopStyles.LOGIN_DESKTOP_CSS, /margin:\s*0\s+auto\s*!important/);
  assert.doesNotMatch(desktopStyles.LOGIN_DESKTOP_CSS, /max-width:\s*none/);

  assert.equal(desktopStyles.shouldInjectDesktopLoginCss('https://chat.aibbm.cn/app', 'https://chat.aibbm.cn'), true);
  assert.equal(desktopStyles.shouldInjectDesktopLoginCss('https://evil.example.com/app', 'https://chat.aibbm.cn'), false);
  assert.equal(desktopStyles.shouldInjectDesktopLoginCss('about:blank', 'https://chat.aibbm.cn'), false);
  assert.equal(desktopStyles.shouldInjectDesktopLoginCss('file:///C:/test.html', 'https://chat.aibbm.cn'), false);
});

test('NSIS packaging configuration and installer.nsh sandbox ACL grant are properly wired', () => {
  const pkgPath = path.resolve(__dirname, '..', 'package.json');
  const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
  assert.equal(pkg.version, '2.5.13');
  assert.equal(pkg.build.win.target[0].target, 'nsis');
  assert.equal(pkg.build.nsis.oneClick, true);
  assert.equal(pkg.build.nsis.perMachine, false);
  assert.equal(pkg.build.nsis.deleteAppDataOnUninstall, false);
  assert.equal(pkg.build.nsis.include, 'build/installer.nsh');
  assert.equal(pkg.build.nsis.artifactName, 'jianqiao-desktop.exe');

  const icoPath = path.resolve(__dirname, '..', 'assets', 'jianqiao.ico');
  const icoBuf = fs.readFileSync(icoPath);
  assert.equal(icoBuf.readUInt16LE(0), 0);
  assert.equal(icoBuf.readUInt16LE(2), 1);
  const frameCount = icoBuf.readUInt16LE(4);
  assert.ok(frameCount >= 7, `expected >= 7 ICO frames, got ${frameCount}`);
  const widths = [];
  for (let i = 0; i < frameCount; i++) {
    const rawW = icoBuf.readUInt8(6 + i * 16);
    widths.push(rawW === 0 ? 256 : rawW);
  }
  for (const expected of [16, 24, 32, 48, 64, 128, 256]) {
    assert.ok(widths.includes(expected), `missing ${expected}px frame in jianqiao.ico: ${widths.join(',')}`);
  }
  assert.equal(fs.existsSync(path.resolve(__dirname, '..', 'assets', 'icon.svg')), false);

  const nshPath = path.resolve(__dirname, '..', 'build', 'installer.nsh');
  const nsh = fs.readFileSync(nshPath, 'utf8');
  assert.match(nsh, /!macro customInstall/);
  assert.match(nsh, /icacls\s+"\$INSTDIR"\s+\/grant\s+\*S-1-15-2-1:\(OI\)\(CI\)\(RX\)/);
  assert.match(nsh, /VIAddVersionKey\s+\/LANG=1033\s+"OriginalFilename"\s+"jianqiao-desktop\.exe"/);
});
