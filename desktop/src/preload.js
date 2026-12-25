'use strict';

const { contextBridge, ipcRenderer } = require('electron');

function readArgValue(prefix, fallback = '') {
  const arg = process.argv.find((item) => typeof item === 'string' && item.startsWith(prefix));
  return arg ? arg.slice(prefix.length) : fallback;
}

const appVersion = readArgValue('--jianqiao-version=', '2.5.24');
const SAFE_CACHE_ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,255}$/;

function isSafeCacheId(raw) {
  if (typeof raw !== 'string') return false;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.includes('..') || trimmed.includes('/') || trimmed.includes('\\')) return false;
  return SAFE_CACHE_ID_RE.test(trimmed);
}

// Minimal, strictly allowlisted bridge — NEVER expose ipcRenderer or Node APIs
contextBridge.exposeInMainWorld('jianqiaoDesktop', Object.freeze({
  getVersion: () => appVersion,
  mediaCacheEnabled: true,
  getCachedImageUrl: (roomToken, attachmentId) => {
    if (!isSafeCacheId(roomToken) || !isSafeCacheId(attachmentId)) return '';
    return `jianqiao-cache://image/${encodeURIComponent(roomToken.trim())}/${encodeURIComponent(attachmentId.trim())}`;
  },
  getCachedFileStatus: ({ roomToken, attachmentId } = {}) =>
    ipcRenderer.invoke('jianqiao:get-cached-file-status', {
      roomToken: String(roomToken || '').trim(),
      attachmentId: String(attachmentId || '').trim()
    }),
  openOrDownloadAttachment: ({ roomToken, attachmentId, fileName = '', mode = 'download' } = {}) =>
    ipcRenderer.invoke('jianqiao:open-or-download-attachment', {
      roomToken: String(roomToken || '').trim(),
      attachmentId: String(attachmentId || '').trim(),
      fileName: String(fileName || '').trim(),
      mode: mode === 'preview' ? 'preview' : 'download'
    }),
  openVideoPlayer: ({ roomToken, attachmentId, fileName = '' } = {}) =>
    ipcRenderer.invoke('jianqiao:open-video-player', {
      roomToken: String(roomToken || '').trim(),
      attachmentId: String(attachmentId || '').trim(),
      fileName: String(fileName || '').trim()
    }),
  setVideoWindowAlwaysOnTop: (flag) =>
    ipcRenderer.invoke('jianqiao:set-video-always-on-top', Boolean(flag)),
  closeVideoPlayerWindow: () => ipcRenderer.invoke('jianqiao:close-video-player'),
  notifyIncoming: (payload) => {
    if (payload && typeof payload === 'object') {
      ipcRenderer.send('jianqiao:notify-incoming', {
        roomToken: String(payload.roomToken || '').trim(),
        unreadCount: Math.max(0, Number(payload.unreadCount || 0))
      });
    } else {
      ipcRenderer.send('jianqiao:notify-incoming');
    }
  },
  clearIncomingAlert: () => {
    ipcRenderer.send('jianqiao:clear-incoming');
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
  checkForUpdates: () => ipcRenderer.invoke('jianqiao:check-for-updates'),
  installDownloadedUpdate: () => ipcRenderer.invoke('jianqiao:install-update'),
  getUpdateState: () => ipcRenderer.invoke('jianqiao:get-update-state'),
  onUpdateStatus: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, payload) => {
      try {
        callback(payload || {});
      } catch {}
    };
    ipcRenderer.on('jianqiao:update-status', listener);
    return () => {
      ipcRenderer.removeListener('jianqiao:update-status', listener);
    };
  },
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
  onScreenshotFailed: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, payload) => {
      try {
        callback(payload || {});
      } catch {}
    };
    ipcRenderer.on('jianqiao:screenshot-failed', listener);
    return () => {
      ipcRenderer.removeListener('jianqiao:screenshot-failed', listener);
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
