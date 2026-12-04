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
  <div class="msg-row system-notice-row">
    <div
      class="sys-notice-card"
      :class="{ 'is-collapsible': showToggle }"
      @click="handleCapsuleClick"
    >
      <div
        ref="contentRef"
        class="sys-notice-body md-body sys-md-body"
        :class="{ 'is-clamped': !expanded }"
        v-html="renderedHtml"
      />
      <button
        v-if="showToggle"
        type="button"
        class="sys-notice-toggle"
        @click.stop="emit('toggle')"
      >
        {{ expanded ? COLLAPSE_LABEL : EXPAND_LABEL }}
      </button>
    </div>
  </div>
</template>
