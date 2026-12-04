import { describe, expect, it } from 'vitest';
import {
  applyMentionSelection,
  buildMentionPool,
  filterMentionCandidates,
  findActiveMentionQuery,
  mentionsCurrentUser
} from '../src/utils/mentions.js';

describe('@ Mention Pool & Trigger Logic', () => {
  it('builds mention pool aligned with getMentionPool() and excludes system notices', () => {
    const msgs = [
      { sender_role: 'user', sender_name: '张三' },
      { sender_role: 'system', msg_type: 'system', sender_name: '系统通知' },
      { sender_role: 'ai', msg_type: 'system', sender_name: '仓库通知' },
      { sender_role: 'user', sender_name: '系统通知' },
      { sender_role: 'staff', sender_name: '小旭' },
      { sender_role: 'user', sender_name: '李四' },
      { sender_role: 'user', sender_name: '张三' }
    ];
    const pool = buildMentionPool('舰桥助手', msgs);
    expect(pool.map((c) => c.name)).toEqual(['舰桥助手', '小旭', '张三', '李四']);
    expect(pool.map((c) => c.role)).toEqual(['AI', '官方', '成员', '成员']);
  });

  it('detects ASCII @ and full-width ＠ queries while rejecting emails and URLs', () => {
    expect(findActiveMentionQuery('@', 1)).toEqual({ mentionStart: 0, cursorPos: 1, query: '' });
    expect(findActiveMentionQuery('你好 ＠小', 5)).toEqual({ mentionStart: 3, cursorPos: 5, query: '小' });
    expect(findActiveMentionQuery('请确认，@项目', 7)).toEqual({ mentionStart: 4, cursorPos: 7, query: '项目' });
    expect(findActiveMentionQuery('user@example', 12)).toBeNull();
    expect(findActiveMentionQuery('https://x.com/@abc', 18)).toBeNull();
    expect(findActiveMentionQuery('@小旭 你好', 6)).toBeNull();
  });

  it('filters candidates, applies mention replacement, and detects self mentions safely', () => {
    const pool = buildMentionPool('项目助手', [{ sender_role: 'user', sender_name: '小王' }]);
    expect(filterMentionCandidates(pool, '小').map((c) => c.name)).toEqual(['小旭', '小王']);

    const rep = applyMentionSelection('请 ＠小 看看', 2, 4, '小旭');
    expect(rep).toEqual({ text: '请 @小旭  看看', cursorPos: 6 });

    expect(mentionsCurrentUser('项目助手: @小旭 请验收', ['小旭'])).toBe(true);
    expect(mentionsCurrentUser('代码 `@小旭` 不算提及', ['小旭'])).toBe(false);
    expect(mentionsCurrentUser('请联系 a@小旭.cn', ['小旭'])).toBe(false);
  });
});
