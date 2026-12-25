import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  deleteRoomMessage,
  sendTextMessage,
  uploadAttachmentMessage
} from '../src/api/client.js';
import { createSseManager } from '../src/api/sse.js';
import { createChatLocalCache } from '../src/utils/localCache.js';
import {
  computeMessageReadSummary,
  isAdminOnlyMessage,
  shouldShowMessageReadStatus
} from '../src/utils/readReceipts.js';
import {
  STEALTH_ROOMS_STORAGE_KEY,
  clearStealthRooms,
  isRoomStealthEnabled,
  loadStealthRoomMap,
  setRoomStealthEnabled
} from '../src/utils/stealthMode.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createFakeIndexedDB() {
  const databases = new Map();

  function keyToString(key) {
    return JSON.stringify(key);
  }

  function extractByPath(obj, keyPath) {
    if (Array.isArray(keyPath)) {
      return keyPath.map((k) => obj?.[k]);
    }
    return obj?.[keyPath];
  }

  function createStoreDef(name, options = {}) {
    return {
      name,
      keyPath: options.keyPath,
      records: new Map(),
      indexes: new Map()
    };
  }

  function wrapStore(def) {
    return {
      createIndex(name, keyPath) {
        def.indexes.set(name, { name, keyPath });
      },
      put(val) {
        const k = extractByPath(val, def.keyPath);
        def.records.set(keyToString(k), JSON.parse(JSON.stringify(val)));
        const req = { result: k, onsuccess: null, onerror: null };
        queueMicrotask(() => req.onsuccess?.({ target: req }));
        return req;
      },
      get(key) {
        const res = def.records.get(keyToString(key));
        const req = { result: res ? JSON.parse(JSON.stringify(res)) : undefined, onsuccess: null, onerror: null };
        queueMicrotask(() => req.onsuccess?.({ target: req }));
        return req;
      },
      delete(key) {
        def.records.delete(keyToString(key));
        const req = { result: undefined, onsuccess: null, onerror: null };
        queueMicrotask(() => req.onsuccess?.({ target: req }));
        return req;
      },
      index(indexName) {
        const idx = def.indexes.get(indexName);
        return {
          getAll(query) {
            const target = keyToString(query);
            const matched = [];
            for (const rec of def.records.values()) {
              if (keyToString(extractByPath(rec, idx.keyPath)) === target) {
                matched.push(JSON.parse(JSON.stringify(rec)));
              }
            }
            const req = { result: matched, onsuccess: null, onerror: null };
            queueMicrotask(() => req.onsuccess?.({ target: req }));
            return req;
          },
          getAllKeys(query) {
            const target = keyToString(query);
            const matched = [];
            for (const rec of def.records.values()) {
              if (keyToString(extractByPath(rec, idx.keyPath)) === target) {
                matched.push(extractByPath(rec, def.keyPath));
              }
            }
            const req = { result: matched, onsuccess: null, onerror: null };
            queueMicrotask(() => req.onsuccess?.({ target: req }));
            return req;
          }
        };
      }
    };
  }

  return {
    open(name, version = 1) {
      const req = { result: null, error: null, onupgradeneeded: null, onsuccess: null, onerror: null };
      queueMicrotask(() => {
        let dbState = databases.get(name);
        let needUpgrade = false;
        if (!dbState) {
          dbState = { name, version, stores: new Map() };
          databases.set(name, dbState);
          needUpgrade = true;
        }
        const db = {
          name,
          version: dbState.version,
          objectStoreNames: { contains: (n) => dbState.stores.has(n) },
          createObjectStore(storeName, opts) {
            const def = createStoreDef(storeName, opts);
            dbState.stores.set(storeName, def);
            return wrapStore(def);
          },
          transaction(storeNames) {
            const names = Array.isArray(storeNames) ? storeNames : [storeNames];
            const tx = {
              oncomplete: null,
              onerror: null,
              onabort: null,
              objectStore(n) {
                if (!names.includes(n)) throw new Error(`Store ${n} missing`);
                return wrapStore(dbState.stores.get(n));
              }
            };
            setTimeout(() => tx.oncomplete?.({ target: tx }), 0);
            return tx;
          }
        };
        req.result = db;
        if (needUpgrade) req.onupgradeneeded?.({ target: req });
        req.onsuccess?.({ target: req });
      });
      return req;
    }
  };
}

describe('Admin Stealth Mode (visibility=admin_only) & Single Message Deletion (Issue #232)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('sendTextMessage includes visibility=admin_only ONLY for admins and omits it for customers/public', async () => {
    const calls = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url, init) => {
        calls.push({ url, method: init?.method, body: JSON.parse(init?.body || '{}') });
        return {
          ok: true,
          status: 200,
          json: async () => ({ ok: true, message: { id: 901, content: 'hi', visibility: 'admin_only' } })
        };
      })
    );

    await sendTextMessage('tok_r1', {
      content: '内部排查指令',
      isAdmin: true,
      allowAdminOnly: true,
      visibility: 'admin_only'
    });
    expect(calls[0].body.visibility).toBe('admin_only');

    await sendTextMessage('tok_r1', {
      content: '普通公开消息',
      isAdmin: true,
      allowAdminOnly: true,
      visibility: 'public'
    });
    expect(calls[1].body.visibility).toBeUndefined();

    // Non-admin customer MUST NEVER send visibility=admin_only even if passed
    await sendTextMessage('tok_r1', {
      content: '客户尝试伪造隐身',
      isAdmin: false,
      allowAdminOnly: false,
      visibility: 'admin_only'
    });
    expect(calls[2].body.visibility).toBeUndefined();
  });

  it('uploadAttachmentMessage forwards visibility=admin_only in both OSS direct presign commit and multipart fallback for admins only', async () => {
    const fetchCalls = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url, init) => {
        fetchCalls.push({ url, method: init?.method, body: JSON.parse(init?.body || '{}') });
        if (String(url).includes('/uploads/presign')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({
              ok: true,
              upload_id: 'up_secret_1',
              upload_url: 'https://oss.example.com/put?sig=1',
              method: 'PUT',
              headers: { 'Content-Type': 'application/pdf' }
            })
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => ({
            ok: true,
            message: { id: 910, attachment_name: 'secret.pdf', visibility: 'admin_only' }
          })
        };
      })
    );

    const xhrBodies = [];
    class MockXhr {
      constructor() {
        this.upload = {};
      }
      open(m, u) {
        this.method = m;
        this.url = u;
      }
      setRequestHeader() {}
      send(body) {
        xhrBodies.push({ method: this.method, url: this.url, body });
        queueMicrotask(() => {
          this.status = 200;
          this.responseText = JSON.stringify({ ok: true, message: { id: 911, visibility: 'admin_only' } });
          this.onload?.();
        });
      }
    }
    vi.stubGlobal('XMLHttpRequest', MockXhr);

    const fakeFile = new File(['hello'], 'secret.pdf', { type: 'application/pdf' });

    // 1. Direct presigned upload (admin stealth)
    await uploadAttachmentMessage('tok_r1', fakeFile, {
      isAdmin: true,
      allowAdminOnly: true,
      visibility: 'admin_only',
      directUpload: true
    });
    const commitCall = fetchCalls.find((c) => c.url.endsWith('/messages'));
    expect(commitCall?.body.upload_id).toBe('up_secret_1');
    expect(commitCall?.body.visibility).toBe('admin_only');

    // 2. Multipart upload (admin stealth)
    await uploadAttachmentMessage('tok_r1', fakeFile, {
      isAdmin: true,
      allowAdminOnly: true,
      visibility: 'admin_only',
      directUpload: false
    });
    const mpBody = xhrBodies[xhrBodies.length - 1].body;
    expect(mpBody.get('visibility')).toBe('admin_only');

    // 3. Multipart upload (customer attempting admin_only -> stripped)
    await uploadAttachmentMessage('tok_r1', fakeFile, {
      isAdmin: false,
      allowAdminOnly: false,
      visibility: 'admin_only',
      directUpload: false
    });
    const custBody = xhrBodies[xhrBodies.length - 1].body;
    expect(custBody.get('visibility')).toBeNull();
  });

  it('deleteRoomMessage sends DELETE /api/rooms/{token}/messages/{id} and propagates 401 cleanly', async () => {
    const calls = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url, init) => {
        calls.push({ url, method: init?.method });
        if (String(url).includes('/999')) {
          return { ok: false, status: 401, json: async () => ({ error: 'unauthorized' }) };
        }
        return {
          ok: true,
          status: 200,
          json: async () => ({ ok: true, room_token: 'tok_r1', message_id: 5306, visibility: 'public' })
        };
      })
    );

    const res = await deleteRoomMessage('tok_r1', 5306);
    expect(calls[0]).toEqual({ url: '/api/rooms/tok_r1/messages/5306', method: 'DELETE' });
    expect(res).toMatchObject({ ok: true, room_token: 'tok_r1', message_id: 5306 });

    await expect(deleteRoomMessage('tok_r1', 999)).rejects.toMatchObject({ status: 401 });
  });

  it('SSE manager listens for message_deleted and dispatches payload cleanly', () => {
    const listeners = new Map();
    class FakeEventSource {
      constructor(url) {
        this.url = url;
      }
      addEventListener(type, fn) {
        listeners.set(type, fn);
      }
      close() {}
    }
    vi.stubGlobal('EventSource', FakeEventSource);

    const deletedEvents = [];
    const sse = createSseManager({
      onMessageDeleted(payload) {
        deletedEvents.push(payload);
      }
    });
    sse.startGlobal(false);

    expect(listeners.has('message_deleted')).toBe(true);
    listeners.get('message_deleted')({ data: JSON.stringify({ room_token: 'tok_r1', message_id: 5306 }) });
    expect(deletedEvents).toEqual([{ room_token: 'tok_r1', message_id: 5306 }]);
    sse.stop();
  });

  it('localCache.deleteMessage removes message atomically from both L1 memory and IndexedDB', async () => {
    const fakeIdb = createFakeIndexedDB();
    const cache = createChatLocalCache({ indexedDB: fakeIdb, dbName: 'test_del_db' });

    await cache.upsertMessages('admin:小旭', 'tok_r1', [
      { id: 10, content: '保留消息1' },
      { id: 11, content: '待删除消息' },
      { id: 12, content: '保留消息2' }
    ]);

    const removed = await cache.deleteMessage('admin:小旭', 'tok_r1', 11);
    expect(removed).toBe(true);

    // L1 memory immediately reflects deletion
    const syncSnap = cache.getRecentMessagesSync('admin:小旭', 'tok_r1', 30);
    expect(syncSnap.messages.map((m) => m.id)).toEqual([10, 12]);

    // Fresh cache instance reading cold from IndexedDB confirms zero residue
    const coldCache = createChatLocalCache({ indexedDB: fakeIdb, dbName: 'test_del_db' });
    const coldSnap = await coldCache.getRecentMessages('admin:小旭', 'tok_r1', 30);
    expect(coldSnap.messages.map((m) => m.id)).toEqual([10, 12]);
  });

  it('enforces read receipt rules for admin_only messages: never counts external customers', () => {
    const assistant = {
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      lastReadMsgId: 5310,
      readAt: '2026-12-09T08:15:00Z'
    };
    const customerRoomMembers = [
      { memberId: 'staff:小旭', name: '小旭', role: 'staff', online: true, lastReadMsgId: 5320 },
      { memberId: 'u_1', name: '王总', role: 'customer', online: true, lastReadMsgId: 5300 },
      { memberId: 'u_2', name: '李经理', role: 'customer', online: false, lastReadMsgId: 5300 }
    ];

    const adminStealthRead = { id: 5310, sender_role: 'staff', visibility: 'admin_only', content: '隐身指令' };
    const adminStealthUnread = { id: 5312, sender_role: 'admin', visibility: 'admin_only', content: '新隐身指令' };
    const aiStealthReply = { id: 5311, sender_role: 'ai', visibility: 'admin_only', content: '助手私密回复' };

    expect(isAdminOnlyMessage(adminStealthRead)).toBe(true);
    expect(isAdminOnlyMessage({ id: 5309, sender_role: 'staff', visibility: 'public' })).toBe(false);

    // Admin stealth message in a customer room MUST show assistant read status, NOT customer unread!
    expect(
      shouldShowMessageReadStatus({
        isAdmin: true,
        message: adminStealthRead,
        members: customerRoomMembers,
        assistant
      })
    ).toBe(true);
    expect(computeMessageReadSummary(adminStealthRead, customerRoomMembers, assistant)).toMatchObject({
      mode: 'assistant',
      total: 1,
      status: 'all',
      label: '助手已读'
    });
    expect(computeMessageReadSummary(adminStealthUnread, customerRoomMembers, assistant)).toMatchObject({
      mode: 'assistant',
      total: 1,
      status: 'unread',
      label: '助手未读'
    });

    // AI stealth reply in a customer room MUST NOT show customer unread!
    expect(
      shouldShowMessageReadStatus({
        isAdmin: true,
        message: aiStealthReply,
        members: customerRoomMembers,
        assistant
      })
    ).toBe(false);
    expect(computeMessageReadSummary(aiStealthReply, customerRoomMembers, assistant).label).toBe('');

    // Non-admin customer strictly sees nothing
    expect(
      shouldShowMessageReadStatus({
        isAdmin: false,
        message: adminStealthRead,
        members: customerRoomMembers,
        assistant
      })
    ).toBe(false);
  });

  it('persists admin stealth mode independently per room, survives reload, clears on logout, and enforces admin gate (Issue #261)', () => {
    const store = new Map();
    const fakeStorage = {
      getItem: (k) => (store.has(k) ? store.get(k) : null),
      setItem: (k, v) => {
        store.set(k, String(v));
      },
      removeItem: (k) => {
        store.delete(k);
      }
    };

    expect(STEALTH_ROOMS_STORAGE_KEY).toBe('jianqiao_stealth_rooms_v1');

    // Initial empty load
    let map = loadStealthRoomMap(fakeStorage);
    expect(map).toEqual({});
    expect(isRoomStealthEnabled(map, 'room_a', true)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_b', true)).toBe(false);

    // Enable in room A -> switch to room B (stays false) -> switch back to room A (stays true)
    map = setRoomStealthEnabled(map, 'room_a', true, fakeStorage);
    expect(isRoomStealthEnabled(map, 'room_a', true)).toBe(true);
    expect(isRoomStealthEnabled(map, 'room_b', true)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_a', true)).toBe(true);

    // Simulate reload / hot-update from storage
    const reloadedAfterA = loadStealthRoomMap(fakeStorage);
    expect(reloadedAfterA).toEqual({ room_a: true });
    expect(isRoomStealthEnabled(reloadedAfterA, 'room_a', true)).toBe(true);
    expect(isRoomStealthEnabled(reloadedAfterA, 'room_b', true)).toBe(false);

    // Enable both room A & room B, then disable only room A -> room B remains unaffected and room A key is removed
    map = setRoomStealthEnabled(reloadedAfterA, 'room_b', true, fakeStorage);
    expect(isRoomStealthEnabled(map, 'room_a', true)).toBe(true);
    expect(isRoomStealthEnabled(map, 'room_b', true)).toBe(true);

    map = setRoomStealthEnabled(map, 'room_a', false, fakeStorage);
    expect(isRoomStealthEnabled(map, 'room_a', true)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_b', true)).toBe(true);
    expect(JSON.parse(fakeStorage.getItem(STEALTH_ROOMS_STORAGE_KEY))).toEqual({ room_b: true });

    // Strict admin gate: non-admin MUST always receive false regardless of stored map
    expect(isRoomStealthEnabled(map, 'room_b', false)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_b', undefined)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_b', 1)).toBe(false);
    expect(isRoomStealthEnabled(map, 'room_b', 'true')).toBe(false);

    // Blank / whitespace token ignored cleanly without polluting storage
    const unchanged = setRoomStealthEnabled(map, '   ', true, fakeStorage);
    expect(unchanged).toEqual({ room_b: true });
    expect(isRoomStealthEnabled(unchanged, '', true)).toBe(false);
    expect(isRoomStealthEnabled(unchanged, '  room_b  ', true)).toBe(true);

    // Disabling the last enabled room removes the storage key cleanly
    map = setRoomStealthEnabled(map, 'room_b', false, fakeStorage);
    expect(map).toEqual({});
    expect(fakeStorage.getItem(STEALTH_ROOMS_STORAGE_KEY)).toBeNull();

    // Logout clears all persisted stealth rooms
    map = setRoomStealthEnabled(map, 'room_a', true, fakeStorage);
    map = setRoomStealthEnabled(map, 'room_c', true, fakeStorage);
    expect(loadStealthRoomMap(fakeStorage)).toEqual({ room_a: true, room_c: true });
    clearStealthRooms(fakeStorage);
    expect(fakeStorage.getItem(STEALTH_ROOMS_STORAGE_KEY)).toBeNull();
    expect(loadStealthRoomMap(fakeStorage)).toEqual({});
  });

  it('degrades gracefully when stealth room storage contains corrupted JSON or throws (Issue #261)', () => {
    const badJsonStorage = {
      getItem: () => '{broken_json',
      setItem: () => {},
      removeItem: () => {}
    };
    expect(loadStealthRoomMap(badJsonStorage)).toEqual({});

    const nonObjectStorage = {
      getItem: () => '["room_a"]',
      setItem: () => {},
      removeItem: () => {}
    };
    expect(loadStealthRoomMap(nonObjectStorage)).toEqual({});

    const mixedValuesStorage = {
      getItem: () =>
        JSON.stringify({
          room_valid: true,
          '  room_trimmed  ': true,
          room_false: false,
          room_str: 'true',
          room_num: 1,
          '': true
        }),
      setItem: () => {},
      removeItem: () => {}
    };
    expect(loadStealthRoomMap(mixedValuesStorage)).toEqual({
      room_valid: true,
      room_trimmed: true
    });

    const throwingStorage = {
      getItem: () => {
        throw new Error('SecurityError');
      },
      setItem: () => {
        throw new Error('QuotaExceededError');
      },
      removeItem: () => {
        throw new Error('SecurityError');
      }
    };
    expect(loadStealthRoomMap(throwingStorage)).toEqual({});
    expect(setRoomStealthEnabled({}, 'room_a', true, throwingStorage)).toEqual({ room_a: true });
    expect(() => clearStealthRooms(throwingStorage)).not.toThrow();
  });

  it('wires per-room persistent stealth toggle, stealth bubble badge, logout cleanup, delete button, and SSE message_deleted across Web components', () => {
    const ws = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(ws).toContain('id="stealthModeBtn"');
    expect(ws).toContain('id="stealthModeBanner"');
    expect(ws).toContain('仅内部可见');
    expect(ws).toContain('delete-message');
    expect(ws).toContain('loadStealthRoomMap');
    expect(ws).toContain('isRoomStealthEnabled');
    expect(ws).toContain('setRoomStealthEnabled');
    expect(ws).not.toContain('stealthMode.value = false');

    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('clearStealthRooms');
    expect(shell).toContain('onMessageDeleted');
    expect(shell).toContain('deleteRoomMessage');
    expect(shell).toContain('chatCache.deleteMessage');
  });
});
