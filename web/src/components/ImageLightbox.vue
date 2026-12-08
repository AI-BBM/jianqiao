<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

const props = defineProps({
  src: { type: String, required: true },
  fallbackSrc: { type: String, default: '' },
  downloadUrl: { type: String, default: '' },
  fileName: { type: String, default: 'image' }
});

const emit = defineEmits(['close']);

const scale = ref(1);
const useFallback = ref(false);
const activeSrc = computed(() => (useFallback.value && props.fallbackSrc ? props.fallbackSrc : props.src));

watch(
  () => props.src,
  () => {
    useFallback.value = false;
  }
);

function handleImgError() {
  if (props.fallbackSrc && !useFallback.value) {
    useFallback.value = true;
  }
}

function zoomIn() {
  scale.value = Math.min(3, +(scale.value + 0.25).toFixed(2));
}

function zoomOut() {
  scale.value = Math.max(0.5, +(scale.value - 0.25).toFixed(2));
}

function resetZoom() {
  scale.value = 1;
}

function onKeyDown(ev) {
  if (ev.key === 'Escape') emit('close');
}

onMounted(() => window.addEventListener('keydown', onKeyDown));
onBeforeUnmount(() => window.removeEventListener('keydown', onKeyDown));
</script>

<template>
  <div id="lightbox" class="modal-backdrop lightbox" role="dialog" aria-modal="true" aria-label="图片预览">
    <div class="lightbox-topbar">
      <button
        id="lightboxScaleBadge"
        type="button"
        class="lightbox-pill"
        title="点击复位 100%"
        @click="resetZoom"
      >
        {{ Math.round(scale * 100) }}%
      </button>
      <button
        id="lightboxCloseBtn"
        type="button"
        class="lightbox-icon-btn"
        aria-label="关闭预览"
        title="关闭预览"
        @click="emit('close')"
      >
        ✕
      </button>
    </div>
    <div id="lightboxStage" class="lightbox-stage" @click.self="emit('close')">
      <img
        id="lightboxImg"
        :src="activeSrc"
        :alt="fileName"
        draggable="false"
        :style="{ transform: `scale(${scale})` }"
        @error="handleImgError"
      />
    </div>
    <div class="lightbox-bottombar">
      <button id="lightboxZoomOutBtn" type="button" class="lightbox-bar-btn" title="缩小" @click="zoomOut">
        －
      </button>
      <button id="lightboxResetBtn" type="button" class="lightbox-bar-btn" title="复位 1:1" @click="resetZoom">
        1:1
      </button>
      <button id="lightboxZoomInBtn" type="button" class="lightbox-bar-btn" title="放大" @click="zoomIn">
        ＋
      </button>
      <a
        id="lightboxDownloadBtn"
        class="lightbox-bar-btn primary"
        :href="downloadUrl || src"
        :download="fileName"
        target="_blank"
        rel="noopener noreferrer"
        title="保存或下载原图"
      >
        下载原图
      </a>
    </div>
  </div>
</template>
