<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { buildAttachmentUrl } from '../api/client.js';
import { resolveSenderAvatar } from '../utils/avatar.js';
import {
  clipboardHasPlainText,
  dataUrlToImageFile,
  extractClipboardImageFile,
  isForeignEditableTarget
} from '../utils/clipboard.js';
import {
  buildChoiceStorageKey,
  formatChoiceDraftBanner,
  formatMultiChoiceReplyText,
  getDraftSelectionFromDraft,
  getOrderedChoiceDraftEntries,
  hasPendingChoiceDraftEntries,
  inferChoiceAnswerFromMessages,
  loadStoredChoiceAnswer,
  parseMessageChoiceSegments,
  removeCardFromChoiceDraft,
  saveStoredChoiceAnswer,
  updateChoiceDraft
} from '../utils/choice.js';
import { renderSafeMarkdown, stripMarkdownToPreview } from '../utils/markdown.js';
import {
  applyMentionSelection,
  buildMentionPool,
  filterMentionCandidates,
  findActiveMentionQuery,
  mentionsCurrentUser
} from '../utils/mentions.js';
import { getComposerActionMode } from '../utils/navigation.js';
import { extractRoomMemberCounts, formatRoomTitleWithCount } from '../utils/members.js';
import {
  computeMessageReadSummary,
  isAdminOnlyMessage,
  shouldShowMessageReadStatus
} from '../utils/readReceipts.js';
import {
  formatFileSize,
  formatMessageTime,
  formatUnreadBadge,
  getRoomDisplayName,
  truncateUnicodeSafe
} from '../utils/rooms.js';
import {
  computePrependedScrollTop,
  createScrollController,
  detectGeometryChange,
  isNearBottom,
  shouldTriggerLoadMoreOnScroll,
  TOP_LOAD_THRESHOLD_PX
} from '../utils/scroll.js';
import { getSystemNoticeKey, isSystemNotice } from '../utils/systemNotice.js';
import {
  isRoomStealthEnabled,
  loadStealthRoomMap,
  setRoomStealthEnabled
} from '../utils/stealthMode.js';
import { OFFLINE_SEND_TIP } from '../utils/offline.js';
import { formatFileBytes, formatUploadStatusText } from '../utils/upload.js';
import { formatVideoDuration, openVideoWithDesktopFallback } from '../utils/videoPlayer.js';
import ChoiceCard from './ChoiceCard.vue';
import ImageLightbox from './ImageLightbox.vue';
import SystemNoticeItem from './SystemNoticeItem.vue';
import VideoPlayerWindow from './VideoPlayerWindow.vue';

const props = defineProps({
  auth: { type: Object, required: true },
  room: { type: Object, default: null },
  messages: { type: Array, default: () => [] },
  hasMore: { type: Boolean, default: false },
  initialLoading: { type: Boolean, default: false },
  loadingMore: { type: Boolean, default: false },
  sending: { type: Boolean, default: false },
  offlineMode: { type: Boolean, default: false },
  guestMode: { type: Boolean, default: false },
  selfMentionNames: { type: Array, default: () => [] },
  otherRoomsUnread: { type: Number, default: 0 },
  sseStatus: { type: String, default: 'connected' },
  roomMembers: { type: Array, default: () => [] },
  roomAssistant: { type: Object, default: null }
});

const emit = defineEmits([
  'back',
  'load-more',
  'send-text',
  'upload-file',
  'cancel-upload',
  'retry-upload',
  'remove-upload',
  'open-settings',
  'open-room-info',
  'open-read-receipt',
  'delete-message',
  'require-login',
  'notify'
]);

function requireGuestLogin(reason = 'manual') {
  if (!props.guestMode) return false;
  emit('require-login', reason);
  return true;
}

const messageReadSummaryMap = computed(() => {
  const map = new Map();
  if (props.guestMode || !props.auth?.isAdmin || !Array.isArray(props.messages)) {
    return map;
  }
  const members = Array.isArray(props.roomMembers) ? props.roomMembers : [];
  const assistant = props.roomAssistant || null;
  for (const msg of props.messages) {
    if (
      !msg ||
      !msg.id ||
      !shouldShowMessageReadStatus({
        isAdmin: true,
        message: msg,
        members,
        assistant
      })
    ) {
      continue;
    }
    const summary = computeMessageReadSummary(msg, members, assistant);
    if (summary.total > 0 && summary.label) {
      map.set(msg.id, summary);
    }
  }
  return map;
});

function getMessageReadSummary(msg) {
  if (!msg || !msg.id) return null;
  return messageReadSummaryMap.value.get(msg.id) || null;
}

const listRef = ref(null);
const contentWrapRef = ref(null);
const textareaRef = ref(null);
const fileInputRef = ref(null);
const imageInputRef = ref(null);
const videoInputRef = ref(null);

const draft = ref('');
const quoteMsg = ref(null);
const stealthRoomMap = ref(props.auth?.isAdmin === true ? loadStealthRoomMap() : {});
const stealthMode = computed(() =>
  !props.guestMode &&
  isRoomStealthEnabled(stealthRoomMap.value, props.room?.token, props.auth?.isAdmin === true)
);
const activeChoiceDraft = ref(null);
const reEditingChoiceKeys = ref(new Set());
const submittedChoiceAnswers = ref({});
const attachPanelOpen = ref(false);
const dragActive = ref(false);
const scrollCtrl = createScrollController();
const scrollState = ref(scrollCtrl.getState());
const pinnedToBottom = computed(() => scrollState.value.pinnedToBottom);
const expandedNoticeKeys = ref(new Set());
const lightboxState = ref(null);
const videoPlayerState = ref(null);
const videoDurationMap = ref({});
const failedVideoThumbKeys = ref(new Set());
const failedCachedImageKeys = ref(new Set());
const cachedFileStatusMap = ref({});
const busyFileActionMap = ref({});
const checkedFileStatusKeys = new Set();

// Scroll geometry & lifecycle guards (prevents layout shifts from falsely unpinning)
let lastClientHeight = 0;
let lastScrollHeight = 0;
let lastScrollTop = 0;
let isPrependingHistory = false;
let isProgrammaticScroll = false;
let roomScrollReady = false;
let pendingRoomReady = false;
let hasUserScrolled = false;
let prependAnchorHeight = 0;
let prependAnchorTop = 0;
let programmaticTimer = null;
let snapRaf1 = null;
let snapRaf2 = null;
let prependReleaseRaf = null;
let listResizeObserver = null;
let boundListEl = null;
let msgSnapshot = {
  count: 0,
  firstKey: '',
  lastKey: '',
  lastContentLen: 0
};

// @ mention picker state
const activeMention = ref(null);
const mentionActiveIndex = ref(0);

const roomTitle = computed(() => (props.room ? getRoomDisplayName(props.room) : '舰桥'));
const roomMemberCount = computed(() => extractRoomMemberCounts(props.room).memberCount);
const roomTitleWithCount = computed(() => formatRoomTitleWithCount(roomTitle.value, roomMemberCount.value));
const roomBotName = computed(() => String(props.room?.bot_name || '').trim() || '项目助手');
const hasPendingChoiceDraft = computed(() => hasPendingChoiceDraftEntries(activeChoiceDraft.value));
const choiceDraftBannerText = computed(() =>
  hasPendingChoiceDraft.value ? formatChoiceDraftBanner(activeChoiceDraft.value) : ''
);
const composerMode = computed(() => getComposerActionMode(draft.value, hasPendingChoiceDraft.value));
const isQuotingStealthMessage = computed(() =>
  Boolean(!props.guestMode && props.auth?.isAdmin && isAdminOnlyMessage(quoteMsg.value))
);
const effectiveVisibility = computed(() =>
  !props.guestMode && props.auth?.isAdmin && (stealthMode.value || isQuotingStealthMessage.value)
    ? 'admin_only'
    : 'public'
);

function setCurrentRoomStealthMode(enabled) {
  if (props.guestMode || !props.auth?.isAdmin) return;
  const roomToken = String(props.room?.token || '').trim();
  if (!roomToken) return;
  stealthRoomMap.value = setRoomStealthEnabled(stealthRoomMap.value, roomToken, Boolean(enabled));
}

function toggleStealthMode() {
  if (props.guestMode) return;
  setCurrentRoomStealthMode(!stealthMode.value);
}

function handleDeleteMessageClick(msg) {
  if (props.guestMode || !props.auth?.isAdmin || !msg || !msg.id || msg.localUpload) return;
  if (props.offlineMode) {
    emit('notify', OFFLINE_SEND_TIP);
    return;
  }
  const confirmed =
    typeof window !== 'undefined' && typeof window.confirm === 'function'
      ? window.confirm('确定永久删除这条消息吗？删除后所有人将无法看到')
      : true;
  if (!confirmed) return;
  emit('delete-message', msg);
}

const mentionPool = computed(() => buildMentionPool(roomBotName.value, props.messages));
const knownMentionNames = computed(() => mentionPool.value.map((c) => c.name));
const filteredMentions = computed(() => {
  if (!activeMention.value) return [];
  return filterMentionCandidates(mentionPool.value, activeMention.value.query);
});
const mentionPickerVisible = computed(() => activeMention.value !== null && filteredMentions.value.length > 0);

function isMineMessage(msg) {
  if (props.guestMode) return false;
  if (!msg || isSystemNotice(msg)) return false;
  if (msg.localUpload) return true;
  const role = String(msg.sender_role || '').trim().toLowerCase();
  if (role === 'ai' || role === 'assistant' || role === 'bot') return false;
  if (props.auth.isAdmin) {
    return role === 'staff' || role === 'admin';
  }
  return role === 'customer' || role === 'user';
}

function isStaffOtherMessage(msg) {
  if (!msg || isMineMessage(msg) || isSystemNotice(msg)) return false;
  const role = String(msg.sender_role || '').trim().toLowerCase();
  return role === 'staff' || role === 'admin';
}

function getRoleBadge(msg) {
  const role = String(msg?.sender_role || '').trim().toLowerCase();
  const name = String(msg?.sender_name || '').trim();
  if (role === 'ai' || role === 'assistant' || role === 'bot' || name.includes('助手')) {
    return { label: '项目助手', cls: 'ai' };
  }
  if (role === 'staff' || role === 'admin') {
    return { label: '官方', cls: 'staff' };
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

function getVideoThumbKey(msg) {
  return makeAttachmentKey(props.room?.token, msg?.attachment_id);
}

function getVideoDurationLabel(msg) {
  const key = getVideoThumbKey(msg);
  return key ? videoDurationMap.value[key] || '' : '';
}

function isVideoThumbFailed(msg) {
  const key = getVideoThumbKey(msg);
  return key ? failedVideoThumbKeys.value.has(key) : false;
}

function onVideoThumbLoaded(msg, ev) {
  const key = getVideoThumbKey(msg);
  const formatted = formatVideoDuration(ev?.target?.duration);
  if (key && formatted && videoDurationMap.value[key] !== formatted) {
    videoDurationMap.value = { ...videoDurationMap.value, [key]: formatted };
  }
  onImageLoaded();
}

function onVideoThumbError(msg) {
  const key = getVideoThumbKey(msg);
  if (!key || failedVideoThumbKeys.value.has(key)) return;
  const next = new Set(failedVideoThumbKeys.value);
  next.add(key);
  failedVideoThumbKeys.value = next;
}

async function handleVideoCardClick(msg) {
  if (requireGuestLogin('video')) return;
  const roomToken = String(props.room?.token || '').trim();
  const attachmentId = String(msg?.attachment_id || '').trim();
  if (!roomToken || !attachmentId) return;
  const fileName = msg?.attachment_name || '视频播放';
  await openVideoWithDesktopFallback({
    roomToken,
    attachmentId,
    fileName,
    onOpenWebFloating: () => {
      videoPlayerState.value = {
        messageId: Number(msg?.id || 0),
        roomToken,
        attachmentId,
        src: attachmentSrc(msg, false),
        downloadUrl: attachmentSrc(msg, true),
        fileName,
        fileSizeText: formatFileSize(msg?.attachment_size) || ''
      };
    }
  });
}

function handleMessageDeleted(roomToken, messageId) {
  const tok = String(roomToken || '').trim();
  const targetId = Number(messageId || 0);
  if (!tok || targetId <= 0) return;
  if (
    videoPlayerState.value &&
    videoPlayerState.value.roomToken === tok &&
    Number(videoPlayerState.value.messageId || 0) === targetId
  ) {
    videoPlayerState.value = null;
  }
}

function attachmentSrc(msg, download = false) {
  return buildAttachmentUrl(props.room?.token, msg?.attachment_id, download);
}

function makeAttachmentKey(roomToken, attachmentId) {
  const tok = String(roomToken || '').trim();
  const id = String(attachmentId || '').trim();
  return tok && id ? `${tok}:${id}` : '';
}

function isDesktopMediaCacheAvailable() {
  return typeof window !== 'undefined' && Boolean(window.jianqiaoDesktop?.mediaCacheEnabled);
}

function imageAttachmentSrc(msg) {
  const roomToken = props.room?.token;
  const attachmentId = msg?.attachment_id;
  const fallback = buildAttachmentUrl(roomToken, attachmentId, false);
  if (!roomToken || !attachmentId) return fallback;
  const key = makeAttachmentKey(roomToken, attachmentId);
  if (failedCachedImageKeys.value.has(key)) return fallback;
  if (isDesktopMediaCacheAvailable() && typeof window.jianqiaoDesktop?.getCachedImageUrl === 'function') {
    const cachedUrl = window.jianqiaoDesktop.getCachedImageUrl(roomToken, attachmentId);
    if (cachedUrl) return cachedUrl;
  }
  return fallback;
}

function handleImageLoadError(msg) {
  const key = makeAttachmentKey(props.room?.token, msg?.attachment_id);
  if (!key || failedCachedImageKeys.value.has(key)) return;
  if (!isDesktopMediaCacheAvailable()) return;
  const next = new Set(failedCachedImageKeys.value);
  next.add(key);
  failedCachedImageKeys.value = next;
}

function isFileAttachment(msg) {
  return Boolean(msg?.attachment_id) && !isImageAttachment(msg) && !isVideoAttachment(msg);
}

function isFileCachedLocally(msg) {
  const key = makeAttachmentKey(props.room?.token, msg?.attachment_id);
  return Boolean(key && cachedFileStatusMap.value[key]);
}

function isFileActionBusy(msg) {
  const key = makeAttachmentKey(props.room?.token, msg?.attachment_id);
  return Boolean(key && busyFileActionMap.value[key]);
}

function refreshVisibleFileCacheBadges(list) {
  if (props.guestMode) return;
  if (
    typeof window === 'undefined' ||
    typeof window.jianqiaoDesktop?.getCachedFileStatus !== 'function'
  ) {
    return;
  }
  const roomToken = String(props.room?.token || '').trim();
  if (!roomToken || !Array.isArray(list) || list.length === 0) return;

  // Pure local disk stat check ONLY — strictly zero network requests or prefetching
  for (const msg of list) {
    if (!isFileAttachment(msg)) continue;
    const attachmentId = String(msg.attachment_id || '').trim();
    const key = makeAttachmentKey(roomToken, attachmentId);
    if (!key || checkedFileStatusKeys.has(key)) continue;
    checkedFileStatusKeys.add(key);
    window.jianqiaoDesktop
      .getCachedFileStatus({ roomToken, attachmentId })
      .then((res) => {
        if (res && res.cached) {
          cachedFileStatusMap.value = { ...cachedFileStatusMap.value, [key]: true };
        }
      })
      .catch(() => {});
  }
}

async function handleFileActionClick(msg, mode, ev) {
  if (props.guestMode) {
    ev?.preventDefault?.();
    requireGuestLogin(mode === 'download' ? 'file_download' : 'file_preview');
    return;
  }
  if (
    typeof window === 'undefined' ||
    typeof window.jianqiaoDesktop?.openOrDownloadAttachment !== 'function'
  ) {
    // Normal web browser: preserve default <a href> behavior unchanged
    return;
  }
  ev?.preventDefault?.();
  const roomToken = String(props.room?.token || '').trim();
  const attachmentId = String(msg?.attachment_id || '').trim();
  const key = makeAttachmentKey(roomToken, attachmentId);
  if (!key || busyFileActionMap.value[key]) return;

  busyFileActionMap.value = { ...busyFileActionMap.value, [key]: mode };
  try {
    const res = await window.jianqiaoDesktop.openOrDownloadAttachment({
      roomToken,
      attachmentId,
      fileName: msg?.attachment_name || 'file',
      mode
    });
    if (res && res.cached) {
      cachedFileStatusMap.value = { ...cachedFileStatusMap.value, [key]: true };
    }
    if (res && res.ok) {
      if (mode === 'download' && !res.canceled) {
        emit('notify', res.fromCache ? '已从本地缓存保存文件' : '文件已保存并缓存到本地');
      }
    } else if (res && !res.canceled) {
      emit('notify', res.error || (mode === 'preview' ? '打开文件失败' : '下载文件失败'));
    }
  } catch (err) {
    emit('notify', err?.message || (mode === 'preview' ? '打开文件失败' : '下载文件失败'));
  } finally {
    const nextBusy = { ...busyFileActionMap.value };
    delete nextBusy[key];
    busyFileActionMap.value = nextBusy;
  }
}

function getFileExt(name) {
  const s = String(name || '').trim();
  const dot = s.lastIndexOf('.');
  if (dot < 0 || dot === s.length - 1) return 'FILE';
  return s.slice(dot + 1, dot + 5).toUpperCase();
}

function getFileExtClass(name) {
  const ext = getFileExt(name).toLowerCase();
  if (ext === 'pdf') return 'pdf';
  if (ext === 'doc' || ext === 'docx') return 'doc';
  if (ext === 'xls' || ext === 'xlsx' || ext === 'csv') return 'xls';
  if (ext === 'ppt' || ext === 'pptx') return 'ppt';
  if (ext === 'zip' || ext === 'rar' || ext === '7z' || ext === 'tar' || ext === 'gz') return 'zip';
  if (ext === 'txt' || ext === 'md' || ext === 'json' || ext === 'log') return 'txt';
  return '';
}

function renderMarkdownSegment(text) {
  return renderSafeMarkdown(text || '', {
    knownMentionNames: knownMentionNames.value,
    selfMentionNames: props.selfMentionNames
  });
}

function getMessageSegments(msg) {
  return parseMessageChoiceSegments(msg?.content || '');
}

function getChoiceBlockCount(msg) {
  const segs = getMessageSegments(msg);
  let count = 0;
  for (const s of segs) {
    if (s.type === 'choice') count++;
  }
  return count;
}

function messageHasDuplicateChoiceTitles(msg) {
  if (!msg) return false;
  const seen = new Set();
  for (const seg of getMessageSegments(msg)) {
    if (seg.type !== 'choice') continue;
    const title = String(seg.choice?.title || '').trim();
    if (seen.has(title)) return true;
    seen.add(title);
  }
  return false;
}

function getSafeStorage() {
  try {
    return typeof window !== 'undefined' ? window.localStorage : null;
  } catch {
    return null;
  }
}

function makeCardKey(msgId, blockIndex) {
  return `${props.room?.token || ''}:${msgId || 0}:${blockIndex || 0}`;
}

function getDraftSelectionForCard(msgId, blockIndex) {
  return getDraftSelectionFromDraft(activeChoiceDraft.value, msgId, blockIndex);
}

function getAnsweredSelectionForCard(msg, seg) {
  const roomToken = props.room?.token || '';
  const msgId = msg?.id || 0;
  const blockIndex = seg?.blockIndex || 0;
  const blockCount = getChoiceBlockCount(msg);

  const inferred = inferChoiceAnswerFromMessages(props.messages, msgId, seg.choice, { blockCount, blockIndex });
  if (props.guestMode) {
    return inferred || null;
  }
  const storageKey = buildChoiceStorageKey(roomToken, msgId, blockIndex);
  const localSubmitted = storageKey ? submittedChoiceAnswers.value[storageKey] || null : null;

  if (inferred && (!localSubmitted || inferred.replyMsgId >= (localSubmitted.replyMsgId || 0))) {
    return inferred;
  }
  if (localSubmitted) {
    return localSubmitted;
  }
  if (storageKey) {
    return loadStoredChoiceAnswer(getSafeStorage(), storageKey, seg.choice);
  }
  return null;
}

function isCardReEditing(msgId, blockIndex) {
  return reEditingChoiceKeys.value.has(makeCardKey(msgId, blockIndex));
}

function handleChoiceDraftUpdate(payload) {
  if (requireGuestLogin('choice')) return;
  if (!payload || props.sending) return;
  const targetMsgId = Number(payload.msgId || 0);
  const prevMsgId = Number(activeChoiceDraft.value?.msgId || 0);
  const sourceMsg = props.messages.find((m) => Number(m?.id || 0) === targetMsgId);
  const totalCards = sourceMsg ? getChoiceBlockCount(sourceMsg) : 0;

  const nextDraft = updateChoiceDraft(activeChoiceDraft.value, {
    roomToken: props.room?.token || '',
    msgId: targetMsgId,
    blockIndex: payload.blockIndex || 0,
    choice: payload.choice,
    selection: payload.selection,
    totalCards
  });

  if (prevMsgId && nextDraft && Number(nextDraft.msgId || 0) !== prevMsgId && reEditingChoiceKeys.value.size > 0) {
    const oldPrefix = `${props.room?.token || ''}:${prevMsgId}:`;
    let changed = false;
    const nextReEditing = new Set(reEditingChoiceKeys.value);
    for (const k of nextReEditing) {
      if (k.startsWith(oldPrefix)) {
        nextReEditing.delete(k);
        changed = true;
      }
    }
    if (changed) {
      reEditingChoiceKeys.value = nextReEditing;
    }
  }

  activeChoiceDraft.value = nextDraft;
  if (hasPendingChoiceDraftEntries(nextDraft)) {
    quoteMsg.value = null;
    attachPanelOpen.value = false;
  }
}

function startCardReselect(msgId, blockIndex) {
  if (requireGuestLogin('choice')) return;
  if (props.sending) return;
  const key = makeCardKey(msgId, blockIndex);
  const next = new Set(reEditingChoiceKeys.value);
  next.add(key);

  // Only clear active draft if it belongs to a different message; preserve other cards in the same message
  const cur = activeChoiceDraft.value;
  if (cur && Number(cur.msgId || 0) !== Number(msgId || 0)) {
    for (const entry of getOrderedChoiceDraftEntries(cur)) {
      next.delete(makeCardKey(cur.msgId, entry.blockIndex));
    }
    activeChoiceDraft.value = null;
  }
  reEditingChoiceKeys.value = next;
}

function cancelCardReselect(msgId, blockIndex) {
  const key = makeCardKey(msgId, blockIndex);
  if (reEditingChoiceKeys.value.has(key)) {
    const next = new Set(reEditingChoiceKeys.value);
    next.delete(key);
    reEditingChoiceKeys.value = next;
  }
  activeChoiceDraft.value = removeCardFromChoiceDraft(activeChoiceDraft.value, msgId, blockIndex);
}

function clearActiveChoiceDraft() {
  const cur = activeChoiceDraft.value;
  if (cur && reEditingChoiceKeys.value.size > 0) {
    const prefix = `${props.room?.token || ''}:${cur.msgId || 0}:`;
    let changed = false;
    const next = new Set(reEditingChoiceKeys.value);
    for (const k of next) {
      if (k.startsWith(prefix)) {
        next.delete(k);
        changed = true;
      }
    }
    if (changed) {
      reEditingChoiceKeys.value = next;
    }
  }
  activeChoiceDraft.value = null;
}

function isMessageMentioningMe(msg) {
  if (props.guestMode || !msg || isMineMessage(msg) || isSystemNotice(msg)) return false;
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
  if (requireGuestLogin('reply')) return;
  quoteMsg.value = msg;
  attachPanelOpen.value = false;
  nextTick(() => textareaRef.value?.focus());
}

function handleHeaderRightClick() {
  if (requireGuestLogin('members')) return;
  if (props.room) {
    emit('open-room-info');
  } else {
    emit('open-settings');
  }
}

function buildQuoteSummary(msg) {
  if (!msg) return '';
  const who = String(msg.sender_name || '').trim() || '消息';
  let snippet = stripMarkdownToPreview(msg.content || '');
  if (!snippet && msg.attachment_id) {
    snippet = isImageAttachment(msg) ? '[图片]' : `[文件] ${msg.attachment_name || '附件'}`;
  }
  snippet = truncateUnicodeSafe(snippet, 56);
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
  el.style.height = `${Math.min(132, Math.max(36, el.scrollHeight))}px`;
}

function handleTextareaFocus() {
  if (props.guestMode) {
    textareaRef.value?.blur?.();
    requireGuestLogin('send');
    return;
  }
  attachPanelOpen.value = false;
}

function handleTextareaClick() {
  if (props.guestMode) {
    textareaRef.value?.blur?.();
    requireGuestLogin('send');
    return;
  }
  updateMentionState();
}

function handleDraftInput() {
  if (props.guestMode) {
    draft.value = '';
    requireGuestLogin('send');
    return;
  }
  if (composerMode.value === 'send' && attachPanelOpen.value) {
    attachPanelOpen.value = false;
  }
  autoGrowTextarea();
  updateMentionState();
}

function handleComposerAction() {
  if (props.guestMode) {
    requireGuestLogin(composerMode.value === 'send' ? 'send' : 'attachment');
    return;
  }
  if (composerMode.value === 'send') {
    submitDraft();
  } else {
    attachPanelOpen.value = !attachPanelOpen.value;
  }
}

function handleAttachTileClick(kind) {
  if (requireGuestLogin('attachment')) return;
  if (kind === 'image') {
    imageInputRef.value?.click();
  } else if (kind === 'video') {
    videoInputRef.value?.click();
  } else {
    fileInputRef.value?.click();
  }
}

function handleTextareaKeydown(ev) {
  if (props.guestMode) {
    ev?.preventDefault?.();
    requireGuestLogin('send');
    return;
  }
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
  if (requireGuestLogin('send')) return;
  const text = String(draft.value || '').trim();
  const choiceDraft = hasPendingChoiceDraft.value ? activeChoiceDraft.value : null;
  if ((!text && !choiceDraft) || props.sending || !props.room) return;
  if (props.offlineMode) {
    emit('notify', OFFLINE_SEND_TIP);
    return;
  }

  if (choiceDraft) {
    const entries = getOrderedChoiceDraftEntries(choiceDraft);
    const sourceMsg = props.messages.find((m) => Number(m?.id || 0) === Number(choiceDraft.msgId || 0));
    const forceIndexTag = messageHasDuplicateChoiceTitles(sourceMsg);
    const content = formatMultiChoiceReplyText(entries, text, { forceIndexTag });
    if (!content) return;

    const replyId = Number(choiceDraft.msgId || 0) || quoteMsg.value?.id || 0;
    const roomToken = props.room?.token || choiceDraft.roomToken || '';
    const committedItems = entries.map((entry) => ({
      storageKey: buildChoiceStorageKey(roomToken, choiceDraft.msgId, entry.blockIndex),
      cardKey: makeCardKey(choiceDraft.msgId, entry.blockIndex),
      selection: {
        selectedIds: [...(entry.selection.selectedIds || [])],
        selectedNone: Boolean(entry.selection.selectedNone)
      }
    }));

    const visibility = effectiveVisibility.value;
    attachPanelOpen.value = false;
    activeMention.value = null;
    forceScrollForSend();
    emit('send-text', {
      content,
      replyToId: replyId,
      visibility,
      onSuccess: (sent) => {
        const storage = getSafeStorage();
        const nextSubmitted = { ...submittedChoiceAnswers.value };
        const nextReEditing = new Set(reEditingChoiceKeys.value);
        let reEditingChanged = false;
        const replyMsgId = Number(sent?.id || 0);

        for (const item of committedItems) {
          if (item.storageKey) {
            saveStoredChoiceAnswer(storage, item.storageKey, item.selection);
            nextSubmitted[item.storageKey] = {
              ...item.selection,
              replyMsgId
            };
          }
          if (nextReEditing.has(item.cardKey)) {
            nextReEditing.delete(item.cardKey);
            reEditingChanged = true;
          }
        }

        submittedChoiceAnswers.value = nextSubmitted;
        if (reEditingChanged) {
          reEditingChoiceKeys.value = nextReEditing;
        }
        activeChoiceDraft.value = null;
        draft.value = '';
        quoteMsg.value = null;
        nextTick(autoGrowTextarea);
      },
      onError: () => {
        // Keep activeChoiceDraft and draft intact so user can retry immediately
      }
    });
    return;
  }

  const replyId = quoteMsg.value?.id || 0;
  const visibility = effectiveVisibility.value;
  const content = quoteMsg.value ? `${buildQuoteSummary(quoteMsg.value)}\n\n${text}` : text;
  draft.value = '';
  quoteMsg.value = null;
  activeMention.value = null;
  attachPanelOpen.value = false;
  nextTick(autoGrowTextarea);
  forceScrollForSend();
  emit('send-text', { content, replyToId: replyId, visibility });
}

function handleFileChosen(ev) {
  const files = ev.target?.files;
  if (!files || files.length === 0) return;
  if (props.guestMode) {
    ev.target.value = '';
    attachPanelOpen.value = false;
    requireGuestLogin('attachment');
    return;
  }
  if (props.offlineMode) {
    ev.target.value = '';
    attachPanelOpen.value = false;
    emit('notify', OFFLINE_SEND_TIP);
    return;
  }
  const picked = Array.from(files);
  const visibility = effectiveVisibility.value;
  attachPanelOpen.value = false;
  ev.target.value = '';
  for (const f of picked) {
    forceScrollForSend();
    emit('upload-file', { file: f, replyToId: quoteMsg.value?.id || 0, visibility });
  }
  quoteMsg.value = null;
}

let lastHandledPasteTs = 0;
let nativePasteFallbackTimer = null;
let readingNativeClipboard = false;
let unsubscribeNativePaste = null;

function uploadPastedImageFile(file) {
  if (!file || !props.room || props.sending) return false;
  if (props.offlineMode) {
    emit('notify', OFFLINE_SEND_TIP);
    return false;
  }
  const visibility = effectiveVisibility.value;
  forceScrollForSend();
  emit('upload-file', { file, replyToId: quoteMsg.value?.id || 0, visibility });
  quoteMsg.value = null;
  return true;
}

async function tryUploadNativeClipboardImage() {
  if (readingNativeClipboard || !props.room || props.sending) return false;
  const reader = typeof window !== 'undefined' ? window.jianqiaoDesktop?.readClipboardImage : null;
  if (typeof reader !== 'function') return false;
  readingNativeClipboard = true;
  try {
    const res = await reader();
    if (!res || !res.ok || !res.dataUrl) return false;
    const file = dataUrlToImageFile(res.dataUrl);
    if (!file) return false;
    return uploadPastedImageFile(file);
  } catch {
    return false;
  } finally {
    readingNativeClipboard = false;
  }
}

function processPasteEvent(ev, { fromTextarea = false } = {}) {
  if (!ev || ev.__jianqiaoPasteHandled || !props.room || props.sending || lightboxState.value) return;
  if (!fromTextarea && isForeignEditableTarget(ev.target, textareaRef.value)) return;
  if (!fromTextarea && textareaRef.value && textareaRef.value.offsetParent === null) return;
  if (props.guestMode) {
    ev.__jianqiaoPasteHandled = true;
    ev.preventDefault();
    requireGuestLogin('attachment');
    return;
  }

  ev.__jianqiaoPasteHandled = true;
  lastHandledPasteTs = Date.now();
  if (nativePasteFallbackTimer) {
    clearTimeout(nativePasteFallbackTimer);
    nativePasteFallbackTimer = null;
  }

  const file = extractClipboardImageFile(ev.clipboardData);
  if (file) {
    ev.preventDefault();
    uploadPastedImageFile(file);
    return;
  }

  // Strictly preserve default plain-text paste inside textarea
  if (fromTextarea && clipboardHasPlainText(ev.clipboardData)) {
    return;
  }

  // Electron native clipboard image fallback:
  // - Non-textarea chat area: always safely attempt native clipboard image read when clipboardData lacks an image
  // - Textarea (#msgInput): only when clipboardData has no plain text (never hijacks plain-text paste)
  if ((!fromTextarea || !clipboardHasPlainText(ev.clipboardData)) && typeof window !== 'undefined' && typeof window.jianqiaoDesktop?.readClipboardImage === 'function') {
    ev.preventDefault();
    tryUploadNativeClipboardImage();
  }
}

function handlePaste(ev) {
  processPasteEvent(ev, { fromTextarea: true });
}

function handleGlobalPaste(ev) {
  processPasteEvent(ev, { fromTextarea: false });
}

function scheduleNativeClipboardImageFallback() {
  if (!props.room || props.sending || lightboxState.value) return;
  const activeEl = typeof document !== 'undefined' ? document.activeElement : null;
  if (isForeignEditableTarget(activeEl, textareaRef.value)) return;
  if (textareaRef.value && textareaRef.value.offsetParent === null) return;
  if (typeof window === 'undefined' || typeof window.jianqiaoDesktop?.readClipboardImage !== 'function') return;

  if (nativePasteFallbackTimer) {
    clearTimeout(nativePasteFallbackTimer);
  }
  const triggerAt = Date.now();
  nativePasteFallbackTimer = setTimeout(() => {
    nativePasteFallbackTimer = null;
    if (lastHandledPasteTs >= triggerAt - 40) return;
    tryUploadNativeClipboardImage();
  }, 40);
}

function handleGlobalPasteKeydown(ev) {
  if (props.guestMode || !ev || !props.room || props.sending || lightboxState.value) return;
  const isPasteShortcut = (ev.ctrlKey || ev.metaKey) && !ev.altKey && String(ev.key || '').toLowerCase() === 'v';
  if (!isPasteShortcut) return;
  if (isForeignEditableTarget(ev.target, textareaRef.value)) return;
  if (textareaRef.value && ev.target === textareaRef.value) return;
  scheduleNativeClipboardImageFallback();
}

function focusInput() {
  nextTick(() => {
    const el = textareaRef.value;
    if (el && typeof el.focus === 'function') {
      try {
        el.focus();
      } catch {}
    }
  });
}

function handleDrop(ev) {
  dragActive.value = false;
  if (requireGuestLogin('attachment')) return;
  const files = ev.dataTransfer?.files;
  if (!files || files.length === 0) return;
  if (props.offlineMode) {
    emit('notify', OFFLINE_SEND_TIP);
    return;
  }
  const visibility = effectiveVisibility.value;
  for (const f of Array.from(files)) {
    forceScrollForSend();
    emit('upload-file', { file: f, replyToId: quoteMsg.value?.id || 0, visibility });
  }
  quoteMsg.value = null;
}

function getMessageKey(msg) {
  if (!msg) return '';
  if (msg.clientTempId) return `upload:${msg.clientTempId}`;
  if (msg.id) return `id:${msg.id}`;
  return `tmp:${msg.created_at || ''}:${String(msg.content || '').slice(0, 24)}`;
}

function captureMetrics(el) {
  return {
    scrollTop: el.scrollTop,
    clientHeight: el.clientHeight,
    scrollHeight: el.scrollHeight
  };
}

function syncGeometry(el) {
  if (!el) return;
  lastClientHeight = el.clientHeight;
  lastScrollHeight = el.scrollHeight;
  lastScrollTop = el.scrollTop;
}

function cancelScheduledSnap() {
  if (snapRaf1 !== null && typeof cancelAnimationFrame === 'function') {
    cancelAnimationFrame(snapRaf1);
  }
  if (snapRaf2 !== null && typeof cancelAnimationFrame === 'function') {
    cancelAnimationFrame(snapRaf2);
  }
  if (prependReleaseRaf !== null && typeof cancelAnimationFrame === 'function') {
    cancelAnimationFrame(prependReleaseRaf);
  }
  snapRaf1 = null;
  snapRaf2 = null;
  prependReleaseRaf = null;
}

function clearProgrammaticGuard() {
  isProgrammaticScroll = false;
  if (programmaticTimer) {
    clearTimeout(programmaticTimer);
    programmaticTimer = null;
  }
}

function performScrollToBottom({ smooth = false, markReady = false } = {}) {
  const el = listRef.value;
  if (!el) return;
  cancelScheduledSnap();
  clearProgrammaticGuard();
  isProgrammaticScroll = true;

  if (smooth && typeof el.scrollTo === 'function') {
    try {
      el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    } catch {
      el.scrollTop = el.scrollHeight;
    }
    syncGeometry(el);
    programmaticTimer = setTimeout(() => {
      programmaticTimer = null;
      if (isProgrammaticScroll && listRef.value) {
        listRef.value.scrollTop = listRef.value.scrollHeight;
        syncGeometry(listRef.value);
      }
      isProgrammaticScroll = false;
      if ((markReady || pendingRoomReady) && !props.initialLoading) {
        pendingRoomReady = false;
        roomScrollReady = true;
      }
    }, 650);
    return;
  }

  el.scrollTop = el.scrollHeight;
  syncGeometry(el);

  if (typeof requestAnimationFrame === 'function') {
    snapRaf1 = requestAnimationFrame(() => {
      snapRaf1 = null;
      if (!listRef.value) {
        clearProgrammaticGuard();
        if ((markReady || pendingRoomReady) && !props.initialLoading) {
          pendingRoomReady = false;
          roomScrollReady = true;
        }
        return;
      }
      listRef.value.scrollTop = listRef.value.scrollHeight;
      syncGeometry(listRef.value);
      snapRaf2 = requestAnimationFrame(() => {
        snapRaf2 = null;
        if (listRef.value) {
          listRef.value.scrollTop = listRef.value.scrollHeight;
          syncGeometry(listRef.value);
        }
        clearProgrammaticGuard();
        if ((markReady || pendingRoomReady) && !props.initialLoading) {
          pendingRoomReady = false;
          roomScrollReady = true;
        }
      });
    });
  } else {
    clearProgrammaticGuard();
    if ((markReady || pendingRoomReady) && !props.initialLoading) {
      pendingRoomReady = false;
      roomScrollReady = true;
    }
  }
}

function scheduleScrollToBottom({ smooth = false, markReady = false } = {}) {
  nextTick(() => {
    performScrollToBottom({ smooth, markReady });
  });
}

function handleUserScrollIntent() {
  if (isProgrammaticScroll) {
    cancelScheduledSnap();
    clearProgrammaticGuard();
    if (pendingRoomReady && !props.initialLoading) {
      pendingRoomReady = false;
      roomScrollReady = true;
    }
  }
  if (roomScrollReady && !isPrependingHistory && !props.initialLoading) {
    hasUserScrolled = true;
  }
}

function handleListScroll() {
  const el = listRef.value;
  if (!el) return;
  const prevScrollTop = lastScrollTop;
  if (isPrependingHistory) {
    syncGeometry(el);
    return;
  }

  const { geometryChanged } = detectGeometryChange(
    { clientHeight: lastClientHeight, scrollHeight: lastScrollHeight },
    { clientHeight: el.clientHeight, scrollHeight: el.scrollHeight }
  );

  if (geometryChanged) {
    syncGeometry(el);
    if (scrollCtrl.getState().pinnedToBottom) {
      performScrollToBottom({ smooth: false });
    }
    return;
  }

  if (isProgrammaticScroll) {
    syncGeometry(el);
    if (isNearBottom(captureMetrics(el))) {
      clearProgrammaticGuard();
    }
    return;
  }

  const metrics = captureMetrics(el);
  syncGeometry(el);
  scrollState.value = scrollCtrl.onUserScroll(metrics);

  if (
    shouldTriggerLoadMoreOnScroll({
      scrollTop: metrics.scrollTop,
      prevScrollTop,
      clientHeight: metrics.clientHeight,
      scrollHeight: metrics.scrollHeight,
      hasMore: props.hasMore,
      loadingMore: props.loadingMore,
      initialLoading: props.initialLoading,
      isPrependingHistory,
      isProgrammaticScroll,
      roomScrollReady,
      hasUserScrolled,
      messageCount: props.messages.length,
      thresholdPx: TOP_LOAD_THRESHOLD_PX
    })
  ) {
    triggerLoadMore();
  }
}

function scrollToBottom({ smooth = false } = {}) {
  scrollState.value = scrollCtrl.onJumpToBottomClick().state;
  scheduleScrollToBottom({ smooth });
}

function forceScrollForSend() {
  scrollState.value = scrollCtrl.onForceSend().state;
  scheduleScrollToBottom({ smooth: false });
}

function resetScrollForRoom() {
  roomScrollReady = false;
  pendingRoomReady = true;
  hasUserScrolled = false;
  scrollState.value = scrollCtrl.resetForRoom();
  scheduleScrollToBottom({ smooth: false, markReady: true });
}

function handleJumpToBottomClick() {
  scrollState.value = scrollCtrl.onJumpToBottomClick().state;
  performScrollToBottom({ smooth: true });
}

function triggerLoadMore() {
  if (props.loadingMore || props.initialLoading || !props.hasMore || isPrependingHistory) {
    return;
  }
  const el = listRef.value;
  const fallbackHeight = el ? el.scrollHeight : 0;
  const fallbackTop = el ? el.scrollTop : 0;
  hasUserScrolled = false;
  emit('load-more', {
    beforePrepend: () => {
      const curEl = listRef.value;
      prependAnchorHeight = curEl ? curEl.scrollHeight : fallbackHeight;
      prependAnchorTop = curEl ? curEl.scrollTop : fallbackTop;
      isPrependingHistory = true;
      scrollState.value = scrollCtrl.onPrependHistory().state;
    },
    afterPrepend: ({ cancelled = false } = {}) => {
      if (cancelled) {
        isPrependingHistory = false;
        hasUserScrolled = false;
        return;
      }
      nextTick(() => {
        if (listRef.value) {
          listRef.value.scrollTop = computePrependedScrollTop({
            prevScrollTop: prependAnchorTop,
            prevScrollHeight: prependAnchorHeight,
            nextScrollHeight: listRef.value.scrollHeight
          });
          syncGeometry(listRef.value);
          scrollState.value = scrollCtrl.onUserScroll(captureMetrics(listRef.value));
        }
        hasUserScrolled = false;
        if (typeof requestAnimationFrame === 'function') {
          prependReleaseRaf = requestAnimationFrame(() => {
            prependReleaseRaf = null;
            if (listRef.value) {
              syncGeometry(listRef.value);
            }
            hasUserScrolled = false;
            isPrependingHistory = false;
          });
        } else {
          isPrependingHistory = false;
        }
      });
    }
  });
}

async function handleLoadMoreClick() {
  triggerLoadMore();
}

function onImageLoaded() {
  if (isPrependingHistory) return;
  const res = scrollCtrl.onMediaLoaded();
  scrollState.value = res.state;
  if (res.shouldScroll) {
    performScrollToBottom({ smooth: false });
  }
}

function onCapturedMediaLoad(ev) {
  const tag = String(ev?.target?.tagName || '').toUpperCase();
  if (tag !== 'IMG' && tag !== 'VIDEO' && tag !== 'IFRAME') return;
  onImageLoaded();
}

function handleContainerOrViewportResize() {
  const el = listRef.value;
  if (!el || isPrependingHistory) return;
  const res = scrollCtrl.onViewportOrContainerResize(captureMetrics(el));
  scrollState.value = res.state;
  if (res.shouldScroll) {
    performScrollToBottom({ smooth: false });
  } else {
    syncGeometry(el);
  }
}

function handleForegroundResume() {
  if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
  const el = listRef.value;
  if (!el || isPrependingHistory) return;
  const res = scrollCtrl.onForegroundResume(captureMetrics(el));
  scrollState.value = res.state;
  if (res.shouldScroll) {
    performScrollToBottom({ smooth: false });
  }
}

function cleanupListObservers() {
  if (listResizeObserver) {
    try {
      listResizeObserver.disconnect();
    } catch {}
    listResizeObserver = null;
  }
  if (boundListEl) {
    boundListEl.removeEventListener('load', onCapturedMediaLoad, true);
    boundListEl = null;
  }
}

watch(
  [listRef, contentWrapRef],
  ([listEl, contentEl]) => {
    cleanupListObservers();
    if (!listEl) return;

    boundListEl = listEl;
    listEl.addEventListener('load', onCapturedMediaLoad, true);
    syncGeometry(listEl);

    if (typeof ResizeObserver !== 'undefined') {
      listResizeObserver = new ResizeObserver(() => {
        handleContainerOrViewportResize();
      });
      listResizeObserver.observe(listEl);
      if (contentEl) {
        listResizeObserver.observe(contentEl);
      }
    }
  },
  { immediate: true }
);

watch(
  () => [props.room?.token, props.messages],
  ([_tok, list]) => {
    refreshVisibleFileCacheBadges(list);
  },
  { immediate: true }
);

watch(
  () => props.room?.token,
  () => {
    expandedNoticeKeys.value = new Set();
    quoteMsg.value = null;
    activeChoiceDraft.value = null;
    reEditingChoiceKeys.value = new Set();
    activeMention.value = null;
    attachPanelOpen.value = false;
    isPrependingHistory = false;
    roomScrollReady = false;
    pendingRoomReady = true;
    hasUserScrolled = false;
    lastClientHeight = 0;
    lastScrollHeight = 0;
    lastScrollTop = 0;
    msgSnapshot = { count: 0, firstKey: '', lastKey: '', lastContentLen: 0 };
    resetScrollForRoom();
  }
);

watch(
  () => props.auth?.isAdmin,
  (isAdmin) => {
    stealthRoomMap.value = isAdmin === true ? loadStealthRoomMap() : {};
  }
);

watch(
  () => props.messages,
  (list) => {
    if (!quoteMsg.value || !quoteMsg.value.id) return;
    const stillExists = Array.isArray(list) && list.some((m) => m && Number(m.id) === Number(quoteMsg.value.id));
    if (!stillExists) {
      quoteMsg.value = null;
    }
  }
);

watch(
  () => {
    const list = props.messages || [];
    const first = list[0];
    const last = list[list.length - 1];
    return {
      count: list.length,
      firstKey: getMessageKey(first),
      lastKey: getMessageKey(last),
      lastContentLen: String(last?.content || '').length,
      lastMsg: last || null
    };
  },
  (next) => {
    const prev = msgSnapshot;
    msgSnapshot = {
      count: next.count,
      firstKey: next.firstKey,
      lastKey: next.lastKey,
      lastContentLen: next.lastContentLen
    };

    if (next.count === 0) return;

    // Prepend history at top: strictly preserve reading anchor, never yank to bottom
    const isPrepend =
      isPrependingHistory ||
      (next.count > prev.count &&
        Boolean(prev.lastKey) &&
        next.lastKey === prev.lastKey &&
        next.firstKey !== prev.firstKey);
    if (isPrepend) {
      scrollState.value = scrollCtrl.onPrependHistory().state;
      return;
    }

    // First batch loaded into empty room -> snap to bottom
    if (prev.count === 0 && next.count > 0) {
      resetScrollForRoom();
      return;
    }

    // Newly appended message(s) at tail
    if (next.count > prev.count && next.lastKey !== prev.lastKey) {
      const addedCount = next.count - prev.count;
      const ownMsg = isMineMessage(next.lastMsg);
      const silentNotice = addedCount === 1 && isSystemNotice(next.lastMsg);
      const { shouldScroll } = scrollCtrl.beforeAppendMessage({ isOwnMessage: ownMsg });
      const res = scrollCtrl.afterAppendMessage({
        shouldScroll,
        isOwnMessage: ownMsg,
        count: addedCount,
        silent: silentNotice
      });
      scrollState.value = res.state;
      if (res.shouldScroll) {
        performScrollToBottom({ smooth: false });
      }
      return;
    }

    // In-place update of tail message content (e.g. SSE update growing last bubble)
    if (
      next.count === prev.count &&
      next.lastKey === prev.lastKey &&
      next.lastContentLen !== prev.lastContentLen &&
      scrollCtrl.getState().pinnedToBottom
    ) {
      performScrollToBottom({ smooth: false });
    }
  },
  { flush: 'post' }
);

onMounted(() => {
  window.addEventListener('resize', handleContainerOrViewportResize);
  window.visualViewport?.addEventListener?.('resize', handleContainerOrViewportResize);
  window.addEventListener('focus', handleForegroundResume);
  window.addEventListener('paste', handleGlobalPaste);
  window.addEventListener('keydown', handleGlobalPasteKeydown);
  document.addEventListener('visibilitychange', handleForegroundResume);
  if (typeof window.jianqiaoDesktop?.onPasteRequested === 'function') {
    unsubscribeNativePaste = window.jianqiaoDesktop.onPasteRequested(() => {
      scheduleNativeClipboardImageFallback();
    });
  }
});

onBeforeUnmount(() => {
  cleanupListObservers();
  cancelScheduledSnap();
  clearProgrammaticGuard();
  if (nativePasteFallbackTimer) {
    clearTimeout(nativePasteFallbackTimer);
    nativePasteFallbackTimer = null;
  }
  if (typeof unsubscribeNativePaste === 'function') {
    unsubscribeNativePaste();
    unsubscribeNativePaste = null;
  }
  window.removeEventListener('resize', handleContainerOrViewportResize);
  window.visualViewport?.removeEventListener?.('resize', handleContainerOrViewportResize);
  window.removeEventListener('focus', handleForegroundResume);
  window.removeEventListener('paste', handleGlobalPaste);
  window.removeEventListener('keydown', handleGlobalPasteKeydown);
  document.removeEventListener('visibilitychange', handleForegroundResume);
});

function hasDraftText() {
  return (
    String(draft.value || '').trim().length > 0 ||
    Boolean(quoteMsg.value) ||
    Boolean(activeChoiceDraft.value)
  );
}

function hasOpenLightbox() {
  return Boolean(lightboxState.value || videoPlayerState.value);
}

function hasOpenVideoPlayer() {
  return Boolean(videoPlayerState.value);
}

defineExpose({
  scrollToBottom,
  forceScrollForSend,
  resetScrollForRoom,
  focusInput,
  hasDraftText,
  hasOpenLightbox,
  hasOpenVideoPlayer,
  handleMessageDeleted
});
</script>

<template>
  <section
    id="chatMain"
    class="chat-main"
    aria-label="聊天详情"
    @dragover.prevent="dragActive = true"
    @dragleave.self="dragActive = false"
    @drop.prevent="handleDrop"
  >
    <header class="chat-header">
      <div class="chat-header-left">
        <button
          v-if="!guestMode"
          id="backToListBtn"
          type="button"
          class="back-nav-btn mobile-only"
          aria-label="返回会话列表"
          title="返回会话列表"
          @click="emit('back')"
        >
          <svg
            viewBox="0 0 24 24"
            width="22"
            height="22"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <polyline points="15 18 9 12 15 6" />
          </svg>
          <span v-if="otherRoomsUnread > 0" id="backUnreadBadge" class="back-unread-pill">
            {{ formatUnreadBadge(otherRoomsUnread) }}
          </span>
        </button>
      </div>

      <div class="chat-title-wrap">
        <div class="chat-title-row" :title="guestMode ? roomTitle : roomTitleWithCount">
          <span
            id="connDot"
            class="status-dot"
            :class="{ offline: sseStatus !== 'connected' }"
            :title="sseStatus === 'connected' ? '实时连接正常' : '连接重连中…'"
          />
          <h1 id="roomTitle" class="chat-title">{{ roomTitle }}</h1>
          <span v-if="!guestMode && roomMemberCount > 0" id="roomMemberCount" class="chat-title-count">
            ({{ roomMemberCount }})
          </span>
        </div>
        <div v-if="sseStatus !== 'connected'" id="connOfflineLabel" class="chat-offline-tip">
          连接重连中…
        </div>
      </div>

      <div class="chat-header-right">
        <button
          id="openChatSettingsBtn"
          type="button"
          class="chrome-icon-btn"
          :aria-label="guestMode ? '登录后查看聊天室信息' : room ? '聊天室信息与成员' : '配置'"
          :title="guestMode ? '登录后查看聊天室信息与成员' : room ? '聊天室信息与成员' : '配置与设置'"
          @click="handleHeaderRightClick"
        >
          <svg viewBox="0 0 24 24" width="20" height="20" fill="currentColor" aria-hidden="true">
            <circle cx="5" cy="12" r="1.75" />
            <circle cx="12" cy="12" r="1.75" />
            <circle cx="19" cy="12" r="1.75" />
          </svg>
        </button>
      </div>
    </header>

    <slot name="top-banner" />

    <!-- Desktop empty room selection state -->
    <div v-if="!room" id="desktopEmptyChat" class="desktop-empty-chat">
      <div class="desktop-empty-mark">舰桥</div>
      <p>从左侧选择一个会话开始沟通，或点击左上角「＋」加入新聊天室</p>
    </div>

    <template v-else>
      <div id="chatMessagesWrap" class="chat-messages-wrap">
        <main
          id="msgList"
          ref="listRef"
          class="chat-messages"
          @scroll="handleListScroll"
          @wheel.passive="handleUserScrollIntent"
          @touchstart.passive="handleUserScrollIntent"
          @pointerdown.passive="handleUserScrollIntent"
          @click="attachPanelOpen = false"
        >
          <div ref="contentWrapRef" class="chat-messages-inner">
            <div
              v-if="!initialLoading && messages.length > 0 && (hasMore || loadingMore)"
              id="loadMoreWrap"
              class="load-more-wrap"
            >
              <div
                v-if="loadingMore"
                id="historyLoadingTip"
                class="history-status-tip is-loading"
                role="status"
                aria-live="polite"
              >
                <span class="history-spinner" aria-hidden="true" />
                <span>正在加载更早消息…</span>
              </div>
              <button
                v-else
                id="loadMoreBtn"
                type="button"
                class="pill-btn load-more-subtle-btn"
                @click="handleLoadMoreClick"
              >
                加载更早消息
              </button>
            </div>

            <div
              v-else-if="!initialLoading && !hasMore && messages.length > 0"
              id="historyEndTip"
              class="load-more-wrap history-status-tip is-end"
            >
              <span>已显示全部历史消息</span>
            </div>

            <div
              v-if="initialLoading && messages.length === 0"
              id="initialLoadingState"
              class="empty-state initial-loading-state"
              role="status"
              aria-live="polite"
            >
              <span class="history-spinner large" aria-hidden="true" />
              <span>正在加载最近消息…</span>
            </div>

            <div v-else-if="!initialLoading && messages.length === 0" id="emptyState" class="empty-state">
              <template v-if="guestMode">
                <strong>暂无公开消息</strong>
                当前为临时只读浏览，登录后即可发送消息或上传文件与项目团队实时沟通。
              </template>
              <template v-else>
                <strong>欢迎来到舰桥</strong>
                在这里可以直接发文字、粘贴截图或上传需求文档，项目团队会第一时间响应。
              </template>
            </div>

          <template v-for="(msg, idx) in messages" :key="msg.clientTempId || msg.id || `tmp-${idx}`">
            <SystemNoticeItem
              v-if="isSystemNotice(msg)"
              :message="msg"
              :expanded="expandedNoticeKeys.has(getSystemNoticeKey(msg, idx))"
              @toggle="toggleSystemNotice(getSystemNoticeKey(msg, idx), idx === messages.length - 1)"
            />

            <div
              v-else
              class="msg-row"
              :class="{
                mine: isMineMessage(msg),
                other: !isMineMessage(msg),
                'staff-row': isStaffOtherMessage(msg)
              }"
            >
              <div
                class="msg-avatar"
                :style="{ background: resolveSenderAvatar(msg.sender_name, msg.sender_role, isMineMessage(msg)).color }"
              >
                {{ resolveSenderAvatar(msg.sender_name, msg.sender_role, isMineMessage(msg)).label }}
              </div>

              <div class="msg-col">
                <div class="msg-meta">
                  <span>{{ msg.sender_name || (isMineMessage(msg) ? '我' : '对方') }}</span>
                  <span v-if="getRoleBadge(msg)" class="role-badge" :class="getRoleBadge(msg).cls">
                    {{ getRoleBadge(msg).label }}
                  </span>
                  <span v-if="msg.created_at">{{ formatMessageTime(msg.created_at) }}</span>
                  <span v-if="!guestMode && isAdminOnlyMessage(msg)" class="stealth-badge" title="仅管理员与项目助手可见，客户不可见">
                    🔒 仅内部可见
                  </span>
                  <span v-if="isMessageMentioningMe(msg)" class="at-me-badge">@提到了你</span>
                </div>

                <template v-if="msg.localUpload">
                  <div
                    class="msg-local-upload-wrap"
                    :class="{ 'is-stealth': isAdminOnlyMessage(msg) }"
                    :data-upload-status="msg.uploadStatus"
                  >
                    <div v-if="msg.localPreviewUrl" class="msg-upload-preview-card">
                      <img
                        :src="msg.localPreviewUrl"
                        :alt="msg.attachment_name || '图片'"
                        class="msg-img upload-preview-img"
                        :class="{ 'is-uploading': msg.uploadStatus === 'uploading' }"
                        @load="onImageLoaded"
                      />
                    </div>
                    <div v-else class="msg-file-card-rich is-local-upload">
                      <div class="file-card-head">
                        <div class="file-ext-badge" :class="getFileExtClass(msg.attachment_name)">
                          {{ getFileExt(msg.attachment_name) }}
                        </div>
                        <div class="file-card-meta">
                          <div class="file-card-name">{{ msg.attachment_name || '附件文件' }}</div>
                          <div class="file-card-size">
                            <span>{{ formatFileBytes(msg.attachment_size) }}</span>
                          </div>
                        </div>
                      </div>
                    </div>

                    <div
                      class="msg-upload-progress-box"
                      :class="{
                        'is-failed': msg.uploadStatus === 'failed',
                        'is-processing': msg.uploadStatus === 'uploading' && msg.uploadPhase === 'processing'
                      }"
                    >
                      <div
                        v-if="msg.uploadStatus === 'uploading'"
                        class="upload-progress-track"
                        role="progressbar"
                        :aria-valuenow="msg.uploadIndeterminate ? undefined : msg.uploadPercent"
                        aria-valuemin="0"
                        aria-valuemax="100"
                      >
                        <div
                          class="upload-progress-bar"
                          :class="{
                            'is-indeterminate': msg.uploadIndeterminate,
                            'is-processing': msg.uploadPhase === 'processing'
                          }"
                          :style="
                            msg.uploadIndeterminate
                              ? undefined
                              : { width: `${Math.max(4, Math.min(99, Math.round(msg.uploadPercent || 0)))}%` }
                          "
                        />
                      </div>

                      <div class="upload-status-row">
                        <span
                          class="upload-status-text"
                          :class="{ 'is-error': msg.uploadStatus === 'failed' }"
                        >
                          {{ formatUploadStatusText(msg) }}
                        </span>

                        <div class="upload-status-actions">
                          <button
                            v-if="msg.uploadStatus === 'uploading'"
                            type="button"
                            class="upload-action-btn is-cancel"
                            @click="emit('cancel-upload', msg.clientTempId)"
                          >
                            取消
                          </button>
                          <template v-else>
                            <button
                              type="button"
                              class="upload-action-btn is-retry"
                              @click="emit('retry-upload', msg.clientTempId)"
                            >
                              重试
                            </button>
                            <button
                              type="button"
                              class="upload-action-btn is-remove"
                              @click="emit('remove-upload', msg.clientTempId)"
                            >
                              移除
                            </button>
                          </template>
                        </div>
                      </div>
                    </div>
                  </div>
                </template>

                <template v-else>
                <div
                  v-if="String(msg.content || '').trim() || !msg.attachment_id"
                  class="msg-bubble"
                  :class="{
                    'bubble-mine': isMineMessage(msg),
                    'bubble-other': !isMineMessage(msg),
                    'bubble-mention-me': isMessageMentioningMe(msg),
                    'bubble-stealth': !guestMode && isAdminOnlyMessage(msg)
                  }"
                >
                  <template
                    v-for="(seg, segIdx) in getMessageSegments(msg)"
                    :key="`${msg.id || idx}-${segIdx}`"
                  >
                    <div
                      v-if="seg.type === 'markdown'"
                      class="md-body"
                      v-html="renderMarkdownSegment(seg.content)"
                    />
                    <ChoiceCard
                      v-else
                      :choice="seg.choice"
                      :msg-id="msg.id || 0"
                      :block-index="seg.blockIndex"
                      :draft-selection="guestMode ? null : getDraftSelectionForCard(msg.id, seg.blockIndex)"
                      :answered-selection="getAnsweredSelectionForCard(msg, seg)"
                      :re-editing="!guestMode && isCardReEditing(msg.id, seg.blockIndex)"
                      :sending="sending"
                      :guest-mode="guestMode"
                      @update-draft="handleChoiceDraftUpdate"
                      @start-reselect="startCardReselect(msg.id, seg.blockIndex)"
                      @cancel-reselect="cancelCardReselect(msg.id, seg.blockIndex)"
                      @require-login="requireGuestLogin('choice')"
                    />
                  </template>
                </div>

                <template v-if="msg.attachment_id">
                  <button
                    v-if="guestMode && isImageAttachment(msg)"
                    type="button"
                    class="msg-guest-locked-card is-image"
                    :aria-label="`登录后查看图片 ${msg.attachment_name || '图片'}`"
                    @click="requireGuestLogin('image')"
                  >
                    <span class="guest-locked-icon" aria-hidden="true">
                      <svg
                        viewBox="0 0 24 24"
                        width="22"
                        height="22"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                      >
                        <rect x="3" y="4" width="18" height="16" rx="2.5" />
                        <circle cx="8.5" cy="9.5" r="1.5" />
                        <path d="M21 15.5l-4.5-4.5a1.5 1.5 0 0 0-2.1 0L6 19.5" />
                      </svg>
                    </span>
                    <span class="guest-locked-meta">
                      <span class="guest-locked-name">{{ msg.attachment_name || '图片附件' }}</span>
                      <span class="guest-locked-sub">
                        <span v-if="formatFileSize(msg.attachment_size)">{{ formatFileSize(msg.attachment_size) }} · </span>
                        <span>🔒 登录后查看图片</span>
                      </span>
                    </span>
                    <span class="guest-locked-cta">去登录</span>
                  </button>

                  <img
                    v-else-if="isImageAttachment(msg)"
                    :src="imageAttachmentSrc(msg)"
                    :alt="msg.attachment_name || '图片'"
                    class="msg-img"
                    loading="lazy"
                    @load="onImageLoaded"
                    @error="handleImageLoadError(msg)"
                    @click="
                      lightboxState = {
                        src: imageAttachmentSrc(msg),
                        fallbackSrc: attachmentSrc(msg, false),
                        downloadUrl: attachmentSrc(msg, true),
                        fileName: msg.attachment_name || 'image.png'
                      }
                    "
                  />

                  <button
                    v-else-if="guestMode && isVideoAttachment(msg)"
                    type="button"
                    class="msg-guest-locked-card is-video"
                    :aria-label="`登录后播放视频 ${msg.attachment_name || '视频'}`"
                    @click="requireGuestLogin('video')"
                  >
                    <span class="guest-locked-icon" aria-hidden="true">
                      <svg
                        viewBox="0 0 24 24"
                        width="22"
                        height="22"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                      >
                        <rect x="2.5" y="5.5" width="14" height="13" rx="2.5" />
                        <polygon points="16.5 10 21.5 7 21.5 17 16.5 14" />
                      </svg>
                    </span>
                    <span class="guest-locked-meta">
                      <span class="guest-locked-name">{{ msg.attachment_name || '视频文件' }}</span>
                      <span class="guest-locked-sub">
                        <span v-if="formatFileSize(msg.attachment_size)">{{ formatFileSize(msg.attachment_size) }} · </span>
                        <span>🔒 登录后播放视频</span>
                      </span>
                    </span>
                    <span class="guest-locked-cta">去登录</span>
                  </button>

                  <button
                    v-else-if="isVideoAttachment(msg)"
                    type="button"
                    class="msg-video-card"
                    title="点击在独立窗口播放"
                    :aria-label="`播放视频 ${msg.attachment_name || '视频'}`"
                    @click="handleVideoCardClick(msg)"
                  >
                    <video
                      v-if="!isVideoThumbFailed(msg)"
                      :src="attachmentSrc(msg, false)"
                      class="msg-video-thumb"
                      preload="metadata"
                      muted
                      playsinline
                      tabindex="-1"
                      @loadedmetadata="onVideoThumbLoaded(msg, $event)"
                      @error="onVideoThumbError(msg)"
                    />
                    <div v-else class="msg-video-fallback" aria-hidden="true">
                      <span class="msg-video-fallback-label">视频预览</span>
                    </div>
                    <span class="msg-video-play-btn" aria-hidden="true">
                      <svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor">
                        <path d="M8 5.14v13.72a1 1 0 0 0 1.53.85l10.86-6.86a1 1 0 0 0 0-1.7L9.53 4.29A1 1 0 0 0 8 5.14z" />
                      </svg>
                    </span>
                    <div class="msg-video-meta-bar">
                      <span class="msg-video-name">{{ msg.attachment_name || '视频文件' }}</span>
                      <span v-if="getVideoDurationLabel(msg) || formatFileSize(msg.attachment_size)" class="msg-video-badge">
                        {{ getVideoDurationLabel(msg) || formatFileSize(msg.attachment_size) }}
                      </span>
                    </div>
                  </button>

                  <div v-else class="msg-file-card-rich">
                    <div class="file-card-head">
                      <div class="file-ext-badge" :class="getFileExtClass(msg.attachment_name)">
                        {{ getFileExt(msg.attachment_name) }}
                      </div>
                      <div class="file-card-meta">
                        <div class="file-card-name">{{ msg.attachment_name || '附件文件' }}</div>
                        <div class="file-card-size">
                          <span>{{ formatFileSize(msg.attachment_size) || '文件附件' }}</span>
                          <span v-if="!guestMode && isFileCachedLocally(msg)" class="file-cached-badge">已缓存</span>
                        </div>
                      </div>
                    </div>
                    <div class="file-card-actions">
                      <template v-if="guestMode">
                        <button
                          type="button"
                          class="file-action-btn is-guest-locked"
                          @click="requireGuestLogin('file_preview')"
                        >
                          预览
                        </button>
                        <button
                          type="button"
                          class="file-action-btn primary is-guest-locked"
                          @click="requireGuestLogin('file_download')"
                        >
                          下载
                        </button>
                      </template>
                      <template v-else>
                        <a
                          :href="attachmentSrc(msg, false)"
                          target="_blank"
                          rel="noopener noreferrer"
                          class="file-action-btn"
                          :class="{ 'is-busy': isFileActionBusy(msg) }"
                          @click="handleFileActionClick(msg, 'preview', $event)"
                        >
                          {{ isFileActionBusy(msg) ? '处理中…' : '预览' }}
                        </a>
                        <a
                          :href="attachmentSrc(msg, true)"
                          :download="msg.attachment_name || 'file'"
                          target="_blank"
                          rel="noopener noreferrer"
                          class="file-action-btn primary"
                          :class="{ 'is-busy': isFileActionBusy(msg) }"
                          @click="handleFileActionClick(msg, 'download', $event)"
                        >
                          {{ isFileActionBusy(msg) ? '处理中…' : '下载' }}
                        </a>
                      </template>
                    </div>
                  </div>
                </template>

                <div class="msg-footer">
                  <button
                    v-if="!guestMode && getMessageReadSummary(msg)"
                    type="button"
                    class="msg-read-badge"
                    :class="`is-${getMessageReadSummary(msg).status}`"
                    :title="
                      getMessageReadSummary(msg).mode === 'assistant'
                        ? '点击查看项目助手阅读状态'
                        : '点击查看已读/未读详情'
                    "
                    @click="emit('open-read-receipt', msg)"
                  >
                    {{ getMessageReadSummary(msg).label }}
                  </button>
                  <div class="msg-actions">
                    <button type="button" class="mini-link" @click="setQuote(msg)">引用回复</button>
                    <button
                      v-if="!guestMode && auth.isAdmin && msg.id > 0 && !msg.localUpload"
                      type="button"
                      class="mini-link danger"
                      @click="handleDeleteMessageClick(msg)"
                    >
                      删除
                    </button>
                  </div>
                </div>
                </template>
              </div>
            </div>
          </template>
          </div>
        </main>

        <button
          v-if="scrollState.showJumpButton && messages.length > 0"
          id="scrollBottomBtn"
          type="button"
          class="scroll-bottom-btn"
          :class="{ 'has-unread': scrollState.hasUnreadBelow }"
          :aria-label="scrollState.jumpLabel"
          @click="handleJumpToBottomClick"
        >
          {{ scrollState.jumpLabel }}
        </button>
      </div>

      <footer
        id="composerWrap"
        class="composer-wrap"
        :class="{ 'is-stealth': !guestMode && auth.isAdmin && stealthMode, 'is-guest-readonly': guestMode }"
      >
        <div v-if="!guestMode && mentionPickerVisible" id="mentionMenu" class="mention-menu">
          <button
            v-for="(cand, idx) in filteredMentions"
            :key="cand.name"
            type="button"
            class="mention-item"
            :class="{ active: idx === mentionActiveIndex }"
            @mousedown.prevent="selectMentionCandidate(cand)"
          >
            <span class="mention-item-left">
              <span
                class="mention-item-avatar"
                :style="{ background: resolveSenderAvatar(cand.name, cand.senderRoleRaw).color }"
              >
                {{ resolveSenderAvatar(cand.name, cand.senderRoleRaw).label }}
              </span>
              <span class="mention-item-name">{{ cand.name }}</span>
            </span>
            <span
              class="role-badge"
              :class="cand.role === 'AI' ? 'ai' : cand.role === '官方' ? 'staff' : 'member'"
            >
              {{ cand.role }}
            </span>
          </button>
        </div>

        <div v-if="hasPendingChoiceDraft" id="choiceDraftBanner" class="choice-draft-banner">
          <span id="choiceDraftText" class="choice-draft-banner-text" :title="choiceDraftBannerText">
            {{ choiceDraftBannerText }}
          </span>
          <button
            id="clearChoiceDraftBtn"
            type="button"
            class="choice-draft-clear-btn"
            aria-label="清除已选选项"
            title="清除已选选项"
            :disabled="sending"
            @click="clearActiveChoiceDraft"
          >
            ×
          </button>
        </div>

        <div
          v-if="!guestMode && auth.isAdmin && stealthMode"
          id="stealthModeBanner"
          class="stealth-mode-banner"
          role="status"
          aria-live="polite"
        >
          <span class="stealth-mode-banner-text">
            🔒 隐身模式已开启：发送的内容仅管理员与项目助手可见，客户不可见
          </span>
          <button type="button" class="stealth-mode-exit-btn" @click="setCurrentRoomStealthMode(false)">退出隐身</button>
        </div>

        <div v-if="!guestMode && quoteMsg" id="replyBanner" class="reply-banner">
          <span id="replyText" class="reply-banner-text">
            {{ buildQuoteSummary(quoteMsg) }}
            <em v-if="!stealthMode && isQuotingStealthMessage" class="reply-stealth-hint">
              （引用隐身消息，回复将自动仅内部可见）
            </em>
          </span>
          <button id="clearReplyBtn" type="button" class="mini-link" @click="quoteMsg = null">
            取消引用
          </button>
        </div>

        <div class="composer-row">
          <button
            v-if="!guestMode && auth.isAdmin"
            id="stealthModeBtn"
            type="button"
            class="stealth-toggle-btn"
            :class="{ active: stealthMode }"
            :aria-pressed="String(stealthMode)"
            :title="stealthMode ? '已开启隐身模式，点击关闭' : '开启隐身模式（仅管理员与项目助手可见）'"
            :disabled="sending || offlineMode"
            @click="toggleStealthMode"
          >
            {{ stealthMode ? '🔒 隐身中' : '🔒 隐身模式' }}
          </button>
          <input
            id="imageFileInput"
            ref="imageInputRef"
            type="file"
            accept="image/*"
            multiple
            class="hidden"
            @change="handleFileChosen"
          />
          <input
            id="videoFileInput"
            ref="videoInputRef"
            type="file"
            accept="video/*"
            class="hidden"
            @change="handleFileChosen"
          />
          <input
            id="fileInput"
            ref="fileInputRef"
            type="file"
            multiple
            class="hidden"
            @change="handleFileChosen"
          />
          <textarea
            id="msgInput"
            ref="textareaRef"
            v-model="draft"
            class="composer-input"
            rows="1"
            :readonly="guestMode"
            :placeholder="
              guestMode
                ? '登录后即可发送消息、图片或文件…'
                : offlineMode
                  ? '当前处于离线状态，恢复网络后即可发送'
                  : auth.isAdmin && stealthMode
                    ? '隐身发言（仅管理员与项目助手可见）…'
                    : hasPendingChoiceDraft
                      ? '补充说明（选填），或直接点发送…'
                      : '发消息…'
            "
            @input="handleDraftInput"
            @focus="handleTextareaFocus"
            @click="handleTextareaClick"
            @keyup="updateMentionState"
            @keydown="handleTextareaKeydown"
            @paste="handlePaste"
          />
          <button
            id="composerActionBtn"
            type="button"
            class="composer-action-btn"
            :data-mode="composerMode"
            :class="{ 'is-panel-open': attachPanelOpen && composerMode === 'plus' }"
            :aria-label="guestMode ? '登录后发送消息或附件' : composerMode === 'send' ? '发送消息' : '更多功能'"
            :aria-expanded="composerMode === 'plus' ? String(attachPanelOpen) : 'false'"
            :title="
              guestMode
                ? '登录后发送消息或附件'
                : offlineMode
                  ? '当前处于离线状态'
                  : composerMode === 'send'
                    ? '发送消息'
                    : '发送图片、视频或文件'
            "
            :disabled="sending || (!guestMode && offlineMode)"
            @click="handleComposerAction"
          >
            <svg
              v-if="composerMode === 'plus'"
              id="composerPlusIcon"
              class="composer-plus-icon"
              viewBox="0 0 24 24"
              width="26"
              height="26"
              fill="none"
              stroke="currentColor"
              stroke-width="1.75"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <circle cx="12" cy="12" r="9.5" />
              <line x1="12" y1="8" x2="12" y2="16" />
              <line x1="8" y1="12" x2="16" y2="12" />
            </svg>
            <span v-else id="composerSendLabel" class="composer-send-label">
              {{ sending ? '发送中' : '发送' }}
            </span>
          </button>
        </div>

        <div
          id="attachPanel"
          class="attach-panel"
          :class="{ open: attachPanelOpen && composerMode === 'plus' }"
          aria-label="发送附件"
          :aria-hidden="String(!(attachPanelOpen && composerMode === 'plus'))"
        >
          <div class="attach-panel-inner">
            <div class="attach-grid">
              <button
                id="attachImageBtn"
                type="button"
                class="attach-tile"
                data-attach="image"
                @click="handleAttachTileClick('image')"
              >
                <span class="attach-tile-icon" aria-hidden="true">
                  <svg
                    viewBox="0 0 24 24"
                    width="26"
                    height="26"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="1.75"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  >
                    <rect x="3" y="4" width="18" height="16" rx="2.5" />
                    <circle cx="8.5" cy="9.5" r="1.5" />
                    <path d="M21 15.5l-4.5-4.5a1.5 1.5 0 0 0-2.1 0L6 19.5" />
                  </svg>
                </span>
                <span class="attach-tile-label">图片</span>
              </button>

              <button
                id="attachVideoBtn"
                type="button"
                class="attach-tile"
                data-attach="video"
                @click="handleAttachTileClick('video')"
              >
                <span class="attach-tile-icon" aria-hidden="true">
                  <svg
                    viewBox="0 0 24 24"
                    width="26"
                    height="26"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="1.75"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  >
                    <rect x="2.5" y="5.5" width="14" height="13" rx="2.5" />
                    <polygon points="16.5 10 21.5 7 21.5 17 16.5 14" />
                  </svg>
                </span>
                <span class="attach-tile-label">视频</span>
              </button>

              <button
                id="attachFileBtn"
                type="button"
                class="attach-tile"
                data-attach="file"
                @click="handleAttachTileClick('file')"
              >
                <span class="attach-tile-icon" aria-hidden="true">
                  <svg
                    viewBox="0 0 24 24"
                    width="26"
                    height="26"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="1.75"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  >
                    <path
                      d="M3 7.5A2.5 2.5 0 0 1 5.5 5h4.2l2 2.2H18.5A2.5 2.5 0 0 1 21 9.7v7.8a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5z"
                    />
                  </svg>
                </span>
                <span class="attach-tile-label">文件</span>
              </button>
            </div>
          </div>
        </div>
      </footer>

      <div v-if="dragActive" class="drag-overlay">
        <div class="drag-overlay-box">
          {{ guestMode ? '松开后请先登录再上传附件' : '松开鼠标即可上传附件到当前聊天室' }}
        </div>
      </div>

      <ImageLightbox
        v-if="!guestMode && lightboxState"
        :src="lightboxState.src"
        :fallback-src="lightboxState.fallbackSrc || ''"
        :download-url="lightboxState.downloadUrl"
        :file-name="lightboxState.fileName"
        @close="lightboxState = null"
      />

      <VideoPlayerWindow
        v-if="!guestMode && videoPlayerState"
        mode="floating"
        :src="videoPlayerState.src"
        :download-url="videoPlayerState.downloadUrl"
        :room-token="videoPlayerState.roomToken"
        :attachment-id="videoPlayerState.attachmentId"
        :file-name="videoPlayerState.fileName"
        :file-size-text="videoPlayerState.fileSizeText"
        @close="videoPlayerState = null"
      />
    </template>
  </section>
</template>
