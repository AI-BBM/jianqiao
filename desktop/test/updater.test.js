'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');

const updater = require('../src/updater');

test('compareSemver and isNewerVersion handle prefixes, prereleases and build metadata', () => {
  assert.equal(updater.compareSemver('2.4.0', '2.3.1'), 1);
  assert.equal(updater.compareSemver('v2.4.0', '2.4.0'), 0);
  assert.equal(updater.compareSemver('2.3.9', '2.4.0'), -1);
  assert.equal(updater.compareSemver('2.4.0', '2.4.0-rc.1'), 1);
  assert.equal(updater.compareSemver('2.4.0-beta.2', '2.4.0-beta.1'), 1);
  assert.equal(updater.compareSemver('2.4.0+build.9', '2.4.0'), 0);

  assert.equal(updater.isNewerVersion('2.4.1', '2.4.0'), true);
  assert.equal(updater.isNewerVersion('2.4.0', '2.4.0'), false);
  assert.equal(updater.isNewerVersion('2.3.0', '2.4.0'), false);
  assert.equal(updater.isNewerVersion('', '2.4.0'), false);
});

test('validateSha256Hex and isAllowedUpdateUrl enforce security rules', () => {
  const valid = 'A'.repeat(64);
  assert.equal(updater.validateSha256Hex(valid), 'a'.repeat(64));
  assert.throws(() => updater.validateSha256Hex('abc123'), /invalid sha256/i);
  assert.throws(() => updater.validateSha256Hex('g'.repeat(64)), /invalid sha256/i);

  assert.equal(updater.isAllowedUpdateUrl('https://github.com/AI-BBM/jianqiao/releases/download/v2.4.0/jianqiao-desktop.exe'), true);
  assert.equal(updater.isAllowedUpdateUrl('http://127.0.0.1:18080/update.exe'), true);
  assert.equal(updater.isAllowedUpdateUrl('http://localhost:8080/update.exe'), true);
  assert.equal(updater.isAllowedUpdateUrl('http://evil.example.com/update.exe'), false);
  assert.equal(updater.isAllowedUpdateUrl('file:///C:/Windows/calc.exe'), false);
  assert.equal(updater.isAllowedUpdateUrl('javascript:alert(1)'), false);
  assert.equal(updater.MAX_DESKTOP_DOWNLOAD_BYTES, 256 * 1024 * 1024);
});

test('checkDesktopUpdate and downloadAndVerify work end-to-end against mock HTTP server', async () => {
  const payload = Buffer.from('MZ-fake-electron-portable-binary-payload-v2.5.0');
  const payloadSha = crypto.createHash('sha256').update(payload).digest('hex');

  const server = http.createServer((req, res) => {
    if (req.url === '/api/client/version?platform=desktop') {
      const base = `http://127.0.0.1:${server.address().port}`;
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({
        version: '2.5.0',
        download_url: `${base}/download/jianqiao-desktop.exe`,
        sha256: payloadSha.toUpperCase(),
        release_notes: 'Electron v2.5.0 release',
        min_supported_version: '2.0.0'
      }));
      return;
    }
    if (req.url === '/download/jianqiao-desktop.exe') {
      res.writeHead(200, { 'Content-Type': 'application/octet-stream' });
      res.end(payload);
      return;
    }
    if (req.url === '/download/tampered.exe') {
      res.writeHead(200, { 'Content-Type': 'application/octet-stream' });
      res.end(Buffer.from('corrupted-bytes'));
      return;
    }
    res.writeHead(404);
    res.end();
  });

  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-updater-test-'));

  try {
    const check = await updater.checkDesktopUpdate({
      serverUrl: baseUrl,
      currentVersion: '2.4.0'
    });
    assert.equal(check.hasUpdate, true);
    assert.equal(check.info.version, '2.5.0');
    assert.equal(check.info.sha256, payloadSha);
    assert.equal(check.info.release_notes, 'Electron v2.5.0 release');

    // Already up-to-date case
    const sameCheck = await updater.checkDesktopUpdate({
      serverUrl: baseUrl,
      currentVersion: '2.5.0'
    });
    assert.equal(sameCheck.hasUpdate, false);

    // Valid download + SHA-256 verification
    const downloadedPath = await updater.downloadAndVerify({
      downloadUrl: check.info.download_url,
      expectedSha256: check.info.sha256,
      destDir: tmpDir
    });
    assert.equal(fs.existsSync(downloadedPath), true);
    assert.deepEqual(fs.readFileSync(downloadedPath), payload);

    // Tampered download rejected and temp file cleaned up
    await assert.rejects(
      () => updater.downloadAndVerify({
        downloadUrl: `${baseUrl}/download/tampered.exe`,
        expectedSha256: payloadSha,
        destDir: tmpDir
      }),
      /sha256 mismatch/i
    );

    // Size ceiling enforced
    await assert.rejects(
      () => updater.downloadAndVerify({
        downloadUrl: check.info.download_url,
        expectedSha256: payloadSha,
        destDir: tmpDir,
        maxBytes: 10
      }),
      /exceeds max size/i
    );

    // Prepare & launch NSIS installer update + cleanup
    const installerPath = updater.prepareInstallerFile(downloadedPath, '2.5.0', tmpDir);
    assert.equal(path.basename(installerPath), 'jianqiao-desktop-setup-2.5.0.exe');
    assert.deepEqual(fs.readFileSync(installerPath), payload);

    let spawnedCmd = '';
    let spawnedArgs = null;
    let unrefCalled = false;
    const launchRes = updater.launchInstallerUpdate(installerPath, {
      silent: true,
      relaunch: true,
      spawnImpl: (cmd, args, opts) => {
        spawnedCmd = cmd;
        spawnedArgs = args;
        assert.equal(opts.detached, true);
        assert.equal(opts.stdio, 'ignore');
        return { unref: () => { unrefCalled = true; } };
      }
    });
    assert.equal(spawnedCmd, installerPath);
    assert.deepEqual(spawnedArgs, ['/S', '--force-run']);
    assert.equal(unrefCalled, true);
    assert.equal(launchRes.installerPath, installerPath);

    updater.cleanupOldInstallers(tmpDir);
    assert.equal(fs.existsSync(installerPath), false);
  } finally {
    server.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('findVerifiedInstaller reuses intact same-version binary and removes corrupted copy', async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-updater-reuse-'));
  try {
    const payload = Buffer.from('MZ-verified-installer-v2.5.14');
    const sha = crypto.createHash('sha256').update(payload).digest('hex');
    const targetPath = updater.getPreparedInstallerPath('2.5.14', tmpDir);

    // Missing -> null
    assert.equal(
      await updater.findVerifiedInstaller({ version: '2.5.14', expectedSha256: sha, destDir: tmpDir }),
      null
    );

    // Intact matching file -> returns path directly (skips re-download)
    fs.writeFileSync(targetPath, payload);
    const hit = await updater.findVerifiedInstaller({ version: '2.5.14', expectedSha256: sha, destDir: tmpDir });
    assert.equal(hit, targetPath);

    // Corrupted file -> deletes bad file and returns null
    fs.writeFileSync(targetPath, Buffer.from('corrupted-partial-file'));
    const miss = await updater.findVerifiedInstaller({ version: '2.5.14', expectedSha256: sha, destDir: tmpDir });
    assert.equal(miss, null);
    assert.equal(fs.existsSync(targetPath), false);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('buildDelayedInstallerScript waits for parentPid, runs /S --force-run with visible wizard fallback, and blocks command injection', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-updater-script-'));
  try {
    const installerPath = path.join(tmpDir, 'jianqiao-desktop-setup-2.5.14.exe');
    fs.writeFileSync(installerPath, Buffer.from('MZ-fake-nsis'));

    const appExePath = path.join(tmpDir, 'jianqiao-desktop.exe');
    const script = updater.buildDelayedInstallerScript({
      installerPath,
      parentPid: 4242,
      appExePath,
      silent: true,
      relaunch: true
    });
    assert.match(script, /chcp 65001/);
    assert.match(script, /set "JQ_PID=4242"/);
    assert.match(script, /tasklist \/FI "PID eq %JQ_PID%"/);
    assert.match(script, /Start-Sleep -Milliseconds 800/);
    assert.match(script, /"%JQ_INSTALLER%" \/S --force-run/);
    assert.match(script, /if errorlevel 1/i);
    assert.match(script, /start "" "%JQ_INSTALLER%" --force-run/);
    // Double-insurance post-install auto-relaunch when NSIS exit code === 0
    assert.match(script, /Start-Sleep -Milliseconds 1800/);
    assert.match(script, /tasklist \/FI "IMAGENAME eq jianqiao-desktop\.exe"/i);
    assert.match(script, /if exist "%JQ_APP_EXE%" start "" "%JQ_APP_EXE%"/);
    assert.match(script, /del \/f \/q "%~f0"/);

    // Command injection characters in installerPath or appExePath MUST be rejected
    assert.throws(
      () => updater.buildDelayedInstallerScript({ installerPath: 'C:\\evil&calc.exe', parentPid: 100 }),
      /unsafe/i
    );
    assert.throws(
      () => updater.buildDelayedInstallerScript({ installerPath, parentPid: 100, appExePath: 'C:\\bad&calc.exe' }),
      /unsafe/i
    );
    assert.throws(
      () => updater.buildDelayedInstallerScript({ installerPath: 'C:\\evil|whoami.exe', parentPid: 100 }),
      /unsafe/i
    );
    assert.throws(
      () => updater.buildDelayedInstallerScript({ installerPath: 'C:\\evil\ncalc.exe', parentPid: 100 }),
      /unsafe/i
    );

    // Delayed launch writes launcher script and spawns cmd.exe /d /c detached on win32 (safe for paths with spaces)
    const spaceDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq updater space '));
    const spaceInstaller = path.join(spaceDir, 'jianqiao-desktop-setup-2.5.14.exe');
    fs.writeFileSync(spaceInstaller, Buffer.from('MZ-fake-nsis'));
    let spawnedCmd = '';
    let spawnedArgs = null;
    let spawnedOpts = null;
    const delayedRes = updater.launchInstallerUpdate(spaceInstaller, {
      silent: true,
      relaunch: true,
      parentPid: 9876,
      appExePath,
      platform: 'win32',
      updatesDir: spaceDir,
      spawnImpl: (cmd, args, opts) => {
        spawnedCmd = cmd;
        spawnedArgs = args;
        spawnedOpts = opts;
        return { unref() {} };
      }
    });
    assert.equal(delayedRes.delayed, true);
    assert.ok(delayedRes.scriptPath && fs.existsSync(delayedRes.scriptPath));
    assert.match(spawnedCmd.toLowerCase(), /cmd\.exe$/);
    assert.deepEqual(spawnedArgs.slice(0, 2), ['/d', '/c']);
    assert.equal(spawnedArgs[2], delayedRes.scriptPath);
    assert.equal(spawnedOpts.detached, true);
    assert.equal(spawnedOpts.windowsHide, true);

    // cleanupOldInstallers removes helper .cmd/.ps1 scripts while optionally preserving newer pre-downloaded exe
    const newerExe = path.join(spaceDir, 'jianqiao-desktop-setup-2.5.15.exe');
    fs.writeFileSync(newerExe, Buffer.from('MZ-newer'));
    updater.cleanupOldInstallers(spaceDir, { currentVersion: '2.5.14' });
    assert.equal(fs.existsSync(delayedRes.scriptPath), false);
    assert.equal(fs.existsSync(spaceInstaller), false);
    assert.equal(fs.existsSync(newerExe), true);

    updater.cleanupOldInstallers(spaceDir);
    assert.equal(fs.existsSync(newerExe), false);
    fs.rmSync(spaceDir, { recursive: true, force: true });
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('main.js, preload.js, and tray.js wire background auto-update IPC, safe modal guard, and v2.5.20', () => {
  const mainSrc = fs.readFileSync(path.resolve(__dirname, '../src/main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.resolve(__dirname, '../src/preload.js'), 'utf8');
  const traySrc = fs.readFileSync(path.resolve(__dirname, '../src/tray.js'), 'utf8');

  assert.match(preloadSrc, /checkForUpdates:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:check-for-updates'\)/);
  assert.match(preloadSrc, /installDownloadedUpdate:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:install-update'\)/);
  assert.match(preloadSrc, /getUpdateState:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:get-update-state'\)/);
  assert.match(preloadSrc, /onUpdateStatus:/);
  assert.match(preloadSrc, /2\.5\.20/);

  assert.match(mainSrc, /jianqiao:check-for-updates/);
  assert.match(mainSrc, /jianqiao:install-update/);
  assert.match(mainSrc, /jianqiao:get-update-state/);
  assert.match(mainSrc, /jianqiao:update-status/);
  assert.match(mainSrc, /findVerifiedInstaller/);
  assert.match(mainSrc, /parentPid:\s*process\.pid/);
  assert.match(mainSrc, /setProgressBar/);
  assert.match(mainSrc, /mainWindow\.isVisible\(\)\s*&&\s*!mainWindow\.isMinimized\(\)/);
  assert.match(mainSrc, /2\.5\.20/);

  assert.match(traySrc, /立即重启更新/);
  assert.match(traySrc, /setStatusTooltip/);
});
