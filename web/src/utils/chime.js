/**
 * Singleton Web Audio gentle chime player for incoming chat notifications.
 *
 * Prevents Chromium renderer CPU/thread/handle leaks caused by creating a new
 * AudioContext per chime without closing it:
 * - Lazily creates and reuses a single module-level AudioContext (recreating if closed)
 * - Disconnects OscillatorNode & GainNode immediately in osc.onended
 * - Throttles high-frequency message bursts (default 400ms)
 * - Auto-suspends the AudioContext after idle period (default 2.5s) so audio thread CPU drops to 0
 * - Exposes suspendGentleChime() (for mute) and disposeGentleChime() (for unmount / beforeunload)
 */

export const CHIME_THROTTLE_MS = 400;
export const CHIME_IDLE_SUSPEND_MS = 2500;
export const CHIME_DURATION_SEC = 0.18;
export const CHIME_FREQUENCY_HZ = 880;
export const CHIME_INITIAL_GAIN = 0.06;
export const CHIME_END_GAIN = 0.001;

function defaultGetAudioContextCtor() {
  if (typeof window === 'undefined' || !window) return null;
  return window.AudioContext || window.webkitAudioContext || null;
}

export function createChimePlayer({
  getAudioContextCtor = defaultGetAudioContextCtor,
  throttleMs = CHIME_THROTTLE_MS,
  idleSuspendMs = CHIME_IDLE_SUSPEND_MS,
  now = () => Date.now()
} = {}) {
  let audioCtx = null;
  let idleSuspendTimer = null;
  let lastPlayAt = null;
  let lifecycleEpoch = 0;

  function clearIdleSuspendTimer() {
    if (idleSuspendTimer !== null) {
      clearTimeout(idleSuspendTimer);
      idleSuspendTimer = null;
    }
  }

  function ensureAudioContext() {
    if (audioCtx && audioCtx.state !== 'closed') {
      return audioCtx;
    }
    audioCtx = null;
    const AudioCtx = typeof getAudioContextCtor === 'function' ? getAudioContextCtor() : null;
    if (typeof AudioCtx !== 'function') {
      return null;
    }
    try {
      audioCtx = new AudioCtx();
      return audioCtx;
    } catch {
      audioCtx = null;
      return null;
    }
  }

  function suspendContextSafely(ctx) {
    if (!ctx || ctx !== audioCtx) return;
    if (ctx.state === 'closed' || ctx.state === 'suspended') return;
    if (typeof ctx.suspend !== 'function') return;
    try {
      const res = ctx.suspend();
      if (res && typeof res.catch === 'function') {
        res.catch(() => {});
      }
    } catch {}
  }

  function scheduleIdleSuspend(ctx, delayMs) {
    clearIdleSuspendTimer();
    const waitMs = Number.isFinite(Number(delayMs)) ? Math.max(0, Number(delayMs)) : CHIME_IDLE_SUSPEND_MS;
    idleSuspendTimer = setTimeout(() => {
      idleSuspendTimer = null;
      suspendContextSafely(ctx);
    }, waitMs);
  }

  function triggerTone(ctx) {
    if (!ctx || ctx.state === 'closed') return false;
    let osc = null;
    let gain = null;
    try {
      osc = ctx.createOscillator();
      gain = ctx.createGain();
      const startTime = Number.isFinite(ctx.currentTime) ? ctx.currentTime : 0;
      const endTime = startTime + CHIME_DURATION_SEC;

      osc.type = 'sine';
      osc.frequency.setValueAtTime(CHIME_FREQUENCY_HZ, startTime);
      gain.gain.setValueAtTime(CHIME_INITIAL_GAIN, startTime);
      gain.gain.exponentialRampToValueAtTime(CHIME_END_GAIN, endTime);

      let disconnected = false;
      const cleanupNodes = () => {
        if (disconnected) return;
        disconnected = true;
        try {
          osc.onended = null;
        } catch {}
        try {
          osc.disconnect();
        } catch {}
        try {
          gain.disconnect();
        } catch {}
      };

      osc.onended = cleanupNodes;
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(startTime);
      osc.stop(endTime);
      return true;
    } catch {
      try {
        if (osc) {
          osc.onended = null;
          osc.disconnect();
        }
      } catch {}
      try {
        if (gain) {
          gain.disconnect();
        }
      } catch {}
      return false;
    }
  }

  function play(options = {}) {
    const effectiveThrottle = options.throttleMs !== undefined ? options.throttleMs : throttleMs;
    const effectiveIdleSuspend = options.idleSuspendMs !== undefined ? options.idleSuspendMs : idleSuspendMs;
    const minGap = Number.isFinite(Number(effectiveThrottle))
      ? Math.max(0, Number(effectiveThrottle))
      : CHIME_THROTTLE_MS;
    const currentNow = Number(now());

    if (lastPlayAt !== null && minGap > 0 && currentNow - lastPlayAt < minGap) {
      return false;
    }

    const ctx = ensureAudioContext();
    if (!ctx) return false;
    lastPlayAt = currentNow;

    if (ctx.state === 'suspended' && typeof ctx.resume === 'function') {
      const epoch = lifecycleEpoch;
      scheduleIdleSuspend(ctx, effectiveIdleSuspend);
      try {
        const resumeResult = ctx.resume();
        if (resumeResult && typeof resumeResult.then === 'function') {
          resumeResult
            .then(() => {
              if (epoch !== lifecycleEpoch) {
                if (ctx === audioCtx && ctx.state === 'running') {
                  suspendContextSafely(ctx);
                }
                return;
              }
              if (ctx !== audioCtx || ctx.state === 'closed') {
                return;
              }
              if (triggerTone(ctx)) {
                scheduleIdleSuspend(ctx, effectiveIdleSuspend);
              }
            })
            .catch(() => {
              if (epoch === lifecycleEpoch) {
                clearIdleSuspendTimer();
              }
            });
          return true;
        }
      } catch {
        clearIdleSuspendTimer();
        return false;
      }

      if (epoch !== lifecycleEpoch || ctx !== audioCtx || ctx.state === 'closed') {
        return false;
      }
    }

    const started = triggerTone(ctx);
    if (started) {
      scheduleIdleSuspend(ctx, effectiveIdleSuspend);
    }
    return started;
  }

  function suspend() {
    lifecycleEpoch += 1;
    clearIdleSuspendTimer();
    suspendContextSafely(audioCtx);
  }

  function dispose() {
    lifecycleEpoch += 1;
    clearIdleSuspendTimer();
    lastPlayAt = null;
    const ctx = audioCtx;
    audioCtx = null;
    if (ctx && ctx.state !== 'closed' && typeof ctx.close === 'function') {
      try {
        const res = ctx.close();
        if (res && typeof res.catch === 'function') {
          res.catch(() => {});
        }
      } catch {}
    }
  }

  return {
    play,
    suspend,
    dispose
  };
}

const defaultPlayer = createChimePlayer();

export function playGentleChime(options) {
  return defaultPlayer.play(options);
}

export function suspendGentleChime() {
  defaultPlayer.suspend();
}

export function disposeGentleChime() {
  defaultPlayer.dispose();
}
