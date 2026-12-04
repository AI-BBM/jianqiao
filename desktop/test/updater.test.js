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
