export const COLOR_AI_ACCENT = '#059669';
export const COLOR_OFFICIAL_ACCENT = '#D97706';

export const MEMBER_PALETTE = [
  '#2563EB', // Royal Blue
  '#4F46E5', // Indigo
  '#0284C7', // Sky Blue
  '#7C3AED', // Violet
  '#0D7A6F', // Deep Teal
  '#4B586E', // Slate
  '#E11D48'  // Rose
];

export const ROOM_PALETTE = [
  '#2563EB',
  '#00B551',
  '#0D7A6F',
  '#4B586E',
  '#D97706',
  '#4F46E5'
];

export function hashColorIndex(seed, paletteSize) {
  if (!paletteSize || paletteSize <= 0) return 0;
  const s = String(seed || '');
  let h = 0;
  for (let i = 0; i < s.length; i++) {
    h = (Math.imul(h, 31) + s.charCodeAt(i)) | 0;
  }
  return Math.abs(h) % paletteSize;
}

export function extractAvatarText(rawTitle, fallback = '聊') {
  const s = String(rawTitle || '').trim();
  if (!s) return fallback;
  const first = s[0];
  if (/[A-Za-z0-9]/.test(first)) {
    const latin = s.replace(/[^A-Za-z0-9]/g, '').slice(0, 2).toUpperCase();
    if (latin) return latin;
  }
  const chars = Array.from(s.replace(/\s+/g, ''));
  return chars.slice(0, 2).join('') || fallback;
}

export function resolveSenderAvatar(senderName, senderRole, isMine = false) {
  const name = String(senderName || '').trim();
  const role = String(senderRole || '').trim().toLowerCase();

  if (role === 'ai' || role === 'assistant' || role === 'bot' || name.includes('助手')) {
    const label =
      !name || name === '项目助手' || name.toLowerCase() === 'ai' || name === 'AI助手'
        ? 'AI'
        : extractAvatarText(name, 'AI');
    return { label, color: COLOR_AI_ACCENT, roleKind: 'ai' };
  }
  if (role === 'staff' || role === 'admin' || name === '小旭') {
    return {
      label: extractAvatarText(name || '小旭', '官方'),
      color: COLOR_OFFICIAL_ACCENT,
      roleKind: 'official'
    };
  }
  const display = name || (isMine ? '我' : '成员');
  const seed = name || (isMine ? 'self_user' : 'peer_member');
  return {
    label: extractAvatarText(display, isMine ? '我' : '成'),
    color: MEMBER_PALETTE[hashColorIndex(seed, MEMBER_PALETTE.length)],
    roleKind: 'member'
  };
}

export function resolveRoomAvatar(room) {
  const title = String(room?.name || room?.customer_name || room?.customer_phone || room?.token || '').trim();
  const seed = String(room?.token || title || 'room');
  return {
    label: extractAvatarText(title, '聊'),
    color: ROOM_PALETTE[hashColorIndex(seed, ROOM_PALETTE.length)]
  };
}
