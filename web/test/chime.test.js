import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  CHIME_DURATION_SEC,
  CHIME_FREQUENCY_HZ,
  CHIME_IDLE_SUSPEND_MS,
  CHIME_THROTTLE_MS,
  createChimePlayer,
  disposeGentleChime,
  playGentleChime,
  suspendGentleChime
} from '../src/utils/chime.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createMockAudioContextFactory({
  initialState = 'running',
  resumeBehavior = 'resolve',
  suspendBehavior = 'resolve',
  closeBehavior = 'resolve',
  oscDisconnectThrows = false
} = {}) {
  const instances = [];

  class MockAudioContext {
    constructor() {
      this.state = initialState;
      this.currentTime = 1.25;
      this.destination = { kind: 'destination' };
      this.oscillators = [];
      this.gains = [];

      this.createOscillator = vi.fn(() => {
        const osc = {
          type: '',
          frequency: { setValueAtTime: vi.fn() },
          connect: vi.fn(),
          disconnect: vi.fn(() => {
            if (oscDisconnectThrows) {
              throw new Error('disconnect failed');
            }
          }),
          start: vi.fn(),
          stop: vi.fn(),
          onended: null
        };
        this.oscillators.push(osc);
        return osc;
      });

      this.createGain = vi.fn(() => {
        const gain = {
          gain: {
            setValueAtTime: vi.fn(),
            exponentialRampToValueAtTime: vi.fn()
          },
          connect: vi.fn(),
          disconnect: vi.fn()
        };
        this.gains.push(gain);
        return gain;
      });

      this.resume = vi.fn(() => {
        if (resumeBehavior === 'reject') {
          return Promise.reject(new Error('NotAllowedError'));
        }
        if (resumeBehavior === 'deferred') {
          let resolveFn;
          const p = new Promise((resolve) => {
            resolveFn = () => {
              if (this.state !== 'closed') {
                this.state = 'running';
              }
              resolve();
            };
          });
          this._resolveNextResume = resolveFn;
          return p;
        }
        if (this.state !== 'closed') {
          this.state = 'running';
        }
        return Promise.resolve();
      });

      this.suspend = vi.fn(() => {
        if (suspendBehavior === 'reject') {
          return Promise.reject(new Error('suspend failed'));
        }
        if (this.state !== 'closed') {
          this.state = 'suspended';
        }
        return Promise.resolve();
      });

      this.close = vi.fn(() => {
        this.state = 'closed';
        if (closeBehavior === 'reject') {
          return Promise.reject(new Error('close failed'));
        }
        return Promise.resolve();
      });

      instances.push(this);
    }
  }

  return { MockAudioContext, instances };
}

describe('Gentle Chime Singleton AudioContext & Leak Prevention (Issue #256)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-25T10:00:00.000Z'));
    disposeGentleChime();
  });

  afterEach(() => {
    disposeGentleChime();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('exports expected default timing and tone constants', () => {
    expect(CHIME_THROTTLE_MS).toBe(400);
    expect(CHIME_IDLE_SUSPEND_MS).toBe(2500);
    expect(CHIME_DURATION_SEC).toBe(0.18);
    expect(CHIME_FREQUENCY_HZ).toBe(880);
  });

  it('reuses a single AudioContext across multiple chimes and preserves 880Hz sine 0.18s envelope', () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext
    });

    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(1);
    const ctx = instances[0];
    expect(ctx.oscillators).toHaveLength(1);
    expect(ctx.gains).toHaveLength(1);

    const osc = ctx.oscillators[0];
    const gain = ctx.gains[0];
    expect(osc.type).toBe('sine');
    expect(osc.frequency.setValueAtTime).toHaveBeenCalledWith(880, 1.25);
    expect(gain.gain.setValueAtTime).toHaveBeenCalledWith(0.06, 1.25);
    expect(gain.gain.exponentialRampToValueAtTime).toHaveBeenCalledWith(0.001, 1.25 + 0.18);
    expect(osc.connect).toHaveBeenCalledWith(gain);
    expect(gain.connect).toHaveBeenCalledWith(ctx.destination);
    expect(osc.start).toHaveBeenCalledWith(1.25);
    expect(osc.stop).toHaveBeenCalledWith(1.25 + 0.18);

    // Subsequent triggers after throttle window MUST reuse the exact same AudioContext
    vi.advanceTimersByTime(500);
    expect(player.play()).toBe(true);
    vi.advanceTimersByTime(500);
    expect(player.play()).toBe(true);

    expect(instances).toHaveLength(1);
    expect(ctx.oscillators).toHaveLength(3);
    expect(ctx.gains).toHaveLength(3);

    player.dispose();
  });

  it('disconnects oscillator and gain nodes on osc.onended safely and idempotently', () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext
    });

    player.play();
    const ctx = instances[0];
    const osc = ctx.oscillators[0];
    const gain = ctx.gains[0];

    expect(typeof osc.onended).toBe('function');
    const handler = osc.onended;
    handler();
    expect(osc.disconnect).toHaveBeenCalledTimes(1);
    expect(gain.disconnect).toHaveBeenCalledTimes(1);
    expect(osc.onended).toBeNull();

    // Calling captured handler again MUST be a safe no-op
    handler();
    expect(osc.disconnect).toHaveBeenCalledTimes(1);
    expect(gain.disconnect).toHaveBeenCalledTimes(1);

    // Even if osc.disconnect() throws, gain.disconnect() MUST still be called without throwing
    const throwingFactory = createMockAudioContextFactory({ oscDisconnectThrows: true });
    const player2 = createChimePlayer({
      getAudioContextCtor: () => throwingFactory.MockAudioContext
    });
    player2.play();
    const ctx2 = throwingFactory.instances[0];
    expect(() => ctx2.oscillators[0].onended()).not.toThrow();
    expect(ctx2.oscillators[0].disconnect).toHaveBeenCalledTimes(1);
    expect(ctx2.gains[0].disconnect).toHaveBeenCalledTimes(1);

    player.dispose();
    player2.dispose();
  });

  it('throttles rapid burst chimes within the 400ms window and allows playback once elapsed', () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext,
      throttleMs: 400
    });

    expect(player.play()).toBe(true);
    vi.advanceTimersByTime(50);
    expect(player.play()).toBe(false);
    vi.advanceTimersByTime(150);
    expect(player.play()).toBe(false);
    vi.advanceTimersByTime(199); // t = 399ms
    expect(player.play()).toBe(false);

    expect(instances).toHaveLength(1);
    expect(instances[0].oscillators).toHaveLength(1);

    // At t = 400ms throttle window opens
    vi.advanceTimersByTime(1);
    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(1);
    expect(instances[0].oscillators).toHaveLength(2);

    player.dispose();
  });

  it('auto-suspends idle AudioContext after 2.5s and resets debounce timer on continuous triggers', () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext,
      throttleMs: 400,
      idleSuspendMs: 2500
    });

    // Trigger #1 at t=0
    expect(player.play()).toBe(true);
    const ctx = instances[0];

    // Advance 1500ms -> still active, not suspended
    vi.advanceTimersByTime(1500);
    expect(ctx.suspend).not.toHaveBeenCalled();

    // Trigger #2 at t=1500ms -> resets debounce timer to t=4000ms
    expect(player.play()).toBe(true);
    expect(ctx.oscillators).toHaveLength(2);

    // At t=2500ms (original deadline) -> MUST NOT suspend yet
    vi.advanceTimersByTime(1000);
    expect(ctx.suspend).not.toHaveBeenCalled();

    // At t=3999ms -> still NOT suspended
    vi.advanceTimersByTime(1499);
    expect(ctx.suspend).not.toHaveBeenCalled();

    // At t=4000ms (2500ms after Trigger #2) -> auto-suspends once
    vi.advanceTimersByTime(1);
    expect(ctx.suspend).toHaveBeenCalledTimes(1);
    expect(ctx.state).toBe('suspended');

    player.dispose();
  });

  it('resumes a suspended AudioContext before playing without constructing a new context', async () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory({
      resumeBehavior: 'deferred'
    });
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext,
      throttleMs: 400,
      idleSuspendMs: 2500
    });

    // Play once and let it auto-suspend
    expect(player.play()).toBe(true);
    const ctx = instances[0];
    vi.advanceTimersByTime(2500);
    expect(ctx.suspend).toHaveBeenCalledTimes(1);
    expect(ctx.state).toBe('suspended');

    // Trigger again while suspended: MUST call resume() first and NOT create a new context or oscillator yet
    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(1);
    expect(ctx.resume).toHaveBeenCalledTimes(1);
    expect(ctx.oscillators).toHaveLength(1);

    // Once resume() resolves, oscillator is created and played
    ctx._resolveNextResume();
    await Promise.resolve();
    expect(ctx.oscillators).toHaveLength(2);
    expect(ctx.oscillators[1].start).toHaveBeenCalledTimes(1);

    // Idle timer re-armed -> suspends again after 2500ms
    vi.advanceTimersByTime(2500);
    expect(ctx.suspend).toHaveBeenCalledTimes(2);

    player.dispose();
  });

  it('swallows rejected resume() safely without creating oscillator or throwing unhandled rejections', async () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory({
      initialState: 'suspended',
      resumeBehavior: 'reject'
    });
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext
    });

    expect(() => player.play()).not.toThrow();
    expect(instances).toHaveLength(1);
    expect(instances[0].resume).toHaveBeenCalledTimes(1);

    await Promise.resolve();
    await Promise.resolve();
    expect(instances[0].oscillators).toHaveLength(0);

    player.dispose();
  });

  it('suspend() immediately suspends running context, cancels idle timer, and aborts pending resume playback', async () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext,
      idleSuspendMs: 2500
    });

    // Calling suspend before any play is a safe no-op
    expect(() => player.suspend()).not.toThrow();

    player.play();
    const ctx = instances[0];
    player.suspend();
    expect(ctx.suspend).toHaveBeenCalledTimes(1);
    expect(ctx.state).toBe('suspended');

    // Idle timer was cancelled -> advancing time does not invoke suspend again
    vi.advanceTimersByTime(5000);
    expect(ctx.suspend).toHaveBeenCalledTimes(1);

    // If muted/suspended while a deferred resume() is in flight, resolved resume MUST NOT play sound
    const deferredFactory = createMockAudioContextFactory({
      initialState: 'suspended',
      resumeBehavior: 'deferred'
    });
    const player2 = createChimePlayer({
      getAudioContextCtor: () => deferredFactory.MockAudioContext
    });
    player2.play();
    const ctx2 = deferredFactory.instances[0];
    player2.suspend();
    ctx2._resolveNextResume();
    await Promise.resolve();
    expect(ctx2.oscillators).toHaveLength(0);
    // And if resume transitioned context to running after mute, it re-suspends cleanly
    expect(ctx2.suspend).toHaveBeenCalledTimes(1);
    expect(ctx2.state).toBe('suspended');

    player.dispose();
    player2.dispose();
  });

  it('dispose() clears timers, closes context, and allows clean reconstruction on next trigger', () => {
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    const player = createChimePlayer({
      getAudioContextCtor: () => MockAudioContext,
      idleSuspendMs: 2500
    });

    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(1);
    const firstCtx = instances[0];

    player.dispose();
    expect(firstCtx.close).toHaveBeenCalledTimes(1);
    expect(firstCtx.state).toBe('closed');

    // Timer was cleared -> advancing time does NOT call suspend on closed context
    vi.advanceTimersByTime(5000);
    expect(firstCtx.suspend).not.toHaveBeenCalled();

    // Repeated dispose is safe and idempotent
    expect(() => player.dispose()).not.toThrow();
    expect(firstCtx.close).toHaveBeenCalledTimes(1);

    // Next trigger cleanly reconstructs a fresh AudioContext immediately (throttle reset)
    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(2);
    expect(instances[1]).not.toBe(firstCtx);
    expect(instances[1].oscillators).toHaveLength(1);

    // If context transitions to closed externally, next trigger also recreates cleanly
    instances[1].state = 'closed';
    vi.advanceTimersByTime(500);
    expect(player.play()).toBe(true);
    expect(instances).toHaveLength(3);
    expect(instances[2].oscillators).toHaveLength(1);

    player.dispose();
  });

  it('module-level singleton supports window.AudioContext, webkitAudioContext fallback, and headless no-op', () => {
    // Without window / AudioContext -> safe no-op returning false
    vi.stubGlobal('window', undefined);
    expect(playGentleChime()).toBe(false);

    // Fallback to window.webkitAudioContext
    const { MockAudioContext, instances } = createMockAudioContextFactory();
    vi.stubGlobal('window', { webkitAudioContext: MockAudioContext });

    expect(playGentleChime()).toBe(true);
    expect(instances).toHaveLength(1);

    // Mute via module-level suspendGentleChime()
    suspendGentleChime();
    expect(instances[0].suspend).toHaveBeenCalledTimes(1);

    // Cleanup via module-level disposeGentleChime()
    disposeGentleChime();
    expect(instances[0].close).toHaveBeenCalledTimes(1);
  });

  it('wires ChatShellApp.vue to utils/chime.js with mute suspend, beforeunload, and unmount disposal, and guards LoginScreen.vue QR polling', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain("from '../utils/chime.js'");
    expect(shell).not.toContain('new AudioCtx(');
    expect(shell).toContain('suspendGentleChime');
    expect(shell).toContain('disposeGentleChime');
    expect(shell).toContain("window.addEventListener('beforeunload', disposeGentleChime)");
    expect(shell).toContain("window.removeEventListener('beforeunload', disposeGentleChime)");

    const login = fs.readFileSync(path.join(webSrc, 'components', 'LoginScreen.vue'), 'utf8');
    expect(login).toContain('qrSessionSeq');
    expect(login).toContain('isUnmounted');
  });
});
