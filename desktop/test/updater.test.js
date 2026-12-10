'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { spawn, spawnSync } = require('node:child_process');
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

test('buildDelayedInstallerScript generates hidden PowerShell 5.1 script with Wait-Process, UTF-8 BOM, injection defense, and zero tasklist/find', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-updater-script-'));
  try {
    const updaterSrc = fs.readFileSync(path.resolve(__dirname, '../src/updater.js'), 'utf8');
    assert.doesNotMatch(updaterSrc, /\btasklist\b/i, 'updater.js must not invoke tasklist');
    assert.doesNotMatch(updaterSrc, /\|\s*find\b/i, 'updater.js must not pipe to find.exe');
    assert.doesNotMatch(updaterSrc, /\bcmd\.exe\b/i, 'updater.js must not invoke cmd.exe');

    const installerPath = path.join(tmpDir, 'jianqiao-desktop-setup-2.5.21.exe');
    fs.writeFileSync(installerPath, Buffer.from('MZ-fake-nsis'));

    const appExePath = path.join(tmpDir, 'jianqiao-desktop.exe');
    const script = updater.buildDelayedInstallerScript({
      installerPath,
      parentPid: 4242,
      appExePath,
      silent: true,
      relaunch: true
    });
    assert.match(script, /Wait-Process -Id 4242 -Timeout 15 -ErrorAction SilentlyContinue/);
    assert.match(script, /Start-Sleep -Milliseconds 800/);
    assert.match(
      script,
      /Start-Process -FilePath \$installerPath -ArgumentList @\('\/S', '--force-run'\) -PassThru -Wait -WindowStyle Hidden/
    );
    assert.match(script, /if \(\$exitCode -ne 0\)/);
    assert.match(script, /Start-Process -FilePath \$installerPath -ArgumentList @\('--force-run'\)/);
    // Double-insurance post-install auto-relaunch via native Get-Process (zero tasklist/find)
    assert.match(script, /Start-Sleep -Milliseconds 1800/);
    assert.match(script, /\$appProcessName = 'jianqiao-desktop'/);
    assert.match(script, /Get-Process -Name \$appProcessName -ErrorAction SilentlyContinue/);
    assert.match(script, /Test-Path -LiteralPath \$appExePath/);
    assert.match(script, /Start-Process -FilePath \$appExePath/);
    assert.match(script, /finally\s*\{[\s\S]*Remove-Item -LiteralPath \$PSCommandPath -Force -ErrorAction SilentlyContinue/);
    assert.doesNotMatch(script, /tasklist|find\s+"|cmd\.exe|ping\s+-n/i);

    // Command & PowerShell injection characters MUST be rejected
    for (const badPath of [
      'C:\\evil&calc.exe',
      'C:\\evil|whoami.exe',
      'C:\\evil\ncalc.exe',
      'C:\\evil$(calc).exe',
      'C:\\evil`calc.exe',
      "C:\\evil';calc.exe",
      'C:\\evil;calc.exe'
    ]) {
      assert.throws(
        () => updater.buildDelayedInstallerScript({ installerPath: badPath, parentPid: 100 }),
        /unsafe/i,
        `Expected rejection for installerPath=${badPath}`
      );
    }
    assert.throws(
      () => updater.buildDelayedInstallerScript({ installerPath, parentPid: 100, appExePath: "C:\\bad';calc.exe" }),
      /unsafe/i
    );

    // Delayed launch writes UTF-8 BOM .ps1 script (supporting spaces & Chinese paths) and spawns hidden powershell.exe
    const unicodeSpaceDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq 舰桥 更新 '));
    const spaceInstaller = path.join(unicodeSpaceDir, 'jianqiao-desktop-setup-2.5.21.exe');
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
      updatesDir: unicodeSpaceDir,
      spawnSyncImpl: (cmd, args, opts) => {
        spawnedCmd = cmd;
        spawnedArgs = args;
        spawnedOpts = opts;
        return { status: 0 };
      }
    });
    assert.equal(delayedRes.delayed, true);
    assert.ok(delayedRes.scriptPath && delayedRes.scriptPath.endsWith('.ps1'));
    assert.ok(fs.existsSync(delayedRes.scriptPath));

    // Verify UTF-8 BOM bytes (EF BB BF) so PowerShell 5.1 reads Chinese paths without mojibake
    const rawBuf = fs.readFileSync(delayedRes.scriptPath);
    assert.deepEqual([...rawBuf.subarray(0, 3)], [0xef, 0xbb, 0xbf]);
    assert.match(rawBuf.toString('utf8'), /舰桥 更新/);

    assert.match(spawnedCmd.toLowerCase(), /powershell\.exe$/);
    assert.deepEqual(spawnedArgs.slice(0, 7), [
      '-NoProfile',
      '-NonInteractive',
      '-WindowStyle',
      'Hidden',
      '-ExecutionPolicy',
      'Bypass',
      '-EncodedCommand'
    ]);
    const decodedLaunchCmd = Buffer.from(spawnedArgs[7], 'base64').toString('utf16le');
    assert.match(decodedLaunchCmd, /Start-Process -FilePath '.*powershell\.exe'/i);
    assert.ok(
      decodedLaunchCmd.includes(
        `'-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-File', '"${delayedRes.scriptPath}"'`
      )
    );
    assert.match(decodedLaunchCmd, /-WindowStyle Hidden$/);
    assert.equal(spawnedOpts.stdio, 'ignore');
    assert.equal(spawnedOpts.windowsHide, true);

    // cleanupOldInstallers removes both legacy .cmd and new .ps1 helper scripts while optionally preserving newer exe
    const legacyCmd = path.join(unicodeSpaceDir, 'jianqiao-update-launcher-1234-999.cmd');
    fs.writeFileSync(legacyCmd, '@echo off\r\n');
    const newerExe = path.join(unicodeSpaceDir, 'jianqiao-desktop-setup-2.5.22.exe');
    fs.writeFileSync(newerExe, Buffer.from('MZ-newer'));
    updater.cleanupOldInstallers(unicodeSpaceDir, { currentVersion: '2.5.21' });
    assert.equal(fs.existsSync(delayedRes.scriptPath), false);
    assert.equal(fs.existsSync(legacyCmd), false);
    assert.equal(fs.existsSync(spaceInstaller), false);
    assert.equal(fs.existsSync(newerExe), true);

    updater.cleanupOldInstallers(unicodeSpaceDir);
    assert.equal(fs.existsSync(newerExe), false);
    fs.rmSync(unicodeSpaceDir, { recursive: true, force: true });
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('win32 real PowerShell 5.1 parses UTF-8 BOM Chinese-path .ps1 cleanly and executes Wait-Process + self-cleanup end-to-end', {
  skip: process.platform !== 'win32'
}, async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq 舰桥 ps1 e2e '));
  try {
    const psExe = updater.resolveWindowsPowerShellExe();
    const dummyInstaller = path.join(tmpDir, '舰桥 安装包-2.5.21.exe');
    const dummyApp = path.join(tmpDir, 'jianqiao-desktop.exe');
    fs.writeFileSync(dummyInstaller, Buffer.from('MZ-dummy'));

    // 1) Syntax & UTF-8 BOM Unicode fidelity check using real PowerShell 5.1 AST parser
    const syntaxScriptPath = path.join(tmpDir, 'syntax-check.ps1');
    const scriptBody = updater.buildDelayedInstallerScript({
      installerPath: dummyInstaller,
      parentPid: 12345,
      appExePath: dummyApp,
      silent: true,
      relaunch: true
    });
    fs.writeFileSync(syntaxScriptPath, `\uFEFF${scriptBody}`, 'utf8');

    const parseCmd = [
      '$tokens = $null; $errors = $null;',
      `$ast = [System.Management.Automation.Language.Parser]::ParseFile('${syntaxScriptPath.replace(/'/g, "''")}', [ref]$tokens, [ref]$errors);`,
      'if ($errors.Count -gt 0) { $errors | ForEach-Object { Write-Error $_.Message }; exit 2 }',
      'if ($ast.Extent.Text -notlike "*舰桥 安装包-2.5.21.exe*") { Write-Error "Unicode path corrupted"; exit 3 }',
      'Write-Output "PARSE_OK"'
    ].join(' ');
    const parseRes = spawnSync(
      psExe,
      ['-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-Command', parseCmd],
      { encoding: 'utf8', windowsHide: true, timeout: 15000 }
    );
    assert.equal(parseRes.status, 0, `PowerShell 5.1 AST parse failed: ${parseRes.stderr}`);
    assert.match(parseRes.stdout, /PARSE_OK/);

    // 2) Real end-to-end execution: spawn a short-lived child process, launch hidden PS1 via launchInstallerUpdate,
    //    verify Wait-Process waits for child exit and finally deletes the .ps1 launcher script cleanly.
    const realBenignExe = path.join(
      process.env.SystemRoot || 'C:\\Windows',
      'System32',
      'hostname.exe'
    );
    assert.ok(fs.existsSync(realBenignExe), 'Expected Windows System32 hostname.exe');

    let childExitedAt = 0;
    const shortLivedChild = spawn(process.execPath, ['-e', 'setTimeout(() => process.exit(0), 400)'], {
      stdio: 'ignore',
      windowsHide: true
    });
    shortLivedChild.once('exit', () => {
      childExitedAt = Date.now();
    });

    const launchRes = updater.launchInstallerUpdate(realBenignExe, {
      silent: false,
      relaunch: false,
      parentPid: shortLivedChild.pid,
      platform: 'win32',
      updatesDir: tmpDir
    });
    assert.equal(launchRes.delayed, true);
    assert.ok(launchRes.scriptPath.endsWith('.ps1'));

    // Wait up to 12 seconds for real PowerShell 5.1 to finish Wait-Process, run benign exe, and self-delete script
    const deadline = Date.now() + 12000;
    while (Date.now() < deadline && fs.existsSync(launchRes.scriptPath)) {
      await new Promise((r) => setTimeout(r, 120));
    }
    assert.equal(fs.existsSync(launchRes.scriptPath), false, 'PS1 launcher script must self-delete in finally');
    assert.ok(childExitedAt > 0, 'Short-lived parent process should have exited before launcher finished');
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('main.js, preload.js, and tray.js wire background auto-update IPC, safe modal guard, and v2.5.21', () => {
  const mainSrc = fs.readFileSync(path.resolve(__dirname, '../src/main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.resolve(__dirname, '../src/preload.js'), 'utf8');
  const traySrc = fs.readFileSync(path.resolve(__dirname, '../src/tray.js'), 'utf8');

  assert.match(preloadSrc, /checkForUpdates:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:check-for-updates'\)/);
  assert.match(preloadSrc, /installDownloadedUpdate:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:install-update'\)/);
  assert.match(preloadSrc, /getUpdateState:\s*\(\)\s*=>\s*ipcRenderer\.invoke\('jianqiao:get-update-state'\)/);
  assert.match(preloadSrc, /onUpdateStatus:/);
  assert.match(preloadSrc, /2\.5\.21/);

  assert.match(mainSrc, /jianqiao:check-for-updates/);
  assert.match(mainSrc, /jianqiao:install-update/);
  assert.match(mainSrc, /jianqiao:get-update-state/);
  assert.match(mainSrc, /jianqiao:update-status/);
  assert.match(mainSrc, /findVerifiedInstaller/);
  assert.match(mainSrc, /parentPid:\s*process\.pid/);
  assert.match(mainSrc, /setProgressBar/);
  assert.match(mainSrc, /mainWindow\.isVisible\(\)\s*&&\s*!mainWindow\.isMinimized\(\)/);
  assert.match(mainSrc, /2\.5\.21/);

  assert.match(traySrc, /立即重启更新/);
  assert.match(traySrc, /setStatusTooltip/);
});
