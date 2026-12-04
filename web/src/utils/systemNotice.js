export const COLLAPSED_MAX_LINES = 3;
export const SYSTEM_NOTICE_SENDER_NAME = '系统通知';
export const EXPAND_LABEL = '展开全文 ▾';
export const COLLAPSE_LABEL = '收起 ▴';

const ESTIMATED_CHARS_PER_LINE = 32;

export function isSystemNotice(msg) {
  if (!msg) return false;
  const role = String(msg.sender_role || '').trim().toLowerCase();
  const type = String(msg.msg_type || '').trim().toLowerCase();
  return role === 'system' || type === 'system';
}

export function isSystemSender(msg) {
  if (isSystemNotice(msg)) return true;
  const name = String(msg?.sender_name || '').trim();
  return name === SYSTEM_NOTICE_SENDER_NAME;
}

export function getSystemNoticeKey(msg, fallbackIndex = 0) {
  if (msg && msg.id > 0) {
    return `id:${msg.id}`;
  }
  return `idx:${fallbackIndex}:${msg?.created_at || ''}`;
}

function estimateVisualUnits(line) {
  let units = 0;
  for (const ch of line) {
    units += ch.codePointAt(0) < 128 ? 1 : 2;
  }
  return Math.ceil(units / 2);
}

export function needsSystemNoticeCollapse(rawContent, maxLines = COLLAPSED_MAX_LINES) {
  const text = String(rawContent || '').replace(/\r\n?/g, '\n').trim();
  if (!text || maxLines <= 0) return false;
  const lines = text.split('\n');
  if (lines.length > maxLines) return true;

  let estimated = 0;
  for (const line of lines) {
    const cleaned = line
      .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
      .replace(/[*_`~#>-]/g, '')
      .trim();
    if (!cleaned) {
      estimated += 1;
    } else {
      estimated += Math.max(1, Math.ceil(estimateVisualUnits(cleaned) / ESTIMATED_CHARS_PER_LINE));
    }
    if (estimated > maxLines) return true;
  }
  return false;
}
