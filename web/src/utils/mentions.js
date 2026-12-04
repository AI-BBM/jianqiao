import { isSystemSender } from './systemNotice.js';

export const DEFAULT_BOT_NAME = '项目助手';
export const OFFICIAL_STAFF_NAME = '小旭';
export const MAX_MENTION_QUERY_LEN = 24;

const URL_REGEX = /https?:\/\/[^\s<>"')\]]+/gi;
const EMAIL_REGEX = /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g;

export function isValidMentionPrefix(ch) {
  if (!ch) return true;
  if (/\s/.test(ch)) return true;
  if (/[A-Za-z0-9_.+%/\-@＠]/.test(ch)) return false;
  return true;
}

function isMentionBodyChar(ch) {
  return /[\u4e00-\u9fa5A-Za-z0-9_·-]/.test(ch);
}

/**
 * Matches web `getMentionPool()`:
 * 1. `room.bot_name || "项目助手"` (AI)
 * 2. `"小旭"` (官方)
 * 3. Deduplicated speakers from loaded room messages in reverse chronological order (excluding system notices)
 */
export function buildMentionPool(botName, messages = []) {
  const result = [];
  const seen = new Set();

  function add(rawName, role, senderRoleRaw) {
    const name = String(rawName || '').trim();
    if (!name || name.length > MAX_MENTION_QUERY_LEN) return;
    const key = name.toLowerCase();
    if (seen.has(key)) return;
    seen.add(key);
    result.push({ name, role, senderRoleRaw });
  }

  const effectiveBot = String(botName || '').trim() || DEFAULT_BOT_NAME;
  add(effectiveBot, 'AI', 'ai');
  add(OFFICIAL_STAFF_NAME, '官方', 'staff');

  if (Array.isArray(messages)) {
    for (let i = messages.length - 1; i >= 0; i--) {
      const msg = messages[i];
      if (!msg || isSystemSender(msg)) continue;
      const name = String(msg.sender_name || '').trim();
      if (!name) continue;
      const r = String(msg.sender_role || '').trim().toLowerCase();
      let role = '成员';
      let rawRole = r || 'user';
      if (r === 'ai' || r === 'assistant' || r === 'bot' || name.includes('助手')) {
        role = 'AI';
        rawRole = 'ai';
      } else if (r === 'staff' || r === 'admin' || name === OFFICIAL_STAFF_NAME) {
        role = '官方';
        rawRole = 'staff';
      }
      add(name, role, rawRole);
    }
  }
  return result;
}

export function findActiveMentionQuery(text, cursorPos) {
  const s = String(text || '');
  if (!s || cursorPos <= 0) return null;
  const end = Math.min(cursorPos, s.length);
  for (let i = end - 1; i >= 0; i--) {
    const ch = s[i];
    if (/\s/.test(ch)) return null;
    if (ch === '@' || ch === '＠') {
      if (i > 0 && !isValidMentionPrefix(s[i - 1])) {
        return null;
      }
      const query = s.slice(i + 1, end);
      if (query.length > MAX_MENTION_QUERY_LEN) return null;
      return { mentionStart: i, cursorPos: end, query };
    }
  }
  return null;
}

export function filterMentionCandidates(candidates, query) {
  if (!Array.isArray(candidates) || candidates.length === 0) return [];
  const q = String(query || '').trim().toLowerCase();
  if (!q) return [...candidates];
  const prefix = [];
  const sub = [];
  for (const c of candidates) {
    const lower = c.name.toLowerCase();
    if (lower.startsWith(q)) prefix.push(c);
    else if (lower.includes(q)) sub.push(c);
  }
  return [...prefix, ...sub];
}

export function applyMentionSelection(text, mentionStart, cursorPos, candidateName) {
  const src = String(text || '');
  const start = Math.max(0, Math.min(mentionStart, src.length));
  const end = Math.max(start, Math.min(cursorPos, src.length));
  const inserted = `@${String(candidateName || '').trim()} `;
  return {
    text: src.slice(0, start) + inserted + src.slice(end),
    cursorPos: start + inserted.length
  };
}

export function computeRawCodeExclusions(raw) {
  const s = String(raw || '');
  const ranges = [];
  let pos = 0;
  while (pos < s.length) {
    const lineStart = pos;
    let lineEnd = s.indexOf('\n', pos);
    if (lineEnd < 0) lineEnd = s.length;
    const trimmed = s.slice(lineStart, lineEnd).trimStart();
    const fenceChar = trimmed.startsWith('```') ? '`' : trimmed.startsWith('~~~') ? '~' : null;
    if (fenceChar) {
      let fenceLen = 0;
      while (fenceLen < trimmed.length && trimmed[fenceLen] === fenceChar) fenceLen++;
      let searchPos = lineEnd < s.length ? lineEnd + 1 : s.length;
      let blockEnd = s.length;
      while (searchPos < s.length) {
        let nextEnd = s.indexOf('\n', searchPos);
        if (nextEnd < 0) nextEnd = s.length;
        const nt = s.slice(searchPos, nextEnd).trim();
        if (nt.length >= fenceLen && [...nt].every((c) => c === fenceChar)) {
          blockEnd = nextEnd;
          searchPos = nextEnd < s.length ? nextEnd + 1 : s.length;
          break;
        }
        searchPos = nextEnd < s.length ? nextEnd + 1 : s.length;
      }
      ranges.push([lineStart, blockEnd]);
      pos = searchPos;
    } else {
      pos = lineEnd < s.length ? lineEnd + 1 : s.length;
    }
  }

  let i = 0;
  while (i < s.length) {
    if (ranges.some(([a, b]) => i >= a && i < b)) {
      i++;
      continue;
    }
    if (s[i] === '`') {
      let ticks = 0;
      while (i + ticks < s.length && s[i + ticks] === '`') ticks++;
      const delim = '`'.repeat(ticks);
      const closeIdx = s.indexOf(delim, i + ticks);
      if (closeIdx > i + ticks) {
        ranges.push([i, closeIdx + ticks]);
        i = closeIdx + ticks;
        continue;
      }
      i += ticks;
      continue;
    }
    i++;
  }
  return ranges;
}

export function findMentionRanges(text, knownNames = [], selfNames = [], excludedRanges = []) {
  const s = String(text || '');
  if (!s) return [];

  const allExclusions = [...excludedRanges];
  for (const m of s.matchAll(URL_REGEX)) {
    allExclusions.push([m.index, m.index + m[0].length]);
  }
  for (const m of s.matchAll(EMAIL_REGEX)) {
    allExclusions.push([m.index, m.index + m[0].length]);
  }

  const knownSet = new Set();
  const sortedKnown = [];
  for (const raw of [...(knownNames || []), ...(selfNames || [])]) {
    const clean = String(raw || '').trim();
    if (clean && clean.length <= MAX_MENTION_QUERY_LEN && !knownSet.has(clean.toLowerCase())) {
      knownSet.add(clean.toLowerCase());
      sortedKnown.push(clean);
    }
  }
  sortedKnown.sort((a, b) => b.length - a.length);

  const selfSet = new Set((selfNames || []).map((n) => String(n || '').trim().toLowerCase()).filter(Boolean));
  const insideAny = (idx) => allExclusions.some(([a, b]) => idx >= a && idx < b);
  const overlapsAny = (st, en) => allExclusions.some(([a, b]) => st < b && en > a);

  const out = [];
  let i = 0;
  while (i < s.length) {
    const ch = s[i];
    if ((ch === '@' || ch === '＠') && !insideAny(i)) {
      if (i > 0 && !isValidMentionPrefix(s[i - 1])) {
        i++;
        continue;
      }
      const after = i + 1;
      if (after >= s.length) {
        i++;
        continue;
      }
      let matchedName = null;
      let matchedEnd = -1;

      for (const known of sortedKnown) {
        const end = after + known.length;
        if (end <= s.length && s.slice(after, end).toLowerCase() === known.toLowerCase()) {
          if (end === s.length || !isMentionBodyChar(s[end])) {
            if (!overlapsAny(i, end)) {
              matchedName = s.slice(after, end);
              matchedEnd = end;
              break;
            }
          }
        }
      }

      if (!matchedName) {
        let j = after;
        while (j < s.length && j - after < MAX_MENTION_QUERY_LEN && isMentionBodyChar(s[j])) {
          j++;
        }
        if (j > after && !overlapsAny(i, j)) {
          const nextIsDomain = j < s.length && s[j] === '.' && j + 1 < s.length && /[A-Za-z]/.test(s[j + 1]);
          if (!nextIsDomain) {
            matchedName = s.slice(after, j);
            matchedEnd = j;
          }
        }
      }

      if (matchedName && matchedEnd > after) {
        out.push({
          start: i,
          end: matchedEnd,
          name: matchedName,
          isSelf: selfSet.has(matchedName.toLowerCase())
        });
        i = matchedEnd;
        continue;
      }
    }
    i++;
  }
  return out;
}

export function mentionsCurrentUser(content, selfNames = [], knownNames = []) {
  if (!content || !Array.isArray(selfNames) || selfNames.length === 0) return false;
  const exclusions = computeRawCodeExclusions(content);
  const ranges = findMentionRanges(content, knownNames, selfNames, exclusions);
  return ranges.some((r) => r.isSelf);
}
