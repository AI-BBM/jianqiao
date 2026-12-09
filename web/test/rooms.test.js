import { describe, expect, it } from 'vitest';
import { computeTotalUnread } from '../src/utils/navigation.js';
import {
  applyMessageToRoomList,
  filterAndSortRooms,
  formatRoomPreview,
  formatRoomTime,
  formatUnreadBadge,
  hasRoomPreview,
  hasUnreadSelfMention,
  isRoomPinned,
  loadPinnedRoomOrder,
  PINNED_STORAGE_KEY,
  savePinnedRoomOrder,
  togglePinnedRoomOrder
} from '../src/utils/rooms.js';

function createMemoryStorage(initial = {}) {
  const map = new Map(Object.entries(initial));
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    }
  };
}

describe('WeChat-Style Multi-Pin Ordering, Live Float & Room Previews', () => {
  const baseRooms = [
    {
      token: 'A',
      name: '项目 Alpha',
      unread_count: 3,
      last_sender_name: '项目助手',
      last_preview: '项目助手: @小旭 **已完成** `v2.4.2`',
      last_message_at: '2026-12-04T10:15:00Z'
    },
    {
      token: 'B',
      name: '客户 Beta',
      unread_count: 105,
      last_sender_name: '系统通知',
      last_preview: '系统通知: [#59](https://github.com/AI-BBM/jianqiao/issues/59) 已创建',
      last_message_at: '2026-12-04T12:00:00Z'
    },
    {
      token: 'C',
      name: '需求 Gamma',
      unread_count: 0,
      last_preview: '',
      last_message_at: '2026-12-04T08:00:00Z'
    },
    {
      token: 'D',
      name: '普通 Delta',
      unread_count: 1,
      last_preview: '最新普通消息',
      last_message_at: '2026-12-04T13:30:00Z'
    },
    {
      token: 'ARCH',
      name: '已归档会话',
      archived: true,
      last_message_at: '2026-12-04T23:59:00Z'
    }
  ];

  it('lists all non-archived rooms without frequent/infrequent split and sorts normal rooms by latest message desc', () => {
    const sorted = filterAndSortRooms(baseRooms, [], '');
    expect(sorted.map((r) => r.token)).toEqual(['D', 'B', 'A', 'C']);
    expect(formatUnreadBadge(105)).toBe('99+');
  });

  it('keeps multi-pinned rooms strictly in reverse pin order (latest pinned on top) even within same millisecond and after reload', () => {
    const storage = createMemoryStorage();
    let pinned = loadPinnedRoomOrder(storage);
    expect(pinned).toEqual([]);

    // Pin A -> B -> C consecutively (same millisecond)
    let res = togglePinnedRoomOrder(pinned, 'A');
    expect(res.pinned).toBe(true);
    pinned = res.order;

    res = togglePinnedRoomOrder(pinned, 'B');
    expect(res.pinned).toBe(true);
    pinned = res.order;

    res = togglePinnedRoomOrder(pinned, 'C');
    expect(res.pinned).toBe(true);
    pinned = res.order;

    expect(pinned).toEqual(['C', 'B', 'A']);
    expect(isRoomPinned(pinned, 'C')).toBe(true);
    expect(isRoomPinned(pinned, 'D')).toBe(false);

    // Save & reload from localStorage
    savePinnedRoomOrder(pinned, storage);
    const reloaded = loadPinnedRoomOrder(storage);
    expect(reloaded).toEqual(['C', 'B', 'A']);

    // Pinned zone [C, B, A] sits above normal zone [D]
    const sorted = filterAndSortRooms(baseRooms, reloaded, '');
    expect(sorted.map((r) => r.token)).toEqual(['C', 'B', 'A', 'D']);
  });

  it('unpins a room back into normal recency zone and re-pinning moves it to the very top', () => {
    let pinned = ['C', 'B', 'A'];

    // Unpin B -> pinned becomes [C, A], normal zone has [D (13:30), B (12:00)]
    let res = togglePinnedRoomOrder(pinned, 'B');
    expect(res.pinned).toBe(false);
    pinned = res.order;
    expect(pinned).toEqual(['C', 'A']);
    expect(filterAndSortRooms(baseRooms, pinned, '').map((r) => r.token)).toEqual(['C', 'A', 'D', 'B']);

    // Re-pin B -> becomes newest pinned [B, C, A]
    res = togglePinnedRoomOrder(pinned, 'B');
    expect(res.pinned).toBe(true);
    pinned = res.order;
    expect(pinned).toEqual(['B', 'C', 'A']);
    expect(filterAndSortRooms(baseRooms, pinned, '').map((r) => r.token)).toEqual(['B', 'C', 'A', 'D']);
  });

  it('floats a normal room with a newer message to the top of the normal zone while keeping pinned zone untouched', () => {
    const pinned = ['C'];
    // Initially: pinned [C], normal [D (13:30), B (12:00), A (10:15)]
    expect(filterAndSortRooms(baseRooms, pinned, '').map((r) => r.token)).toEqual(['C', 'D', 'B', 'A']);

    // Room A receives a new message at 14:00 -> A floats above D, still below pinned C
    const updatedRooms = applyMessageToRoomList(
      baseRooms,
      'A',
      {
        id: 999,
        content: '刚发来的紧急消息',
        sender_name: '客户王总',
        sender_role: 'customer',
        created_at: '2026-12-04T14:00:00Z'
      },
      { isViewingActive: false }
    );

    expect(filterAndSortRooms(updatedRooms, pinned, '').map((r) => r.token)).toEqual(['C', 'A', 'D', 'B']);
    const roomA = updatedRooms.find((r) => r.token === 'A');
    expect(roomA.unread_count).toBe(4);
    expect(roomA.last_preview).toBe('刚发来的紧急消息');

    // Sending a message in active room B floats B above A without incrementing unread
    const afterSend = applyMessageToRoomList(
      updatedRooms,
      'B',
      {
        id: 1000,
        content: '我方刚回复的消息',
        sender_name: '小旭',
        sender_role: 'staff',
        created_at: '2026-12-04T14:05:00Z'
      },
      { isViewingActive: true, isSelfSent: true }
    );
    expect(filterAndSortRooms(afterSend, pinned, '').map((r) => r.token)).toEqual(['C', 'B', 'A', 'D']);
    const roomB = afterSend.find((r) => r.token === 'B');
    expect(roomB.unread_count).toBe(0);
  });

  it('migrates legacy v1 localStorage array format losslessly without dropping pins', () => {
    // Legacy v1 stored insertion-order array ["A", "B"] where "B" was pinned after "A"
    const legacyStorage = createMemoryStorage({
      [PINNED_STORAGE_KEY]: JSON.stringify(['A', 'B'])
    });
    const migrated = loadPinnedRoomOrder(legacyStorage);
    expect(migrated).toEqual(['B', 'A']);

    // Once saved in v2 format, subsequent loads preserve exact order
    savePinnedRoomOrder(migrated, legacyStorage);
    expect(loadPinnedRoomOrder(legacyStorage)).toEqual(['B', 'A']);
  });

  it('filters search queries across all rooms while preserving pinned-first + recency order', () => {
    const pinned = ['C'];
    const hits = filterAndSortRooms(baseRooms, pinned, 'a');
    // Matches A ("Alpha"), B ("Beta"), C ("Gamma"), D ("Delta") -> C pinned first, then D, B, A
    expect(hits.map((r) => r.token)).toEqual(['C', 'D', 'B', 'A']);
  });

  it('strips Markdown in previews without duplicating sender prefix and detects [有人@我]', () => {
    expect(formatRoomPreview(baseRooms[0])).toBe('项目助手: @小旭 已完成 v2.4.2');
    expect(formatRoomPreview(baseRooms[1])).toBe('系统通知: #59 已创建');
    expect(hasRoomPreview(baseRooms[2])).toBe(false);
    expect(formatRoomPreview(baseRooms[2])).toBe('暂无消息');

    expect(hasUnreadSelfMention(baseRooms[0], ['小旭'])).toBe(true);
    expect(hasUnreadSelfMention(baseRooms[1], ['小旭'])).toBe(false);
  });

  it('formats room timestamps cleanly', () => {
    const now = new Date('2026-12-04T15:00:00').getTime();
    expect(formatRoomTime('2026-12-04 09:05:00', now)).toBe('09:05');
    expect(formatRoomTime('2026-12-03 18:00:00', now)).toBe('昨天');
    expect(formatRoomTime('2026-11-20 12:00:00', now)).toBe('11-20');
  });

  it('keeps system notices completely silent: never increments unread_count or total unread and preserves real unread preview (Issue #228)', () => {
    const beforeTotal = computeTotalUnread(baseRooms, 'D').total;

    // 1. Room C (unread_count = 0) receives a system notice (msg_type="system") while not viewing -> stays 0
    const afterSysByType = applyMessageToRoomList(
      baseRooms,
      'C',
      {
        id: 2001,
        msg_type: 'system',
        sender_role: 'system',
        sender_name: '系统通知',
        content: '项目进展：已完成部署',
        created_at: '2026-12-04T15:00:00Z'
      },
      { isViewingActive: false }
    );
    const roomC = afterSysByType.find((r) => r.token === 'C');
    expect(roomC.unread_count).toBe(0);
    expect(roomC.last_message_id).toBe(2001);
    expect(computeTotalUnread(afterSysByType, 'D').total).toBe(beforeTotal);

    // 2. Room A (unread_count = 3, with real unread preview) receives a system notice (sender_role="system") -> stays 3 and preserves real unread preview
    const afterSysByRole = applyMessageToRoomList(
      afterSysByType,
      'A',
      {
        id: 2002,
        msg_type: 'text',
        sender_role: 'system',
        sender_name: '系统通知',
        content: '系统提示：@小旭 请留意',
        created_at: '2026-12-04T15:01:00Z'
      },
      { isViewingActive: false }
    );
    const roomA = afterSysByRole.find((r) => r.token === 'A');
    expect(roomA.unread_count).toBe(3);
    expect(roomA.last_preview).toBe('项目助手: @小旭 **已完成** `v2.4.2`');
    expect(roomA.last_sender_name).toBe('项目助手');
    expect(computeTotalUnread(afterSysByRole, 'D').total).toBe(beforeTotal);

    // 3. Normal customer message on Room C still increments unread_count from 0 -> 1 cleanly
    const afterNormal = applyMessageToRoomList(
      afterSysByRole,
      'C',
      {
        id: 2003,
        msg_type: 'text',
        sender_role: 'customer',
        sender_name: '客户王总',
        content: '你好，麻烦看一下这个方案',
        created_at: '2026-12-04T15:02:00Z'
      },
      { isViewingActive: false }
    );
    expect(afterNormal.find((r) => r.token === 'C').unread_count).toBe(1);
    expect(computeTotalUnread(afterNormal, 'D').total).toBe(beforeTotal + 1);
  });
});
