import { describe, expect, it } from 'vitest';
import {
  filterAndSortRooms,
  formatRoomPreview,
  formatRoomTime,
  formatUnreadBadge,
  hasRoomPreview,
  hasUnreadSelfMention,
  summarizeRoomTabs,
  TAB_ALL,
  TAB_FREQUENT,
  TAB_INFREQUENT
} from '../src/utils/rooms.js';

describe('Room List Aggregation, Filtering & Previews', () => {
  const rooms = [
    {
      token: 'r1',
      name: '舰桥主群',
      is_frequent: true,
      unread_count: 3,
      last_sender_name: '项目助手',
      last_preview: '项目助手: @小旭 **已完成** `v2.4.2`',
      last_message_at: '2026-12-04T10:15:00Z'
    },
    {
      token: 'r2',
      name: '老客户咨询',
      is_frequent: false,
      unread_count: 105,
      last_sender_name: '系统通知',
      last_preview: '系统通知: [#59](https://github.com/AI-BBM/jianqiao/issues/59) 已创建',
      last_message_at: '2026-12-03T08:00:00Z'
    },
    {
      token: 'r3',
      name: '空白新房',
      is_frequent: false,
      unread_count: 0,
      last_preview: '',
      last_message_at: '2026-12-01T08:00:00Z'
    }
  ];

  it('summarizes 3 tabs, sorts pinned rooms first, and formats badges', () => {
    const pinned = new Set(['r2']);
    const sum = summarizeRoomTabs(rooms, pinned);
    expect(sum.allCount).toBe(3);
    expect(sum.frequentCount).toBe(2); // r1 + pinned r2
    expect(sum.infrequentCount).toBe(1); // r3
    expect(sum.allUnread).toBe(108);
    expect(formatUnreadBadge(105)).toBe('99+');

    const sortedAll = filterAndSortRooms(rooms, pinned, TAB_ALL, '');
    expect(sortedAll.map((r) => r.token)).toEqual(['r2', 'r1', 'r3']);
    expect(filterAndSortRooms(rooms, pinned, TAB_FREQUENT, '').map((r) => r.token)).toEqual(['r2', 'r1']);
    expect(filterAndSortRooms(rooms, pinned, TAB_INFREQUENT, '').map((r) => r.token)).toEqual(['r3']);
  });

  it('strips Markdown in previews without duplicating sender prefix and detects [有人@我]', () => {
    expect(formatRoomPreview(rooms[0])).toBe('项目助手: @小旭 已完成 v2.4.2');
    expect(formatRoomPreview(rooms[1])).toBe('系统通知: #59 已创建');
    expect(hasRoomPreview(rooms[2])).toBe(false);
    expect(formatRoomPreview(rooms[2])).toBe('暂无消息');

    expect(hasUnreadSelfMention(rooms[0], ['小旭'])).toBe(true);
    expect(hasUnreadSelfMention(rooms[1], ['小旭'])).toBe(false);
  });

  it('formats room timestamps cleanly', () => {
    const now = new Date('2026-12-04T15:00:00').getTime();
    expect(formatRoomTime('2026-12-04 09:05:00', now)).toBe('09:05');
    expect(formatRoomTime('2026-12-03 18:00:00', now)).toBe('昨天');
    expect(formatRoomTime('2026-11-20 12:00:00', now)).toBe('11-20');
  });
});
