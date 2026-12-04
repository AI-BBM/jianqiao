import { describe, expect, it } from 'vitest';
import { COLOR_AI_ACCENT, COLOR_OFFICIAL_ACCENT, resolveSenderAvatar } from '../src/utils/avatar.js';
import { isNearBottom, shouldAutoScrollOnIncoming } from '../src/utils/scroll.js';
import { isSystemNotice, isSystemSender, needsSystemNoticeCollapse } from '../src/utils/systemNotice.js';

describe('System Notices, Avatars & Auto-Scroll Policy', () => {
  it('identifies system notices via sender_role or msg_type and evaluates 3-line collapse threshold', () => {
    expect(isSystemNotice({ sender_role: 'system', msg_type: 'text' })).toBe(true);
    expect(isSystemNotice({ sender_role: 'ai', msg_type: 'system' })).toBe(true);
    expect(isSystemNotice({ sender_role: 'ai', msg_type: 'text' })).toBe(false);
    expect(isSystemSender({ sender_role: 'user', sender_name: '系统通知' })).toBe(true);

    expect(needsSystemNoticeCollapse('PR [#59](https://github.com/AI-BBM/jianqiao) 已合并')).toBe(false);
    expect(needsSystemNoticeCollapse('行1\n行2\n行3')).toBe(false);
    expect(needsSystemNoticeCollapse('行1\n行2\n行3\n行4')).toBe(true);
  });

  it('returns deterministic multi-color sender avatars', () => {
    expect(resolveSenderAvatar('项目助手', 'ai')).toEqual({
      label: 'AI',
      color: COLOR_AI_ACCENT,
      roleKind: 'ai'
    });
    expect(resolveSenderAvatar('小旭', 'staff')).toEqual({
      label: '小旭',
      color: COLOR_OFFICIAL_ACCENT,
      roleKind: 'official'
    });
    const m1 = resolveSenderAvatar('张三丰', 'user');
    const m2 = resolveSenderAvatar('张三丰', 'user');
    expect(m1.label).toBe('张三');
    expect(m1.color).toBe(m2.color);
  });

  it('preserves history scroll while auto-scrolling at bottom or on send', () => {
    expect(isNearBottom({ scrollTop: 960, clientHeight: 500, scrollHeight: 1500 })).toBe(true);
    expect(isNearBottom({ scrollTop: 400, clientHeight: 500, scrollHeight: 1500 })).toBe(false);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: false, forceScroll: true })).toBe(true);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: false, forceScroll: false })).toBe(false);
    expect(shouldAutoScrollOnIncoming({ pinnedToBottom: true, forceScroll: false })).toBe(true);
  });
});
