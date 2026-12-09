import { describe, expect, it } from 'vitest';
import {
  extractRoomMemberCounts,
  formatLastSeen,
  formatRoomTitleWithCount,
  groupAndSortMembers,
  normalizeRoomMembersPayload
} from '../src/utils/members.js';

describe('room members utilities', () => {
  it('formats room title with member count only when count > 0', () => {
    expect(formatRoomTitleWithCount('舰桥', 3)).toBe('舰桥 (3)');
    expect(formatRoomTitleWithCount('  项目群  ', 12)).toBe('项目群 (12)');
    expect(formatRoomTitleWithCount('舰桥', 0)).toBe('舰桥');
    expect(formatRoomTitleWithCount('舰桥', -2)).toBe('舰桥');
    expect(formatRoomTitleWithCount('舰桥', null)).toBe('舰桥');
    expect(formatRoomTitleWithCount('舰桥', undefined)).toBe('舰桥');
    expect(formatRoomTitleWithCount('', 5)).toBe('舰桥 (5)');
  });

  it('extracts member_count and online_count from top-level, nested room, or presence payload', () => {
    expect(
      extractRoomMemberCounts({
        member_count: 5,
        online_count: 2,
        room: { token: 'r1', member_count: 4, online_count: 1 }
      })
    ).toEqual({ memberCount: 4, onlineCount: 1, offlineCount: 3 });

    expect(
      extractRoomMemberCounts({
        member_count: 3,
        online_count: 2,
        room: { token: 'r1' }
      })
    ).toEqual({ memberCount: 3, onlineCount: 2, offlineCount: 1 });

    expect(
      extractRoomMemberCounts({
        room_token: 'r1',
        total_count: 6,
        online_count: 4,
        offline_count: 2
      })
    ).toEqual({ memberCount: 6, onlineCount: 4, offlineCount: 2 });

    expect(extractRoomMemberCounts(null)).toEqual({
      memberCount: 0,
      onlineCount: 0,
      offlineCount: 0
    });
  });

  it('normalizes room members payload and computes safe counts', () => {
    const normalized = normalizeRoomMembersPayload({
      ok: true,
      room_token: 'tok_1',
      total_count: 3,
      online_count: 2,
      offline_count: 1,
      members: [
        {
          member_id: 'u_2',
          name: '李四',
          role: 'customer',
          online: true,
          is_self: false,
          joined_at: '2026-12-01T10:00:00Z',
          last_seen_at: '2026-12-06T07:45:00Z'
        },
        {
          member_id: 'staff:小旭',
          name: '小旭',
          role: 'staff',
          online: true,
          is_self: true,
          joined_at: '2026-12-01T08:00:00Z',
          last_seen_at: '2026-12-06T07:50:00Z'
        },
        {
          member_id: 'u_3',
          name: '张三',
          role: 'customer',
          online: false,
          is_self: false,
          joined_at: '2026-12-02T12:00:00Z',
          last_seen_at: '2026-12-06T05:12:00Z'
        }
      ],
      assistant: {
        member_id: 'ai:assistant',
        name: '项目助手',
        role: 'ai',
        online: true
      }
    });

    expect(normalized.roomToken).toBe('tok_1');
    expect(normalized.totalCount).toBe(3);
    expect(normalized.onlineCount).toBe(2);
    expect(normalized.offlineCount).toBe(1);
    expect(normalized.members).toHaveLength(3);
    expect(normalized.assistant).toEqual({
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      lastReadMsgId: 0,
      readAt: ''
    });
  });

  it('handles missing fields or legacy fallback payload gracefully without throwing', () => {
    const empty = normalizeRoomMembersPayload(null);
    expect(empty.totalCount).toBe(0);
    expect(empty.onlineCount).toBe(0);
    expect(empty.offlineCount).toBe(0);
    expect(empty.members).toEqual([]);
    expect(empty.assistant).toBeNull();

    // Missing explicit counts should fall back to derived counts from real members only
    const derived = normalizeRoomMembersPayload({
      members: [
        { member_id: 'u_1', name: '客户A', role: 'customer', online: true },
        { member_id: 'u_2', name: '客户B', role: 'customer', online: false },
        { member_id: 'ai:bot', name: '项目助手', role: 'ai', online: true }
      ]
    });
    expect(derived.totalCount).toBe(2);
    expect(derived.onlineCount).toBe(1);
    expect(derived.offlineCount).toBe(1);
    expect(derived.members).toHaveLength(2);
  });

  it('sorts and groups online members (staff -> self -> name) and offline members (last_seen_at desc)', () => {
    const grouped = groupAndSortMembers([
      {
        memberId: 'u_off_old',
        name: '王五',
        role: 'customer',
        online: false,
        isSelf: false,
        lastSeenAt: '2026-12-05T09:00:00Z'
      },
      {
        memberId: 'u_on_b',
        name: '赵六',
        role: 'customer',
        online: true,
        isSelf: false,
        lastSeenAt: '2026-12-06T07:00:00Z'
      },
      {
        memberId: 'u_on_self',
        name: '陈七',
        role: 'customer',
        online: true,
        isSelf: true,
        lastSeenAt: '2026-12-06T07:05:00Z'
      },
      {
        memberId: 'staff:小旭',
        name: '小旭',
        role: 'staff',
        online: true,
        isSelf: false,
        lastSeenAt: '2026-12-06T07:10:00Z'
      },
      {
        memberId: 'u_off_recent',
        name: '张三',
        role: 'customer',
        online: false,
        isSelf: false,
        lastSeenAt: '2026-12-06T06:30:00Z'
      },
      {
        memberId: 'ai:assistant',
        name: '项目助手',
        role: 'ai',
        online: true,
        isSelf: false,
        lastSeenAt: '2026-12-06T07:50:00Z'
      }
    ]);

    expect(grouped.onlineMembers.map((m) => m.name)).toEqual(['小旭', '陈七', '赵六']);
    expect(grouped.offlineMembers.map((m) => m.name)).toEqual(['张三', '王五']);
  });

  it('formats last_seen_at into human-friendly Chinese relative timestamps', () => {
    // Fixed reference time: 2026-12-06 15:30:00 local time
    const now = new Date(2026, 11, 6, 15, 30, 0, 0).getTime();

    const thirtySecAgo = new Date(now - 30 * 1000).toISOString();
    expect(formatLastSeen(thirtySecAgo, now)).toBe('刚刚');

    // Slight clock skew in the future should gracefully clamp to '刚刚'
    const tenSecFuture = new Date(now + 10 * 1000).toISOString();
    expect(formatLastSeen(tenSecFuture, now)).toBe('刚刚');

    const fiveMinAgo = new Date(now - 5 * 60 * 1000).toISOString();
    expect(formatLastSeen(fiveMinAgo, now)).toBe('5分钟前');

    const todayEarlier = new Date(2026, 11, 6, 10, 5, 0, 0).toISOString();
    expect(formatLastSeen(todayEarlier, now)).toBe('今天 10:05');

    const yesterday = new Date(2026, 11, 5, 9, 10, 0, 0).toISOString();
    expect(formatLastSeen(yesterday, now)).toBe('昨天 09:10');

    const older = new Date(2026, 11, 2, 18, 4, 0, 0).toISOString();
    expect(formatLastSeen(older, now)).toBe('12-02 18:04');

    expect(formatLastSeen('', now)).toBe('');
    expect(formatLastSeen('invalid-date', now)).toBe('');
  });
});
