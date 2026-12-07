import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchRoomMessages, ROOM_MESSAGE_PAGE_SIZE } from '../src/api/client.js';
import {
  computePrependedScrollTop,
  mergeOlderMessagesPage,
  shouldTriggerLoadMoreOnScroll,
  TOP_LOAD_THRESHOLD_PX
} from '../src/utils/scroll.js';

describe('Web Chat Message Pagination Contract (Issue #134)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('exports ROOM_MESSAGE_PAGE_SIZE = 30 and TOP_LOAD_THRESHOLD_PX = 120', () => {
    expect(ROOM_MESSAGE_PAGE_SIZE).toBe(30);
    expect(TOP_LOAD_THRESHOLD_PX).toBe(120);
  });

  it('fetchRoomMessages defaults to limit=30 and resolves hasMore from boolean or page length fallback', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      status: 200,
      ok: true,
      json: async () => ({
        messages: Array.from({ length: 30 }, (_, i) => ({ id: i + 1 })),
        has_more: true
      })
    });
    vi.stubGlobal('fetch', fetchMock);

    const first = await fetchRoomMessages('room_demo');
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(fetchMock.mock.calls[0][0]).toBe('/api/rooms/room_demo/messages?limit=30');
    expect(first.messages).toHaveLength(30);
    expect(first.hasMore).toBe(true);

    // Explicit beforeId pagination request
    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({
        messages: [{ id: 10 }, { id: 11 }],
        has_more: false
      })
    });
    const older = await fetchRoomMessages('room_demo', { beforeId: 31 });
    expect(fetchMock.mock.calls[1][0]).toBe('/api/rooms/room_demo/messages?limit=30&before_id=31');
    expect(older.messages).toHaveLength(2);
    expect(older.hasMore).toBe(false);

    // Fallback when server omits boolean has_more: messages.length >= limit
    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({
        messages: Array.from({ length: 30 }, (_, i) => ({ id: i + 100 }))
      })
    });
    const fallbackFull = await fetchRoomMessages('room_demo');
    expect(fallbackFull.hasMore).toBe(true);

    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({
        messages: [{ id: 1 }, { id: 2 }]
      })
    });
    const fallbackPartial = await fetchRoomMessages('room_demo');
    expect(fallbackPartial.hasMore).toBe(false);
  });

  it('shouldTriggerLoadMoreOnScroll strictly blocks initial cascade and non-upward edge cases', () => {
    const baseReady = {
      scrollTop: 80,
      prevScrollTop: 160,
      clientHeight: 600,
      scrollHeight: 2400,
      hasMore: true,
      loadingMore: false,
      initialLoading: false,
      isPrependingHistory: false,
      isProgrammaticScroll: false,
      roomScrollReady: true,
      hasUserScrolled: true,
      messageCount: 30,
      thresholdPx: TOP_LOAD_THRESHOLD_PX
    };

    // Valid upward scroll entering top threshold (<= 120px)
    expect(shouldTriggerLoadMoreOnScroll(baseReady)).toBe(true);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, scrollTop: 120, prevScrollTop: 150 })).toBe(true);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, scrollTop: 121, prevScrollTop: 150 })).toBe(false);

    // Blocked before initial snap-to-bottom finishes (anti-cascade guard)
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, roomScrollReady: false })).toBe(false);
    expect(
      shouldTriggerLoadMoreOnScroll({
        ...baseReady,
        roomScrollReady: false,
        scrollTop: 0,
        prevScrollTop: 0
      })
    ).toBe(false);

    // Blocked during initial loading, loading more, prepending, or programmatic scroll
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, initialLoading: true })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, loadingMore: true })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, isPrependingHistory: true })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, isProgrammaticScroll: true })).toBe(false);

    // Blocked when no more history or empty room
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, hasMore: false })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, messageCount: 0 })).toBe(false);

    // Blocked when content does not overflow viewport (scrollHeight <= clientHeight + 20)
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, clientHeight: 600, scrollHeight: 600 })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, clientHeight: 600, scrollHeight: 620 })).toBe(false);
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, clientHeight: 600, scrollHeight: 621 })).toBe(true);

    // Blocked when scrolling downward away from top
    expect(shouldTriggerLoadMoreOnScroll({ ...baseReady, scrollTop: 90, prevScrollTop: 40 })).toBe(false);

    // Stationary at top without fresh user scroll intent must NOT cascade
    expect(
      shouldTriggerLoadMoreOnScroll({
        ...baseReady,
        scrollTop: 0,
        prevScrollTop: 0,
        hasUserScrolled: false
      })
    ).toBe(false);

    // Stationary at top WITH explicit user scroll intent CAN trigger
    expect(
      shouldTriggerLoadMoreOnScroll({
        ...baseReady,
        scrollTop: 0,
        prevScrollTop: 0,
        hasUserScrolled: true
      })
    ).toBe(true);

    // Stationary inside threshold (scrollTop > 0, scrollTop === prevScrollTop) must NOT re-trigger
    expect(
      shouldTriggerLoadMoreOnScroll({
        ...baseReady,
        scrollTop: 50,
        prevScrollTop: 50,
        hasUserScrolled: true
      })
    ).toBe(false);
  });

  it('computePrependedScrollTop preserves exact reading anchor without jumping', () => {
    expect(
      computePrependedScrollTop({
        prevScrollTop: 64,
        prevScrollHeight: 1800,
        nextScrollHeight: 3320
      })
    ).toBe(1584);

    expect(
      computePrependedScrollTop({
        prevScrollTop: 0,
        prevScrollHeight: 1200,
        nextScrollHeight: 2450
      })
    ).toBe(1250);

    // Never shrinks below prevScrollTop if height delta is 0 or negative
    expect(
      computePrependedScrollTop({
        prevScrollTop: 85,
        prevScrollHeight: 2000,
        nextScrollHeight: 1950
      })
    ).toBe(85);
  });

  it('mergeOlderMessagesPage deduplicates by id and gracefully closes exact-multiple empty pages', () => {
    const existing = [
      { id: 31, content: 'm31' },
      { id: 32, content: 'm32' }
    ];

    // Normal prepend with duplicate overlap filtered out
    const page1 = mergeOlderMessagesPage(
      existing,
      [
        { id: 29, content: 'm29' },
        { id: 30, content: 'm30' },
        { id: 30, content: 'dup-in-page' },
        { id: 31, content: 'dup-existing' }
      ],
      true
    );
    expect(page1.prependedCount).toBe(2);
    expect(page1.messages.map((m) => m.id)).toEqual([29, 30, 31, 32]);
    expect(page1.hasMore).toBe(true);

    // Exact 30-multiple boundary: backend returned has_more=true previously, next request returns []
    const emptyEnd = mergeOlderMessagesPage(page1.messages, [], true);
    expect(emptyEnd.prependedCount).toBe(0);
    expect(emptyEnd.messages).toBe(page1.messages);
    expect(emptyEnd.hasMore).toBe(false);

    // Duplicate-only page also converges hasMore to false
    const dupOnlyEnd = mergeOlderMessagesPage(page1.messages, [{ id: 29, content: 'm29' }], true);
    expect(dupOnlyEnd.prependedCount).toBe(0);
    expect(dupOnlyEnd.hasMore).toBe(false);

    // Final non-empty page with serverHasMore = false
    const finalPage = mergeOlderMessagesPage(page1.messages, [{ id: 1, content: 'm1' }], false);
    expect(finalPage.prependedCount).toBe(1);
    expect(finalPage.messages.map((m) => m.id)).toEqual([1, 29, 30, 31, 32]);
    expect(finalPage.hasMore).toBe(false);
  });
});
