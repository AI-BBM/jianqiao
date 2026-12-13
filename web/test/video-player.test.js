import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it, vi } from 'vitest';
import {
  FLOATING_MAX_HEIGHT,
  FLOATING_MAX_WIDTH,
  FLOATING_MIN_HEIGHT,
  FLOATING_MIN_WIDTH,
  VIDEO_LOAD_TIMEOUT_MS,
  VIDEO_PLAYBACK_RATES,
  applyFloatingDrag,
  applyFloatingResize,
  clampFloatingRect,
  classifyVideoMediaError,
  computeInitialFloatingRect,
  formatVideoDuration,
  isCompactVideoViewport,
  isSafeVideoId,
  isVideoElementReady,
  openVideoWithDesktopFallback,
  parseStandaloneVideoLocation,
  parseStandaloneVideoRoute,
  resolveAppShellView,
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

  it('parses standalone video location directly before vue-router isReady() and resolves app shell view safely', () => {
    // 1) Direct window.location parsing works even before vue-router matches routes
    expect(
      parseStandaloneVideoLocation({
        pathname: '/app',
        search: '?video_window=1&room=tok_room_1&att=att_vid_99&name=buai_karaoke_v2.mp4'
      })
    ).toEqual({
      roomToken: 'tok_room_1',
      attachmentId: 'att_vid_99',
      fileName: 'buai_karaoke_v2.mp4',
      src: '/api/rooms/tok_room_1/attachments/att_vid_99',
      downloadUrl: '/api/rooms/tok_room_1/attachments/att_vid_99?download=1'
    });

    expect(
      parseStandaloneVideoLocation({
        pathname: '/r/tok_room_1',
        search: '?video_window=1&room=tok_room_1&att=att_vid_99'
      })
    ).toBeNull();

    expect(
      parseStandaloneVideoLocation({
        pathname: '/app',
        search: '?video_window=1&room=../evil&att=att_vid_99'
      })
    ).toBeNull();

    // 2) Before router.isReady() (START_LOCATION: name is undefined, matched is empty):
    //    - standalone video URL MUST resolve directly to 'video' (NEVER 'chat'!)
    const startLoc = { name: undefined, path: '/', query: {}, matched: [] };
    const preReadyVideo = resolveAppShellView(startLoc, {
      pathname: '/app',
      search: '?video_window=1&room=room_huiben&att=att_vid1&name=sample.mp4'
    });
    expect(preReadyVideo.view).toBe('video');
    expect(preReadyVideo.video?.roomToken).toBe('room_huiben');
    expect(preReadyVideo.video?.attachmentId).toBe('att_vid1');
    expect(preReadyVideo.video?.fileName).toBe('sample.mp4');

    //    - non-video URL before router.isReady() MUST resolve to 'pending' (NEVER prematurely mount ChatShellApp!)
    expect(resolveAppShellView(startLoc, { pathname: '/app', search: '' })).toEqual({
      view: 'pending',
      video: null
    });
    expect(resolveAppShellView(startLoc, { pathname: '/', search: '' })).toEqual({
      view: 'pending',
      video: null
    });

    // 3) After router.isReady():
    expect(
      resolveAppShellView({
        name: 'app',
        path: '/app',
        query: { video_window: '1', room: 'r1', att: 'a1', name: 'clip.mp4' },
        matched: [{}]
      })
    ).toMatchObject({
      view: 'video',
      video: { roomToken: 'r1', attachmentId: 'a1', fileName: 'clip.mp4' }
    });

    expect(resolveAppShellView({ name: 'home', path: '/', query: {}, matched: [{}] })).toEqual({
      view: 'landing',
      video: null
    });

    expect(resolveAppShellView({ name: 'app', path: '/app', query: {}, matched: [{}] })).toEqual({
      view: 'chat',
      video: null
    });

    expect(
      resolveAppShellView({ name: 'room', path: '/r/r1', params: { token: 'r1' }, query: {}, matched: [{}] })
    ).toEqual({
      view: 'chat',
      video: null
    });

    // Invalid params on /app?video_window=1 must still be rejected cleanly
    expect(
      resolveAppShellView({
        name: 'app',
        path: '/app',
        query: { video_window: '1', room: '../bad', att: 'a1' },
        matched: [{}]
      })
    ).toEqual({
      view: 'chat',
      video: null
    });
  });

  it('classifies video media error codes, timeout, and readyState accurately', () => {
    expect(VIDEO_LOAD_TIMEOUT_MS).toBeGreaterThanOrEqual(10000);
    expect(classifyVideoMediaError(1)).toContain('中断');
    expect(classifyVideoMediaError(2)).toContain('网络');
    expect(classifyVideoMediaError(3)).toContain('解码');
    expect(classifyVideoMediaError(4)).toContain('格式');
    expect(classifyVideoMediaError('timeout')).toContain('超时');
    expect(classifyVideoMediaError(0)).toContain('下载');

    expect(isVideoElementReady(null)).toBe(false);
    expect(isVideoElementReady({ readyState: 0 })).toBe(false);
    expect(isVideoElementReady({ readyState: 1 })).toBe(false);
    expect(isVideoElementReady({ readyState: 2 })).toBe(true);
    expect(isVideoElementReady({ readyState: 4 })).toBe(true);
  });

  it('verifies main.js router.isReady() gate, App.vue isolation, index.html title/page init, ChatShellApp unmount guard, and VideoPlayerWindow resilience', () => {
    const mainSrc = readFileSync(resolve(process.cwd(), 'src/main.js'), 'utf8');
    expect(mainSrc).toContain('router.isReady()');
    expect(mainSrc).toContain('parseStandaloneVideoLocation');

    const appSrc = readFileSync(resolve(process.cwd(), 'src/App.vue'), 'utf8');
    expect(appSrc).toContain('resolveAppShellView');
    expect(appSrc).toContain('VideoPlayerWindow');
    expect(appSrc).toContain('mode="standalone"');
    expect(appSrc).toContain("appView.view === 'chat'");
    expect(appSrc).not.toMatch(/<ChatShellApp\s+v-else\s*\/>/);

    const indexHtml = readFileSync(resolve(process.cwd(), 'index.html'), 'utf8');
    expect(indexHtml).toContain('video_window');
    expect(indexHtml).toContain('video-player');

    const shellSrc = readFileSync(resolve(process.cwd(), 'src/components/ChatShellApp.vue'), 'utf8');
    expect(shellSrc).toContain('isUnmounted');
    expect(shellSrc).toContain('hasOpenVideoPlayer');

    const playerSrc = readFileSync(resolve(process.cwd(), 'src/components/VideoPlayerWindow.vue'), 'utf8');
    expect(playerSrc).toContain('classifyVideoMediaError');
    expect(playerSrc).toContain('VIDEO_LOAD_TIMEOUT_MS');
    expect(playerSrc).toContain('@loadedmetadata');
    expect(playerSrc).toContain('@canplaythrough');
    expect(playerSrc).toContain('@timeupdate');
    expect(playerSrc).toContain('@stalled');
    expect(playerSrc).toContain("mode: 'preview'");

    const wsSrc = readFileSync(resolve(process.cwd(), 'src/components/ChatWorkspace.vue'), 'utf8');
    expect(wsSrc).toContain('msg-video-card');
    expect(wsSrc).toContain('VideoPlayerWindow');
    expect(wsSrc).toContain('openVideoWithDesktopFallback');
    expect(wsSrc).toContain('hasOpenVideoPlayer');
    expect(wsSrc).not.toMatch(/<video[\s\S]{0,180}class="msg-video"[\s\S]{0,120}controls/);
  });
});
