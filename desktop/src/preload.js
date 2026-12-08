'use strict';

const { contextBridge, ipcRenderer } = require('electron');

function readArgValue(prefix, fallback = '') {
  const arg = process.argv.find((item) => typeof item === 'string' && item.startsWith(prefix));
  return arg ? arg.slice(prefix.length) : fallback;
}

const appVersion = readArgValue('--jianqiao-version=', '2.5.9');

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
  }
}));
