export const CLIENT_TYPE_HEADER = 'X-Jianqiao-Client';

export const CLIENT_TYPE_ORDER = Object.freeze(['desktop', 'android', 'web_pc', 'web_mobile']);

export const CLIENT_TYPE_LABELS = Object.freeze({
  desktop: 'PC EXE',
  android: '安卓端',
  web_pc: 'PC 网页',
  web_mobile: '手机网页'
});

const VALID_CLIENT_TYPE_SET = new Set(CLIENT_TYPE_ORDER);
const DESKTOP_UA_RE = /JianqiaoDesktop|\bElectron\b/i;
const MOBILE_UA_RE = /Android|iPhone|iPad|iPod|Mobile|MicroMessenger|HarmonyOS|Windows Phone/i;

export function normalizeClientType(raw) {
  const val = String(raw || '').trim().toLowerCase();
  return VALID_CLIENT_TYPE_SET.has(val) ? val : '';
}

export function normalizeClientTypes(rawList) {
  if (!Array.isArray(rawList) || rawList.length === 0) return [];
  const present = new Set();
  for (const item of rawList) {
    const norm = normalizeClientType(item);
    if (norm) present.add(norm);
  }
  return CLIENT_TYPE_ORDER.filter((type) => present.has(type));
}

export function detectClientType(options = {}) {
  const win = typeof window !== 'undefined' ? window : null;
  const hasDesktopBridge =
    options.hasDesktopBridge !== undefined
      ? Boolean(options.hasDesktopBridge)
      : Boolean(win?.jianqiaoDesktop);
  const ua =
    options.userAgent !== undefined
      ? String(options.userAgent || '')
      : String(win?.navigator?.userAgent || (typeof navigator !== 'undefined' ? navigator.userAgent : '') || '');

  if (hasDesktopBridge || DESKTOP_UA_RE.test(ua)) {
    return 'desktop';
  }
  if (MOBILE_UA_RE.test(ua)) {
    return 'web_mobile';
  }
  return 'web_pc';
}

export function appendClientTypeQuery(url, clientType = detectClientType()) {
  const baseUrl = String(url || '');
  const norm = normalizeClientType(clientType);
  if (!baseUrl || !norm) return baseUrl;
  const [pathPart, queryPart = ''] = baseUrl.split('?');
  const params = new URLSearchParams(queryPart);
  params.set('client', norm);
  return `${pathPart}?${params.toString()}`;
}

export function getMemberClientTypeBadges(member, { isAdmin = false } = {}) {
  if (!isAdmin || !member || typeof member !== 'object' || isAiMember(member)) {
    return [];
  }
  let types = [];
  if (member.online) {
    types = normalizeClientTypes(member.onlineClientTypes ?? member.online_client_types);
    if (types.length === 0) {
      const fallback = normalizeClientType(member.lastClientType ?? member.last_client_type);
      if (fallback) types = [fallback];
    }
  } else {
    const last = normalizeClientType(member.lastClientType ?? member.last_client_type);
    if (last) types = [last];
  }
  return types.map((type) => ({
    type,
    label: CLIENT_TYPE_LABELS[type]
  }));
}

export function isAiMember(member) {
  if (!member || typeof member !== 'object') return false;
  const role = String(member.role || '').trim().toLowerCase();
  return role === 'ai' || role === 'assistant' || role === 'bot';
}

export function isOfficialMember(member) {
  if (!member || typeof member !== 'object') return false;
  const role = String(member.role || '').trim().toLowerCase();
  return role === 'staff' || role === 'admin';
}

export function formatRoomTitleWithCount(title, totalCount) {
  const base = String(title || '').trim() || '舰桥';
  const count = Number(totalCount);
  if (Number.isFinite(count) && count > 0) {
    return `${base} (${Math.floor(count)})`;
  }
  return base;
}

function toSafeCount(val) {
  const n = Number(val);
  if (!Number.isFinite(n) || n <= 0) return 0;
  return Math.floor(n);
}

export function extractRoomMemberCounts(source) {
  if (!source || typeof source !== 'object') {
    return { memberCount: 0, onlineCount: 0, offlineCount: 0 };
  }
  const nested = source.room && typeof source.room === 'object' ? source.room : null;
  const memberCount = toSafeCount(
    nested?.member_count ??
      nested?.total_count ??
      source.member_count ??
      source.total_count ??
      0
  );
  const onlineCount = toSafeCount(nested?.online_count ?? source.online_count ?? 0);
  const rawOffline = nested?.offline_count ?? source.offline_count;
  const offlineCount =
    rawOffline !== undefined && rawOffline !== null
      ? toSafeCount(rawOffline)
      : Math.max(0, memberCount - onlineCount);
  return { memberCount, onlineCount, offlineCount };
}

export function parseMemberTimestampMs(raw) {
  if (raw === null || raw === undefined) return 0;
  if (typeof raw === 'number' && Number.isFinite(raw)) {
    return raw > 1e12 ? raw : raw * 1000;
  }
  const str = String(raw).trim();
  if (!str) return 0;
  const parsed = Date.parse(str);
  if (Number.isFinite(parsed)) return parsed;
  const normalized = str.replace(' ', 'T');
  const retry = Date.parse(normalized);
  return Number.isFinite(retry) ? retry : 0;
}

export function normalizeSingleMember(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const memberId = String(raw.member_id ?? raw.memberId ?? raw.id ?? '').trim();
  const name = String(raw.name ?? raw.nickname ?? raw.display_name ?? '').trim();
  const role = String(raw.role || 'customer').trim().toLowerCase() || 'customer';
  if (!memberId && !name) return null;
  return {
    memberId: memberId || `${role}:${name}`,
    name: name || '成员',
    role,
    online: Boolean(raw.online),
    isSelf: Boolean(raw.is_self ?? raw.isSelf),
    joinedAt: String(raw.joined_at ?? raw.joinedAt ?? '').trim(),
    lastSeenAt: String(raw.last_seen_at ?? raw.lastSeenAt ?? '').trim(),
    lastReadMsgId: toSafeCount(raw.last_read_msg_id ?? raw.lastReadMsgId ?? 0),
    readAt: String(raw.read_at ?? raw.readAt ?? '').trim(),
    onlineClientTypes: normalizeClientTypes(raw.online_client_types ?? raw.onlineClientTypes),
    lastClientType: normalizeClientType(raw.last_client_type ?? raw.lastClientType)
  };
}

export function normalizeRoomMembersPayload(raw) {
  if (!raw || typeof raw !== 'object') {
    return {
      ok: false,
      roomToken: '',
      totalCount: 0,
      onlineCount: 0,
      offlineCount: 0,
      members: [],
      assistant: null
    };
  }

  const rawList = Array.isArray(raw.members) ? raw.members : [];
  const members = [];
  const seenIds = new Set();
  for (const item of rawList) {
    const norm = normalizeSingleMember(item);
    if (!norm || isAiMember(norm)) continue;
    if (seenIds.has(norm.memberId)) continue;
    seenIds.add(norm.memberId);
    members.push(norm);
  }

  let assistant = null;
  if (raw.assistant && typeof raw.assistant === 'object') {
    const a = raw.assistant;
    assistant = {
      memberId: String(a.member_id ?? a.memberId ?? 'ai:assistant').trim() || 'ai:assistant',
      name: String(a.name || '项目助手').trim() || '项目助手',
      role: String(a.role || 'ai').trim().toLowerCase() || 'ai',
      online: a.online !== false,
      lastReadMsgId: toSafeCount(a.last_read_msg_id ?? a.lastReadMsgId ?? 0),
      readAt: String(a.read_at ?? a.readAt ?? '').trim()
    };
  }

  const derivedTotal = members.length;
  const derivedOnline = members.filter((m) => m.online).length;
  const hasExplicitTotal = raw.total_count !== undefined && raw.total_count !== null;
  const hasExplicitOnline = raw.online_count !== undefined && raw.online_count !== null;
  const hasExplicitOffline = raw.offline_count !== undefined && raw.offline_count !== null;

  const totalCount = hasExplicitTotal ? toSafeCount(raw.total_count) : derivedTotal;
  const onlineCount = hasExplicitOnline ? toSafeCount(raw.online_count) : derivedOnline;
  const offlineCount = hasExplicitOffline
    ? toSafeCount(raw.offline_count)
    : Math.max(0, totalCount - onlineCount);

  return {
    ok: raw.ok !== false,
    roomToken: String(raw.room_token ?? raw.roomToken ?? '').trim(),
    totalCount,
    onlineCount,
    offlineCount,
    members,
    assistant
  };
}

export function groupAndSortMembers(members) {
  const list = Array.isArray(members) ? members : [];
  const onlineMembers = [];
  const offlineMembers = [];

  for (const m of list) {
    if (!m || typeof m !== 'object' || isAiMember(m)) continue;
    if (m.online) {
      onlineMembers.push(m);
    } else {
      offlineMembers.push(m);
    }
  }

  onlineMembers.sort((a, b) => {
    const staffDiff = (isOfficialMember(b) ? 1 : 0) - (isOfficialMember(a) ? 1 : 0);
    if (staffDiff !== 0) return staffDiff;
    const selfDiff = (b.isSelf ? 1 : 0) - (a.isSelf ? 1 : 0);
    if (selfDiff !== 0) return selfDiff;
    return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN');
  });

  offlineMembers.sort((a, b) => {
    const tsDiff = parseMemberTimestampMs(b.lastSeenAt) - parseMemberTimestampMs(a.lastSeenAt);
    if (tsDiff !== 0) return tsDiff;
    const staffDiff = (isOfficialMember(b) ? 1 : 0) - (isOfficialMember(a) ? 1 : 0);
    if (staffDiff !== 0) return staffDiff;
    return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN');
  });

  return { onlineMembers, offlineMembers };
}

function pad2(n) {
  return String(n).padStart(2, '0');
}

export function formatLastSeen(rawTimestamp, nowMs = Date.now()) {
  const ts = parseMemberTimestampMs(rawTimestamp);
  if (!ts) return '';

  const diffMs = Math.max(0, nowMs - ts);
  const diffSec = Math.floor(diffMs / 1000);
  if (diffSec < 60) {
    return '刚刚';
  }
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) {
    return `${diffMin}分钟前`;
  }

  const target = new Date(ts);
  const now = new Date(nowMs);
  const hm = `${pad2(target.getHours())}:${pad2(target.getMinutes())}`;

  const sameYear = target.getFullYear() === now.getFullYear();
  const sameDay =
    sameYear && target.getMonth() === now.getMonth() && target.getDate() === now.getDate();
  if (sameDay) {
    return `今天 ${hm}`;
  }

  const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1);
  const isYesterday =
    target.getFullYear() === yesterday.getFullYear() &&
    target.getMonth() === yesterday.getMonth() &&
    target.getDate() === yesterday.getDate();
  if (isYesterday) {
    return `昨天 ${hm}`;
  }

  return `${pad2(target.getMonth() + 1)}-${pad2(target.getDate())} ${hm}`;
}
