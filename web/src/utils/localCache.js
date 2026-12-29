export const CACHE_DB_NAME = 'jianqiao_chat_cache_v1';
export const CACHE_DB_VERSION = 1;
export const INCREMENTAL_PAGE_LIMIT = 100;
export const MAX_INCREMENTAL_PAGES = 3;
export const DEFAULT_MAX_MESSAGES_PER_ROOM = 500;

const STORE_ROOMS = 'rooms';
const STORE_MESSAGES = 'messages';
const INDEX_ROOMS_BY_ACCOUNT = 'by_account';
const INDEX_MESSAGES_BY_ROOM = 'by_room';

export function resolveAccountKey(auth) {
  if (auth && auth.isAdmin) {
    const staff = String(auth.staffName || '').trim() || 'default';
    return `admin:${staff}`;
  }
  const uid = String(auth?.userId || '').trim();
  const phone = String(auth?.phoneMasked || '').trim();
  const email = String(auth?.emailMasked || '').trim();
  const idPart = uid || phone || email || 'default';
  return `user:${idPart}`;
}

export function planRoomSync(cachedMaxServerId, initialLimit = 30) {
  const maxId = Number(cachedMaxServerId || 0);
  if (maxId > 0) {
    return {
      mode: 'incremental',
      afterId: maxId,
      limit: INCREMENTAL_PAGE_LIMIT,
      maxPages: MAX_INCREMENTAL_PAGES
    };
  }
  return {
    mode: 'initial',
    afterId: 0,
    limit: Math.max(1, Number(initialLimit) || 30),
    maxPages: 1
  };
}

export function nextIncrementalStep(
  fetchedCount,
  pageLimit = INCREMENTAL_PAGE_LIMIT,
  pagesFetchedSoFar = 1,
  maxPages = MAX_INCREMENTAL_PAGES
) {
  if (Number(fetchedCount || 0) < Number(pageLimit || INCREMENTAL_PAGE_LIMIT)) {
    return 'done';
  }
  return Number(pagesFetchedSoFar || 0) < Number(maxPages || MAX_INCREMENTAL_PAGES)
    ? 'continue'
    : 'fallback_full';
}

export function planOlderHistoryLoad(localOlderCount, requestedLimit, localHasMoreHistory) {
  const count = Number(localOlderCount || 0);
  const limit = Math.max(1, Number(requestedLimit) || 30);
  if (count >= limit) {
    return 'local_only';
  }
  if (count > 0 && !localHasMoreHistory) {
    return 'local_only';
  }
  return 'remote_before_id';
}

function toPlainClone(value) {
  if (value === null || value === undefined) return value;
  try {
    return JSON.parse(JSON.stringify(value));
  } catch {
    return value;
  }
}

export function mergeMessagesById(existing = [], incoming = []) {
  const byId = new Map();
  const unindexed = [];

  for (const msg of existing || []) {
    if (!msg || typeof msg !== 'object') continue;
    const id = Number(msg.id || 0);
    if (id > 0) {
      byId.set(id, msg);
    } else {
      unindexed.push(msg);
    }
  }

  for (const msg of incoming || []) {
    if (!msg || typeof msg !== 'object') continue;
    const id = Number(msg.id || 0);
    if (id > 0) {
      byId.set(id, msg);
    } else {
      unindexed.push(msg);
    }
  }

  const sorted = Array.from(byId.values()).sort((a, b) => Number(a.id || 0) - Number(b.id || 0));
  return unindexed.length > 0 ? [...sorted, ...unindexed] : sorted;
}

function computeMaxServerId(messages = [], prevMax = 0) {
  let maxId = Math.max(0, Number(prevMax || 0));
  for (const m of messages) {
    const id = Number(m?.id || 0);
    if (id > maxId) maxId = id;
  }
  return maxId;
}

function idbRequestToPromise(req) {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error('IndexedDB request failed'));
  });
}

function idbTxToPromise(tx) {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error('IndexedDB transaction failed'));
    tx.onabort = () => reject(tx.error || new Error('IndexedDB transaction aborted'));
  });
}

export function createChatLocalCache({
  indexedDB: customIndexedDB,
  dbName = CACHE_DB_NAME,
  maxMessagesPerRoom = DEFAULT_MAX_MESSAGES_PER_ROOM
} = {}) {
  const maxPerRoom = Math.max(1, Number(maxMessagesPerRoom) || DEFAULT_MAX_MESSAGES_PER_ROOM);
  const idbFactory =
    customIndexedDB !== undefined
      ? customIndexedDB
      : typeof globalThis !== 'undefined'
        ? globalThis.indexedDB
        : null;

  let dbPromise = null;
  let idbUnavailable = !idbFactory || typeof idbFactory.open !== 'function';

  // L1 Memory Hot Cache keyed by accountKey
  const memoryByAccount = new Map();

  function getAccountMemory(accountKey) {
    const key = String(accountKey || '').trim();
    if (!key) return null;
    let bucket = memoryByAccount.get(key);
    if (!bucket) {
      bucket = {
        rooms: null,
        roomMeta: new Map(), // roomToken -> { maxServerId, hasMoreHistory, updatedAt }
        messagesByRoom: new Map() // roomToken -> Message[]
      };
      memoryByAccount.set(key, bucket);
    }
    return bucket;
  }

  function openDb() {
    if (idbUnavailable) return Promise.resolve(null);
    if (dbPromise) return dbPromise;

    dbPromise = new Promise((resolve) => {
      try {
        const req = idbFactory.open(dbName, CACHE_DB_VERSION);
        req.onupgradeneeded = (ev) => {
          const db = ev?.target?.result || req.result;
          if (!db.objectStoreNames.contains(STORE_ROOMS)) {
            const roomStore = db.createObjectStore(STORE_ROOMS, { keyPath: ['accountKey', 'token'] });
            roomStore.createIndex(INDEX_ROOMS_BY_ACCOUNT, 'accountKey', { unique: false });
          }
          if (!db.objectStoreNames.contains(STORE_MESSAGES)) {
            const msgStore = db.createObjectStore(STORE_MESSAGES, {
              keyPath: ['accountKey', 'roomToken', 'id']
            });
            msgStore.createIndex(INDEX_MESSAGES_BY_ROOM, ['accountKey', 'roomToken'], { unique: false });
          }
        };
        req.onsuccess = (ev) => {
          resolve(ev?.target?.result || req.result || null);
        };
        req.onerror = () => {
          idbUnavailable = true;
          resolve(null);
        };
      } catch {
        idbUnavailable = true;
        resolve(null);
      }
    });

    return dbPromise;
  }

  async function readRoomMetaFromIdb(accountKey, roomToken) {
    const db = await openDb();
    if (!db) return null;
    try {
      const tx = db.transaction(STORE_ROOMS, 'readonly');
      const store = tx.objectStore(STORE_ROOMS);
      const record = await idbRequestToPromise(store.get([accountKey, roomToken]));
      return record || null;
    } catch {
      return null;
    }
  }

  async function readMessagesFromIdb(accountKey, roomToken) {
    const db = await openDb();
    if (!db) return [];
    try {
      const tx = db.transaction(STORE_MESSAGES, 'readonly');
      const store = tx.objectStore(STORE_MESSAGES);
      const rows = await idbRequestToPromise(store.index(INDEX_MESSAGES_BY_ROOM).getAll([accountKey, roomToken]));
      if (!Array.isArray(rows)) return [];
      return rows
        .map((r) => (r && r.message ? r.message : null))
        .filter(Boolean)
        .sort((a, b) => Number(a.id || 0) - Number(b.id || 0));
    } catch {
      return [];
    }
  }

  function buildRecentSnapshot(allMessages, meta, limit) {
    const safeLimit = Math.max(1, Number(limit) || 30);
    const totalLocalCount = allMessages.length;
    const recent = totalLocalCount > safeLimit ? allMessages.slice(totalLocalCount - safeLimit) : [...allMessages];
    const hasOlderLocal = totalLocalCount > recent.length;
    const maxServerId = computeMaxServerId(allMessages, meta?.maxServerId || 0);
    return {
      messages: recent,
      totalLocalCount,
      hasOlderLocal,
      maxServerId,
      hasMoreHistory: Boolean(meta?.hasMoreHistory),
      updatedAt: Number(meta?.updatedAt || 0)
    };
  }

  function getRoomsSync(accountKey) {
    const bucket = memoryByAccount.get(String(accountKey || '').trim());
    if (!bucket || bucket.rooms === null) return null;
    return bucket.rooms.map((r) => ({ ...r }));
  }

  async function getRooms(accountKey) {
    const key = String(accountKey || '').trim();
    if (!key) return [];
    const syncRooms = getRoomsSync(key);
    if (syncRooms !== null) return syncRooms;

    const db = await openDb();
    if (!db) return [];
    try {
      const tx = db.transaction(STORE_ROOMS, 'readonly');
      const store = tx.objectStore(STORE_ROOMS);
      const rows = await idbRequestToPromise(store.index(INDEX_ROOMS_BY_ACCOUNT).getAll(key));
      const list = [];
      const bucket = getAccountMemory(key);
      for (const row of rows || []) {
        if (!row || !row.token) continue;
        bucket.roomMeta.set(row.token, {
          maxServerId: Number(row.maxServerId || 0),
          hasMoreHistory: Boolean(row.hasMoreHistory),
          updatedAt: Number(row.updatedAt || 0)
        });
        if (row.inList !== false && row.room && typeof row.room === 'object') {
          list.push(row.room);
        }
      }
      if (list.length > 0) {
        bucket.rooms = list;
      }
      return list.map((r) => ({ ...r }));
    } catch {
      return [];
    }
  }

  async function saveRooms(accountKey, roomList = []) {
    const key = String(accountKey || '').trim();
    if (!key || !Array.isArray(roomList)) return;
    const plainList = toPlainClone(roomList) || [];
    const bucket = getAccountMemory(key);
    bucket.rooms = plainList;
    const now = Date.now();

    const db = await openDb();
    if (!db) return;
    try {
      const existingTx = db.transaction(STORE_ROOMS, 'readonly');
      const existingRows =
        (await idbRequestToPromise(existingTx.objectStore(STORE_ROOMS).index(INDEX_ROOMS_BY_ACCOUNT).getAll(key))) ||
        [];
      const existingMap = new Map();
      for (const row of existingRows) {
        if (row && row.token) existingMap.set(row.token, row);
      }

      const activeTokens = new Set();
      const tx = db.transaction(STORE_ROOMS, 'readwrite');
      const store = tx.objectStore(STORE_ROOMS);

      for (const room of plainList) {
        const tok = String(room?.token || '').trim();
        if (!tok) continue;
        activeTokens.add(tok);
        const prevRow = existingMap.get(tok);
        const memMeta = bucket.roomMeta.get(tok);
        const maxServerId = Math.max(Number(memMeta?.maxServerId || 0), Number(prevRow?.maxServerId || 0));
        const hasMoreHistory =
          memMeta !== undefined
            ? Boolean(memMeta.hasMoreHistory)
            : prevRow !== undefined
              ? Boolean(prevRow.hasMoreHistory)
              : false;
        bucket.roomMeta.set(tok, { maxServerId, hasMoreHistory, updatedAt: now });
        store.put({
          accountKey: key,
          token: tok,
          room,
          inList: true,
          maxServerId,
          hasMoreHistory,
          updatedAt: now
        });
      }

      for (const [tok, prevRow] of existingMap.entries()) {
        if (!activeTokens.has(tok) && prevRow.inList !== false) {
          store.put({
            ...prevRow,
            inList: false,
            updatedAt: now
          });
        }
      }

      await idbTxToPromise(tx);
    } catch {}
  }

  function getRecentMessagesSync(accountKey, roomToken, limit = 30) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    if (!key || !tok) return null;
    const bucket = memoryByAccount.get(key);
    if (!bucket || !bucket.messagesByRoom.has(tok)) return null;
    const all = bucket.messagesByRoom.get(tok) || [];
    const meta = bucket.roomMeta.get(tok) || { maxServerId: 0, hasMoreHistory: false, updatedAt: 0 };
    return buildRecentSnapshot(all, meta, limit);
  }

  async function ensureRoomHydrated(accountKey, roomToken) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    if (!key || !tok) {
      return { messages: [], meta: { maxServerId: 0, hasMoreHistory: false, updatedAt: 0 } };
    }
    const bucket = getAccountMemory(key);
    if (bucket.messagesByRoom.has(tok)) {
      const messages = bucket.messagesByRoom.get(tok) || [];
      const meta = bucket.roomMeta.get(tok) || {
        maxServerId: computeMaxServerId(messages, 0),
        hasMoreHistory: false,
        updatedAt: 0
      };
      return { messages, meta };
    }

    const [metaRow, idbMessages] = await Promise.all([
      readRoomMetaFromIdb(key, tok),
      readMessagesFromIdb(key, tok)
    ]);

    const prevMeta = bucket.roomMeta.get(tok);
    const mergedMeta = {
      maxServerId: computeMaxServerId(
        idbMessages,
        Math.max(Number(prevMeta?.maxServerId || 0), Number(metaRow?.maxServerId || 0))
      ),
      hasMoreHistory:
        metaRow !== null
          ? Boolean(metaRow.hasMoreHistory)
          : prevMeta !== undefined
            ? Boolean(prevMeta.hasMoreHistory)
            : false,
      updatedAt: Number(metaRow?.updatedAt || prevMeta?.updatedAt || 0)
    };

    // Only pin into L1 if something existed in IDB (or meta existed) so cold empty rooms don't falsely look cached
    if (idbMessages.length > 0 || metaRow) {
      bucket.messagesByRoom.set(tok, idbMessages);
      bucket.roomMeta.set(tok, mergedMeta);
    }

    return { messages: idbMessages, meta: mergedMeta };
  }

  async function getRecentMessages(accountKey, roomToken, limit = 30) {
    const syncSnap = getRecentMessagesSync(accountKey, roomToken, limit);
    if (syncSnap !== null) return syncSnap;
    const { messages, meta } = await ensureRoomHydrated(accountKey, roomToken);
    return buildRecentSnapshot(messages, meta, limit);
  }

  async function getOlderMessages(accountKey, roomToken, { beforeId = 0, limit = 30 } = {}) {
    const targetBefore = Number(beforeId || 0);
    const safeLimit = Math.max(1, Number(limit) || 30);
    const { messages, meta } = await ensureRoomHydrated(accountKey, roomToken);
    if (targetBefore <= 0 || messages.length === 0) {
      return {
        messages: [],
        remainingOlderCount: 0,
        hasMoreHistory: Boolean(meta.hasMoreHistory)
      };
    }

    const olderAll = messages.filter((m) => Number(m?.id || 0) > 0 && Number(m.id) < targetBefore);
    const page = olderAll.length > safeLimit ? olderAll.slice(olderAll.length - safeLimit) : olderAll;
    return {
      messages: page,
      remainingOlderCount: Math.max(0, olderAll.length - page.length),
      hasMoreHistory: Boolean(meta.hasMoreHistory)
    };
  }

  async function upsertMessages(
    accountKey,
    roomToken,
    incomingMessages = [],
    { hasMoreHistory, replace = false } = {}
  ) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    if (!key || !tok) return null;

    const bucket = getAccountMemory(key);
    const plainIncoming = (toPlainClone(incomingMessages) || []).filter((m) => m && typeof m === 'object');

    let baseMessages = [];
    let baseMeta = bucket.roomMeta.get(tok) || null;
    if (!replace) {
      const hydrated = await ensureRoomHydrated(key, tok);
      baseMessages = hydrated.messages;
      baseMeta = hydrated.meta;
    } else if (bucket.messagesByRoom.has(tok) && plainIncoming.length > 0) {
      // Preserve any concurrent SSE message newer than the replaced window so real-time messages are never dropped
      const maxIncomingId = computeMaxServerId(plainIncoming, 0);
      const existing = bucket.messagesByRoom.get(tok) || [];
      baseMessages = existing.filter((m) => Number(m?.id || 0) > maxIncomingId);
    }

    const combined = mergeMessagesById(baseMessages, plainIncoming);
    let trimmed = combined;
    let evictedMessages = [];
    let didTrim = false;
    if (combined.length > maxPerRoom) {
      const cutIndex = combined.length - maxPerRoom;
      evictedMessages = combined.slice(0, cutIndex);
      trimmed = combined.slice(cutIndex);
      didTrim = true;
    }

    const nextHasMore =
      typeof hasMoreHistory === 'boolean'
        ? hasMoreHistory || didTrim
        : Boolean(baseMeta?.hasMoreHistory) || didTrim;
    const nextMaxId = replace
      ? computeMaxServerId(trimmed, 0)
      : computeMaxServerId(trimmed, baseMeta?.maxServerId || 0);
    const now = Date.now();
    const nextMeta = {
      maxServerId: nextMaxId,
      hasMoreHistory: nextHasMore,
      updatedAt: now
    };

    bucket.messagesByRoom.set(tok, trimmed);
    bucket.roomMeta.set(tok, nextMeta);

    const db = await openDb();
    if (db) {
      try {
        let existingRoomRow = null;
        try {
          const rtx = db.transaction(STORE_ROOMS, 'readonly');
          existingRoomRow = await idbRequestToPromise(rtx.objectStore(STORE_ROOMS).get([key, tok]));
        } catch {}

        let keysToDelete = [];
        if (replace) {
          try {
            const ktx = db.transaction(STORE_MESSAGES, 'readonly');
            const allKeys =
              (await idbRequestToPromise(
                ktx.objectStore(STORE_MESSAGES).index(INDEX_MESSAGES_BY_ROOM).getAllKeys([key, tok])
              )) || [];
            const keepIds = new Set(trimmed.map((m) => Number(m?.id || 0)).filter((id) => id > 0));
            keysToDelete = allKeys.filter((k) => !keepIds.has(Number(k[2] || 0)));
          } catch {}
        } else if (evictedMessages.length > 0) {
          keysToDelete = evictedMessages
            .map((m) => Number(m?.id || 0))
            .filter((id) => id > 0)
            .map((id) => [key, tok, id]);
        }

        const tx = db.transaction([STORE_ROOMS, STORE_MESSAGES], 'readwrite');
        const roomStore = tx.objectStore(STORE_ROOMS);
        const msgStore = tx.objectStore(STORE_MESSAGES);

        for (const delKey of keysToDelete) {
          msgStore.delete(delKey);
        }

        const toPersist = replace ? trimmed : plainIncoming;
        const keptIdSet = new Set(trimmed.map((m) => Number(m?.id || 0)).filter((id) => id > 0));
        for (const msg of toPersist) {
          const id = Number(msg?.id || 0);
          if (id <= 0 || !keptIdSet.has(id)) continue;
          msgStore.put({
            accountKey: key,
            roomToken: tok,
            id,
            message: msg
          });
        }

        roomStore.put({
          accountKey: key,
          token: tok,
          room: existingRoomRow?.room || null,
          inList: existingRoomRow ? existingRoomRow.inList !== false : false,
          maxServerId: nextMaxId,
          hasMoreHistory: nextHasMore,
          updatedAt: now
        });

        await idbTxToPromise(tx);
      } catch {}
    }

    return {
      messages: trimmed,
      meta: nextMeta
    };
  }

  async function appendMessage(accountKey, roomToken, msg) {
    if (!msg || typeof msg !== 'object') return null;
    return upsertMessages(accountKey, roomToken, [msg]);
  }

  async function syncRoomMessages({
    accountKey,
    roomToken,
    fetchRoomMessages,
    initialLimit = 30
  }) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    if (!tok || typeof fetchRoomMessages !== 'function') {
      return { mode: 'initial', replaced: false, addedMessages: [], messages: [], hasMoreHistory: false };
    }

    const snap = key ? await getRecentMessages(key, tok, initialLimit) : null;
    const plan = planRoomSync(snap?.maxServerId || 0, initialLimit);

    if (plan.mode === 'initial') {
      const res = await fetchRoomMessages(tok, { limit: plan.limit });
      const fetched = Array.isArray(res?.messages) ? res.messages : [];
      const hasMore = Boolean(res?.hasMore);
      if (key) {
        await upsertMessages(key, tok, fetched, { hasMoreHistory: hasMore, replace: true });
      }
      return {
        mode: 'initial',
        replaced: true,
        addedMessages: fetched,
        messages: fetched,
        hasMoreHistory: hasMore
      };
    }

    let cursorAfterId = plan.afterId;
    const collected = [];
    for (let page = 1; page <= plan.maxPages; page++) {
      const res = await fetchRoomMessages(tok, {
        afterId: cursorAfterId,
        limit: plan.limit
      });
      const batch = Array.isArray(res?.messages) ? res.messages : [];
      const fresh = batch.filter((m) => Number(m?.id || 0) > cursorAfterId);
      if (fresh.length > 0) {
        collected.push(...fresh);
        cursorAfterId = computeMaxServerId(fresh, cursorAfterId);
      }

      const step = nextIncrementalStep(batch.length, plan.limit, page, plan.maxPages);
      if (step === 'done' || fresh.length === 0) {
        if (key && collected.length > 0) {
          await upsertMessages(key, tok, collected);
        }
        const latestSnap = key ? await getRecentMessages(key, tok, initialLimit) : null;
        return {
          mode: 'incremental',
          replaced: false,
          addedMessages: collected,
          messages: latestSnap ? latestSnap.messages : collected,
          hasMoreHistory: Boolean(latestSnap?.hasMoreHistory)
        };
      }

      if (step === 'fallback_full') {
        const full = await fetchRoomMessages(tok, { limit: Math.max(1, Number(initialLimit) || 30) });
        const fullMsgs = Array.isArray(full?.messages) ? full.messages : [];
        const fullHasMore = Boolean(full?.hasMore);
        if (key) {
          await upsertMessages(key, tok, fullMsgs, { hasMoreHistory: fullHasMore, replace: true });
        }
        return {
          mode: 'fallback_full',
          replaced: true,
          addedMessages: fullMsgs,
          messages: fullMsgs,
          hasMoreHistory: fullHasMore
        };
      }
    }

    return {
      mode: 'incremental',
      replaced: false,
      addedMessages: collected,
      messages: collected,
      hasMoreHistory: Boolean(snap?.hasMoreHistory)
    };
  }

  async function deleteMessage(accountKey, roomToken, messageId) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    const targetId = Number(messageId || 0);
    if (!key || !tok || targetId <= 0) return false;

    let removedFromMem = false;
    const bucket = memoryByAccount.get(key);
    if (bucket && bucket.messagesByRoom.has(tok)) {
      const prev = bucket.messagesByRoom.get(tok) || [];
      const next = prev.filter((m) => Number(m?.id || 0) !== targetId);
      if (next.length !== prev.length) {
        removedFromMem = true;
        bucket.messagesByRoom.set(tok, next);
      }
    }

    const db = await openDb();
    if (!db) return removedFromMem;
    try {
      const tx = db.transaction(STORE_MESSAGES, 'readwrite');
      tx.objectStore(STORE_MESSAGES).delete([key, tok, targetId]);
      await idbTxToPromise(tx);
      return true;
    } catch {
      return removedFromMem;
    }
  }

  async function removeRoom(accountKey, roomToken) {
    const key = String(accountKey || '').trim();
    const tok = String(roomToken || '').trim();
    if (!key || !tok) return;

    const bucket = memoryByAccount.get(key);
    if (bucket) {
      if (Array.isArray(bucket.rooms)) {
        bucket.rooms = bucket.rooms.filter((r) => r && r.token !== tok);
      }
      bucket.roomMeta.delete(tok);
      bucket.messagesByRoom.delete(tok);
    }

    const db = await openDb();
    if (!db) return;
    try {
      const ktx = db.transaction(STORE_MESSAGES, 'readonly');
      const msgKeys =
        (await idbRequestToPromise(
          ktx.objectStore(STORE_MESSAGES).index(INDEX_MESSAGES_BY_ROOM).getAllKeys([key, tok])
        )) || [];

      const tx = db.transaction([STORE_ROOMS, STORE_MESSAGES], 'readwrite');
      tx.objectStore(STORE_ROOMS).delete([key, tok]);
      const msgStore = tx.objectStore(STORE_MESSAGES);
      for (const mk of msgKeys) {
        msgStore.delete(mk);
      }
      await idbTxToPromise(tx);
    } catch {}
  }

  function clearMemoryCache(accountKey = '') {
    const key = String(accountKey || '').trim();
    if (key) {
      memoryByAccount.delete(key);
    } else {
      memoryByAccount.clear();
    }
  }

  return {
    getRoomsSync,
    getRooms,
    saveRooms,
    getRecentMessagesSync,
    getRecentMessages,
    getOlderMessages,
    upsertMessages,
    appendMessage,
    deleteMessage,
    syncRoomMessages,
    removeRoom,
    clearMemoryCache
  };
}
