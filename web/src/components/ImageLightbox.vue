<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue';

const props = defineProps({
  src: { type: String, required: true },
  downloadUrl: { type: String, default: '' },
  fileName: { type: String, default: 'image' }
});

const emit = defineEmits(['close']);

const scale = ref(1);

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
  <div class="lightbox-backdrop" @click.self="emit('close')">
    <div class="lightbox-toolbar">
      <button type="button" class="lb-btn" @click="zoomOut">−</button>
      <span class="lb-zoom">{{ Math.round(scale * 100) }}%</span>
      <button type="button" class="lb-btn" @click="zoomIn">+</button>
      <button type="button" class="lb-btn" @click="resetZoom">1:1</button>
      <a
        v-if="downloadUrl || src"
        :href="downloadUrl || src"
        :download="fileName"
        target="_blank"
        rel="noopener noreferrer"
        class="lb-btn lb-link"
      >
        下载原图
      </a>
      <button type="button" class="lb-btn lb-close" @click="emit('close')">✕</button>
    </div>
    <div class="lightbox-stage" @click.self="emit('close')">
      <img
        :src="src"
        :alt="fileName"
        class="lightbox-img"
        :style="{ transform: `scale(${scale})` }"
      />
    </div>
  </div>
</template>

<style scoped>
.lightbox-backdrop {
  position: fixed;
  inset: 0;
  z-index: 1200;
  background: rgba(0, 0, 0, 0.86);
  display: flex;
  flex-direction: column;
}

.lightbox-toolbar {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 12px 16px;
  background: rgba(15, 23, 42, 0.7);
}

.lb-btn {
  border: 1px solid rgba(255, 255, 255, 0.22);
  background: rgba(255, 255, 255, 0.12);
  color: #ffffff;
  border-radius: 8px;
  padding: 6px 12px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  text-decoration: none;
}

.lb-btn:hover {
  background: rgba(255, 255, 255, 0.22);
}

.lb-zoom {
  color: #e2e8f0;
  font-size: 12.5px;
  min-width: 44px;
  text-align: center;
}

.lightbox-stage {
  flex: 1;
  overflow: auto;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
}

.lightbox-img {
  max-width: 92vw;
  max-height: 82vh;
  border-radius: 8px;
  transition: transform 0.15s ease;
  transform-origin: center center;
}
</style>
