<script setup>
import { computed, onBeforeUnmount, onMounted } from 'vue';
import { resolveSenderAvatar } from '../utils/avatar.js';
import { stripMarkdownToPreview } from '../utils/markdown.js';
import { computeMessageReadSummary, formatReadReceiptTime } from '../utils/readReceipts.js';
import { truncateUnicodeSafe } from '../utils/rooms.js';

const props = defineProps({
  open: { type: Boolean, default: false },
  message: { type: Object, default: null },
  members: { type: Array, default: () => [] },
  assistant: { type: Object, default: null }
});

const emit = defineEmits(['close']);

const summary = computed(() => computeMessageReadSummary(props.message, props.members, props.assistant));

const messagePreview = computed(() => {
  const msg = props.message;
  if (!msg) return '';
  const clean = stripMarkdownToPreview(msg.content || '').trim();
  if (clean) return truncateUnicodeSafe(clean, 80);
  if (msg.attachment_name) return `[附件] ${msg.attachment_name}`;
  return '消息内容';
});

function formatReadTime(raw) {
  return formatReadReceiptTime(raw) || '已读';
}

function handleKeydown(ev) {
  if (props.open && ev.key === 'Escape') {
    emit('close');
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleKeydown);
});

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown);
});
</script>

<template>
  <div
    v-if="open && message"
    id="readReceiptModal"
    class="modal-backdrop read-receipt-backdrop"
    role="dialog"
    aria-modal="true"
    aria-label="消息已读详情"
    @click.self="emit('close')"
  >
    <div class="modal-card read-receipt-modal">
      <div class="read-receipt-head">
        <div>
          <h3 class="read-receipt-title">消息已读详情</h3>
          <p class="read-receipt-preview">{{ messagePreview }}</p>
        </div>
        <button
          id="readReceiptCloseBtn"
          type="button"
          class="read-receipt-close"
          aria-label="关闭"
          @click="emit('close')"
        >
          ×
        </button>
      </div>

      <div class="read-receipt-body">
        <template v-if="summary.mode === 'assistant' && summary.assistantStatus">
          <section class="read-receipt-section">
            <div class="read-receipt-section-head">
              <span
                class="read-receipt-section-title"
                :class="summary.assistantStatus.isRead ? 'is-read' : 'is-unread'"
              >
                项目助手阅读状态
              </span>
            </div>
            <ul class="read-receipt-list">
              <li class="read-receipt-item">
                <span
                  class="read-receipt-avatar"
                  :style="{
                    background: resolveSenderAvatar(summary.assistantStatus.assistant.name, 'ai', false).color
                  }"
                >
                  {{ resolveSenderAvatar(summary.assistantStatus.assistant.name, 'ai', false).label }}
                </span>
                <span class="read-receipt-name">
                  {{ summary.assistantStatus.assistant.name || '项目助手' }}
                </span>
                <span v-if="summary.assistantStatus.isRead" class="read-receipt-time">
                  {{ formatReadTime(summary.assistantStatus.readAt) }}
                </span>
                <span v-else class="read-receipt-unread-hint">暂未阅读</span>
              </li>
            </ul>
          </section>
        </template>

        <template v-else>
          <section class="read-receipt-section">
            <div class="read-receipt-section-head">
              <span class="read-receipt-section-title is-read">已读 ({{ summary.readCount }})</span>
            </div>
            <div v-if="summary.readMembers.length === 0" class="read-receipt-empty">
              暂无客户阅读此消息
            </div>
            <ul v-else class="read-receipt-list">
              <li v-for="m in summary.readMembers" :key="m.memberId" class="read-receipt-item">
                <span
                  class="read-receipt-avatar"
                  :style="{ background: resolveSenderAvatar(m.name, m.role, false).color }"
                >
                  {{ resolveSenderAvatar(m.name, m.role, false).label }}
                </span>
                <span class="read-receipt-name">{{ m.name || '客户' }}</span>
                <span class="read-receipt-time">{{ formatReadTime(m.readAt) }}</span>
              </li>
            </ul>
          </section>

          <section class="read-receipt-section">
            <div class="read-receipt-section-head">
              <span class="read-receipt-section-title is-unread">未读 ({{ summary.unreadCount }})</span>
            </div>
            <div v-if="summary.unreadMembers.length === 0" class="read-receipt-empty">
              所有客户均已阅读
            </div>
            <ul v-else class="read-receipt-list">
              <li v-for="m in summary.unreadMembers" :key="m.memberId" class="read-receipt-item">
                <span
                  class="read-receipt-avatar"
                  :style="{ background: resolveSenderAvatar(m.name, m.role, false).color }"
                >
                  {{ resolveSenderAvatar(m.name, m.role, false).label }}
                </span>
                <span class="read-receipt-name">{{ m.name || '客户' }}</span>
                <span class="read-receipt-unread-hint">暂未阅读</span>
              </li>
            </ul>
          </section>

          <section v-if="summary.assistantStatus" class="read-receipt-section">
            <div class="read-receipt-section-head">
              <span
                class="read-receipt-section-title"
                :class="summary.assistantStatus.isRead ? 'is-read' : 'is-unread'"
              >
                项目助手
              </span>
            </div>
            <ul class="read-receipt-list">
              <li class="read-receipt-item">
                <span
                  class="read-receipt-avatar"
                  :style="{
                    background: resolveSenderAvatar(summary.assistantStatus.assistant.name, 'ai', false).color
                  }"
                >
                  {{ resolveSenderAvatar(summary.assistantStatus.assistant.name, 'ai', false).label }}
                </span>
                <span class="read-receipt-name">
                  {{ summary.assistantStatus.assistant.name || '项目助手' }}
                </span>
                <span v-if="summary.assistantStatus.isRead" class="read-receipt-time">
                  {{ formatReadTime(summary.assistantStatus.readAt) }}
                </span>
                <span v-else class="read-receipt-unread-hint">暂未阅读</span>
              </li>
            </ul>
          </section>
        </template>
      </div>
    </div>
  </div>
</template>
