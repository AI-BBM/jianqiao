<script setup>
import { computed, nextTick, ref, watch } from 'vue';
import { buildAttachmentUrl } from '../api/client.js';
import { resolveSenderAvatar } from '../utils/avatar.js';
import { renderSafeMarkdown, stripMarkdownToPreview } from '../utils/markdown.js';
import {
  applyMentionSelection,
  buildMentionPool,
  filterMentionCandidates,
  findActiveMentionQuery,
  mentionsCurrentUser
} from '../utils/mentions.js';
import { formatFileSize, formatMessageTime, getRoomDisplayName } from '../utils/rooms.js';
import { isNearBottom, shouldAutoScrollOnIncoming } from '../utils/scroll.js';
import { getSystemNoticeKey, isSystemNotice } from '../utils/systemNotice.js';
import ImageLightbox from './ImageLightbox.vue';
import SystemNoticeItem from './SystemNoticeItem.vue';

const props = defineProps({
  auth: { type: Object, required: true },
  room: { type: Object, default: null },
  messages: { type: Array, default: () => [] },
  hasMore: { type: Boolean, default: false },
  loadingMore: { type: Boolean, default: false },
  sending: { type: Boolean, default: false },
  selfMentionNames: { type: Array, default: () => [] },
  showBackButton: { type: Boolean, default: false },
  showStandaloneControls: { type: Boolean, default: false },
  themeMode: { type: String, default: 'light' },
  sseStatus: { type: String, default: 'connected' },
  notificationPermission: { type: String, default: 'default' }
});

const emit = defineEmits([
  'back',
  'refresh',
  'load-more',
  'send-text',
  'upload-file',
  'toggle-theme',
  'request-notification',
  'logout'
]);

const listRef = ref(null);
const textareaRef = ref(null);
const fileInputRef = ref(null);
const imageInputRef = ref(null);
const videoInputRef = ref(null);

const draft = ref('');
const quoteMsg = ref(null);
const plusMenuOpen = ref(false);
const dragActive = ref(false);
const pinnedToBottom = ref(true);
const expandedNoticeKeys = ref(new Set());
const lightboxState = ref(null);

// @ mention picker state
const activeMention = ref(null);
const mentionActiveIndex = ref(0);

const roomTitle = computed(() => getRoomDisplayName(props.room));
const roomBotName = computed(() => String(props.room?.bot_name || '').trim() || '项目助手');

const mentionPool = computed(() => buildMentionPool(roomBotName.value, props.messages));
const knownMentionNames = computed(() => mentionPool.value.map((c) => c.name));
const filteredMentions = computed(() => {
  if (!activeMention.value) return [];
  return filterMentionCandidates(mentionPool.value, activeMention.value.query);
});
const mentionPickerVisible = computed(() => activeMention.value !== null && filteredMentions.value.length > 0);

const identityBadge = computed(() => {
  if (props.auth.isAdmin) return props.auth.staffName || '管理员';
  return props.auth.nickname || props.auth.phoneMasked || '客户';
});

function isMineMessage(msg) {
  if (!msg || isSystemNotice(msg)) return false;
  const role = String(msg.sender_role || '').trim().toLowerCase();
  if (role === 'ai' || role === 'assistant' || role === 'bot') return false;
  if (props.auth.isAdmin) {
    return role === 'staff' || role === 'admin';
  }
  return role === 'customer' || role === 'user';
}

function getRoleBadge(msg) {
  const role = String(msg?.sender_role || '').trim().toLowerCase();
  const name = String(msg?.sender_name || '').trim();
  if (role === 'ai' || role === 'assistant' || role === 'bot' || name.includes('助手')) {
    return { label: '项目助手', kind: 'ai' };
  }
  if (role === 'staff' || role === 'admin') {
    return { label: '官方', kind: 'official' };
  }
  return null;
}

function isImageAttachment(msg) {
  if (!msg?.attachment_id) return false;
  const mime = String(msg.attachment_mime || '').toLowerCase();
  const name = String(msg.attachment_name || '').toLowerCase();
  return (
    mime.startsWith('image/') ||
    msg.msg_type === 'image' ||
    /\.(png|jpe?g|gif|webp|bmp|svg|heic|heif)$/i.test(name)
  );
}

function isVideoAttachment(msg) {
  if (!msg?.attachment_id) return false;
  const mime = String(msg.attachment_mime || '').toLowerCase();
  const name = String(msg.attachment_name || '').toLowerCase();
  return mime.startsWith('video/') || msg.msg_type === 'video' || /\.(mp4|webm|mov|m4v)$/i.test(name);
}

function attachmentSrc(msg, download = false) {
  return buildAttachmentUrl(props.room?.token, msg?.attachment_id, download);
}

function getFileExt(name) {
  const s = String(name || '').trim();
  const dot = s.lastIndexOf('.');
  if (dot < 0 || dot === s.length - 1) return 'FILE';
  return s.slice(dot + 1, dot + 5).toUpperCase();
}

function renderMessageHtml(msg) {
  return renderSafeMarkdown(msg?.content || '', {
    knownMentionNames: knownMentionNames.value,
    selfMentionNames: props.selfMentionNames
  });
}

function isMessageMentioningMe(msg) {
  if (!msg || isMineMessage(msg) || isSystemNotice(msg)) return false;
  return mentionsCurrentUser(msg.content, props.selfMentionNames, knownMentionNames.value);
}

function toggleSystemNotice(key, isLast) {
  const next = new Set(expandedNoticeKeys.value);
  const wasAtBottom = pinnedToBottom.value;
  let nowExpanded = false;
  if (next.has(key)) {
    next.delete(key);
  } else {
    next.add(key);
    nowExpanded = true;
  }
  expandedNoticeKeys.value = next;
  if (nowExpanded && isLast && wasAtBottom) {
    nextTick(() => scrollToBottom());
  }
}

function setQuote(msg) {
  quoteMsg.value = msg;
  nextTick(() => textareaRef.value?.focus());
}

function buildQuoteSummary(msg) {
  if (!msg) return '';
  const who = String(msg.sender_name || '').trim() || '消息';
  let snippet = stripMarkdownToPreview(msg.content || '');
  if (!snippet && msg.attachment_id) {
    snippet = isImageAttachment(msg) ? '[图片]' : `[文件] ${msg.attachment_name || '附件'}`;
  }
  if (snippet.length > 56) snippet = `${snippet.slice(0, 56)}…`;
  return `> ${who}: ${snippet}`;
}

function updateMentionState() {
  const el = textareaRef.value;
  if (!el) {
    activeMention.value = null;
    return;
  }
  const start = el.selectionStart ?? draft.value.length;
  const end = el.selectionEnd ?? start;
  if (start !== end) {
    activeMention.value = null;
    return;
  }
  const found = findActiveMentionQuery(draft.value, start);
  activeMention.value = found;
  mentionActiveIndex.value = 0;
}

function selectMentionCandidate(candidate) {
  if (!candidate || !activeMention.value) return;
  const rep = applyMentionSelection(
    draft.value,
    activeMention.value.mentionStart,
    activeMention.value.cursorPos,
    candidate.name
  );
  draft.value = rep.text;
  activeMention.value = null;
  nextTick(() => {
    const el = textareaRef.value;
    if (el) {
      el.focus();
      el.setSelectionRange(rep.cursorPos, rep.cursorPos);
      autoGrowTextarea();
    }
  });
}

function autoGrowTextarea() {
  const el = textareaRef.value;
  if (!el) return;
  el.style.height = 'auto';
  el.style.height = `${Math.min(120, Math.max(40, el.scrollHeight))}px`;
}

function handleDraftInput() {
  autoGrowTextarea();
  updateMentionState();
}

function handleTextareaKeydown(ev) {
  if (mentionPickerVisible.value) {
    const list = filteredMentions.value;
    if (ev.key === 'ArrowDown') {
      ev.preventDefault();
      mentionActiveIndex.value = (mentionActiveIndex.value + 1) % list.length;
      return;
    }
    if (ev.key === 'ArrowUp') {
      ev.preventDefault();
      mentionActiveIndex.value = (mentionActiveIndex.value - 1 + list.length) % list.length;
      return;
    }
    if (ev.key === 'Enter' || ev.key === 'Tab') {
      ev.preventDefault();
      selectMentionCandidate(list[mentionActiveIndex.value] || list[0]);
      return;
    }
    if (ev.key === 'Escape') {
      ev.preventDefault();
      activeMention.value = null;
      return;
    }
  }
  if (ev.key === 'Enter' && !ev.shiftKey && !ev.isComposing) {
    ev.preventDefault();
    submitDraft();
  }
}

function submitDraft() {
  const text = String(draft.value || '').trim();
  if (!text || props.sending || !props.room) return;
  const replyId = quoteMsg.value?.id || 0;
  const content = quoteMsg.value ? `${buildQuoteSummary(quoteMsg.value)}\n\n${text}` : text;
  draft.value = '';
  quoteMsg.value = null;
  activeMention.value = null;
  nextTick(autoGrowTextarea);
  pinnedToBottom.value = true;
  emit('send-text', { content, replyToId: replyId });
}

function handleFileChosen(ev) {
  const files = ev.target?.files;
  if (!files || files.length === 0) return;
  plusMenuOpen.value = false;
  for (const f of Array.from(files)) {
    pinnedToBottom.value = true;
    emit('upload-file', { file: f, replyToId: quoteMsg.value?.id || 0 });
  }
  quoteMsg.value = null;
  ev.target.value = '';
}

function handlePaste(ev) {
  const items = ev.clipboardData?.items;
  if (!items) return;
  for (const item of Array.from(items)) {
    if (item.kind === 'file') {
      const file = item.getAsFile();
      if (file) {
        ev.preventDefault();
        pinnedToBottom.value = true;
        emit('upload-file', { file, replyToId: quoteMsg.value?.id || 0 });
        quoteMsg.value = null;
        return;
      }
    }
  }
}

function handleDrop(ev) {
  dragActive.value = false;
  const files = ev.dataTransfer?.files;
  if (!files || files.length === 0) return;
  for (const f of Array.from(files)) {
    pinnedToBottom.value = true;
    emit('upload-file', { file: f, replyToId: quoteMsg.value?.id || 0 });
  }
  quoteMsg.value = null;
}

function handleListScroll() {
  const el = listRef.value;
  if (!el) return;
  pinnedToBottom.value = isNearBottom({
    scrollTop: el.scrollTop,
    clientHeight: el.clientHeight,
    scrollHeight: el.scrollHeight
  });
}

function scrollToBottom() {
  const el = listRef.value;
  if (!el) return;
  el.scrollTop = el.scrollHeight;
  requestAnimationFrame(() => {
    if (listRef.value) {
      listRef.value.scrollTop = listRef.value.scrollHeight;
    }
  });
}

async function handleLoadMoreClick() {
  const el = listRef.value;
  const prevHeight = el ? el.scrollHeight : 0;
  const prevTop = el ? el.scrollTop : 0;
  emit('load-more', {
    afterPrepend: () => {
      nextTick(() => {
        if (listRef.value) {
          const delta = listRef.value.scrollHeight - prevHeight;
          listRef.value.scrollTop = prevTop + Math.max(0, delta);
        }
      });
    }
  });
}

function onImageLoaded() {
  if (pinnedToBottom.value) {
    scrollToBottom();
  }
}

watch(
  () => props.room?.token,
  () => {
    expandedNoticeKeys.value = new Set();
    quoteMsg.value = null;
    activeMention.value = null;
    plusMenuOpen.value = false;
    pinnedToBottom.value = true;
    nextTick(() => scrollToBottom());
  }
);

watch(
  () => props.messages.length,
  (newLen, oldLen) => {
    if (newLen > oldLen) {
      if (shouldAutoScrollOnIncoming({ pinnedToBottom: pinnedToBottom.value })) {
        nextTick(() => scrollToBottom());
      }
    }
  }
);

defineExpose({
  scrollToBottom
});
</script>

<template>
  <section
    class="chat-workspace"
    @dragover.prevent="dragActive = true"
    @dragleave.self="dragActive = false"
    @drop.prevent="handleDrop"
  >
    <div v-if="!room" class="chat-empty-state">
      <img src="/icon.svg" alt="舰桥" class="empty-logo" />
      <p>从左侧选择一个会话开始实时沟通</p>
    </div>

    <template v-else>
      <header class="chat-header">
        <div class="chat-header-left">
          <button v-if="showBackButton" type="button" class="hdr-btn" @click="emit('back')">‹ 返回</button>
          <span
            class="hdr-dot"
            :class="{ 'is-warn': sseStatus !== 'connected' }"
            :title="sseStatus === 'connected' ? '实时同步中' : '重连中…'"
          />
          <h2 class="chat-title">{{ roomTitle }}</h2>
        </div>

        <div class="chat-header-right">
          <span v-if="showStandaloneControls" class="hdr-identity">{{ identityBadge }}</span>
          <button
            v-if="showStandaloneControls && notificationPermission === 'default'"
            type="button"
            class="hdr-btn"
            title="开启桌面新消息通知"
            @click="emit('request-notification')"
          >
            🔔 通知
          </button>
          <button type="button" class="hdr-btn" title="刷新当前会话" @click="emit('refresh')">↻</button>
          <button
            v-if="showStandaloneControls"
            type="button"
            class="hdr-btn"
            :title="themeMode === 'dark' ? '切换浅色主题' : '切换深色主题'"
            @click="emit('toggle-theme')"
          >
            {{ themeMode === 'dark' ? '☀' : '☾' }}
          </button>
          <button
            v-if="showStandaloneControls"
            type="button"
            class="hdr-btn"
            @click="emit('logout')"
          >
            退出
          </button>
        </div>
      </header>

      <div ref="listRef" id="chatMessages" class="chat-messages" @scroll="handleListScroll" @click="plusMenuOpen = false">
        <div v-if="hasMore" class="load-more-wrap">
          <button type="button" class="load-more-btn" :disabled="loadingMore" @click="handleLoadMoreClick">
            {{ loadingMore ? '正在加载…' : '加载更早消息' }}
          </button>
        </div>

        <div v-if="messages.length === 0" class="chat-no-msg">暂无消息，发一条打个招呼吧</div>

        <template v-for="(msg, idx) in messages" :key="msg.id || `tmp-${idx}`">
          <SystemNoticeItem
            v-if="isSystemNotice(msg)"
            :message="msg"
            :expanded="expandedNoticeKeys.has(getSystemNoticeKey(msg, idx))"
            @toggle="toggleSystemNotice(getSystemNoticeKey(msg, idx), idx === messages.length - 1)"
          />

          <div
            v-else
            class="msg-row"
            :class="{ 'is-mine': isMineMessage(msg) }"
          >
            <div
              class="msg-avatar"
              :style="{ background: resolveSenderAvatar(msg.sender_name, msg.sender_role, isMineMessage(msg)).color }"
            >
              {{ resolveSenderAvatar(msg.sender_name, msg.sender_role, isMineMessage(msg)).label }}
            </div>

            <div class="msg-col">
              <div class="msg-meta">
                <span class="msg-sender">{{ msg.sender_name || (isMineMessage(msg) ? '我' : '对方') }}</span>
                <span
                  v-if="getRoleBadge(msg)"
                  class="role-badge"
                  :class="getRoleBadge(msg).kind === 'ai' ? 'badge-ai' : 'badge-official'"
                >
                  {{ getRoleBadge(msg).label }}
                </span>
                <span v-if="msg.created_at" class="msg-time">{{ formatMessageTime(msg.created_at) }}</span>
                <span v-if="isMessageMentioningMe(msg)" class="at-me-badge">@提到了你</span>
              </div>

              <div
                v-if="String(msg.content || '').trim() || !msg.attachment_id"
                class="msg-bubble"
                :class="{
                  'bubble-mine': isMineMessage(msg),
                  'bubble-other': !isMineMessage(msg),
                  'bubble-mention-me': isMessageMentioningMe(msg)
                }"
              >
                <div class="md-body" v-html="renderMessageHtml(msg)" />
              </div>

              <div v-if="msg.attachment_id" class="msg-attachment">
                <img
                  v-if="isImageAttachment(msg)"
                  :src="attachmentSrc(msg, false)"
                  :alt="msg.attachment_name || '图片'"
                  class="att-image"
                  loading="lazy"
                  @load="onImageLoaded"
                  @click="
                    lightboxState = {
                      src: attachmentSrc(msg, false),
                      downloadUrl: attachmentSrc(msg, true),
                      fileName: msg.attachment_name || 'image.png'
                    }
                  "
                />

                <video
                  v-else-if="isVideoAttachment(msg)"
                  :src="attachmentSrc(msg, false)"
                  class="att-video"
                  controls
                  preload="metadata"
                />

                <a
                  v-else
                  :href="attachmentSrc(msg, true)"
                  :download="msg.attachment_name || 'file'"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="att-file-card"
                >
                  <div class="att-file-ext">{{ getFileExt(msg.attachment_name) }}</div>
                  <div class="att-file-info">
                    <div class="att-file-name">{{ msg.attachment_name || '附件文件' }}</div>
                    <div class="att-file-sub">
                      {{ formatFileSize(msg.attachment_size) ? `${formatFileSize(msg.attachment_size)} · ` : '' }}点击下载
                    </div>
                  </div>
                </a>
              </div>

              <button type="button" class="quote-action-btn" @click="setQuote(msg)">引用回复</button>
            </div>
          </div>
        </template>
      </div>

      <!-- Floating @ mention picker directly above composer -->
      <div v-if="mentionPickerVisible" class="mention-popover">
        <div class="mention-popover-hdr">选择要 @ 的成员（↑↓ 选择，Enter 插入）</div>
        <div class="mention-popover-list">
          <button
            v-for="(cand, idx) in filteredMentions"
            :key="cand.name"
            type="button"
            class="mention-option"
            :class="{ active: idx === mentionActiveIndex }"
            @mousedown.prevent="selectMentionCandidate(cand)"
          >
            <span
              class="mention-opt-avatar"
              :style="{ background: resolveSenderAvatar(cand.name, cand.senderRoleRaw).color }"
            >
              {{ resolveSenderAvatar(cand.name, cand.senderRoleRaw).label }}
            </span>
            <span class="mention-opt-name">{{ cand.name }}</span>
            <span
              class="role-badge"
              :class="
                cand.role === 'AI'
                  ? 'badge-ai'
                  : cand.role === '官方'
                    ? 'badge-official'
                    : 'badge-member'
              "
            >
              {{ cand.role }}
            </span>
          </button>
        </div>
      </div>

      <!-- Quote preview bar -->
      <div v-if="quoteMsg" class="quote-bar">
        <span class="quote-bar-accent" />
        <span class="quote-bar-text">{{ buildQuoteSummary(quoteMsg) }}</span>
        <button type="button" class="quote-bar-close" @click="quoteMsg = null">✕</button>
      </div>

      <!-- WeChat minimalist composer -->
      <div class="composer-wrap">
        <div v-if="plusMenuOpen" class="plus-popover">
          <button type="button" class="plus-item" @click="imageInputRef?.click()">🖼 图片</button>
          <button type="button" class="plus-item" @click="videoInputRef?.click()">🎬 视频</button>
          <button type="button" class="plus-item" @click="fileInputRef?.click()">📎 文件</button>
        </div>

        <input ref="imageInputRef" type="file" accept="image/*" multiple class="hidden" @change="handleFileChosen" />
        <input ref="videoInputRef" type="file" accept="video/*" class="hidden" @change="handleFileChosen" />
        <input ref="fileInputRef" type="file" multiple class="hidden" @change="handleFileChosen" />

        <button
          type="button"
          class="composer-plus-btn"
          title="发送图片、视频或文件"
          :disabled="sending"
          @click.stop="plusMenuOpen = !plusMenuOpen"
        >
          +
        </button>

        <textarea
          ref="textareaRef"
          v-model="draft"
          rows="1"
          class="composer-input"
          placeholder="发消息…（输入 @ 提及成员，Enter 发送，Shift+Enter 换行）"
          @input="handleDraftInput"
          @click="updateMentionState"
          @keyup="updateMentionState"
          @keydown="handleTextareaKeydown"
          @paste="handlePaste"
        />

        <button
          v-if="draft.trim().length > 0"
          type="button"
          class="btn btn-primary composer-send-btn"
          :disabled="sending"
          @click="submitDraft"
        >
          {{ sending ? '发送中' : '发送' }}
        </button>
      </div>

      <div v-if="dragActive" class="drag-overlay">
        <div class="drag-overlay-box">松开鼠标即可上传附件到当前聊天室</div>
      </div>

      <ImageLightbox
        v-if="lightboxState"
        :src="lightboxState.src"
        :download-url="lightboxState.downloadUrl"
        :file-name="lightboxState.fileName"
        @close="lightboxState = null"
      />
    </template>
  </section>
</template>

<style scoped>
.chat-workspace {
  flex: 1;
  min-width: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-chat);
  position: relative;
}

.chat-empty-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--text-muted);
  font-size: 14px;
}

.empty-logo {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  opacity: 0.8;
}

.chat-header {
  height: 56px;
  padding: 0 16px;
  background: var(--bg-header);
  border-bottom: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
}

.chat-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.hdr-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--accent);
  flex-shrink: 0;
}

.hdr-dot.is-warn {
  background: #f59e0b;
}

.chat-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.chat-header-right {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.hdr-identity {
  font-size: 12.5px;
  color: var(--text-muted);
  margin-right: 4px;
}

.hdr-btn {
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text-secondary);
  border-radius: 8px;
  height: 30px;
  padding: 0 10px;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}

.hdr-btn:hover {
  background: var(--surface-hover);
  color: var(--text);
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 12px 16px 18px;
}

.load-more-wrap {
  display: flex;
  justify-content: center;
  margin-bottom: 12px;
}

.load-more-btn {
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text-secondary);
  border-radius: 999px;
  padding: 5px 14px;
  font-size: 12px;
  cursor: pointer;
}

.load-more-btn:hover:not(:disabled) {
  background: var(--surface-hover);
}

.chat-no-msg {
  padding: 48px 16px;
  text-align: center;
  font-size: 13.5px;
  color: var(--text-muted);
}

.msg-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-bottom: 14px;
}

.msg-row.is-mine {
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  margin-top: 2px;
}

.msg-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}

.msg-row.is-mine .msg-col {
  align-items: flex-end;
}

.msg-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 5px;
}

.msg-sender {
  font-size: 12px;
  color: var(--text-muted);
  font-weight: 600;
}

.msg-time {
  font-size: 11px;
  color: var(--text-muted);
}

.role-badge {
  font-size: 10.5px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 4px;
}

.badge-ai {
  background: var(--badge-ai-bg);
  color: var(--badge-ai-text);
}

.badge-official {
  background: var(--badge-official-bg);
  color: var(--badge-official-text);
}

.badge-member {
  background: var(--badge-member-bg);
  color: var(--badge-member-text);
}

.at-me-badge {
  font-size: 10.5px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--danger-soft);
  color: var(--danger);
}

.msg-bubble {
  max-width: min(78%, 680px);
  padding: 10px 13px;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.05);
}

.bubble-mine {
  background: var(--bubble-mine);
  color: var(--bubble-mine-text);
}

.bubble-other {
  background: var(--bubble-other);
  color: var(--bubble-other-text);
  border: 1px solid var(--border);
}

.bubble-mention-me {
  border: 1.5px solid #f59e0b;
}

.msg-attachment {
  margin-top: 6px;
}

.att-image {
  display: block;
  max-width: min(260px, 72vw);
  max-height: 280px;
  border-radius: 10px;
  border: 1px solid var(--border);
  cursor: zoom-in;
  object-fit: cover;
  background: var(--surface);
}

.att-video {
  display: block;
  max-width: min(320px, 78vw);
  max-height: 280px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: #000000;
}

.att-file-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  max-width: 280px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text);
  text-decoration: none;
}

.att-file-card:hover {
  border-color: var(--accent);
}

.att-file-ext {
  width: 38px;
  height: 38px;
  border-radius: 8px;
  background: #3b82f6;
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.att-file-info {
  min-width: 0;
}

.att-file-name {
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.att-file-sub {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--text-muted);
}

.quote-action-btn {
  margin-top: 3px;
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 11.5px;
  padding: 2px 4px;
  cursor: pointer;
}

.quote-action-btn:hover {
  color: var(--accent);
}

/* Floating @ mention picker */
.mention-popover {
  border-top: 1px solid var(--border);
  background: var(--surface);
  box-shadow: 0 -6px 20px rgba(15, 23, 42, 0.08);
  flex-shrink: 0;
}

.mention-popover-hdr {
  padding: 5px 14px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--text-muted);
  background: var(--bg-secondary);
  border-bottom: 1px solid var(--border);
}

.mention-popover-list {
  max-height: 200px;
  overflow-y: auto;
}

.mention-option {
  width: 100%;
  border: none;
  background: transparent;
  padding: 8px 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  color: var(--text);
  text-align: left;
}

.mention-option:hover,
.mention-option.active {
  background: var(--surface-active);
}

.mention-opt-avatar {
  width: 26px;
  height: 26px;
  border-radius: 6px;
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.mention-opt-name {
  flex: 1;
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Quote bar */
.quote-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 14px;
  background: var(--bg-secondary);
  border-top: 1px solid var(--border);
  flex-shrink: 0;
}

.quote-bar-accent {
  width: 3px;
  height: 16px;
  border-radius: 2px;
  background: var(--accent);
}

.quote-bar-text {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.quote-bar-close {
  border: none;
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font-size: 14px;
}

/* Composer */
.composer-wrap {
  position: relative;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px 14px;
  background: var(--bg-composer);
  border-top: 1px solid var(--border);
  flex-shrink: 0;
}

.plus-popover {
  position: absolute;
  bottom: 62px;
  left: 14px;
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 12px;
  padding: 6px;
  box-shadow: var(--shadow-lg);
  display: flex;
  gap: 6px;
  z-index: 20;
}

.plus-item {
  border: 1px solid var(--border);
  background: var(--surface-subtle);
  color: var(--text);
  border-radius: 8px;
  padding: 8px 12px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.plus-item:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.composer-plus-btn {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  border: 1px solid var(--border-strong);
  background: var(--surface);
  color: var(--text);
  font-size: 22px;
  line-height: 1;
  cursor: pointer;
  flex-shrink: 0;
}

.composer-plus-btn:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}

.composer-input {
  flex: 1;
  min-width: 0;
  min-height: 40px;
  max-height: 120px;
  resize: none;
  padding: 9px 12px;
  border-radius: 10px;
  border: 1px solid var(--border-strong);
  background: var(--surface);
  color: var(--text);
  font-size: 14.5px;
  line-height: 1.45;
  outline: none;
}

.composer-input:focus {
  border-color: var(--accent);
}

.composer-send-btn {
  height: 40px;
  padding: 0 18px;
  flex-shrink: 0;
}

.drag-overlay {
  position: absolute;
  inset: 0;
  z-index: 50;
  background: rgba(7, 193, 96, 0.14);
  border: 2px dashed var(--accent);
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.drag-overlay-box {
  background: var(--surface);
  color: var(--accent);
  font-size: 15px;
  font-weight: 700;
  padding: 14px 24px;
  border-radius: 12px;
  box-shadow: var(--shadow);
}
</style>
