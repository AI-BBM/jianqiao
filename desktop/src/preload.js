'use strict';

const { contextBridge, ipcRenderer } = require('electron');

function readArgValue(prefix, fallback = '') {
  const arg = process.argv.find((item) => typeof item === 'string' && item.startsWith(prefix));
  return arg ? arg.slice(prefix.length) : fallback;
}

const appVersion = readArgValue('--jianqiao-version=', '2.5.10');

// Minimal, strictly allowlisted bridge — NEVER expose ipcRenderer or Node APIs
contextBridge.exposeInMainWorld('jianqiaoDesktop', Object.freeze({
  getVersion: () => appVersion,
  notifyIncoming: () => {
    ipcRenderer.send('jianqiao:notify-incoming');
  },
  notifyClick: () => {
    ipcRenderer.send('jianqiao:notify-click');
  },
  retryConnect: () => {
    ipcRenderer.send('jianqiao:retry-connect');
  },
  startScreenshot: () => {
    ipcRenderer.send('jianqiao:start-screenshot');
  },
  setWindowMode: (mode) => {
    if (mode === 'login' || mode === 'main') {
      ipcRenderer.send('jianqiao:set-window-mode', mode);
    }
  },
  readClipboardImage: () => ipcRenderer.invoke('jianqiao:read-clipboard-image'),
  onScreenshotCopied: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, payload) => {
      try {
        callback(payload || {});
      } catch {}
    };
    ipcRenderer.on('jianqiao:screenshot-copied', listener);
    return () => {
      ipcRenderer.removeListener('jianqiao:screenshot-copied', listener);
    };
  },
  onPasteRequested: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = () => {
      try {
        callback();
      } catch {}
    };
    ipcRenderer.on('jianqiao:paste-requested', listener);
    return () => {
      ipcRenderer.removeListener('jianqiao:paste-requested', listener);
    };
  }
}));
