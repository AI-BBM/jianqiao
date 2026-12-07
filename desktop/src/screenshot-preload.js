'use strict';

const { contextBridge, ipcRenderer } = require('electron');

// Strictly allowlisted preload bridge for the sandboxed screenshot overlay window.
// NEVER expose ipcRenderer or Node.js APIs.
contextBridge.exposeInMainWorld('jianqiaoScreenshot', Object.freeze({
  onInit: (callback) => {
    if (typeof callback !== 'function') return;
    ipcRenderer.on('jianqiao:screenshot-init', (_event, payload) => {
      callback(payload);
    });
  },
  onPeerActive: (callback) => {
    if (typeof callback !== 'function') return;
    ipcRenderer.on('jianqiao:screenshot-peer-active', () => {
      callback();
    });
  },
  notifyReady: () => {
    ipcRenderer.send('jianqiao:screenshot-ready');
  },
  notifyActive: () => {
    ipcRenderer.send('jianqiao:screenshot-active');
  },
  confirm: (pngUint8Array) => ipcRenderer.invoke('jianqiao:screenshot-confirm', pngUint8Array),
  save: (pngUint8Array) => ipcRenderer.invoke('jianqiao:screenshot-save', pngUint8Array),
  cancel: () => {
    ipcRenderer.send('jianqiao:screenshot-cancel');
  }
}));
