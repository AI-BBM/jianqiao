import MarkdownIt from 'markdown-it';
import { replaceChoiceBlocksForPreview } from './choice.js';
import { findMentionRanges } from './mentions.js';

const SAFE_LINK_PROTOCOLS = /^(https?:|mailto:|tel:|\/)/i;

function escapeHtml(raw) {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function createSafeMarkdownEngine() {
  const md = new MarkdownIt({
    html: false,
    xhtmlOut: false,
    breaks: true,
    linkify: true,
    typographer: false
  });

  // Strict URL protocol whitelist: blocks javascript:, vbscript:, data:, file:
  md.validateLink = (url) => {
    const trimmed = String(url || '').trim();
    if (!trimmed) return false;
    // Strip control chars that might obfuscate schemes
    const cleaned = trimmed.replace(/[\u0000-\u001F\u007F\s]+/g, '');
    return SAFE_LINK_PROTOCOLS.test(cleaned);
  };

  const defaultLinkOpen =
    md.renderer.rules.link_open ||
    ((tokens, idx, options, env, self) => self.renderToken(tokens, idx, options));

  md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
    const token = tokens[idx];
    token.attrSet('target', '_blank');
    token.attrSet('rel', 'noopener noreferrer');
    return defaultLinkOpen(tokens, idx, options, env, self);
  };

  // Token-level @ mention highlighting: ONLY processes plain text tokens outside links/code
  md.core.ruler.after('inline', 'jianqiao_mentions', (state) => {
    const env = state.env || {};
    if (env.disableMentions) return;
    const knownNames = env.knownMentionNames || [];
    const selfNames = env.selfMentionNames || [];

    for (const blockToken of state.tokens) {
      if (blockToken.type !== 'inline' || !Array.isArray(blockToken.children)) continue;
      let linkDepth = 0;
      const nextChildren = [];

      for (const child of blockToken.children) {
        if (child.type === 'link_open') {
          linkDepth++;
          nextChildren.push(child);
          continue;
        }
        if (child.type === 'link_close') {
          linkDepth = Math.max(0, linkDepth - 1);
          nextChildren.push(child);
          continue;
        }
        if (child.type !== 'text' || linkDepth > 0 || (!child.content.includes('@') && !child.content.includes('＠'))) {
          nextChildren.push(child);
          continue;
        }

        const ranges = findMentionRanges(child.content, knownNames, selfNames);
        if (ranges.length === 0) {
          nextChildren.push(child);
          continue;
        }

        let cursor = 0;
        for (const r of ranges) {
          if (r.start > cursor) {
            const pre = new state.Token('text', '', 0);
            pre.content = child.content.slice(cursor, r.start);
            nextChildren.push(pre);
          }
          const pill = new state.Token('mention_pill', '', 0);
          pill.content = child.content.slice(r.start, r.end);
          pill.meta = { isSelf: r.isSelf, name: r.name };
          nextChildren.push(pill);
          cursor = r.end;
        }
        if (cursor < child.content.length) {
          const post = new state.Token('text', '', 0);
          post.content = child.content.slice(cursor);
          nextChildren.push(post);
        }
      }
      blockToken.children = nextChildren;
    }
  });

  md.renderer.rules.mention_pill = (tokens, idx) => {
    const t = tokens[idx];
    const cls = t.meta && t.meta.isSelf ? 'mention-pill mention-pill-self' : 'mention-pill';
    return `<span class="${cls}">${escapeHtml(t.content)}</span>`;
  };

  return md;
}

const mdEngine = createSafeMarkdownEngine();
const MARKDOWN_RENDER_CACHE_MAX = 500;
const markdownRenderCache = new Map();

export function clearMarkdownRenderCache() {
  markdownRenderCache.clear();
}

export function getMarkdownRenderCacheSize() {
  return markdownRenderCache.size;
}

/**
 * Fix CJK bold edge cases where CommonMark strict flanking rules fail next to CJK punctuation,
 * without touching fenced/inline code blocks.
 */
export function normalizeMarkdownForCjk(raw) {
  const text = String(raw || '').replace(/\r\n?/g, '\n');
  if (!text.includes('**')) return text;
  // Preserve fenced code blocks & inline code
  const segments = text.split(/(```[\s\S]*?```|`[^`\n]+`)/g);
  return segments
    .map((seg, i) => {
      if (i % 2 === 1) return seg;
      return seg.replace(/\*\*([^*\n]+?)\*\*/g, (full, inner) => {
        if (!inner.trim()) return full;
        return `**${inner}**`;
      });
    })
    .join('');
}

export function renderSafeMarkdown(raw, { knownMentionNames = [], selfMentionNames = [], disableMentions = false } = {}) {
  const text = String(raw || '').trim();
  if (!text) return '';

  const hasMentionTrigger = !disableMentions && (text.includes('@') || text.includes('＠'));
  const cacheKey = hasMentionTrigger
    ? `m\u0000${knownMentionNames.join('\u0001')}\u0000${selfMentionNames.join('\u0001')}\u0000${text}`
    : `p\u0000${text}`;

  if (markdownRenderCache.has(cacheKey)) {
    const cached = markdownRenderCache.get(cacheKey);
    // Refresh recency for LRU eviction
    markdownRenderCache.delete(cacheKey);
    markdownRenderCache.set(cacheKey, cached);
    return cached;
  }

  const html = mdEngine.render(normalizeMarkdownForCjk(text), {
    knownMentionNames,
    selfMentionNames,
    disableMentions
  });

  if (markdownRenderCache.size >= MARKDOWN_RENDER_CACHE_MAX) {
    const oldestKey = markdownRenderCache.keys().next().value;
    if (oldestKey !== undefined) {
      markdownRenderCache.delete(oldestKey);
    }
  }
  markdownRenderCache.set(cacheKey, html);
  return html;
}

export function stripMarkdownToPreview(raw) {
  let s = String(raw || '').replace(/\r\n?/g, '\n').trim();
  if (!s) return '';
  s = replaceChoiceBlocksForPreview(s);
  s = s.replace(/```[\s\S]*?```/g, (m) => m.replace(/```[^\n]*\n?|```/g, ' '));
  s = s.replace(/!\[([^\]]*)\]\([^)]+\)/g, (_, alt) => (alt ? `[图片:${alt}]` : '[图片]'));
  s = s.replace(/\[([^\]]+)\]\([^)]+\)/g, '$1');
  s = s.replace(/^#{1,6}\s+/gm, '');
  s = s.replace(/^>\s?/gm, '');
  s = s.replace(/^\s*[-*+]\s+/gm, '');
  s = s.replace(/\*\*([^*]+)\*\*/g, '$1');
  s = s.replace(/__([^_]+)__/g, '$1');
  s = s.replace(/~~([^~]+)~~/g, '$1');
  s = s.replace(/`([^`]+)`/g, '$1');
  s = s.replace(/\s+/g, ' ').trim();
  return s;
}
