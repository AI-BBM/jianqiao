'use strict';

const { spawn } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { DEFAULT_SERVER_URL } = require('./config');

const MAX_DESKTOP_DOWNLOAD_BYTES = 256 * 1024 * 1024; // 256 MB safety ceiling for Electron NSIS installer EXE

function parseSemverParts(raw) {
  let s = String(raw || '').trim().replace(/^[vV]/, '');
  const plusIdx = s.indexOf('+');
  if (plusIdx >= 0) s = s.slice(0, plusIdx);

  let pre = '';
  const dashIdx = s.indexOf('-');
  if (dashIdx >= 0) {
    pre = s.slice(dashIdx + 1);
    s = s.slice(0, dashIdx);
  }

  const parts = s.split('.');
  const nums = [0, 0, 0];
  for (let i = 0; i < 3 && i < parts.length; i++) {
    const n = Number.parseInt(parts[i].trim(), 10);
    if (Number.isFinite(n) && n >= 0) {
      nums[i] = n;
    }
  }
  return { nums, pre };
}

function compareSemver(a, b) {
  const pa = parseSemverParts(a);
  const pb = parseSemverParts(b);
  for (let i = 0; i < 3; i++) {
    if (pa.nums[i] > pb.nums[i]) return 1;
    if (pa.nums[i] < pb.nums[i]) return -1;
  }
  if (!pa.pre && pb.pre) return 1;
  if (pa.pre && !pb.pre) return -1;
  if (pa.pre > pb.pre) return 1;
  if (pa.pre < pb.pre) return -1;
  return 0;
}

function isNewerVersion(remote, current) {
  if (!String(remote || '').trim()) return false;
  return compareSemver(remote, current) > 0;
}

function validateSha256Hex(raw) {
  const s = String(raw || '').trim().toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(s)) {
    throw new Error(`Invalid sha256 hex digest (length=${s.length})`);
  }
  return s;
}

function isAllowedUpdateUrl(raw) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return false;
  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    return false;
  }
  if (!parsed.host) return false;
  if (parsed.protocol === 'https:') return true;
  if (parsed.protocol === 'http:') {
    const h = parsed.hostname.toLowerCase();
    return h === '127.0.0.1' || h === 'localhost';
  }
  return false;
}

async function checkDesktopUpdate({
  serverUrl = DEFAULT_SERVER_URL,
  currentVersion,
  fetchImpl = globalThis.fetch,
  timeoutMs = 15000
}) {
  const base = String(serverUrl || DEFAULT_SERVER_URL).trim().replace(/\/+$/, '') || DEFAULT_SERVER_URL;
  const endpoint = `${base}/api/client/version?platform=desktop`;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  let resp;
  try {
    resp = await fetchImpl(endpoint, {
      method: 'GET',
      headers: { 'Cache-Control': 'no-cache' },
      signal: controller.signal
    });
  } finally {
    clearTimeout(timer);
  }

  if (!resp.ok) {
    throw new Error(`Version check HTTP ${resp.status}`);
  }

  const info = await resp.json();
  if (!info || typeof info !== 'object') {
    throw new Error('Invalid version response JSON');
  }

  if (!isNewerVersion(info.version, currentVersion)) {
    return { info, hasUpdate: false };
  }

  if (!isAllowedUpdateUrl(info.download_url)) {
    throw new Error(`Unsafe download_url: ${String(info.download_url || '')}`);
  }
  const sha = validateSha256Hex(info.sha256);
  return {
    info: {
      version: String(info.version || '').trim(),
      download_url: String(info.download_url || '').trim(),
      sha256: sha,
      release_notes: String(info.release_notes || '').trim(),
      min_supported_version: String(info.min_supported_version || '').trim()
    },
    hasUpdate: true
  };
}

async function downloadAndVerify({
  downloadUrl,
  expectedSha256,
  destDir,
  maxBytes = MAX_DESKTOP_DOWNLOAD_BYTES,
  fetchImpl = globalThis.fetch,
  timeoutMs = 5 * 60 * 1000,
  onProgress = null
}) {
  const wantSha = validateSha256Hex(expectedSha256);
  if (!isAllowedUpdateUrl(downloadUrl)) {
    throw new Error(`Unsupported update URL: ${downloadUrl}`);
  }
  fs.mkdirSync(destDir, { recursive: true });

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  let resp;
  try {
    resp = await fetchImpl(downloadUrl, { method: 'GET', signal: controller.signal });
  } catch (err) {
    clearTimeout(timer);
    throw err;
  }

  if (!resp.ok || !resp.body) {
    clearTimeout(timer);
    throw new Error(`Download HTTP ${resp.status}`);
  }

  const tmpName = `jianqiao-desktop.exe.new.${process.pid}.${Date.now()}.tmp`;
  const tmpPath = path.join(destDir, tmpName);
  const fh = await fs.promises.open(tmpPath, 'wx');
  const hasher = crypto.createHash('sha256');
  let totalBytes = 0;
  const contentLength = Number.parseInt(resp.headers.get('content-length') || '0', 10) || 0;

  let keepFile = false;
  let closed = false;
  try {
    const reader = resp.body.getReader();
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      const chunk = Buffer.from(value);
      totalBytes += chunk.length;
      if (totalBytes > maxBytes) {
        try { await reader.cancel(); } catch {}
        throw new Error(`Downloaded binary exceeds max size (${maxBytes} bytes)`);
      }
      hasher.update(chunk);
      await fh.write(chunk);
      if (typeof onProgress === 'function') {
        onProgress({ downloadedBytes: totalBytes, totalBytes: contentLength });
      }
    }

    await fh.close();
    closed = true;

    if (totalBytes === 0) {
      throw new Error('Downloaded binary is empty');
    }

    const gotSha = hasher.digest('hex').toLowerCase();
    if (gotSha !== wantSha) {
      throw new Error(`SHA256 mismatch: got ${gotSha}, want ${wantSha}`);
    }

    keepFile = true;
    return tmpPath;
  } finally {
    clearTimeout(timer);
    if (!closed) {
      try { await fh.close(); } catch {}
    }
    if (!keepFile) {
      try { fs.unlinkSync(tmpPath); } catch {}
    }
  }
}

function buildInstallerLaunchArgs({ silent = true, relaunch = true } = {}) {
  const args = [];
  if (silent) {
    args.push('/S');
  }
  if (relaunch) {
    args.push('--force-run');
  }
  return args;
}

function prepareInstallerFile(verifiedTmpPath, version, destDir) {
  const st = fs.statSync(verifiedTmpPath);
  if (!st.isFile() || st.size === 0) {
    throw new Error(`Invalid downloaded installer binary: ${verifiedTmpPath}`);
  }
  const safeVer = String(version || 'latest').replace(/[^0-9A-Za-z._-]/g, '_');
  const targetDir = destDir || path.dirname(verifiedTmpPath);
  fs.mkdirSync(targetDir, { recursive: true });
  const finalPath = path.join(targetDir, `jianqiao-desktop-setup-${safeVer}.exe`);
  try { fs.unlinkSync(finalPath); } catch {}
  fs.renameSync(verifiedTmpPath, finalPath);
  return finalPath;
}

function launchInstallerUpdate(installerExePath, {
  spawnImpl = spawn,
  silent = true,
  relaunch = true
} = {}) {
  const resolved = path.resolve(String(installerExePath || ''));
  if (!resolved.toLowerCase().endsWith('.exe')) {
    throw new Error(`Installer path must be an .exe file: ${resolved}`);
  }
  const st = fs.statSync(resolved);
  if (!st.isFile() || st.size === 0) {
    throw new Error(`Installer executable missing or empty: ${resolved}`);
  }
  const args = buildInstallerLaunchArgs({ silent, relaunch });
  const child = spawnImpl(resolved, args, { detached: true, stdio: 'ignore' });
  if (child && typeof child.unref === 'function') {
    child.unref();
  }
  return { installerPath: resolved, args };
}

function cleanupOldInstallers(updatesDir) {
  const dir = String(updatesDir || '').trim();
  if (!dir) return;
  try {
    const entries = fs.readdirSync(dir);
    for (const name of entries) {
      if (
        (name.startsWith('jianqiao-desktop-setup-') && name.endsWith('.exe')) ||
        (name.startsWith('jianqiao-desktop.exe.new.') && name.endsWith('.tmp'))
      ) {
        try { fs.unlinkSync(path.join(dir, name)); } catch {}
      }
    }
  } catch {}
}

function atomicReplaceExecutable(currentExePath, verifiedNewPath) {
  const st = fs.statSync(verifiedNewPath);
  if (!st.isFile() || st.size === 0) {
    throw new Error(`Invalid replacement binary: ${verifiedNewPath}`);
  }
  const backupPath = `${currentExePath}.old`;
  try { fs.unlinkSync(backupPath); } catch {}

  fs.renameSync(currentExePath, backupPath);
  try {
    fs.renameSync(verifiedNewPath, currentExePath);
  } catch (err) {
    try { fs.renameSync(backupPath, currentExePath); } catch {}
    try { fs.unlinkSync(verifiedNewPath); } catch {}
    throw new Error(`Failed to move replacement executable into place (rolled back): ${err.message}`);
  }
  return backupPath;
}

function cleanupOldExecutable(currentExePath) {
  const trimmed = String(currentExePath || '').trim();
  if (!trimmed) return;
  try { fs.unlinkSync(`${trimmed}.old`); } catch {}

  const dir = path.dirname(trimmed);
  const base = path.basename(trimmed);
  try {
    const entries = fs.readdirSync(dir);
    for (const name of entries) {
      if (
        name.startsWith(`${base}.new.`) && name.endsWith('.tmp') ||
        name.startsWith('jianqiao-desktop.exe.new.') && name.endsWith('.tmp') ||
        name.startsWith('webchat-desktop.exe.new.') && name.endsWith('.tmp')
      ) {
        try { fs.unlinkSync(path.join(dir, name)); } catch {}
      }
    }
  } catch {}
}

module.exports = {
  MAX_DESKTOP_DOWNLOAD_BYTES,
  compareSemver,
  isNewerVersion,
  validateSha256Hex,
  isAllowedUpdateUrl,
  checkDesktopUpdate,
  downloadAndVerify,
  buildInstallerLaunchArgs,
  prepareInstallerFile,
  launchInstallerUpdate,
  cleanupOldInstallers,
  atomicReplaceExecutable,
  cleanupOldExecutable
};
