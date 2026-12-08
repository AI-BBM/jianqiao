export const MAX_CHOICE_OPTIONS = 20;
export const DEFAULT_CHOICE_TITLE = '请选择';
export const DEFAULT_NONE_LABEL = '以上都不选';
export const CHOICE_STORAGE_KEY = 'jianqiao_choice_answers_v1';
export const MAX_STORED_CHOICE_RECORDS = 200;

const CHOICE_FENCE_RE =
  /(^|\n)([ \t]{0,3}```[ \t]*(?:jianqiao-choice|choice)[ \t]*\n([\s\S]*?)\n[ \t]{0,3}```[ \t]*)(?=\n|$)/gi;

export function indexToOptionId(index) {
  const n = Number(index);
  if (!Number.isInteger(n) || n < 0) return '1';
  if (n < 26) {
    return String.fromCharCode(65 + n);
  }
  return String(n + 1);
}

export function normalizeChoiceSpec(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  if (!Array.isArray(raw.options) || raw.options.length === 0) {
    return null;
  }

  const rawTitle = String(raw.title ?? raw.question ?? '').trim();
  const title = rawTitle || DEFAULT_CHOICE_TITLE;

  const rawMode = String(raw.mode ?? 'single').trim().toLowerCase();
  const mode = rawMode === 'multiple' || rawMode === 'multi' ? 'multiple' : 'single';

  // Default allow_none = true unless explicitly false
  const allowNone = raw.allow_none === false || raw.allowNone === false ? false : true;
  const noneLabel = String(raw.none_label ?? raw.noneLabel ?? '').trim() || DEFAULT_NONE_LABEL;

  const options = [];
  const usedIds = new Set();

  for (const item of raw.options) {
    if (options.length >= MAX_CHOICE_OPTIONS) break;
    let label = '';
    let desc = '';
    let explicitId = '';

    if (typeof item === 'string') {
      label = item.trim();
    } else if (item && typeof item === 'object' && !Array.isArray(item)) {
      label = String(item.label ?? item.text ?? item.title ?? '').trim();
      desc = String(item.desc ?? item.description ?? '').trim();
      explicitId = String(item.id ?? '').trim();
    }

    if (!label) continue;

    let id = explicitId;
    if (!id || usedIds.has(id)) {
      let autoIdx = options.length;
      id = indexToOptionId(autoIdx);
      while (usedIds.has(id)) {
        autoIdx++;
        id = indexToOptionId(autoIdx);
      }
    }
    usedIds.add(id);
    options.push({ id, label, desc });
  }

  if (options.length === 0) {
    return null;
  }

  // Note: custom/other input is intentionally NOT supported (typing in composer serves as "other")
  return {
    title,
    rawTitle,
    mode,
    allowNone,
    noneLabel,
    options
  };
}

export function parseChoiceJson(jsonText) {
  const s = String(jsonText || '').trim();
  if (!s) return null;
  try {
    const parsed = JSON.parse(s);
    return normalizeChoiceSpec(parsed);
  } catch {
    return null;
  }
}

const CHOICE_SEGMENTS_CACHE_MAX = 500;
const choiceSegmentsCache = new Map();

export function clearChoiceSegmentsCache() {
  choiceSegmentsCache.clear();
}

export function getChoiceSegmentsCacheSize() {
  return choiceSegmentsCache.size;
}

export function parseMessageChoiceSegments(rawContent) {
  const normalized = String(rawContent || '').replace(/\r\n?/g, '\n');
  if (!normalized.trim()) return [];

  if (choiceSegmentsCache.has(normalized)) {
    const cached = choiceSegmentsCache.get(normalized);
    choiceSegmentsCache.delete(normalized);
    choiceSegmentsCache.set(normalized, cached);
    return cached;
  }

  const segments = [];
  let cursor = 0;
  let blockIndex = 0;

  const pushMarkdown = (chunk) => {
    const cleaned = chunk.replace(/^\n+|\n+$/g, '');
    if (!cleaned.trim()) return;
    const prev = segments[segments.length - 1];
    if (prev && prev.type === 'markdown') {
      prev.content = `${prev.content}\n\n${cleaned}`;
    } else {
      segments.push({ type: 'markdown', content: cleaned });
    }
  };

  CHOICE_FENCE_RE.lastIndex = 0;
  let match;
  while ((match = CHOICE_FENCE_RE.exec(normalized)) !== null) {
    const leadingNewline = match[1] || '';
    const fullBlock = match[2] || '';
    const innerJson = match[3] || '';
    const blockStart = match.index + leadingNewline.length;
    const blockEnd = blockStart + fullBlock.length;

    const choice = parseChoiceJson(innerJson);
    if (!choice) {
      // Graceful fallback: keep raw block inside markdown stream
      continue;
    }

    const before = normalized.slice(cursor, blockStart);
    pushMarkdown(before);
    segments.push({
      type: 'choice',
      choice,
      blockIndex: blockIndex++
    });
    cursor = blockEnd;
  }

  const tail = normalized.slice(cursor);
  pushMarkdown(tail);

  const result = segments.length === 0 ? [{ type: 'markdown', content: normalized.trim() }] : segments;

  if (choiceSegmentsCache.size >= CHOICE_SEGMENTS_CACHE_MAX) {
    const oldestKey = choiceSegmentsCache.keys().next().value;
    if (oldestKey !== undefined) {
      choiceSegmentsCache.delete(oldestKey);
    }
  }
  choiceSegmentsCache.set(normalized, result);
  return result;
}

export function hasChoiceBlocks(rawContent) {
  const s = String(rawContent || '');
  if (!/```[ \t]*(?:jianqiao-choice|choice)\b/i.test(s)) return false;
  return parseMessageChoiceSegments(s).some((seg) => seg.type === 'choice');
}

export function replaceChoiceBlocksForPreview(rawContent) {
  const normalized = String(rawContent || '').replace(/\r\n?/g, '\n');
  if (!normalized) return '';
  CHOICE_FENCE_RE.lastIndex = 0;
  return normalized.replace(CHOICE_FENCE_RE, (full, leadingNewline, _block, innerJson) => {
    const choice = parseChoiceJson(innerJson);
    if (!choice) {
      return full;
    }
    const label = choice.rawTitle ? `[选择题] ${choice.rawTitle}` : '[选择题]';
    return `${leadingNewline || ''} ${label} `;
  });
}

export function createEmptyChoiceSelection() {
  return {
    selectedIds: [],
    selectedNone: false
  };
}

export function hasActiveChoiceSelection(selection) {
  if (!selection || typeof selection !== 'object') return false;
  if (selection.selectedNone) return true;
  return Array.isArray(selection.selectedIds) && selection.selectedIds.length > 0;
}

export function toggleChoiceOption(selection, optionId, mode = 'single') {
  const id = String(optionId || '').trim();
  if (!id) return selection ? { ...selection } : createEmptyChoiceSelection();

  const prevIds = Array.isArray(selection?.selectedIds) ? [...selection.selectedIds] : [];
  const prevNone = Boolean(selection?.selectedNone);

  if (mode === 'multiple') {
    const idx = prevIds.indexOf(id);
    if (idx >= 0) {
      prevIds.splice(idx, 1);
    } else {
      prevIds.push(id);
    }
    return {
      selectedIds: prevIds,
      selectedNone: false
    };
  }

  // Single-select: clicking currently selected option toggles it off; otherwise strictly mutually exclusive
  if (!prevNone && prevIds.length === 1 && prevIds[0] === id) {
    return createEmptyChoiceSelection();
  }
  return {
    selectedIds: [id],
    selectedNone: false
  };
}

export function toggleChoiceNone(selection, mode = 'single') {
  const prevNone = Boolean(selection?.selectedNone);
  if (prevNone) {
    return createEmptyChoiceSelection();
  }
  // Both single and multiple clear all regular options when "none" is chosen
  return {
    selectedIds: [],
    selectedNone: true
  };
}

function resolveOrderedSelectedOptions(choice, selectedIds) {
  if (!choice || !Array.isArray(choice.options) || !Array.isArray(selectedIds)) return [];
  const idSet = new Set(selectedIds.map((id) => String(id)));
  return choice.options.filter((opt) => idSet.has(opt.id));
}

export function formatChoiceReplyText(choice, selection, extraText = '') {
  if (!choice || !hasActiveChoiceSelection(selection)) return '';
  const title = String(choice.title || '').trim();
  const header = title ? `> [选择题] ${title}\n\n` : '';
  const note = String(extraText || '').trim();
  const noteSuffix = note ? `\n补充说明：${note}` : '';

  if (selection.selectedNone) {
    const noneLabel = String(choice.noneLabel || DEFAULT_NONE_LABEL).trim() || DEFAULT_NONE_LABEL;
    return `${header}已选择：${noneLabel}${noteSuffix}`;
  }

  const ordered = resolveOrderedSelectedOptions(choice, selection.selectedIds);
  if (ordered.length === 0) return '';

  if (choice.mode === 'multiple') {
    const lines = ordered.map((opt) => `- ${opt.id}. ${opt.label}`).join('\n');
    return `${header}已选择（多选）：\n${lines}${noteSuffix}`;
  }

  const first = ordered[0];
  return `${header}已选择：${first.id}. ${first.label}${noteSuffix}`;
}

export function formatChoiceDraftBanner(draft) {
  if (!draft || !draft.choice || !hasActiveChoiceSelection(draft.selection)) return '';
  const { choice, selection } = draft;
  const title = String(choice.title || DEFAULT_CHOICE_TITLE).trim();

  if (selection.selectedNone) {
    const noneLabel = String(choice.noneLabel || DEFAULT_NONE_LABEL).trim() || DEFAULT_NONE_LABEL;
    return `已选 [选择题] ${title}：${noneLabel}`;
  }

  const ordered = resolveOrderedSelectedOptions(choice, selection.selectedIds);
  if (ordered.length === 0) return '';

  if (choice.mode === 'multiple') {
    const idsText = ordered.map((opt) => opt.id).join('、');
    return `已选 [选择题] ${title}：${idsText}（已选 ${ordered.length} 项）`;
  }

  const first = ordered[0];
  return `已选 [选择题] ${title}：${first.id}. ${first.label}`;
}

function matchOptionFromText(rawItem, options) {
  const s = String(rawItem || '').trim();
  if (!s || !Array.isArray(options)) return null;

  // Try "<id>. <label>" or "<id>、<label>" or "<id> <label>"
  const dotMatch = s.match(/^([^\s.、:：]+)\s*[.、:：]\s*(.+)$/);
  if (dotMatch) {
    const idCand = dotMatch[1].trim();
    const labelCand = dotMatch[2].trim();
    const byId = options.find((opt) => opt.id === idCand);
    if (byId) return byId;
    const byLabel = options.find((opt) => opt.label === labelCand);
    if (byLabel) return byLabel;
  }

  const exactByLabel = options.find((opt) => opt.label === s);
  if (exactByLabel) return exactByLabel;
  const exactById = options.find((opt) => opt.id === s);
  if (exactById) return exactById;
  return null;
}

export function parseChoiceReplyContent(content, choice, { requireTitleMatch = false } = {}) {
  const text = String(content || '').replace(/\r\n?/g, '\n').trim();
  if (!text || !choice || !Array.isArray(choice.options)) return null;

  const titleMatch = text.match(/^>\s*\[选择题\]\s*([^\n]+)/);
  if (requireTitleMatch) {
    if (!titleMatch) return null;
    if (titleMatch[1].trim() !== String(choice.title || '').trim()) {
      return null;
    }
  } else if (titleMatch && choice.rawTitle && titleMatch[1].trim() !== choice.rawTitle) {
    // If reply explicitly names a different choice title, don't cross-match
    return null;
  }

  // Multi-select format
  const multiIdx = text.search(/(?:^|\n)已选择（多选）[：:]\s*(?:\n|$)/);
  if (multiIdx >= 0) {
    const afterHeader = text.slice(multiIdx).replace(/^(?:\n)?已选择（多选）[：:]\s*\n?/, '');
    const lines = afterHeader.split('\n');
    const matchedIds = [];
    for (const line of lines) {
      const trimmed = line.trim();
      if (!trimmed) continue;
      if (/^补充说明[：:]/.test(trimmed)) break;
      if (!trimmed.startsWith('- ')) break;
      const opt = matchOptionFromText(trimmed.slice(2), choice.options);
      if (opt && !matchedIds.includes(opt.id)) {
        matchedIds.push(opt.id);
      }
    }
    if (matchedIds.length > 0) {
      return { selectedIds: matchedIds, selectedNone: false };
    }
  }

  // Single-select or "none" format
  const singleMatch = text.match(/(?:^|\n)已选择[：:]\s*([^\n]+)/);
  if (singleMatch) {
    const picked = singleMatch[1].trim();
    const noneLabel = String(choice.noneLabel || DEFAULT_NONE_LABEL).trim();
    if (picked === noneLabel || picked === DEFAULT_NONE_LABEL) {
      return { selectedIds: [], selectedNone: true };
    }
    const opt = matchOptionFromText(picked, choice.options);
    if (opt) {
      return { selectedIds: [opt.id], selectedNone: false };
    }
  }

  return null;
}

export function inferChoiceAnswerFromMessages(messages, sourceMsgId, choice, { blockCount = 1 } = {}) {
  const targetId = Number(sourceMsgId || 0);
  if (!targetId || !Array.isArray(messages) || !choice) return null;

  let latest = null;
  for (const msg of messages) {
    if (!msg || Number(msg.id || 0) === targetId) continue;
    const replyId = Number(msg.reply_to_id || 0);
    const referId = Number(msg.refer_msg_id || 0);
    if (replyId !== targetId && referId !== targetId) continue;

    const parsed = parseChoiceReplyContent(msg.content, choice, {
      requireTitleMatch: blockCount > 1
    });
    if (parsed) {
      latest = {
        ...parsed,
        replyMsgId: Number(msg.id || 0)
      };
    }
  }
  return latest;
}

export function buildChoiceStorageKey(roomToken, msgId, blockIndex = 0) {
  const tok = String(roomToken || '').trim();
  const id = String(msgId || '').trim();
  const idx = Number.isInteger(Number(blockIndex)) ? Number(blockIndex) : 0;
  if (!tok || !id) return '';
  return `${tok}:${id}:${idx}`;
}

function readChoiceStoreMap(storage) {
  if (!storage || typeof storage.getItem !== 'function') return {};
  try {
    const raw = storage.getItem(CHOICE_STORAGE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

export function saveStoredChoiceAnswer(storage, key, selection, nowMs = Date.now()) {
  if (!storage || typeof storage.setItem !== 'function' || !key || !hasActiveChoiceSelection(selection)) {
    return;
  }
  try {
    const map = readChoiceStoreMap(storage);
    map[key] = {
      selectedIds: Array.isArray(selection.selectedIds) ? [...selection.selectedIds] : [],
      selectedNone: Boolean(selection.selectedNone),
      updatedAt: Number(nowMs) || Date.now()
    };

    const keys = Object.keys(map);
    if (keys.length > MAX_STORED_CHOICE_RECORDS) {
      keys.sort((a, b) => Number(map[a]?.updatedAt || 0) - Number(map[b]?.updatedAt || 0));
      const dropCount = keys.length - MAX_STORED_CHOICE_RECORDS;
      for (let i = 0; i < dropCount; i++) {
        delete map[keys[i]];
      }
    }

    storage.setItem(CHOICE_STORAGE_KEY, JSON.stringify(map));
  } catch {
    // Ignore storage quota/privacy mode errors
  }
}

export function loadStoredChoiceAnswer(storage, key, choice) {
  if (!storage || !key || !choice || !Array.isArray(choice.options)) return null;
  const map = readChoiceStoreMap(storage);
  const record = map[key];
  if (!record || typeof record !== 'object') return null;

  if (record.selectedNone) {
    return choice.allowNone ? { selectedIds: [], selectedNone: true } : null;
  }

  const validIdSet = new Set(choice.options.map((opt) => opt.id));
  const filteredIds = Array.isArray(record.selectedIds)
    ? record.selectedIds.filter((id) => validIdSet.has(String(id))).map((id) => String(id))
    : [];
  if (filteredIds.length === 0) return null;

  return {
    selectedIds: choice.mode === 'multiple' ? filteredIds : [filteredIds[0]],
    selectedNone: false
  };
}
