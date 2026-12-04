import { stripMarkdownToPreview } from './markdown.js';
import { mentionsCurrentUser } from './mentions.js';

export const TAB_ALL = 'all';
export const TAB_FREQUENT = 'frequent';
export const TAB_INFREQUENT = 'infrequent';

const PINNED_STORAGE_KEY = 'jianqiao_pinned_rooms_v1';

export function loadPinnedRoomTokens(storage = globalThis.localStorage) {
  try {
    const raw = storage?.getItem(PINNED_STORAGE_KEY);
    if (!raw) return new Set();
    const arr = JSON.parse(raw);
    return new Set(Array.isArray(arr) ? arr.map((x) => String(x || '').trim()).filter(Boolean) : []);
  } catch {
    return new Set();
  }
}

export function savePinnedRoomTokens(tokenSet, storage = globalThis.localStorage) {
  try {
    storage?.setItem(PINNED_STORAGE_KEY, JSON.stringify(Array.from(tokenSet)));
  } catch {}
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

export function isRoomFrequent(room, pinnedTokens = new Set()) {
  if (!room) return false;
  if (pinnedTokens && pinnedTokens.has(room.token)) return true;
  if (typeof room.is_frequent === 'boolean') return room.is_frequent;
  return Number(room.message_count || 0) > 0 || Number(room.unread_count || 0) > 0;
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

export function summarizeRoomTabs(rooms = [], pinnedTokens = new Set()) {
  const summary = {
    allCount: 0,
    frequentCount: 0,
    infrequentCount: 0,
    allUnread: 0,
    frequentUnread: 0,
    infrequentUnread: 0
  };
  for (const r of rooms) {
    if (!r || r.archived) continue;
    const unread = Math.max(0, Number(r.unread_count || 0));
    summary.allCount++;
    summary.allUnread += unread;
    if (isRoomFrequent(r, pinnedTokens)) {
      summary.frequentCount++;
      summary.frequentUnread += unread;
    } else {
      summary.infrequentCount++;
      summary.infrequentUnread += unread;
    }
  }
  return summary;
}

export function filterAndSortRooms(rooms = [], pinnedTokens = new Set(), tab = TAB_ALL, rawQuery = '') {
  const q = String(rawQuery || '').trim().toLowerCase();
  const filtered = [];
  for (const r of rooms) {
    if (!r || r.archived) continue;
    const freq = isRoomFrequent(r, pinnedTokens);
    if (tab === TAB_FREQUENT && !freq) continue;
    if (tab === TAB_INFREQUENT && freq) continue;
    if (q) {
      const hay = `${getRoomDisplayName(r)} ${r.customer_name || ''} ${r.customer_phone || ''} ${formatRoomPreview(r)}`.toLowerCase();
      if (!hay.includes(q)) continue;
    }
    filtered.push(r);
  }
  // Pinned rooms first, preserving recency order within each group
  return filtered.sort((a, b) => {
    const pa = pinnedTokens.has(a.token) ? 1 : 0;
    const pb = pinnedTokens.has(b.token) ? 1 : 0;
    if (pa !== pb) return pb - pa;
    return parseTimestampMs(b.last_message_at || b.updated_at) - parseTimestampMs(a.last_message_at || a.updated_at);
  });
}

export function formatFileSize(bytes) {
  const n = Number(bytes || 0);
  if (n <= 0) return '';
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / (1024 * 1024)).toFixed(1)} MB`;
}
