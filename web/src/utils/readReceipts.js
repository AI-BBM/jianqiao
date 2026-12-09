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

export function isCustomerSenderMessage(message) {
  if (!message || typeof message !== 'object') return false;
  if (isSystemNotice(message)) return false;
  const role = String(message.sender_role ?? message.senderRole ?? '').trim().toLowerCase();
  return role === 'customer' || role === 'user';
}

export function isOfficialSenderMessage(message) {
  if (!message || typeof message !== 'object') return false;
  if (isSystemNotice(message)) return false;
  const role = String(message.sender_role ?? message.senderRole ?? '').trim().toLowerCase();
  return role === 'staff' || role === 'admin';
}

export function isAiSenderMessage(message) {
  if (!message || typeof message !== 'object') return false;
  if (isSystemNotice(message)) return false;
  const role = String(message.sender_role ?? message.senderRole ?? '').trim().toLowerCase();
  return role === 'ai' || role === 'assistant' || role === 'bot';
}

export function isAdminOnlyMessage(message) {
  if (!message || typeof message !== 'object') return false;
  return String(message.visibility || '').trim().toLowerCase() === 'admin_only';
}

export function isOfficialOrAiMessage(message) {
  return isOfficialSenderMessage(message) || isAiSenderMessage(message);
}

export function extractCustomerMembers(members) {
  if (!Array.isArray(members)) return [];
  return members.filter((m) => isCustomerMember(m));
}

function normalizeAssistantTarget(assistant) {
  if (!assistant || typeof assistant !== 'object') return null;
  return {
    memberId: String(assistant.memberId ?? assistant.member_id ?? 'ai:assistant').trim() || 'ai:assistant',
    name: String(assistant.name || '项目助手').trim() || '项目助手',
    role: String(assistant.role || 'ai').trim().toLowerCase() || 'ai',
    online: assistant.online !== false,
    lastReadMsgId: toSafeMsgId(assistant.lastReadMsgId ?? assistant.last_read_msg_id ?? 0),
    readAt: String(assistant.readAt ?? assistant.read_at ?? '').trim()
  };
}

function buildAssistantStatus(msgId, assistant) {
  const target = normalizeAssistantTarget(assistant);
  if (!target || msgId <= 0) return null;
  const isRead = target.lastReadMsgId >= msgId;
  return {
    assistant: target,
    isRead,
    readAt: target.readAt
  };
}

export function shouldShowMessageReadStatus({ isAdmin, message, members, customerMembers, assistant } = {}) {
  if (!isAdmin) return false;
  if (!message || typeof message !== 'object') return false;
  if (message.localUpload) return false;
  const msgId = toSafeMsgId(message.id);
  if (msgId <= 0) return false;
  if (isSystemNotice(message)) return false;

  const customers = Array.isArray(customerMembers)
    ? customerMembers.filter((m) => isCustomerMember(m))
    : extractCustomerMembers(members);
  const hasAssistant = Boolean(normalizeAssistantTarget(assistant));

  if (isAdminOnlyMessage(message)) {
    // External customers cannot see admin_only messages: never count customer unread
    if (isOfficialSenderMessage(message)) {
      return hasAssistant;
    }
    if (isAiSenderMessage(message)) {
      return false;
    }
    return hasAssistant;
  }

  if (isCustomerSenderMessage(message)) {
    return hasAssistant;
  }
  if (isOfficialSenderMessage(message)) {
    return customers.length > 0 || hasAssistant;
  }
  if (isAiSenderMessage(message)) {
    return customers.length > 0;
  }
  return false;
}

export function computeMessageReadSummary(message, members, assistant = null) {
  const msgId = toSafeMsgId(message?.id);
  const empty = {
    mode: 'customers',
    total: 0,
    readCount: 0,
    unreadCount: 0,
    status: 'unread',
    label: '',
    readMembers: [],
    unreadMembers: [],
    assistantStatus: null
  };
  if (msgId <= 0 || !message || typeof message !== 'object' || isSystemNotice(message)) {
    return empty;
  }

  const customers = extractCustomerMembers(members);
  const assistantStatus = buildAssistantStatus(msgId, assistant);

  const buildAssistantOnlySummary = () => {
    if (!assistantStatus) return empty;
    const isRead = assistantStatus.isRead;
    return {
      mode: 'assistant',
      total: 1,
      readCount: isRead ? 1 : 0,
      unreadCount: isRead ? 0 : 1,
      status: isRead ? 'all' : 'unread',
      label: isRead ? '助手已读' : '助手未读',
      readMembers: isRead ? [assistantStatus.assistant] : [],
      unreadMembers: isRead ? [] : [assistantStatus.assistant],
      assistantStatus
    };
  };

  // Stealth (admin_only) messages are invisible to external customers:
  // admin stealth messages track assistant read only; AI stealth replies hide read status
  if (isAdminOnlyMessage(message)) {
    if (isAiSenderMessage(message)) {
      return empty;
    }
    return buildAssistantOnlySummary();
  }

  // Plan C:
  // 1) Customer message -> show assistant read/unread
  if (isCustomerSenderMessage(message)) {
    return buildAssistantOnlySummary();
  }

  // 2) Official/Admin message -> customer progress when customers exist (+ assistantStatus for modal);
  //    assistant read/unread in internal-only rooms without customers
  if (isOfficialSenderMessage(message)) {
    if (customers.length === 0) {
      return buildAssistantOnlySummary();
    }
  } else if (isAiSenderMessage(message)) {
    // 3) AI message -> customer progress only when customers exist
    if (customers.length === 0) {
      return empty;
    }
  } else {
    return empty;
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
    mode: 'customers',
    total,
    readCount,
    unreadCount,
    status,
    label,
    readMembers,
    unreadMembers,
    assistantStatus: isOfficialSenderMessage(message) ? assistantStatus : null
  };
}

export function applyReadReceiptToAssistant(assistant, receipt) {
  if (!receipt || typeof receipt !== 'object') {
    return { assistant: assistant || null, matched: false, changed: false };
  }
  const memberId = String(receipt.member_id ?? receipt.memberId ?? '').trim();
  const role = String(receipt.role || '').trim().toLowerCase();
  if (!isAiMember({ role }) && memberId !== 'ai:assistant') {
    return { assistant: assistant || null, matched: false, changed: false };
  }

  const incomingId = toSafeMsgId(receipt.last_read_msg_id ?? receipt.lastReadMsgId ?? 0);
  const incomingReadAt = String(receipt.read_at ?? receipt.readAt ?? '').trim();
  const incomingName = String(receipt.name || '').trim();

  const prev = normalizeAssistantTarget(assistant);
  if (!prev) {
    return {
      assistant: {
        memberId: memberId || 'ai:assistant',
        name: incomingName || '项目助手',
        role: role || 'ai',
        online: true,
        lastReadMsgId: incomingId,
        readAt: incomingReadAt
      },
      matched: false,
      changed: true
    };
  }

  const prevId = prev.lastReadMsgId;
  if (incomingId < prevId) {
    return { assistant: prev, matched: true, changed: false };
  }

  let nextReadAt = prev.readAt;
  if (incomingId > prevId) {
    if (incomingReadAt) nextReadAt = incomingReadAt;
  } else if (incomingReadAt) {
    const prevTs = parseMemberTimestampMs(nextReadAt);
    const nextTs = parseMemberTimestampMs(incomingReadAt);
    if (!nextReadAt || (nextTs > 0 && nextTs > prevTs)) {
      nextReadAt = incomingReadAt;
    }
  }

  const nextName = incomingName || prev.name || '项目助手';
  const changed = incomingId !== prevId || nextReadAt !== prev.readAt || nextName !== prev.name;
  if (!changed) {
    return { assistant: prev, matched: true, changed: false };
  }

  return {
    assistant: {
      ...prev,
      name: nextName,
      lastReadMsgId: incomingId,
      readAt: nextReadAt
    },
    matched: true,
    changed: true
  };
}

export function mergeAssistantReadCursor(prevAssistant, nextAssistant) {
  const next = normalizeAssistantTarget(nextAssistant);
  const prev = normalizeAssistantTarget(prevAssistant);
  if (!next) return null;
  if (!prev) return next;

  if (prev.lastReadMsgId > next.lastReadMsgId) {
    return {
      ...next,
      lastReadMsgId: prev.lastReadMsgId,
      readAt: prev.readAt || next.readAt
    };
  }
  if (prev.lastReadMsgId === next.lastReadMsgId && !next.readAt && prev.readAt) {
    return {
      ...next,
      readAt: prev.readAt
    };
  }
  return next;
}

export function applyReadReceiptToRoomMembersData(roomData, receipt) {
  if (!roomData || typeof roomData !== 'object' || !receipt || typeof receipt !== 'object') {
    return { data: roomData || null, matched: false, changed: false };
  }
  const role = String(receipt.role || '').trim().toLowerCase();
  const memberId = String(receipt.member_id ?? receipt.memberId ?? '').trim();
  if (isAiMember({ role }) || memberId === 'ai:assistant') {
    const applied = applyReadReceiptToAssistant(roomData.assistant, receipt);
    if (!applied.changed) {
      return { data: roomData, matched: applied.matched, changed: false };
    }
    return {
      data: {
        ...roomData,
        assistant: applied.assistant
      },
      matched: applied.matched,
      changed: true
    };
  }

  const applied = applyReadReceiptToMembers(roomData.members, receipt);
  if (!applied.changed) {
    return { data: roomData, matched: applied.matched, changed: false };
  }
  return {
    data: {
      ...roomData,
      members: applied.members,
      totalCount: Math.max(Number(roomData.totalCount || 0), applied.members.length)
    },
    matched: applied.matched,
    changed: true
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
