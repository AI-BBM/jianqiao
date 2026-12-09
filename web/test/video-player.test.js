import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it, vi } from 'vitest';
import {
  FLOATING_MAX_HEIGHT,
  FLOATING_MAX_WIDTH,
  FLOATING_MIN_HEIGHT,
  FLOATING_MIN_WIDTH,
  VIDEO_PLAYBACK_RATES,
  applyFloatingDrag,
  applyFloatingResize,
  clampFloatingRect,
  computeInitialFloatingRect,
  formatVideoDuration,
  isCompactVideoViewport,
  isSafeVideoId,
  openVideoWithDesktopFallback,
  parseStandaloneVideoRoute,
  sanitizeVideoFileName
} from '../src/utils/videoPlayer.js';

describe('videoPlayer pure utilities', () => {
  it('formats video duration cleanly for seconds, minutes, hours, and invalid inputs', () => {
    expect(formatVideoDuration(0)).toBe('');
    expect(formatVideoDuration(-5)).toBe('');
    expect(formatVideoDuration(NaN)).toBe('');
    expect(formatVideoDuration(Infinity)).toBe('');
    expect(formatVideoDuration(7.4)).toBe('00:07');
    expect(formatVideoDuration(42)).toBe('00:42');
    expect(formatVideoDuration(85)).toBe('01:25');
    expect(formatVideoDuration(3910)).toBe('1:05:10');
    expect(VIDEO_PLAYBACK_RATES).toEqual([0.75, 1, 1.25, 1.5, 2]);
  });

  it('validates safe room/attachment IDs and blocks path traversal or injection', () => {
    expect(isSafeVideoId('room_abc-123.v1')).toBe(true);
    expect(isSafeVideoId('att987654')).toBe(true);
    expect(isSafeVideoId('')).toBe(false);
    expect(isSafeVideoId('   ')).toBe(false);
    expect(isSafeVideoId('../secret')).toBe(false);
    expect(isSafeVideoId('room/evil')).toBe(false);
    expect(isSafeVideoId('room\\evil')).toBe(false);
    expect(isSafeVideoId('room?a=1')).toBe(false);
    expect(isSafeVideoId('room#hash')).toBe(false);
    expect(isSafeVideoId('.hidden')).toBe(false);
    expect(isSafeVideoId('a'.repeat(300))).toBe(false);
  });

  it('sanitizes video file names by stripping control characters and capping length', () => {
    expect(sanitizeVideoFileName('  产品演示\r\n\t.mp4  ')).toBe('产品演示.mp4');
    expect(sanitizeVideoFileName('')).toBe('视频播放');
    expect(sanitizeVideoFileName('x'.repeat(160)).length).toBeLessThanOrEqual(120);
  });

  it('parses standalone video route strictly and rejects invalid routes or params', () => {
    expect(
      parseStandaloneVideoRoute({
        name: 'app',
        query: {
          video_window: '1',
          room: 'tok_room_1',
          att: 'att_vid_99',
          name: 'demo.mp4'
        }
      })
    ).toEqual({
      roomToken: 'tok_room_1',
      attachmentId: 'att_vid_99',
      fileName: 'demo.mp4',
      src: '/api/rooms/tok_room_1/attachments/att_vid_99',
      downloadUrl: '/api/rooms/tok_room_1/attachments/att_vid_99?download=1'
    });

    // Wrong route name
    expect(
      parseStandaloneVideoRoute({
        name: 'home',
        query: { video_window: '1', room: 'tok_1', att: 'att_1' }
      })
    ).toBeNull();

    // Missing video_window=1
    expect(
      parseStandaloneVideoRoute({
        name: 'app',
        query: { room: 'tok_1', att: 'att_1' }
      })
    ).toBeNull();

    // Malicious room/att params
    expect(
      parseStandaloneVideoRoute({
        name: 'app',
        query: { video_window: '1', room: '../etc', att: 'att_1' }
      })
    ).toBeNull();
    expect(
      parseStandaloneVideoRoute({
        name: 'app',
        query: { video_window: '1', room: 'tok_1', att: 'att/../../evil' }
      })
    ).toBeNull();
  });

  it('computes centered initial floating rect, drag clamping, resize bounds, and viewport breakpoints', () => {
    expect(isCompactVideoViewport(390)).toBe(true);
    expect(isCompactVideoViewport(768)).toBe(true);
    expect(isCompactVideoViewport(769)).toBe(false);
    expect(isCompactVideoViewport(1440)).toBe(false);

    const initLarge = computeInitialFloatingRect(1920, 1080);
    expect(initLarge.width).toBe(FLOATING_MAX_WIDTH);
    expect(initLarge.height).toBe(FLOATING_MAX_HEIGHT);
    expect(initLarge.x).toBe(Math.round((1920 - FLOATING_MAX_WIDTH) / 2));
    expect(initLarge.y).toBe(Math.round((1080 - FLOATING_MAX_HEIGHT) / 2));

    const initMedium = computeInitialFloatingRect(1000, 700);
    expect(initMedium.width).toBe(780);
    expect(initMedium.height).toBe(546);

    // Drag beyond top-left and bottom-right must clamp safely inside viewport
    const draggedOutTopLeft = applyFloatingDrag(initMedium, -5000, -5000, 1000, 700);
    expect(draggedOutTopLeft.x).toBeGreaterThanOrEqual(8);
    expect(draggedOutTopLeft.y).toBeGreaterThanOrEqual(8);

    const draggedOutBottomRight = applyFloatingDrag(initMedium, 5000, 5000, 1000, 700);
    expect(draggedOutBottomRight.x + draggedOutBottomRight.width).toBeLessThanOrEqual(1000 - 8);
    expect(draggedOutBottomRight.y + draggedOutBottomRight.height).toBeLessThanOrEqual(700 - 8);

    // Resize southeast grows up to viewport/max and shrinks down to min
    const grown = applyFloatingResize(
      { x: 100, y: 80, width: 600, height: 400 },
      'se',
      200,
      150,
      1440,
      900
    );
    expect(grown.width).toBe(800);
    expect(grown.height).toBe(550);
    expect(grown.x).toBe(100);
    expect(grown.y).toBe(80);

    const shrunk = applyFloatingResize(
      { x: 100, y: 80, width: 600, height: 400 },
      'se',
      -500,
      -500,
      1440,
      900
    );
    expect(shrunk.width).toBe(FLOATING_MIN_WIDTH);
    expect(shrunk.height).toBe(FLOATING_MIN_HEIGHT);

    // Resize west keeps right edge anchored even when clamped to min width
    const shrunkWest = applyFloatingResize(
      { x: 200, y: 80, width: 500, height: 400 },
      'w',
      400,
      0,
      1440,
      900
    );
    expect(shrunkWest.width).toBe(FLOATING_MIN_WIDTH);
    expect(shrunkWest.x + shrunkWest.width).toBe(700);

    // Window resize re-clamps oversized/offscreen rect safely
    const reclamped = clampFloatingRect({ x: 900, y: 600, width: 1080, height: 720 }, 900, 620);
    expect(reclamped.width).toBeLessThanOrEqual(900 - 16);
    expect(reclamped.height).toBeLessThanOrEqual(620 - 16);
    expect(reclamped.x).toBeGreaterThanOrEqual(8);
    expect(reclamped.y).toBeGreaterThanOrEqual(8);
  });

  it('prefers desktop native video window and seamlessly falls back to web floating player', async () => {
    const openWeb = vi.fn();

    // 1) New desktop bridge succeeds
    const okBridge = {
      openVideoPlayer: vi.fn(async () => ({ ok: true }))
    };
    const res1 = await openVideoWithDesktopFallback({
      roomToken: 'room_1',
      attachmentId: 'att_1',
      fileName: 'clip.mp4',
      desktopBridge: okBridge,
      onOpenWebFloating: openWeb
    });
    expect(res1).toEqual({ mode: 'desktop', ok: true });
    expect(okBridge.openVideoPlayer).toHaveBeenCalledWith({
      roomToken: 'room_1',
      attachmentId: 'att_1',
      fileName: 'clip.mp4'
    });
    expect(openWeb).not.toHaveBeenCalled();

    // 2) Desktop bridge returns { ok: false } -> falls back to Web floating
    const failBridge = {
      openVideoPlayer: vi.fn(async () => ({ ok: false, error: 'failed' }))
    };
    const res2 = await openVideoWithDesktopFallback({
      roomToken: 'room_1',
      attachmentId: 'att_1',
      fileName: 'clip.mp4',
      desktopBridge: failBridge,
      onOpenWebFloating: openWeb
    });
    expect(res2).toEqual({ mode: 'web', ok: true, fallback: true });
    expect(openWeb).toHaveBeenCalledTimes(1);

    // 3) Desktop bridge throws -> falls back to Web floating
    const throwBridge = {
      openVideoPlayer: vi.fn(async () => {
        throw new Error('ipc boom');
      })
    };
    const res3 = await openVideoWithDesktopFallback({
      roomToken: 'room_1',
      attachmentId: 'att_1',
      fileName: 'clip.mp4',
      desktopBridge: throwBridge,
      onOpenWebFloating: openWeb
    });
    expect(res3).toEqual({ mode: 'web', ok: true, fallback: true });
    expect(openWeb).toHaveBeenCalledTimes(2);

    // 4) Normal browser / legacy v2.5.14 desktop (no openVideoPlayer) -> opens Web floating directly
    const res4 = await openVideoWithDesktopFallback({
      roomToken: 'room_1',
      attachmentId: 'att_1',
      fileName: 'clip.mp4',
      desktopBridge: { getVersion: () => '2.5.14' },
      onOpenWebFloating: openWeb
    });
    expect(res4).toEqual({ mode: 'web', ok: true, fallback: false });
    expect(openWeb).toHaveBeenCalledTimes(3);
  });

  it('verifies App.vue standalone isolation and ChatWorkspace preview card contract', () => {
    const appSrc = readFileSync(resolve(process.cwd(), 'src/App.vue'), 'utf8');
    expect(appSrc).toContain('parseStandaloneVideoRoute');
    expect(appSrc).toContain('VideoPlayerWindow');
    expect(appSrc).toContain('mode="standalone"');

    const wsSrc = readFileSync(resolve(process.cwd(), 'src/components/ChatWorkspace.vue'), 'utf8');
    expect(wsSrc).toContain('msg-video-card');
    expect(wsSrc).toContain('VideoPlayerWindow');
    expect(wsSrc).toContain('openVideoWithDesktopFallback');
    expect(wsSrc).not.toMatch(/<video[\s\S]{0,180}class="msg-video"[\s\S]{0,120}controls/);
  });
});
