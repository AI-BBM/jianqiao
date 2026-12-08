import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchSessionState } from '../src/api/client.js';
import {
  clearChoiceSegmentsCache,
  getChoiceSegmentsCacheSize,
  parseMessageChoiceSegments
} from '../src/utils/choice.js';
import {
  clearMarkdownRenderCache,
  getMarkdownRenderCacheSize,
  renderSafeMarkdown
} from '../src/utils/markdown.js';
import {
  CACHE_DB_NAME,
  INCREMENTAL_PAGE_LIMIT,
  MAX_INCREMENTAL_PAGES,
  createChatLocalCache,
  mergeMessagesById,
  nextIncrementalStep,
  planOlderHistoryLoad,
  planRoomSync,
  resolveAccountKey
} from '../src/utils/localCache.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

/**
 * Minimal spec-compliant in-memory IndexedDB shim for deterministic unit testing
 * of L2 persistence, compound keys, indexes, and restarts across fresh cache instances.
 */
function createFakeIndexedDB() {
  const databases = new Map();

  function keyToString(key) {
    return JSON.stringify(key);
  }

  function extractKey(value, keyPath) {
    if (Array.isArray(keyPath)) {
      return keyPath.map((k) => value[k]);
    }
    return value[keyPath];
  }

  function compareKeys(a, b) {
    if (Array.isArray(a) && Array.isArray(b)) {
      const len = Math.min(a.length, b.length);
      for (let i = 0; i < len; i++) {
        const cmp = compareKeys(a[i], b[i]);
        if (cmp !== 0) return cmp;
      }
      return a.length - b.length;
    }
    if (a === b) return 0;
    return a < b ? -1 : 1;
  }

  function makeRange(lower, upper, lowerOpen = false, upperOpen = false) {
    return {
      __isRange: true,
      lower,
      upper,
      lowerOpen,
      upperOpen,
      includes(k) {
        if (lower !== undefined) {
          const c = compareKeys(k, lower);
          if (lowerOpen ? c <= 0 : c < 0) return false;
        }
        if (upper !== undefined) {
          const c = compareKeys(k, upper);
          if (upperOpen ? c >= 0 : c > 0) return false;
        }
        return true;
      }
    };
  }

  globalThis.IDBKeyRange = {
    only: (v) => makeRange(v, v, false, false),
    bound: (l, u, lo = false, uo = false) => makeRange(l, u, lo, uo)
  };

  function makeRequest(executor) {
    const req = {
      result: undefined,
      error: null,
      onsuccess: null,
      onerror: null
    };
    queueMicrotask(() => {
      try {
        req.result = executor();
        req.onsuccess?.({ target: req });
      } catch (err) {
        req.error = err;
        req.onerror?.({ target: req });
      }
    });
    return req;
  }

  function createStoreDef(name, options = {}) {
    return {
      name,
      keyPath: options.keyPath,
      records: new Map(), // stringified key -> { key, value }
      indexes: new Map() // indexName -> { keyPath }
    };
  }

  function wrapStore(storeDef) {
    const queryByKeyPath = (kp, query) => {
      const items = [];
      for (const entry of storeDef.records.values()) {
        const idxKey = extractKey(entry.value, kp);
        const matched =
          query === undefined || query === null
            ? true
            : query.__isRange
              ? query.includes(idxKey)
              : compareKeys(idxKey, query) === 0;
        if (matched) {
          items.push({ key: entry.key, idxKey, value: structuredClone(entry.value) });
        }
      }
      items.sort((a, b) => compareKeys(a.key, b.key));
      return items;
    };

    return {
      createIndex(idxName, kp) {
        storeDef.indexes.set(idxName, { keyPath: kp });
      },
      put(value) {
        return makeRequest(() => {
          const cloned = structuredClone(value);
          const key = extractKey(cloned, storeDef.keyPath);
          storeDef.records.set(keyToString(key), { key, value: cloned });
          return key;
        });
      },
      delete(key) {
        return makeRequest(() => {
          storeDef.records.delete(keyToString(key));
        });
      },
      get(key) {
        return makeRequest(() => {
          const found = storeDef.records.get(keyToString(key));
          return found ? structuredClone(found.value) : undefined;
        });
      },
      getAll(query) {
        return makeRequest(() => queryByKeyPath(storeDef.keyPath, query).map((x) => x.value));
      },
      index(idxName) {
        const idxDef = storeDef.indexes.get(idxName);
        if (!idxDef) throw new Error(`Missing index: ${idxName}`);
        return {
          getAll(query) {
            return makeRequest(() => queryByKeyPath(idxDef.keyPath, query).map((x) => x.value));
          },
          getAllKeys(query) {
            return makeRequest(() => queryByKeyPath(idxDef.keyPath, query).map((x) => x.key));
          }
        };
      }
    };
  }

  return {
    databases,
    open(name, version = 1) {
      const req = {
        result: null,
        error: null,
        onupgradeneeded: null,
        onsuccess: null,
        onerror: null
      };
      queueMicrotask(() => {
        let dbState = databases.get(name);
        let needUpgrade = false;
        if (!dbState) {
          dbState = { name, version, stores: new Map() };
          databases.set(name, dbState);
          needUpgrade = true;
        } else if (version > dbState.version) {
          dbState.version = version;
          needUpgrade = true;
        }

        const db = {
          name,
          version: dbState.version,
          objectStoreNames: {
            contains: (n) => dbState.stores.has(n)
          },
          createObjectStore(storeName, opts) {
            const def = createStoreDef(storeName, opts);
            dbState.stores.set(storeName, def);
            return wrapStore(def);
          },
          transaction(storeNames, _mode) {
            const names = Array.isArray(storeNames) ? storeNames : [storeNames];
            const tx = {
              oncomplete: null,
              onerror: null,
              onabort: null,
              error: null,
              objectStore(n) {
                if (!names.includes(n) || !dbState.stores.has(n)) {
                  throw new Error(`Store ${n} not in transaction`);
                }
                return wrapStore(dbState.stores.get(n));
              }
            };
            setTimeout(() => {
              tx.oncomplete?.({ target: tx });
            }, 0);
            return tx;
          },
          close() {}
        };

        req.result = db;
        if (needUpgrade) {
          req.onupgradeneeded?.({ target: req });
        }
        req.onsuccess?.({ target: req });
      });
      return req;
    }
  };
}

describe('Account Isolation & Local Sync Policy (Issue #174)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    clearMarkdownRenderCache();
    clearChoiceSegmentsCache();
  });

  it('resolveAccountKey strictly isolates admin and user accounts aligned with Android LocalSyncPolicy', () => {
    expect(resolveAccountKey({ isAdmin: true, staffName: '小旭' })).toBe('admin:小旭');
    expect(resolveAccountKey({ isAdmin: true, staffName: '  ' })).toBe('admin:default');
    expect(resolveAccountKey({ isAdmin: false, userId: 'u_1001', phoneMasked: '138****0001' })).toBe('user:u_1001');
    expect(resolveAccountKey({ isAdmin: false, userId: '', phoneMasked: '138****0001' })).toBe('user:138****0001');
    expect(resolveAccountKey({ isAdmin: false, userId: '', phoneMasked: '' })).toBe('user:default');
  });

  it('planRoomSync, nextIncrementalStep, and planOlderHistoryLoad align with Android LocalSyncPolicy', () => {
    expect(planRoomSync(0, 30)).toEqual({
      mode: 'initial',
      afterId: 0,
      limit: 30,
      maxPages: 1
    });
    expect(planRoomSync(128, 30)).toEqual({
      mode: 'incremental',
      afterId: 128,
      limit: INCREMENTAL_PAGE_LIMIT,
      maxPages: MAX_INCREMENTAL_PAGES
    });

    expect(nextIncrementalStep(40, 100, 1)).toBe('done');
    expect(nextIncrementalStep(100, 100, 1)).toBe('continue');
    expect(nextIncrementalStep(100, 100, 2)).toBe('continue');
    expect(nextIncrementalStep(100, 100, 3)).toBe('fallback_full');

    expect(planOlderHistoryLoad(30, 30, true)).toBe('local_only');
    expect(planOlderHistoryLoad(5, 30, false)).toBe('local_only');
    expect(planOlderHistoryLoad(5, 30, true)).toBe('remote_before_id');
    expect(planOlderHistoryLoad(0, 30, false)).toBe('remote_before_id');
  });

  it('mergeMessagesById deduplicates, updates newer payloads, and sorts ascending by id', () => {
    const merged = mergeMessagesById(
      [
        { id: 2, content: 'old-2' },
        { id: 1, content: 'm1' }
      ],
      [
        { id: 3, content: 'm3' },
        { id: 2, content: 'updated-2' }
      ]
    );
    expect(merged.map((m) => [m.id, m.content])).toEqual([
      [1, 'm1'],
      [2, 'updated-2'],
      [3, 'm3']
    ]);
  });

  it('persists rooms and messages in IndexedDB across restarts, enforces per-room cap, and isolates accounts', async () => {
    const fakeIdb = createFakeIndexedDB();
    const cache1 = createChatLocalCache({ indexedDB: fakeIdb, maxMessagesPerRoom: 5 });

    const adminKey = resolveAccountKey({ isAdmin: true, staffName: '小旭' });
    const userKey = resolveAccountKey({ isAdmin: false, userId: 'u_9' });

    await cache1.saveRooms(adminKey, [{ token: 'room_a', name: '项目群A', last_message_id: 7 }]);
    await cache1.saveRooms(userKey, [{ token: 'room_a', name: '用户视角A', last_message_id: 2 }]);

    // Write 7 messages to admin room_a -> should trim oldest 2 (keep 3..7) and mark hasMoreHistory = true
    const msgs = Array.from({ length: 7 }, (_, i) => ({
      id: i + 1,
      room_token: 'room_a',
      content: `msg-${i + 1}`
    }));
    await cache1.upsertMessages(adminKey, 'room_a', msgs, { hasMoreHistory: false });
    await cache1.upsertMessages(userKey, 'room_a', [{ id: 1, content: 'user-only' }], {
      hasMoreHistory: false
    });

    // L1 sync hit (0ms)
    const l1 = cache1.getRecentMessagesSync(adminKey, 'room_a', 3);
    expect(l1).not.toBeNull();
    expect(l1.messages.map((m) => m.id)).toEqual([5, 6, 7]);
    expect(l1.hasOlderLocal).toBe(true);
    expect(l1.hasMoreHistory).toBe(true); // trimmed oldest 2 -> server still has older history
    expect(l1.maxServerId).toBe(7);

    // Clear L1 memory (simulating logout) -> L1 returns null, L2 IndexedDB remains intact per account
    cache1.clearMemoryCache();
    expect(cache1.getRecentMessagesSync(adminKey, 'room_a', 3)).toBeNull();
    expect(cache1.getRoomsSync(adminKey)).toBeNull();

    // Fresh cache instance (simulating app restart / page reload) hydrates from L2 IndexedDB
    const cache2 = createChatLocalCache({ indexedDB: fakeIdb, maxMessagesPerRoom: 5 });
    expect(fakeIdb.databases.has(CACHE_DB_NAME)).toBe(true);

    const adminRooms = await cache2.getRooms(adminKey);
    expect(adminRooms).toHaveLength(1);
    expect(adminRooms[0].name).toBe('项目群A');

    const adminSnap = await cache2.getRecentMessages(adminKey, 'room_a', 3);
    expect(adminSnap.messages.map((m) => m.id)).toEqual([5, 6, 7]);
    expect(adminSnap.maxServerId).toBe(7);

    // Local older messages before id 5 should return [3, 4] without network
    const olderLocal = await cache2.getOlderMessages(adminKey, 'room_a', { beforeId: 5, limit: 2 });
    expect(olderLocal.messages.map((m) => m.id)).toEqual([3, 4]);
    expect(olderLocal.remainingOlderCount).toBe(0);

    // User account is completely isolated from admin account even on same roomToken
    const userSnap = await cache2.getRecentMessages(userKey, 'room_a', 10);
    expect(userSnap.messages.map((m) => m.content)).toEqual(['user-only']);
  });

  it('gracefully degrades to memory-only cache when IndexedDB is unavailable or throws', async () => {
    const throwingIdb = {
      open() {
        throw new Error('SecurityError: IndexedDB disabled in private mode');
      }
    };
    const cache = createChatLocalCache({ indexedDB: throwingIdb });
    const key = 'user:incognito';

    await cache.saveRooms(key, [{ token: 'r1', name: '无痕群' }]);
    await cache.upsertMessages(key, 'r1', [{ id: 10, content: 'hello' }], { hasMoreHistory: false });

    expect(cache.getRoomsSync(key)).toHaveLength(1);
    expect(cache.getRecentMessagesSync(key, 'r1', 30).messages).toEqual([{ id: 10, content: 'hello' }]);
    expect((await cache.getRecentMessages(key, 'r1', 30)).messages).toEqual([{ id: 10, content: 'hello' }]);
  });

  it('syncRoomMessages runs after_id incremental sync and falls back to full latest page when >3 pages missed', async () => {
    const fakeIdb = createFakeIndexedDB();
    const cache = createChatLocalCache({ indexedDB: fakeIdb });
    const key = 'admin:小旭';

    // Seed local cache with messages 1..10
    await cache.upsertMessages(
      key,
      'room_inc',
      Array.from({ length: 10 }, (_, i) => ({ id: i + 1, content: `m${i + 1}` })),
      { hasMoreHistory: false }
    );

    // Case 1: 2-page incremental sync (page 1 full 100, page 2 partial 2)
    const calls1 = [];
    const fetchMock1 = vi.fn(async (_tok, opts) => {
      calls1.push(opts);
      if (opts.afterId === 10) {
        return {
          messages: Array.from({ length: 100 }, (_, i) => ({ id: 11 + i, content: `m${11 + i}` })),
          hasMore: false
        };
      }
      if (opts.afterId === 110) {
        return {
          messages: [
            { id: 111, content: 'm111' },
            { id: 112, content: 'm112' }
          ],
          hasMore: false
        };
      }
      return { messages: [], hasMore: false };
    });

    const res1 = await cache.syncRoomMessages({
      accountKey: key,
      roomToken: 'room_inc',
      fetchRoomMessages: fetchMock1,
      initialLimit: 30
    });
    expect(res1.mode).toBe('incremental');
    expect(res1.replaced).toBe(false);
    expect(res1.addedMessages).toHaveLength(102);
    // Regression guard: incremental sync must NOT conflate local slice hasOlderLocal into room hasMoreHistory
    expect(res1.hasMoreHistory).toBe(false);
    expect(calls1).toEqual([
      { afterId: 10, limit: 100 },
      { afterId: 110, limit: 100 }
    ]);
    const snapAfterInc = await cache.getRecentMessages(key, 'room_inc', 5);
    expect(snapAfterInc.maxServerId).toBe(112);

    // Case 2: >3 pages missed (3 full pages of 100) -> fallback_full replaces stale pre-gap messages cleanly
    const calls2 = [];
    const fetchMock2 = vi.fn(async (_tok, opts) => {
      calls2.push(opts);
      if (opts.afterId) {
        const start = opts.afterId + 1;
        return {
          messages: Array.from({ length: 100 }, (_, i) => ({ id: start + i, content: `m${start + i}` })),
          hasMore: false
        };
      }
      // Fallback full latest page (ids 901..930)
      return {
        messages: Array.from({ length: 30 }, (_, i) => ({ id: 901 + i, content: `m${901 + i}` })),
        hasMore: true
      };
    });

    const res2 = await cache.syncRoomMessages({
      accountKey: key,
      roomToken: 'room_inc',
      fetchRoomMessages: fetchMock2,
      initialLimit: 30
    });
    expect(res2.mode).toBe('fallback_full');
    expect(res2.replaced).toBe(true);
    expect(calls2).toHaveLength(4); // 3 incremental pages + 1 full latest page
    expect(calls2[3]).toEqual({ limit: 30 });

    // Pre-gap messages (< 901) MUST be cleared so scrolling up doesn't skip 113..900
    const olderAfterFallback = await cache.getOlderMessages(key, 'room_inc', { beforeId: 901, limit: 30 });
    expect(olderAfterFallback.messages).toHaveLength(0);
    expect(olderAfterFallback.hasMoreHistory).toBe(true);
  });

  it('appendMessage writes through SSE background rooms to L2 and advances maxServerId', async () => {
    const fakeIdb = createFakeIndexedDB();
    const cache = createChatLocalCache({ indexedDB: fakeIdb });
    const key = 'user:u_bg';

    // Background room never opened in L1 yet
    await cache.appendMessage(key, 'room_bg', { id: 55, content: 'bg-sse-msg' });

    const cacheReloaded = createChatLocalCache({ indexedDB: fakeIdb });
    const snap = await cacheReloaded.getRecentMessages(key, 'room_bg', 30);
    expect(snap.messages.map((m) => m.id)).toEqual([55]);
    expect(snap.maxServerId).toBe(55);
  });

  it('fetchSessionState queries /api/admin/me and /api/users/me concurrently', async () => {
    const startedUrls = [];
    let resolveAdmin;
    let resolveUser;

    const fetchMock = vi.fn((url) => {
      startedUrls.push(url);
      if (url === '/api/admin/me') {
        return new Promise((resolve) => {
          resolveAdmin = () =>
            resolve({
              status: 200,
              ok: true,
              json: async () => ({ authenticated: false })
            });
        });
      }
      return new Promise((resolve) => {
        resolveUser = () =>
          resolve({
            status: 200,
            ok: true,
            json: async () => ({
              authenticated: true,
              need_nickname: false,
              user: { user_id: 'u_77', phone_masked: '139****7777', nickname: '老板' },
              rooms: [{ token: 'r_1', name: '项目群' }]
            })
          });
      });
    });
    vi.stubGlobal('fetch', fetchMock);

    const pending = fetchSessionState();
    // Both requests MUST be dispatched immediately in parallel before either resolves
    expect(startedUrls).toEqual(['/api/admin/me', '/api/users/me']);

    resolveUser();
    resolveAdmin();
    const session = await pending;
    expect(session.authenticated).toBe(true);
    expect(session.isAdmin).toBe(false);
    expect(session.userId).toBe('u_77');
    expect(session.rooms).toHaveLength(1);
  });

  it('renderSafeMarkdown and parseMessageChoiceSegments maintain bounded LRU caches', () => {
    clearMarkdownRenderCache();
    clearChoiceSegmentsCache();

    const md1 = renderSafeMarkdown('**缓存测试** 消息内容');
    const md2 = renderSafeMarkdown('**缓存测试** 消息内容');
    expect(md1).toBe(md2);
    expect(getMarkdownRenderCacheSize()).toBe(1);

    // Exceed 500 cap to verify LRU eviction bounds memory
    for (let i = 0; i < 550; i++) {
      renderSafeMarkdown(`测试消息 #${i}`);
    }
    expect(getMarkdownRenderCacheSize()).toBeLessThanOrEqual(500);

    const seg1 = parseMessageChoiceSegments('普通文本消息');
    const seg2 = parseMessageChoiceSegments('普通文本消息');
    expect(seg1).toEqual(seg2);
    expect(getChoiceSegmentsCacheSize()).toBe(1);

    for (let i = 0; i < 550; i++) {
      parseMessageChoiceSegments(`选项消息 #${i}`);
    }
    expect(getChoiceSegmentsCacheSize()).toBeLessThanOrEqual(500);
  });

  it('wires local cache, decoupled room detail, and desktop media cache guards in Vue components', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('createChatLocalCache');
    expect(shell).toContain('resolveAccountKey');
    expect(shell).toContain('syncRoomMessages');
    expect(shell).toContain('clearMemoryCache');
    expect(shell).not.toContain('Promise.all([\n      fetchRoomDetail');

    const ws = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(ws).toContain('mediaCacheEnabled');
    expect(ws).toContain('getCachedImageUrl');
    expect(ws).toContain('openOrDownloadAttachment');
    expect(ws).toContain('getCachedFileStatus');
  });
});
