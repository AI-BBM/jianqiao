import {
  formatLastSeen,
  isAiMember,
  parseMemberTimestampMs
} from './members.js';
import { isSystemNotice } from './systemNotice.js';

function toSafeMsgId(val) {
  const n = Number(val);
  if (!Number.isFinite(n) || n <= 0) return 0;
  return Math.floor(n);
}

export function isCustomerMember(member) {
  if (!member || typeof member !== 'object') return false;
  const role = String(member.role || '').trim().toLowerCase();
  return role === 'customer' || role === 'user';
}

export function isOfficialOrAiMessage(message) {
  if (!message || typeof message !== 'object') return false;
  if (isSystemNotice(message)) return false;
  const role = String(message.sender_role ?? message.senderRole ?? '').trim().toLowerCase();
  return role === 'staff' || role === 'admin' || role === 'ai' || role === 'assistant' || role === 'bot';
}

export function extractCustomerMembers(members) {
  if (!Array.isArray(members)) return [];
  return members.filter((m) => isCustomerMember(m));
}

export function shouldShowMessageReadStatus({ isAdmin, message, members, customerMembers } = {}) {
  if (!isAdmin) return false;
  if (!message || typeof message !== 'object') return false;
  if (message.localUpload) return false;
  const msgId = toSafeMsgId(message.id);
  if (msgId <= 0) return false;
  if (isSystemNotice(message)) return false;
  if (!isOfficialOrAiMessage(message)) return false;

  const customers = Array.isArray(customerMembers)
    ? customerMembers.filter((m) => isCustomerMember(m))
    : extractCustomerMembers(members);
  return customers.length > 0;
}

export function computeMessageReadSummary(message, members) {
  const msgId = toSafeMsgId(message?.id);
  const customers = extractCustomerMembers(members);
  if (msgId <= 0 || customers.length === 0) {
    return {
      total: 0,
      readCount: 0,
      unreadCount: 0,
      status: 'unread',
      label: '',
      readMembers: [],
      unreadMembers: []
    };
  }

  const readMembers = [];
  const unreadMembers = [];

  for (const c of customers) {
    const cursor = toSafeMsgId(c.lastReadMsgId ?? c.last_read_msg_id ?? 0);
    if (cursor >= msgId) {
      readMembers.push(c);
    } else {
      unreadMembers.push(c);
    }
  }

  readMembers.sort((a, b) => {
    const tsDiff = parseMemberTimestampMs(b.readAt) - parseMemberTimestampMs(a.readAt);
    if (tsDiff !== 0) return tsDiff;
    return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN');
  });

  unreadMembers.sort((a, b) => {
    const onlineDiff = (b.online ? 1 : 0) - (a.online ? 1 : 0);
    if (onlineDiff !== 0) return onlineDiff;
    return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN');
  });

  const total = customers.length;
  const readCount = readMembers.length;
  const unreadCount = unreadMembers.length;

  let status = 'unread';
  if (readCount >= total) {
    status = 'all';
  } else if (readCount > 0) {
    status = 'partial';
  }

  let label = '未读';
  if (total === 1) {
    label = readCount >= 1 ? '已读' : '未读';
  } else if (readCount >= total) {
    label = '全部已读';
  } else if (readCount > 0) {
    label = `${readCount}/${total}人已读`;
  }

  return {
    total,
    readCount,
    unreadCount,
    status,
    label,
    readMembers,
    unreadMembers
  };
}

export function applyReadReceiptToMembers(members, receipt) {
  const list = Array.isArray(members) ? members : [];
  if (!receipt || typeof receipt !== 'object') {
    return { members: list, matched: false, changed: false };
  }

  const memberId = String(receipt.member_id ?? receipt.memberId ?? '').trim();
  const role = String(receipt.role || 'customer').trim().toLowerCase() || 'customer';
  const name = String(receipt.name || '').trim();
  const incomingId = toSafeMsgId(receipt.last_read_msg_id ?? receipt.lastReadMsgId ?? 0);
  const incomingReadAt = String(receipt.read_at ?? receipt.readAt ?? '').trim();

  if (!memberId || isAiMember({ role })) {
    return { members: list, matched: false, changed: false };
  }

  const idx = list.findIndex((m) => m && String(m.memberId || '').trim() === memberId);
  if (idx >= 0) {
    const prev = list[idx];
    const prevId = toSafeMsgId(prev.lastReadMsgId ?? prev.last_read_msg_id ?? 0);
    if (incomingId < prevId) {
      return { members: list, matched: true, changed: false };
    }
    let nextReadAt = String(prev.readAt || '').trim();
    if (incomingId > prevId) {
      if (incomingReadAt) nextReadAt = incomingReadAt;
    } else if (incomingReadAt) {
      const prevTs = parseMemberTimestampMs(nextReadAt);
      const nextTs = parseMemberTimestampMs(incomingReadAt);
      if (!nextReadAt || (nextTs > 0 && nextTs > prevTs)) {
        nextReadAt = incomingReadAt;
      }
    }

    const nextName = name || prev.name || '成员';
    const changed =
      incomingId !== prevId || nextReadAt !== String(prev.readAt || '').trim() || nextName !== prev.name;
    if (!changed) {
      return { members: list, matched: true, changed: false };
    }

    const nextList = [...list];
    nextList[idx] = {
      ...prev,
      name: nextName,
      lastReadMsgId: incomingId,
      readAt: nextReadAt
    };
    return { members: nextList, matched: true, changed: true };
  }

  const added = {
    memberId,
    name: name || '客户',
    role,
    online: true,
    isSelf: false,
    joinedAt: '',
    lastSeenAt: incomingReadAt,
    lastReadMsgId: incomingId,
    readAt: incomingReadAt
  };
  return {
    members: [...list, added],
    matched: false,
    changed: true
  };
}

export function mergeRoomMembersReadCursors(prevMembers, nextMembers) {
  const nextList = Array.isArray(nextMembers) ? nextMembers : [];
  const prevList = Array.isArray(prevMembers) ? prevMembers : [];
  if (prevList.length === 0 || nextList.length === 0) {
    return nextList;
  }

  const prevById = new Map();
  for (const m of prevList) {
    const id = String(m?.memberId || '').trim();
    if (id) prevById.set(id, m);
  }

  return nextList.map((m) => {
    const id = String(m?.memberId || '').trim();
    const prev = id ? prevById.get(id) : null;
    if (!prev) return m;
    const prevId = toSafeMsgId(prev.lastReadMsgId ?? prev.last_read_msg_id ?? 0);
    const nextId = toSafeMsgId(m.lastReadMsgId ?? m.last_read_msg_id ?? 0);
    if (prevId > nextId) {
      return {
        ...m,
        lastReadMsgId: prevId,
        readAt: String(prev.readAt || m.readAt || '').trim()
      };
    }
    if (prevId === nextId && !String(m.readAt || '').trim() && String(prev.readAt || '').trim()) {
      return {
        ...m,
        readAt: String(prev.readAt).trim()
      };
    }
    return m;
  });
}

export function formatReadReceiptTime(rawTimestamp, nowMs = Date.now()) {
  return formatLastSeen(rawTimestamp, nowMs);
}
