<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import {
  VIDEO_LOAD_TIMEOUT_MS,
  VIDEO_PLAYBACK_RATES,
  applyFloatingDrag,
  applyFloatingResize,
  clampFloatingRect,
  classifyVideoMediaError,
  computeInitialFloatingRect,
  isCompactVideoViewport,
  isSafeVideoId,
  isVideoElementReady,
  sanitizeVideoFileName
} from '../utils/videoPlayer.js';

const props = defineProps({
  mode: {
    type: String,
    default: 'floating',
    validator: (v) => v === 'floating' || v === 'standalone'
  },
  src: { type: String, required: true },
  downloadUrl: { type: String, default: '' },
  roomToken: { type: String, default: '' },
  attachmentId: { type: String, default: '' },
  fileName: { type: String, default: '视频播放' },
  fileSizeText: { type: String, default: '' }
});

const emit = defineEmits(['close']);

const shellRef = ref(null);
const videoRef = ref(null);

const viewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1280);
const viewportHeight = ref(typeof window !== 'undefined' ? window.innerHeight : 800);
const rect = ref(computeInitialFloatingRect(viewportWidth.value, viewportHeight.value));
const isMaximized = ref(false);
const isFullscreen = ref(false);
const isLoading = ref(true);
const loadError = ref('');
const playbackRate = ref(1);
const rateMenuOpen = ref(false);
const alwaysOnTop = ref(false);
const downloading = ref(false);
const openingNative = ref(false);
const downloadHint = ref('');
const videoReloadKey = ref(0);

let interactionMode = ''; // 'drag' | 'resize'
let resizeHandle = 'se';
let pointerStartX = 0;
let pointerStartY = 0;
let rectStartSnapshot = null;
let downloadHintTimer = null;
let loadWatchdogTimer = null;

const isStandalone = computed(() => props.mode === 'standalone');
const isCompact = computed(() => !isStandalone.value && isCompactVideoViewport(viewportWidth.value));
const displayFileName = computed(() => sanitizeVideoFileName(props.fileName, '视频播放'));
const effectiveDownloadUrl = computed(() => props.downloadUrl || props.src);

const canUseDesktopDownload = computed(() => {
  if (typeof window === 'undefined') return false;
  return (
    typeof window.jianqiaoDesktop?.openOrDownloadAttachment === 'function' &&
    isSafeVideoId(props.roomToken) &&
    isSafeVideoId(props.attachmentId)
  );
});

const canToggleAlwaysOnTop = computed(() => {
  if (!isStandalone.value || typeof window === 'undefined') return false;
  return typeof window.jianqiaoDesktop?.setVideoWindowAlwaysOnTop === 'function';
});

const floatingBoxStyle = computed(() => {
  if (isStandalone.value || isCompact.value) return {};
  if (isMaximized.value) {
    return {
      left: '12px',
      top: '12px',
      width: 'calc(100vw - 24px)',
      height: 'calc(100dvh - 24px)'
    };
  }
  return {
    left: `${rect.value.x}px`,
    top: `${rect.value.y}px`,
    width: `${rect.value.width}px`,
    height: `${rect.value.height}px`
  };
});

function showDownloadHint(text) {
  downloadHint.value = text;
  if (downloadHintTimer) clearTimeout(downloadHintTimer);
  downloadHintTimer = setTimeout(() => {
    downloadHint.value = '';
    downloadHintTimer = null;
  }, 2800);
}

function pauseAndCleanupVideo() {
  const el = videoRef.value;
  if (!el) return;
  try {
    el.pause();
  } catch {}
}

function requestClose() {
  pauseAndCleanupVideo();
  rateMenuOpen.value = false;
  if (isStandalone.value) {
    if (typeof window !== 'undefined' && typeof window.jianqiaoDesktop?.closeVideoPlayerWindow === 'function') {
      window.jianqiaoDesktop.closeVideoPlayerWindow().catch(() => {});
      return;
    }
    try {
      window.close();
    } catch {}
  }
  emit('close');
}

function clearLoadWatchdog() {
  if (loadWatchdogTimer) {
    clearTimeout(loadWatchdogTimer);
    loadWatchdogTimer = null;
  }
}

function startLoadWatchdog() {
  clearLoadWatchdog();
  loadWatchdogTimer = setTimeout(() => {
    loadWatchdogTimer = null;
    const el = videoRef.value;
    if (isVideoElementReady(el)) {
      handleVideoCanPlay();
      return;
    }
    if (isLoading.value && !loadError.value) {
      isLoading.value = false;
      loadError.value = classifyVideoMediaError('timeout');
    }
  }, VIDEO_LOAD_TIMEOUT_MS);
}

function handleVideoMetadata() {
  const el = videoRef.value;
  if (!el) return;
  el.playbackRate = playbackRate.value;
  if (isVideoElementReady(el)) {
    handleVideoCanPlay();
  }
}

function handleVideoCanPlay() {
  clearLoadWatchdog();
  isLoading.value = false;
  loadError.value = '';
  const el = videoRef.value;
  if (el) {
    el.playbackRate = playbackRate.value;
  }
}

function handleVideoProgress() {
  if (isLoading.value) {
    handleVideoCanPlay();
  }
}

function handleVideoWaiting() {
  if (!loadError.value && !isVideoElementReady(videoRef.value)) {
    isLoading.value = true;
    startLoadWatchdog();
  }
}

function handleVideoStalled() {
  if (!loadError.value && !isVideoElementReady(videoRef.value)) {
    startLoadWatchdog();
  }
}

function handleVideoError() {
  clearLoadWatchdog();
  isLoading.value = false;
  const code = videoRef.value?.error?.code || 0;
  loadError.value = classifyVideoMediaError(code);
}

function startPlaybackForCurrentElement() {
  const el = videoRef.value;
  if (!el) return;
  el.playbackRate = playbackRate.value;
  if (isVideoElementReady(el)) {
    handleVideoCanPlay();
  } else {
    startLoadWatchdog();
  }
  try {
    const playPromise = el.play();
    if (playPromise && typeof playPromise.catch === 'function') {
      playPromise.catch((err) => {
        if (err && err.name === 'NotAllowedError') {
          // Autoplay blocked without user gesture: reveal native controls instead of spinning forever
          if (el.readyState >= 1) {
            clearLoadWatchdog();
            isLoading.value = false;
          }
        }
      });
    }
  } catch {}
}

function retryLoadVideo() {
  clearLoadWatchdog();
  loadError.value = '';
  isLoading.value = true;
  videoReloadKey.value += 1;
  nextTick(() => {
    startPlaybackForCurrentElement();
  });
}

function selectPlaybackRate(rate) {
  playbackRate.value = rate;
  rateMenuOpen.value = false;
  if (videoRef.value) {
    videoRef.value.playbackRate = rate;
  }
}

function toggleMaximize() {
  if (isStandalone.value || isCompact.value) return;
  isMaximized.value = !isMaximized.value;
  if (!isMaximized.value) {
    rect.value = clampFloatingRect(rect.value, viewportWidth.value, viewportHeight.value);
  }
}

function handleHeaderDblClick(ev) {
  if (ev?.target?.closest?.('button, a, .vpw-rate-popover')) return;
  toggleMaximize();
}

async function toggleAlwaysOnTop() {
  if (!canToggleAlwaysOnTop.value) return;
  const nextFlag = !alwaysOnTop.value;
  try {
    const res = await window.jianqiaoDesktop.setVideoWindowAlwaysOnTop(nextFlag);
    if (res && res.ok) {
      alwaysOnTop.value = Boolean(res.alwaysOnTop);
    }
  } catch {}
}

async function toggleFullscreen() {
  const target = shellRef.value || videoRef.value;
  if (!target || typeof document === 'undefined') return;
  try {
    if (document.fullscreenElement) {
      await document.exitFullscreen();
    } else if (typeof target.requestFullscreen === 'function') {
      await target.requestFullscreen();
    } else if (videoRef.value && typeof videoRef.value.webkitEnterFullscreen === 'function') {
      videoRef.value.webkitEnterFullscreen();
    }
  } catch {}
}

function handleFullscreenChange() {
  if (typeof document === 'undefined') return;
  isFullscreen.value = Boolean(document.fullscreenElement);
}

async function handleOpenNativePlayerClick() {
  if (!canUseDesktopDownload.value || openingNative.value) return;
  openingNative.value = true;
  try {
    const res = await window.jianqiaoDesktop.openOrDownloadAttachment({
      roomToken: props.roomToken,
      attachmentId: props.attachmentId,
      fileName: displayFileName.value,
      mode: 'preview'
    });
    if (res && res.ok) {
      showDownloadHint('已调用本机播放器打开');
    } else if (res && res.error) {
      showDownloadHint(res.error);
    }
  } catch {
    showDownloadHint('打开失败，请点击「下载原视频」');
  } finally {
    openingNative.value = false;
  }
}

async function handleDownloadClick(ev) {
  if (!canUseDesktopDownload.value) {
    // Allow default <a href download> behavior in web browsers
    return;
  }
  ev.preventDefault();
  if (downloading.value) return;
  downloading.value = true;
  try {
    const res = await window.jianqiaoDesktop.openOrDownloadAttachment({
      roomToken: props.roomToken,
      attachmentId: props.attachmentId,
      fileName: displayFileName.value,
      mode: 'download'
    });
    if (res && res.ok && !res.canceled) {
      showDownloadHint(res.savedName ? `已保存：${res.savedName}` : '视频已保存');
    } else if (res && !res.ok && res.error) {
      showDownloadHint(res.error);
    }
  } catch {
    showDownloadHint('下载失败，请稍后重试');
  } finally {
    downloading.value = false;
  }
}

function beginDrag(ev) {
  if (isStandalone.value || isCompact.value || isMaximized.value) return;
  if (ev.button !== 0) return;
  if (ev.target?.closest?.('button, a, .vpw-rate-popover')) return;
  interactionMode = 'drag';
  pointerStartX = ev.clientX;
  pointerStartY = ev.clientY;
  rectStartSnapshot = { ...rect.value };
  rateMenuOpen.value = false;
  ev.preventDefault();
  window.addEventListener('pointermove', onPointerMove);
  window.addEventListener('pointerup', onPointerUp);
  window.addEventListener('pointercancel', onPointerUp);
}

function beginResize(handle, ev) {
  if (isStandalone.value || isCompact.value || isMaximized.value) return;
  if (ev.button !== 0) return;
  interactionMode = 'resize';
  resizeHandle = handle;
  pointerStartX = ev.clientX;
  pointerStartY = ev.clientY;
  rectStartSnapshot = { ...rect.value };
  rateMenuOpen.value = false;
  ev.preventDefault();
  ev.stopPropagation();
  window.addEventListener('pointermove', onPointerMove);
  window.addEventListener('pointerup', onPointerUp);
  window.addEventListener('pointercancel', onPointerUp);
}

function onPointerMove(ev) {
  if (!interactionMode || !rectStartSnapshot) return;
  const dx = ev.clientX - pointerStartX;
  const dy = ev.clientY - pointerStartY;
  if (interactionMode === 'drag') {
    rect.value = applyFloatingDrag(
      rectStartSnapshot,
      dx,
      dy,
      viewportWidth.value,
      viewportHeight.value
    );
  } else if (interactionMode === 'resize') {
    rect.value = applyFloatingResize(
      rectStartSnapshot,
      resizeHandle,
      dx,
      dy,
      viewportWidth.value,
      viewportHeight.value
    );
  }
}

function onPointerUp() {
  interactionMode = '';
  rectStartSnapshot = null;
  window.removeEventListener('pointermove', onPointerMove);
  window.removeEventListener('pointerup', onPointerUp);
  window.removeEventListener('pointercancel', onPointerUp);
}

function handleWindowResize() {
  if (typeof window === 'undefined') return;
  viewportWidth.value = window.innerWidth;
  viewportHeight.value = window.innerHeight;
  if (!isStandalone.value && !isCompact.value) {
    rect.value = clampFloatingRect(rect.value, viewportWidth.value, viewportHeight.value);
  }
}

function isEditableFocusTarget(target) {
  if (!target || typeof target !== 'object') return false;
  const tag = String(target.tagName || '').toUpperCase();
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return true;
  if (target.isContentEditable) return true;
  return false;
}

function handleKeyDown(ev) {
  if (!ev) return;
  if (isEditableFocusTarget(ev.target)) return;
  const el = videoRef.value;

  if (ev.key === 'Escape') {
    ev.preventDefault();
    if (typeof document !== 'undefined' && document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
      return;
    }
    if (rateMenuOpen.value) {
      rateMenuOpen.value = false;
      return;
    }
    requestClose();
    return;
  }

  if (!el || ev.target === el) return;
  if (ev.key === ' ' || ev.code === 'Space') {
    ev.preventDefault();
    if (el.paused) {
      el.play().catch(() => {});
    } else {
      el.pause();
    }
    return;
  }
  if (ev.key === 'ArrowLeft') {
    ev.preventDefault();
    el.currentTime = Math.max(0, (Number(el.currentTime) || 0) - 5);
    return;
  }
  if (ev.key === 'ArrowRight') {
    ev.preventDefault();
    const maxT = Number.isFinite(el.duration) ? el.duration : (Number(el.currentTime) || 0) + 5;
    el.currentTime = Math.min(maxT, (Number(el.currentTime) || 0) + 5);
    return;
  }
  if (ev.key === 'ArrowUp') {
    ev.preventDefault();
    el.muted = false;
    el.volume = Math.min(1, +(Number(el.volume || 0) + 0.1).toFixed(2));
    return;
  }
  if (ev.key === 'ArrowDown') {
    ev.preventDefault();
    el.volume = Math.max(0, +(Number(el.volume || 0) - 0.1).toFixed(2));
  }
}

function handleDocumentPointerDown(ev) {
  if (rateMenuOpen.value && !ev.target?.closest?.('.vpw-rate-wrap')) {
    rateMenuOpen.value = false;
  }
}

watch(
  () => props.src,
  () => {
    pauseAndCleanupVideo();
    clearLoadWatchdog();
    isLoading.value = true;
    loadError.value = '';
    rateMenuOpen.value = false;
    nextTick(() => {
      startPlaybackForCurrentElement();
    });
  }
);

onMounted(() => {
  window.addEventListener('resize', handleWindowResize);
  window.addEventListener('keydown', handleKeyDown);
  window.addEventListener('pointerdown', handleDocumentPointerDown);
  document.addEventListener('fullscreenchange', handleFullscreenChange);
  nextTick(() => {
    startPlaybackForCurrentElement();
  });
});

onBeforeUnmount(() => {
  clearLoadWatchdog();
  pauseAndCleanupVideo();
  onPointerUp();
  if (downloadHintTimer) {
    clearTimeout(downloadHintTimer);
    downloadHintTimer = null;
  }
  window.removeEventListener('resize', handleWindowResize);
  window.removeEventListener('keydown', handleKeyDown);
  window.removeEventListener('pointerdown', handleDocumentPointerDown);
  document.removeEventListener('fullscreenchange', handleFullscreenChange);
});
</script>

<template>
  <Teleport to="body" :disabled="isStandalone">
    <div
      ref="shellRef"
      id="videoPlayerWindow"
      class="vpw-shell"
      :class="{
        'is-standalone': isStandalone,
        'is-floating': !isStandalone && !isCompact,
        'is-compact': isCompact,
        'is-maximized': isMaximized
      }"
      :style="floatingBoxStyle"
      role="dialog"
      :aria-modal="isCompact ? 'true' : 'false'"
      :aria-label="displayFileName"
    >
      <header
        class="vpw-header"
        :class="{ 'is-draggable': !isStandalone && !isCompact && !isMaximized }"
        @pointerdown="beginDrag"
        @dblclick="handleHeaderDblClick"
      >
        <div class="vpw-title-wrap">
          <span class="vpw-video-icon" aria-hidden="true">▶</span>
          <span class="vpw-title" :title="displayFileName">{{ displayFileName }}</span>
          <span v-if="fileSizeText" class="vpw-size">{{ fileSizeText }}</span>
        </div>

        <div class="vpw-controls">
          <div class="vpw-rate-wrap">
            <button
              id="videoRateBtn"
              type="button"
              class="vpw-btn"
              title="切换播放倍速"
              @click.stop="rateMenuOpen = !rateMenuOpen"
            >
              {{ playbackRate }}x
            </button>
            <div v-if="rateMenuOpen" class="vpw-rate-popover" role="menu">
              <button
                v-for="r in VIDEO_PLAYBACK_RATES"
                :key="r"
                type="button"
                class="vpw-rate-item"
                :class="{ active: playbackRate === r }"
                @click="selectPlaybackRate(r)"
              >
                {{ r }}x
              </button>
            </div>
          </div>

          <button
            v-if="canToggleAlwaysOnTop"
            id="videoPinBtn"
            type="button"
            class="vpw-btn"
            :class="{ active: alwaysOnTop }"
            :title="alwaysOnTop ? '取消窗口置顶' : '窗口置顶'"
            @click="toggleAlwaysOnTop"
          >
            {{ alwaysOnTop ? '📌 已置顶' : '📌 置顶' }}
          </button>

          <button
            v-if="!isStandalone && !isCompact"
            id="videoMaximizeBtn"
            type="button"
            class="vpw-btn"
            :title="isMaximized ? '还原窗口大小' : '最大化窗口'"
            @click="toggleMaximize"
          >
            {{ isMaximized ? '还原' : '最大化' }}
          </button>

          <button
            id="videoFullscreenBtn"
            type="button"
            class="vpw-btn"
            :title="isFullscreen ? '退出全屏' : '全屏播放'"
            @click="toggleFullscreen"
          >
            {{ isFullscreen ? '退全屏' : '全屏' }}
          </button>

          <a
            id="videoDownloadBtn"
            class="vpw-btn vpw-btn-primary"
            :href="effectiveDownloadUrl"
            :download="displayFileName"
            target="_blank"
            rel="noopener noreferrer"
            :title="downloading ? '正在准备下载…' : '下载原视频'"
            @click="handleDownloadClick"
          >
            {{ downloading ? '下载中…' : '下载' }}
          </a>

          <button
            id="videoCloseBtn"
            type="button"
            class="vpw-btn vpw-btn-close"
            aria-label="关闭视频播放"
            title="关闭 (ESC)"
            @click="requestClose"
          >
            ✕
          </button>
        </div>
      </header>

      <div class="vpw-stage">
        <video
          :key="`${src}-${videoReloadKey}`"
          ref="videoRef"
          class="vpw-video"
          :src="src"
          controls
          autoplay
          playsinline
          preload="auto"
          @loadedmetadata="handleVideoMetadata"
          @loadeddata="handleVideoCanPlay"
          @canplay="handleVideoCanPlay"
          @canplaythrough="handleVideoCanPlay"
          @playing="handleVideoCanPlay"
          @timeupdate="handleVideoProgress"
          @waiting="handleVideoWaiting"
          @stalled="handleVideoStalled"
          @error="handleVideoError"
        />

        <div v-if="isLoading && !loadError" class="vpw-overlay is-loading">
          <span class="vpw-spinner" />
          <span class="vpw-overlay-text">正在加载视频…</span>
        </div>

        <div v-if="loadError" class="vpw-overlay is-error">
          <div class="vpw-error-title">{{ loadError }}</div>
          <div class="vpw-error-actions">
            <button type="button" class="vpw-btn" @click="retryLoadVideo">重试加载</button>
            <button
              v-if="canUseDesktopDownload"
              type="button"
              class="vpw-btn"
              :disabled="openingNative"
              @click="handleOpenNativePlayerClick"
            >
              {{ openingNative ? '正在打开…' : '本机播放器打开' }}
            </button>
            <a
              class="vpw-btn vpw-btn-primary"
              :href="effectiveDownloadUrl"
              :download="displayFileName"
              target="_blank"
              rel="noopener noreferrer"
              @click="handleDownloadClick"
            >
              下载原视频
            </a>
          </div>
        </div>

        <div v-if="downloadHint" class="vpw-toast">{{ downloadHint }}</div>
      </div>

      <!-- Resize handles for desktop floating window -->
      <template v-if="!isStandalone && !isCompact && !isMaximized">
        <div class="vpw-resize-edge is-n" @pointerdown="beginResize('n', $event)" />
        <div class="vpw-resize-edge is-s" @pointerdown="beginResize('s', $event)" />
        <div class="vpw-resize-edge is-e" @pointerdown="beginResize('e', $event)" />
        <div class="vpw-resize-edge is-w" @pointerdown="beginResize('w', $event)" />
        <div class="vpw-resize-corner is-nw" @pointerdown="beginResize('nw', $event)" />
        <div class="vpw-resize-corner is-ne" @pointerdown="beginResize('ne', $event)" />
        <div class="vpw-resize-corner is-sw" @pointerdown="beginResize('sw', $event)" />
        <div
          class="vpw-resize-corner is-se"
          title="拖拽缩放窗口"
          @pointerdown="beginResize('se', $event)"
        />
      </template>
    </div>
  </Teleport>
</template>

<style scoped>
.vpw-shell {
  display: flex;
  flex-direction: column;
  background: #0b0e14;
  color: #f3f4f6;
  overflow: hidden;
  user-select: none;
}

.vpw-shell.is-standalone {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100dvh;
  z-index: 100;
}

.vpw-shell.is-floating {
  position: fixed;
  z-index: 1080;
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  box-shadow: 0 22px 60px rgba(0, 0, 0, 0.56), 0 4px 16px rgba(0, 0, 0, 0.35);
}

.vpw-shell.is-compact {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100dvh;
  z-index: 1250;
  padding-top: env(safe-area-inset-top);
  padding-bottom: env(safe-area-inset-bottom);
}

.vpw-header {
  height: 44px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 0 10px 0 14px;
  background: #141923;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.vpw-header.is-draggable {
  cursor: grab;
}

.vpw-header.is-draggable:active {
  cursor: grabbing;
}

.vpw-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex: 1;
}

.vpw-video-icon {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  background: rgba(7, 193, 96, 0.2);
  color: #22c55e;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 10px;
  flex-shrink: 0;
}

.vpw-title {
  font-size: 13.5px;
  font-weight: 500;
  color: #f9fafb;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.vpw-size {
  font-size: 11.5px;
  color: rgba(255, 255, 255, 0.52);
  flex-shrink: 0;
}

.vpw-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.vpw-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  background: rgba(255, 255, 255, 0.07);
  color: #e5e7eb;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  text-decoration: none;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.14s ease, border-color 0.14s ease, color 0.14s ease;
}

.vpw-btn:hover {
  background: rgba(255, 255, 255, 0.16);
  color: #ffffff;
}

.vpw-btn.active {
  background: rgba(7, 193, 96, 0.22);
  border-color: rgba(7, 193, 96, 0.6);
  color: #4ade80;
}

.vpw-btn-primary {
  background: #07c160;
  border-color: #07c160;
  color: #ffffff;
}

.vpw-btn-primary:hover {
  background: #06ad56;
  border-color: #06ad56;
  color: #ffffff;
}

.vpw-btn-close {
  width: 28px;
  padding: 0;
  font-size: 14px;
}

.vpw-btn-close:hover {
  background: rgba(239, 68, 68, 0.85);
  border-color: rgba(239, 68, 68, 0.9);
  color: #ffffff;
}

.vpw-rate-wrap {
  position: relative;
}

.vpw-rate-popover {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  z-index: 20;
  min-width: 70px;
  padding: 4px;
  border-radius: 8px;
  background: #1c2331;
  border: 1px solid rgba(255, 255, 255, 0.14);
  box-shadow: 0 10px 28px rgba(0, 0, 0, 0.45);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.vpw-rate-item {
  border: none;
  background: transparent;
  color: #e5e7eb;
  font-size: 12px;
  padding: 5px 10px;
  border-radius: 6px;
  text-align: center;
  cursor: pointer;
}

.vpw-rate-item:hover {
  background: rgba(255, 255, 255, 0.1);
}

.vpw-rate-item.active {
  background: rgba(7, 193, 96, 0.22);
  color: #4ade80;
  font-weight: 600;
}

.vpw-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  background: #000000;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.vpw-video {
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: #000000;
  outline: none;
}

.vpw-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: rgba(11, 14, 20, 0.72);
  padding: 20px;
  text-align: center;
}

.vpw-overlay.is-loading {
  pointer-events: none;
  background: rgba(11, 14, 20, 0.48);
}

.vpw-overlay.is-error {
  pointer-events: auto;
  background: rgba(11, 14, 20, 0.9);
}

.vpw-spinner {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 3px solid rgba(255, 255, 255, 0.2);
  border-top-color: #07c160;
  animation: vpw-spin 0.8s linear infinite;
}

.vpw-overlay-text {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.8);
}

.vpw-error-title {
  font-size: 14px;
  color: #fca5a5;
  max-width: 360px;
  line-height: 1.5;
}

.vpw-error-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.vpw-toast {
  position: absolute;
  bottom: 18px;
  left: 50%;
  transform: translateX(-50%);
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(17, 24, 39, 0.92);
  border: 1px solid rgba(255, 255, 255, 0.14);
  color: #f9fafb;
  font-size: 12px;
  pointer-events: none;
}

.vpw-resize-edge {
  position: absolute;
  z-index: 15;
}
.vpw-resize-edge.is-n {
  top: 0;
  left: 10px;
  right: 10px;
  height: 5px;
  cursor: ns-resize;
}
.vpw-resize-edge.is-s {
  bottom: 0;
  left: 10px;
  right: 10px;
  height: 6px;
  cursor: ns-resize;
}
.vpw-resize-edge.is-e {
  top: 10px;
  bottom: 10px;
  right: 0;
  width: 6px;
  cursor: ew-resize;
}
.vpw-resize-edge.is-w {
  top: 10px;
  bottom: 10px;
  left: 0;
  width: 6px;
  cursor: ew-resize;
}

.vpw-resize-corner {
  position: absolute;
  width: 14px;
  height: 14px;
  z-index: 16;
}
.vpw-resize-corner.is-nw {
  top: 0;
  left: 0;
  cursor: nwse-resize;
}
.vpw-resize-corner.is-ne {
  top: 0;
  right: 0;
  cursor: nesw-resize;
}
.vpw-resize-corner.is-sw {
  bottom: 0;
  left: 0;
  cursor: nesw-resize;
}
.vpw-resize-corner.is-se {
  bottom: 0;
  right: 0;
  cursor: nwse-resize;
  background: linear-gradient(
    135deg,
    transparent 45%,
    rgba(255, 255, 255, 0.28) 45%,
    rgba(255, 255, 255, 0.28) 55%,
    transparent 55%,
    transparent 70%,
    rgba(255, 255, 255, 0.42) 70%,
    rgba(255, 255, 255, 0.42) 82%,
    transparent 82%
  );
  border-bottom-right-radius: 12px;
}

@keyframes vpw-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 768px) {
  .vpw-size {
    display: none;
  }
  .vpw-header {
    padding: 0 8px 0 10px;
    gap: 6px;
  }
  .vpw-btn {
    padding: 0 7px;
    font-size: 11.5px;
  }
}
</style>
