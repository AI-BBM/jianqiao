'use strict';

const fs = require('node:fs');
const path = require('node:path');
const screenshotUtils = require('./screenshot-utils');

const APP_ID = 'cn.aibbm.jianqiao.desktop';
const APP_NAME = '舰桥';
const PRODUCT_NAME = '舰桥 (Jianqiao Desktop)';
const DEFAULT_SERVER_URL = 'https://chat.aibbm.cn';
const DEFAULT_APP_PATH = '/app';
const DEFAULT_SCREENSHOT_SHORTCUT = screenshotUtils.DEFAULT_SCREENSHOT_SHORTCUT;
const UPDATE_CHECK_INTERVAL_MS = 30 * 60 * 1000;
const STARTUP_UPDATE_DELAY_MS = 10 * 1000;

function normalizeServerUrl(raw) {
  const trimmed = String(raw || '').trim().replace(/\/+$/, '');
  if (!trimmed) {
    return DEFAULT_SERVER_URL;
  }
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      return DEFAULT_SERVER_URL;
    }
    return parsed.origin;
  } catch {
    return DEFAULT_SERVER_URL;
  }
}

function buildAppUrl(serverUrl, appPath = DEFAULT_APP_PATH) {
  const base = normalizeServerUrl(serverUrl);
  const cleanPath = appPath.startsWith('/') ? appPath : `/${appPath}`;
  return `${base}${cleanPath}`;
}

function resolveLaunchExecutable(env = process.env, execPath = process.execPath) {
  const portableExe = env && typeof env.PORTABLE_EXECUTABLE_FILE === 'string'
    ? env.PORTABLE_EXECUTABLE_FILE.trim()
    : '';
  return portableExe || String(execPath || '');
}

function defaultConfig() {
  return {
    serverUrl: DEFAULT_SERVER_URL,
    autoStart: false,
    screenshotShortcut: DEFAULT_SCREENSHOT_SHORTCUT
  };
}

function loadConfig(filePath) {
  const fallback = defaultConfig();
  if (!filePath) return fallback;
  try {
    const raw = fs.readFileSync(filePath, 'utf8');
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') {
      return fallback;
    }
    return {
      serverUrl: normalizeServerUrl(parsed.serverUrl),
      autoStart: Boolean(parsed.autoStart),
      screenshotShortcut: screenshotUtils.normalizeShortcut(parsed.screenshotShortcut)
    };
  } catch {
    return fallback;
  }
}

function saveConfig(filePath, cfg) {
  if (!filePath) return;
  const normalized = {
    serverUrl: normalizeServerUrl(cfg && cfg.serverUrl),
    autoStart: Boolean(cfg && cfg.autoStart),
    screenshotShortcut: screenshotUtils.normalizeShortcut(cfg && cfg.screenshotShortcut)
  };
  fs.mkdirSync(path.dirname(filePath), { recursive: true });
  const tmpPath = `${filePath}.tmp`;
  fs.writeFileSync(tmpPath, `${JSON.stringify(normalized, null, 2)}\n`, 'utf8');
  fs.renameSync(tmpPath, filePath);
}

module.exports = {
  APP_ID,
  APP_NAME,
  PRODUCT_NAME,
  DEFAULT_SERVER_URL,
  DEFAULT_APP_PATH,
  DEFAULT_SCREENSHOT_SHORTCUT,
  UPDATE_CHECK_INTERVAL_MS,
  STARTUP_UPDATE_DELAY_MS,
  normalizeServerUrl,
  buildAppUrl,
  resolveLaunchExecutable,
  defaultConfig,
  loadConfig,
  saveConfig
};
