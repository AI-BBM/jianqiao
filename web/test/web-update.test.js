import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it, vi } from 'vitest';
import {
  RELOAD_GUARD_COOLDOWN_MS,
  RELOAD_GUARD_STORAGE_KEY,
  RESTORE_ROOM_STORAGE_KEY,
  RESTORE_ROOM_TTL_MS,
  WEB_UPDATE_POLL_INTERVAL_MS,
  WEB_UPDATE_THROTTLE_MS,
  canAutoReloadForAsset,
  checkForNewWebAssets,
  consumeRestoreRoomToken,
  extractEntryAssetsFromHtml,
  getAssetVersionSignature,
  hasNewerWebAssets,
  isSafeToAutoReload,
  markAutoReloadedAsset,
  saveRestoreRoomToken
} from '../src/utils/webUpdate.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    },
    removeItem(k) {
      map.delete(k);
    }
  };
}

describe('Web/Desktop Auto Update Detection & Safe Idle Hot Reload (Issue #210)', () => {
  const PROD_HTML_V1 = `<!doctype html>
    <html lang="zh-CN">
      <head>
        <script type="module" crossorigin src="/assets/index-AAA111.js"></script>
        <link rel="stylesheet" crossorigin href="/assets/index-CSS111.css">
      </head>
      <body><div id="app"></div></body>
    </html>`;

  const PROD_HTML_V2 = `<!doctype html>
    <html lang="zh-CN">
      <head>
        <link rel="stylesheet" crossorigin href="/assets/index-CSS222.css" />
        <script type="module" crossorigin src="/assets/index-BBB222.js"></script>
      </head>
      <body><div id="app"></div></body>
    </html>`;

  const DEV_HTML = `<!doctype html>
    <html>
      <body><div id="app"></div><script type="module" src="/src/main.js"></script></body>
    </html>`;

  const ERROR_502_HTML = `<html><head><title>502 Bad Gateway</title></head><body>nginx</body></html>`;

  it('extracts hashed entry JS/CSS from production HTML and ignores Dev / 502 / empty HTML', () => {
    expect(extractEntryAssetsFromHtml(PROD_HTML_V1)).toEqual({
      js: '/assets/index-AAA111.js',
      css: '/assets/index-CSS111.css'
    });
    expect(extractEntryAssetsFromHtml(PROD_HTML_V2)).toEqual({
      js: '/assets/index-BBB222.js',
      css: '/assets/index-CSS222.css'
    });

    // Dev mode & error pages MUST return empty js so they never cause false reloads
    expect(extractEntryAssetsFromHtml(DEV_HTML)).toEqual({ js: '', css: '' });
    expect(extractEntryAssetsFromHtml(ERROR_502_HTML)).toEqual({ js: '', css: '' });
    expect(extractEntryAssetsFromHtml('')).toEqual({ js: '', css: '' });
    expect(extractEntryAssetsFromHtml(null)).toEqual({ js: '', css: '' });
  });

  it('compares current vs remote hashed assets strictly without false positives', () => {
    const v1 = extractEntryAssetsFromHtml(PROD_HTML_V1);
    const v2 = extractEntryAssetsFromHtml(PROD_HTML_V2);
    const v1CssChanged = { js: '/assets/index-AAA111.js', css: '/assets/index-CSS222.css' };

    expect(hasNewerWebAssets(v1, v1)).toBe(false);
    expect(hasNewerWebAssets(v1, v2)).toBe(true);
    expect(hasNewerWebAssets(v1, v1CssChanged)).toBe(true);

    // Missing either side (e.g. dev runtime or 502 HTML) MUST return false
    expect(hasNewerWebAssets({ js: '', css: '' }, v2)).toBe(false);
    expect(hasNewerWebAssets(v1, { js: '', css: '' })).toBe(false);
    expect(hasNewerWebAssets(null, v2)).toBe(false);
    expect(getAssetVersionSignature(v2)).toBe('/assets/index-BBB222.js|/assets/index-CSS222.css');
  });

  it('checks idle safety strictly: blocks auto-reload when uploads, draft text, or modals are active', () => {
    expect(
      isSafeToAutoReload({
        hasActiveUploads: false,
        hasDraftText: false,
        hasOpenModal: false
      })
    ).toBe(true);

    expect(
      isSafeToAutoReload({
        hasActiveUploads: true,
        hasDraftText: false,
        hasOpenModal: false
      })
    ).toBe(false);

    expect(
      isSafeToAutoReload({
        hasActiveUploads: false,
        hasDraftText: true,
        hasOpenModal: false
      })
    ).toBe(false);

    expect(
      isSafeToAutoReload({
        hasActiveUploads: false,
        hasDraftText: false,
        hasOpenModal: true
      })
    ).toBe(false);
  });

  it('enforces 60s anti-reload-loop guard per target asset signature', () => {
    expect(RELOAD_GUARD_STORAGE_KEY).toBe('jianqiao_web_reload_guard_v1');
    expect(RELOAD_GUARD_COOLDOWN_MS).toBe(60 * 1000);
    expect(WEB_UPDATE_POLL_INTERVAL_MS).toBe(3 * 60 * 1000);
    expect(WEB_UPDATE_THROTTLE_MS).toBe(30 * 1000);

    const storage = createMemoryStorage();
    const t0 = 1_765_000_000_000;
    const assetV2 = '/assets/index-BBB222.js|/assets/index-CSS222.css';
    const assetV3 = '/assets/index-CCC333.js|/assets/index-CSS333.css';

    expect(canAutoReloadForAsset(assetV2, storage, t0)).toBe(true);
    expect(canAutoReloadForAsset('', storage, t0)).toBe(false);

    markAutoReloadedAsset(assetV2, storage, t0);

    // Same target asset within 60s -> blocked to guarantee zero infinite reload loops
    expect(canAutoReloadForAsset(assetV2, storage, t0 + 1000)).toBe(false);
    expect(canAutoReloadForAsset(assetV2, storage, t0 + RELOAD_GUARD_COOLDOWN_MS - 1)).toBe(false);

    // Different newer asset V3 -> allowed
    expect(canAutoReloadForAsset(assetV3, storage, t0 + 5000)).toBe(true);

    // Same asset after 60s cooldown -> allowed again
    expect(canAutoReloadForAsset(assetV2, storage, t0 + RELOAD_GUARD_COOLDOWN_MS)).toBe(true);

    // Corrupt storage value degrades gracefully
    storage.setItem(RELOAD_GUARD_STORAGE_KEY, '{broken');
    expect(canAutoReloadForAsset(assetV2, storage, t0)).toBe(true);
  });

  it('saves and consumes one-shot restore room token with 15s TTL', () => {
    expect(RESTORE_ROOM_STORAGE_KEY).toBe('jianqiao_restore_room_v1');
    expect(RESTORE_ROOM_TTL_MS).toBe(15 * 1000);

    const storage = createMemoryStorage();
    const t0 = 1_765_000_000_000;

    saveRestoreRoomToken('room_vip_9', storage, t0);
    // Consumed within 15s -> returns token AND clears key (one-shot)
    expect(consumeRestoreRoomToken(storage, t0 + 4000)).toBe('room_vip_9');
    expect(consumeRestoreRoomToken(storage, t0 + 5000)).toBe('');

    // Expired (> 15s) -> returns empty and clears key
    saveRestoreRoomToken('room_old', storage, t0);
    expect(consumeRestoreRoomToken(storage, t0 + RESTORE_ROOM_TTL_MS + 1)).toBe('');
    expect(storage.getItem(RESTORE_ROOM_STORAGE_KEY)).toBeNull();
  });

  it('checkForNewWebAssets fetches /app?_v=... with cache no-store and handles HTTP errors safely', async () => {
    const current = extractEntryAssetsFromHtml(PROD_HTML_V1);
    const fetchMock = vi.fn().mockResolvedValueOnce({
      ok: true,
      text: async () => PROD_HTML_V2
    });

    const res = await checkForNewWebAssets({
      currentAssets: current,
      fetchImpl: fetchMock,
      nowMs: 123456789
    });
    expect(fetchMock).toHaveBeenCalledWith('/app?_v=123456789', {
      cache: 'no-store',
      credentials: 'same-origin'
    });
    expect(res.hasUpdate).toBe(true);
    expect(res.remoteAssets.js).toBe('/assets/index-BBB222.js');

    // HTTP 502 error response -> never reports update
    fetchMock.mockResolvedValueOnce({
      ok: false,
      status: 502,
      text: async () => ERROR_502_HTML
    });
    const res502 = await checkForNewWebAssets({
      currentAssets: current,
      fetchImpl: fetchMock,
      nowMs: 123456999
    });
    expect(res502.hasUpdate).toBe(false);

    // Network failure -> never throws
    fetchMock.mockRejectedValueOnce(new Error('offline'));
    const resNet = await checkForNewWebAssets({
      currentAssets: current,
      fetchImpl: fetchMock,
      nowMs: 123457000
    });
    expect(resNet.hasUpdate).toBe(false);
  });

  it('wires webUpdate detection, #webUpdateBanner, draft/lightbox exposure, and CSS cleanly', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('checkForNewWebAssets');
    expect(shell).toContain('isSafeToAutoReload');
    expect(shell).toContain('canAutoReloadForAsset');
    expect(shell).toContain('consumeRestoreRoomToken');
    expect(shell).toContain('id="webUpdateBanner"');
    expect(shell).toContain('发现界面新版本，点击即可升级');
    expect(shell).toContain('立即刷新');

    const workspace = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(workspace).toContain('hasDraftText');
    expect(workspace).toContain('hasOpenLightbox');

    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
    expect(css).toContain('.web-update-banner');
    expect(css).toContain("[data-theme='dark'] .web-update-banner");
  });
});
