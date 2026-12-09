import { stripMarkdownToPreview } from './markdown.js';
import { mentionsCurrentUser } from './mentions.js';
import { isSystemNotice } from './systemNotice.js';

export const PINNED_STORAGE_KEY = 'jianqiao_pinned_rooms_v1';

function normalizeUniqueTokens(iterable) {
  const seen = new Set();
  const list = [];
  if (!iterable) return list;
  for (const item of iterable) {
    const tok = String(item || '').trim();
    if (!tok || seen.has(tok)) continue;
    seen.add(tok);
    list.push(tok);
  }
  return list;
}

/**
 * Loads pinned room tokens ordered newest-pinned-first (`index 0` = most recently pinned).
 * Supports seamless lossless migration from legacy v1 plain JSON array format `["A", "B"]`
 * (where later-pinned tokens were appended at the end) to v2 `{ version: 2, order: ["B", "A"] }`.
 */
export function loadPinnedRoomOrder(storage = globalThis.localStorage) {
  try {
    const raw = storage?.getItem(PINNED_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      // Legacy v1 Set serialization stored insertion order (oldest -> newest); reverse so newest pin is first
      return normalizeUniqueTokens([...parsed].reverse());
    }
    if (parsed && typeof parsed === 'object' && Array.isArray(parsed.order)) {
      return normalizeUniqueTokens(parsed.order);
    }
    return [];
  } catch {
    return [];
  }
}

export function savePinnedRoomOrder(order = [], storage = globalThis.localStorage) {
  try {
    const clean = normalizeUniqueTokens(order);
    storage?.setItem(
      PINNED_STORAGE_KEY,
      JSON.stringify({
        version: 2,
        order: clean
      })
    );
  } catch {}
}

export function isRoomPinned(pinnedOrder, token) {
  const clean = String(token || '').trim();
  if (!clean || !pinnedOrder) return false;
  if (Array.isArray(pinnedOrder)) {
    return pinnedOrder.includes(clean);
  }
  if (typeof pinnedOrder.has === 'function') {
    return pinnedOrder.has(clean);
  }
  return false;
}

/**
 * Toggles pin state for `token`.
 * - Pinning prepends `token` to index 0 (strictly ahead of all earlier pins, even within the same millisecond).
 * - Unpinning removes `token` cleanly so it returns to the normal recency zone.
 */
export function togglePinnedRoomOrder(pinnedOrder = [], token) {
  const clean = String(token || '').trim();
  const list = normalizeUniqueTokens(pinnedOrder);
  if (!clean) {
    return { pinned: false, order: list };
  }
  const idx = list.indexOf(clean);
  if (idx >= 0) {
    const next = list.filter((t) => t !== clean);
    return { pinned: false, order: next };
  }
  return { pinned: true, order: [clean, ...list] };
}

export function getRoomDisplayName(room) {
  if (!room) return '未命名会话';
  const candidates = [room.name, room.customer_name, room.customer_phone];
  for (const c of candidates) {
    const s = String(c || '').trim();
    if (s) return s;
  }
  const tok = String(room.token || '').trim();
  return tok ? `会话 ${tok.slice(0, 8)}` : '未命名会话';
}

export function hasRoomPreview(room) {
  return String(room?.last_preview || room?.last_message_preview || '').trim().length > 0;
}

function hasSenderPrefix(preview, sender) {
  if (!preview.startsWith(sender)) return false;
  let idx = sender.length;
  while (idx < preview.length && preview[idx] === ' ') idx++;
  return preview[idx] === ':' || preview[idx] === '：';
}

export function formatRoomPreview(room) {
  const raw = String(room?.last_preview || room?.last_message_preview || '').trim();
  if (!raw) return '暂无消息';
  const sender = String(room?.last_sender_name || '').trim();
  if (sender) {
    if (hasSenderPrefix(raw, sender)) {
      const restIdx = raw.search(/[:：]/);
      const colonPos = raw.indexOf(':', sender.length);
      const fullPos = raw.indexOf('：', sender.length);
      const sepIdx =
        colonPos >= 0 && fullPos >= 0 ? Math.min(colonPos, fullPos) : Math.max(colonPos, fullPos, restIdx);
      if (sepIdx >= sender.length) {
        const sep = raw.slice(sender.length, sepIdx + 1);
        const body = stripMarkdownToPreview(raw.slice(sepIdx + 1));
        return body ? `${sender}${sep} ${body}` : sender;
      }
      return stripMarkdownToPreview(raw);
    }
    const cleaned = stripMarkdownToPreview(raw);
    return cleaned ? `${sender}: ${cleaned}` : sender;
  }
  return stripMarkdownToPreview(raw) || '暂无消息';
}

export function hasUnreadSelfMention(room, selfMentionNames = []) {
  if (!room || Number(room.unread_count || 0) <= 0) return false;
  if (isSystemNotice({ sender_role: room.last_sender_role, msg_type: room.last_msg_type })) return false;
  const raw = String(room.last_preview || room.last_message_preview || '');
  return mentionsCurrentUser(raw, selfMentionNames);
}

export function formatUnreadBadge(count) {
  const n = Number(count || 0);
  if (n <= 0) return '';
  return n > 99 ? '99+' : String(n);
}

export function parseTimestampMs(raw) {
  const s = String(raw || '').trim();
  if (!s) return 0;
  const iso = s.includes('T') ? s : s.replace(' ', 'T');
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? 0 : d.getTime();
}

export function formatRoomTime(raw, nowMs = Date.now()) {
  const ts = parseTimestampMs(raw);
  if (!ts) return '';
  const d = new Date(ts);
  const now = new Date(nowMs);
  const pad = (v) => String(v).padStart(2, '0');
  if (d.getFullYear() === now.getFullYear() && d.getMonth() === now.getMonth() && d.getDate() === now.getDate()) {
    return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }
  const yest = new Date(nowMs);
  yest.setDate(yest.getDate() - 1);
  if (d.getFullYear() === yest.getFullYear() && d.getMonth() === yest.getMonth() && d.getDate() === yest.getDate()) {
    return '昨天';
  }
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function formatMessageTime(raw) {
  const ts = parseTimestampMs(raw);
  if (!ts) return '';
  const d = new Date(ts);
  const pad = (v) => String(v).padStart(2, '0');
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/**
 * WeChat two-zone sorting across all non-archived rooms:
 * 1. Pinned zone (top): strictly ordered by reverse pin sequence (most recently pinned first).
 * 2. Normal zone (below pinned): ordered by latest message timestamp descending.
 */
export function filterAndSortRooms(rooms = [], pinnedOrder = [], rawQuery = '') {
  const q = String(rawQuery || '').trim().toLowerCase();
  const pinRankMap = new Map();
  const normalizedPins = normalizeUniqueTokens(pinnedOrder);
  normalizedPins.forEach((tok, idx) => {
    pinRankMap.set(tok, idx);
  });

  const filtered = [];
  for (const r of rooms) {
    if (!r || r.archived) continue;
    if (q) {
      const hay = `${getRoomDisplayName(r)} ${r.customer_name || ''} ${r.customer_phone || ''} ${formatRoomPreview(r)}`.toLowerCase();
      if (!hay.includes(q)) continue;
    }
    filtered.push(r);
  }

  return filtered.sort((a, b) => {
    const rankA = pinRankMap.has(a.token) ? pinRankMap.get(a.token) : -1;
    const rankB = pinRankMap.has(b.token) ? pinRankMap.get(b.token) : -1;
    const aPinned = rankA >= 0;
    const bPinned = rankB >= 0;
    if (aPinned && bPinned) {
      return rankA - rankB;
    }
    if (aPinned !== bPinned) {
      return aPinned ? -1 : 1;
    }
    const tsDiff =
      parseTimestampMs(b.last_message_at || b.updated_at) -
      parseTimestampMs(a.last_message_at || a.updated_at);
    if (tsDiff !== 0) return tsDiff;
    return Number(b.last_message_id || 0) - Number(a.last_message_id || 0);
  });
}

/**
 * Updates a room's preview, timestamp, and unread count in-place (immutably)
 * whenever a message is received via SSE or sent locally, ensuring the room
 * immediately floats to the top of the normal zone.
 */
export function applyMessageToRoomList(
  rooms = [],
  roomToken,
  msg,
  { isViewingActive = false, isSelfSent = false, nowIso = new Date().toISOString() } = {}
) {
  const tok = String(roomToken || '').trim();
  if (!tok || !msg || typeof msg !== 'object') return rooms;
  const idx = rooms.findIndex((r) => r && r.token === tok);
  if (idx < 0) return rooms;

  const cur = rooms[idx];
  const systemNotice = isSystemNotice(msg);
  const curUnread = Number(cur.unread_count || 0);
  const nextUnread =
    isViewingActive || isSelfSent
      ? 0
      : systemNotice
        ? curUnread
        : curUnread + 1;
  const preserveUnreadPreview = systemNotice && !isViewingActive && curUnread > 0;
  const preview =
    String(msg.content || '').trim() ||
    (msg.attachment_name ? `[附件] ${msg.attachment_name}` : cur.last_preview || '');
  const timestamp = String(msg.created_at || '').trim() || nowIso;

  const updated = {
    ...cur,
    last_preview: preserveUnreadPreview ? cur.last_preview : preview,
    last_sender_name: preserveUnreadPreview ? cur.last_sender_name : msg.sender_name || cur.last_sender_name,
    last_sender_role: preserveUnreadPreview ? cur.last_sender_role : msg.sender_role || cur.last_sender_role,
    last_message_at: preserveUnreadPreview ? cur.last_message_at : timestamp,
    updated_at: preserveUnreadPreview ? cur.updated_at : timestamp,
    last_message_id: Math.max(Number(cur.last_message_id || 0), Number(msg.id || 0)),
    unread_count: nextUnread
  };

  const copy = [...rooms];
  copy[idx] = updated;
  return copy;
}

export function formatFileSize(bytes) {
  const n = Number(bytes || 0);
  if (n <= 0) return '';
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / (1024 * 1024)).toFixed(1)} MB`;
}

export const DEFAULT_PUBLIC_ORIGIN = 'https://chat.aibbm.cn';

/**
 * Only authenticated administrators with a valid room token may see or trigger
 * the "Copy Room URL" feature in the room drawer.
 */
export function canCopyRoomUrl({ isAdmin = false, roomToken = '' } = {}) {
  return isAdmin === true && String(roomToken || '').trim().length > 0;
}

/**
 * Builds the canonical shareable room URL `<origin>/r/<encodedToken>`.
 * Falls back to https://chat.aibbm.cn when origin is absent or non-http(s).
 */
export function buildRoomShareUrl(roomToken, origin = '') {
  const cleanToken = String(roomToken || '').trim();
  if (!cleanToken) return '';
  let baseOrigin = DEFAULT_PUBLIC_ORIGIN;
  const rawOrigin = String(origin || '').trim();
  if (rawOrigin) {
    try {
      const parsed = new URL(rawOrigin);
      if (parsed.protocol === 'http:' || parsed.protocol === 'https:') {
        baseOrigin = parsed.origin;
      }
    } catch {}
  }
  return `${baseOrigin}/r/${encodeURIComponent(cleanToken)}`;
}

/**
 * Unicode-safe truncation that never splits UTF-16 surrogate pairs, variation selectors,
 * or ZWJ emoji sequences (e.g. 👨‍👩‍👧‍👦). Uses Intl.Segmenter when available and falls back
 * to code-point slicing with trailing ZWJ cleanup.
 */
export function truncateUnicodeSafe(raw, maxUnits, suffix = '…') {
  const str = raw == null ? '' : String(raw);
  const limit = Number(maxUnits);
  if (!str || !Number.isFinite(limit) || limit <= 0) return '';

  if (typeof Intl !== 'undefined' && typeof Intl.Segmenter === 'function') {
    const segmenter = new Intl.Segmenter(undefined, { granularity: 'grapheme' });
    const graphemes = [];
    for (const seg of segmenter.segment(str)) {
      graphemes.push(seg.segment);
      if (graphemes.length > limit) {
        return `${graphemes.slice(0, limit).join('')}${suffix}`;
      }
    }
    return str;
  }

  const codePoints = Array.from(str);
  if (codePoints.length <= limit) return str;
  let cut = codePoints.slice(0, limit);
  while (cut.length > 0 && (cut[cut.length - 1] === '\u200D' || cut[cut.length - 1] === '\uFE0F')) {
    cut.pop();
  }
  return `${cut.join('')}${suffix}`;
}
