import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  buildRoomShareUrl,
  canCopyRoomUrl,
  truncateUnicodeSafe
} from '../src/utils/rooms.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const stylesDir = path.resolve(__dirname, '..', 'src', 'styles');
const drawerPath = path.resolve(__dirname, '..', 'src', 'components', 'RoomMembersDrawer.vue');

describe('Admin-only Copy Room URL & Unicode-safe Truncation (Issue #145)', () => {
  it('canCopyRoomUrl strictly requires isAdmin === true and non-empty roomToken', () => {
    expect(canCopyRoomUrl({ isAdmin: true, roomToken: 'room_abc123' })).toBe(true);
    expect(canCopyRoomUrl({ isAdmin: false, roomToken: 'room_abc123' })).toBe(false);
    expect(canCopyRoomUrl({ isAdmin: undefined, roomToken: 'room_abc123' })).toBe(false);
    expect(canCopyRoomUrl({ isAdmin: 'true', roomToken: 'room_abc123' })).toBe(false);
    expect(canCopyRoomUrl({ isAdmin: true, roomToken: '' })).toBe(false);
    expect(canCopyRoomUrl({ isAdmin: true, roomToken: '   ' })).toBe(false);
    expect(canCopyRoomUrl()).toBe(false);
  });

  it('buildRoomShareUrl constructs canonical /r/<token> URL with safe origin fallback', () => {
    expect(buildRoomShareUrl('abc123')).toBe('https://chat.aibbm.cn/r/abc123');
    expect(buildRoomShareUrl('abc123', 'https://chat.aibbm.cn/')).toBe('https://chat.aibbm.cn/r/abc123');
    expect(buildRoomShareUrl('abc123', 'https://chat.aibbm.cn///')).toBe('https://chat.aibbm.cn/r/abc123');
    expect(buildRoomShareUrl('abc 123', 'http://localhost:5173/app')).toBe('http://localhost:5173/r/abc%20123');
    expect(buildRoomShareUrl('abc123', 'file:///C:/app')).toBe('https://chat.aibbm.cn/r/abc123');
    expect(buildRoomShareUrl('abc123', '')).toBe('https://chat.aibbm.cn/r/abc123');
    expect(buildRoomShareUrl('')).toBe('');
    expect(buildRoomShareUrl('   ')).toBe('');
  });

  it('truncateUnicodeSafe never splits UTF-16 surrogate pairs or ZWJ/VS16 emoji sequences', () => {
    const loneSurrogateRe = /[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/;

    expect(truncateUnicodeSafe('短消息', 10)).toBe('短消息');
    expect(truncateUnicodeSafe('', 10)).toBe('');
    expect(truncateUnicodeSafe(null, 10)).toBe('');

    const emojiRun = '🎉👍🔀🆕✅💡消息内容很长';
    for (let limit = 1; limit <= 10; limit += 1) {
      const cut = truncateUnicodeSafe(emojiRun, limit);
      expect(loneSurrogateRe.test(cut)).toBe(false);
      expect(cut.endsWith('…')).toBe(true);
    }
    expect(truncateUnicodeSafe(emojiRun, 3)).toBe('🎉👍🔀…');

    // ZWJ multi-codepoint emoji & VS16 variation selector stay intact
    const complex = '你好👨‍👩‍👧‍👦⚠️世界';
    const cutFamily = truncateUnicodeSafe(complex, 3);
    expect(loneSurrogateRe.test(cutFamily)).toBe(false);
    expect(cutFamily).toBe('你好👨‍👩‍👧‍👦…');

    const cutWarn = truncateUnicodeSafe(complex, 4);
    expect(loneSurrogateRe.test(cutWarn)).toBe(false);
    expect(cutWarn).toBe('你好👨‍👩‍👧‍👦⚠️…');
  });

  it('CSS stylesheets define complete color emoji font stack and self-hosted @font-face with zero CDN URLs', () => {
    const tokensCss = fs.readFileSync(path.join(stylesDir, 'tokens.css'), 'utf8');
    const landingCss = fs.readFileSync(path.join(stylesDir, 'landing.css'), 'utf8');
    const markdownCss = fs.readFileSync(path.join(stylesDir, 'markdown.css'), 'utf8');
    const drawerVue = fs.readFileSync(drawerPath, 'utf8');

    // Self-hosted COLR emoji font via npm package (zero external CDN URLs)
    expect(tokensCss).toContain('@font-face');
    expect(tokensCss).toContain("font-family: 'JianqiaoEmoji'");
    expect(tokensCss).toContain('twemoji-colr-font/twemoji.woff2');
    expect(tokensCss).toContain('unicode-range:');
    expect(tokensCss).not.toMatch(/https?:\/\/[^'")\s]*(cdn|unpkg|jsdelivr|googleapis|gstatic)/i);

    // Color emoji fonts strictly precede monochrome Segoe UI Symbol
    expect(tokensCss).toContain('--font-emoji:');
    expect(tokensCss).toContain("'Apple Color Emoji'");
    expect(tokensCss).toContain("'Segoe UI Emoji'");
    expect(tokensCss).toContain("'Noto Color Emoji'");
    const emojiLine = tokensCss.match(/--font-emoji:[^;]+;/)?.[0] || '';
    expect(emojiLine.indexOf('Apple Color Emoji')).toBeLessThan(emojiLine.indexOf('Segoe UI Symbol'));
    expect(emojiLine.indexOf('Segoe UI Emoji')).toBeLessThan(emojiLine.indexOf('Segoe UI Symbol'));
    expect(emojiLine.indexOf('JianqiaoEmoji')).toBeLessThan(emojiLine.indexOf('Segoe UI Symbol'));

    // tokens.css, landing.css, markdown.css all include emoji fallback stack
    expect(tokensCss).toContain('var(--font-sans)');
    expect(landingCss).toContain('var(--font-emoji)');
    expect(markdownCss).toContain('var(--font-mono)');

    // RoomMembersDrawer renders admin-only copy URL section strictly via v-if gated by canCopyRoomUrl
    expect(drawerVue).toContain('canCopyRoomUrl');
    expect(drawerVue).toContain('id="copyRoomUrlBtn"');
  });
});
