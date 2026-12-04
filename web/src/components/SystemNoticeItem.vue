<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { renderSafeMarkdown } from '../utils/markdown.js';
import { COLLAPSE_LABEL, EXPAND_LABEL, needsSystemNoticeCollapse } from '../utils/systemNotice.js';

const props = defineProps({
  message: { type: Object, required: true },
  expanded: { type: Boolean, default: false }
});

const emit = defineEmits(['toggle']);

const contentRef = ref(null);
const overflows = ref(false);

const renderedHtml = computed(() =>
  renderSafeMarkdown(props.message?.content || '', { disableMentions: true })
);

const heuristicOverflow = computed(() => needsSystemNoticeCollapse(props.message?.content || ''));

const showToggle = computed(() => props.expanded || overflows.value);

function measureOverflow() {
  const el = contentRef.value;
  if (!el) {
    overflows.value = heuristicOverflow.value;
    return;
  }
  if (props.expanded) {
    overflows.value = true;
    return;
  }
  overflows.value = el.scrollHeight > el.clientHeight + 2;
}

function handleCapsuleClick(ev) {
  if (!showToggle.value) return;
  if (ev.target && ev.target.closest && ev.target.closest('a')) {
    return;
  }
  emit('toggle');
}

onMounted(() => {
  nextTick(measureOverflow);
});

watch(
  () => [props.message?.content, props.expanded],
  () => {
    nextTick(measureOverflow);
  }
);
</script>

<template>
  <div class="sys-notice-row">
    <div
      class="sys-notice-capsule"
      :class="{ 'is-clickable': showToggle }"
      @click="handleCapsuleClick"
    >
      <div
        ref="contentRef"
        class="md-body sys-md-body"
        :class="{ 'is-clamped': !expanded }"
        v-html="renderedHtml"
      />
      <button
        v-if="showToggle"
        type="button"
        class="sys-toggle-btn"
        @click.stop="emit('toggle')"
      >
        {{ expanded ? COLLAPSE_LABEL : EXPAND_LABEL }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.sys-notice-row {
  display: flex;
  justify-content: center;
  padding: 6px 24px;
}

.sys-notice-capsule {
  max-width: min(560px, 92%);
  background: var(--bubble-system);
  border-radius: 10px;
  padding: 7px 14px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.sys-notice-capsule.is-clickable {
  cursor: pointer;
}

.sys-md-body {
  width: 100%;
  text-align: left;
}

.sys-md-body.is-clamped {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sys-toggle-btn {
  margin-top: 4px;
  border: none;
  background: transparent;
  color: var(--link-color);
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 6px;
  cursor: pointer;
}

.sys-toggle-btn:hover {
  text-decoration: underline;
}
</style>
