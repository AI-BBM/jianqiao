<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  fetchRoomDetail,
  fetchRoomMessages,
  fetchRooms,
  fetchSessionState,
  logoutSession,
  markRoomRead,
  removeUserRoom,
  sendTextMessage,
  uploadAttachmentMessage
} from './api/client.js';
import { createSseManager } from './api/sse.js';
import ChatWorkspace from './components/ChatWorkspace.vue';
import LoginScreen from './components/LoginScreen.vue';
import NicknameModal from './components/NicknameModal.vue';
import RoomSidebar from './components/RoomSidebar.vue';
import {
  buildSelfMentionNames,
  getActiveRooms,
  isSingleRoomImmersion,
  LANDING_OPEN_SINGLE_ROOM,
  LANDING_PROMPT_NICKNAME,
  resolvePostLoginLanding,
  shouldShowDesktopSidebar
} from './utils/onboarding.js';
import { loadPinnedRoomTokens, savePinnedRoomTokens } from './utils/rooms.js';
import { isSystemNotice } from './utils/systemNotice.js';

const route = useRoute();
const router = useRouter();

const bootstrapping = ref(true);
const auth = ref({
  authenticated: false,
  isAdmin: false,
  needNickname: false,
  staffName: '',
  userId: '',
  phoneMasked: '',
  nickname: '',
  rooms: []
});

const rooms = ref([]);
const pinnedTokens = ref(loadPinnedRoomTokens());
const activeRoomToken = ref('');
const activeRoomDetail = ref(null);
const messages = ref([]);
const hasMore = ref(false);
const loadingMore = ref(false);
const sending = ref(false);
const sseStatus = ref('disconnected');
const viewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1200);
const themeMode = ref('light');
const notificationPermission = ref(
  typeof Notification !== 'undefined' ? Notification.permission : 'denied'
);
const workspaceRef = ref(null);
const toastText = ref('');
let toastTimer = null;

const routeRoomToken = computed(() => String(route.params?.token || '').trim());
const selfMentionNames = computed(() => buildSelfMentionNames(auth.value));
const isMobile = computed(() => viewportWidth.value < 768);
const desktopSidebarVisible = computed(() =>
  shouldShowDesktopSidebar({
    isAdmin: auth.value.isAdmin,
    rooms: rooms.value,
    viewportWidth: viewportWidth.value
  })
);
const singleRoomMode = computed(() =>
  isSingleRoomImmersion({
    isAdmin: auth.value.isAdmin,
    rooms: rooms.value
  })
);
const showSidebar = computed(() => {
  if (isMobile.value) {
    return !activeRoomToken.value;
  }
  return desktopSidebarVisible.value;
});
const showChatPane = computed(() => {
  if (isMobile.value) {
    return Boolean(activeRoomToken.value);
  }
  return true;
});
const showNicknameModal = computed(
  () => auth.value.authenticated && !auth.value.isAdmin && auth.value.needNickname
);

const activeRoomSummary = computed(() => {
  const fromList = rooms.value.find((r) => r.token === activeRoomToken.value);
  if (activeRoomDetail.value && activeRoomDetail.value.token === activeRoomToken.value) {
    return { ...(fromList || {}), ...activeRoomDetail.value };
  }
  return fromList || activeRoomDetail.value || null;
});

function showToast(msg) {
  toastText.value = msg;
  if (toastTimer) clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    toastText.value = '';
  }, 2600);
}

function applyTheme(mode) {
  const resolved = mode === 'dark' ? 'dark' : 'light';
  themeMode.value = resolved;
  document.documentElement.dataset.theme = resolved;
  const meta = document.getElementById('themeColorMeta');
  if (meta) meta.setAttribute('content', resolved === 'dark' ? '#111111' : '#ededed');
  try {
    localStorage.setItem('webchat_theme_v1', resolved);
  } catch {}
}

function toggleTheme() {
  applyTheme(themeMode.value === 'dark' ? 'light' : 'dark');
}

async function requestNotificationPermission() {
  if (typeof Notification === 'undefined') return;
  try {
    const res = await Notification.requestPermission();
    notificationPermission.value = res;
  } catch {}
}

function maybeNotifyIncoming(msg, targetToken) {
  if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
  if (isSystemNotice(msg)) return;
  const isDocFocused = typeof document !== 'undefined' && document.visibilityState === 'visible' && document.hasFocus();
  if (isDocFocused && targetToken === activeRoomToken.value) return;

  const title = msg.sender_name || '舰桥新消息';
  const body = String(msg.content || '').trim() || (msg.attachment_name ? `[附件] ${msg.attachment_name}` : '收到新消息');
  try {
    const n = new Notification(title, { body: body.slice(0, 120), icon: '/icon.svg' });
    n.onclick = () => {
      try {
        window.focus();
      } catch {}
      if (targetToken && targetToken !== activeRoomToken.value) {
        openRoom(targetToken);
      }
      n.close();
    };
  } catch {}
}

const sseManager = createSseManager({
  onStatusChange(status) {
    sseStatus.value = status;
  },
  onMessage(payload) {
    const msg = payload?.message || payload;
    if (!msg || typeof msg !== 'object') return;
    const tok = String(payload?.room_token || msg.room_token || activeRoomToken.value || '').trim();
    if (!tok) return;

    // Update active room message list
    if (tok === activeRoomToken.value) {
      const idx = messages.value.findIndex((m) => msg.id > 0 && m.id === msg.id);
      if (idx >= 0) {
        messages.value[idx] = msg;
      } else {
        messages.value = [...messages.value, msg];
      }
      if (msg.id > 0) {
        markRoomRead(auth.value.isAdmin, tok, msg.id).catch(() => {});
      }
    }

    // Update room sidebar summary & unread counts
    const rIdx = rooms.value.findIndex((r) => r.token === tok);
    if (rIdx >= 0) {
      const cur = rooms.value[rIdx];
      const nextUnread = tok === activeRoomToken.value ? 0 : Number(cur.unread_count || 0) + 1;
      const updated = {
        ...cur,
        last_preview: msg.content || (msg.attachment_name ? `[附件] ${msg.attachment_name}` : cur.last_preview),
        last_sender_name: msg.sender_name || cur.last_sender_name,
        last_sender_role: msg.sender_role || cur.last_sender_role,
        last_message_at: msg.created_at || cur.last_message_at,
        last_message_id: Math.max(Number(cur.last_message_id || 0), Number(msg.id || 0)),
        unread_count: nextUnread
      };
      const copy = [...rooms.value];
      copy[rIdx] = updated;
      rooms.value = copy;
    } else {
      refreshRoomList(false);
    }

    maybeNotifyIncoming(msg, tok);
  },
  onRead(payload) {
    const tok = String(payload?.room_token || '').trim();
    if (!tok) return;
    const idx = rooms.value.findIndex((r) => r.token === tok);
    if (idx >= 0) {
      const copy = [...rooms.value];
      copy[idx] = {
        ...copy[idx],
        unread_count: Math.max(0, Number(payload?.unread_count || 0)),
        last_read_msg_id: Math.max(Number(copy[idx].last_read_msg_id || 0), Number(payload?.last_read_msg_id || 0))
      };
      rooms.value = copy;
    }
  }
});

async function refreshRoomList(showFeedback = false) {
  if (!auth.value.authenticated) return;
  try {
    const list = await fetchRooms(auth.value.isAdmin);
    rooms.value = list;
    if (showFeedback) showToast('会话列表已刷新');
  } catch (err) {
    if (err?.status === 401) {
      handleSessionExpired();
    } else if (showFeedback) {
      showToast(err?.message || '刷新失败');
    }
  }
}

async function openRoom(token, { pushRoute = true } = {}) {
  const clean = String(token || '').trim();
  if (!clean) return;
  activeRoomToken.value = clean;
  messages.value = [];
  hasMore.value = false;

  if (pushRoute && route.path !== `/r/${clean}`) {
    router.push(`/r/${clean}`).catch(() => {});
  }

  try {
    const [detail, msgRes] = await Promise.all([
      fetchRoomDetail(clean).catch(() => null),
      fetchRoomMessages(clean, { limit: 50 })
    ]);
    if (activeRoomToken.value !== clean) return;
    if (detail && detail.room) {
      activeRoomDetail.value = detail.room;
    }
    messages.value = msgRes.messages;
    hasMore.value = msgRes.hasMore;

    const latestId = msgRes.messages.length > 0 ? msgRes.messages[msgRes.messages.length - 1].id : 0;
    const idx = rooms.value.findIndex((r) => r.token === clean);
    if (idx >= 0) {
      const copy = [...rooms.value];
      copy[idx] = { ...copy[idx], unread_count: 0 };
      rooms.value = copy;
    }
    if (latestId > 0) {
      markRoomRead(auth.value.isAdmin, clean, latestId).catch(() => {});
    }
    workspaceRef.value?.scrollToBottom();
  } catch (err) {
    if (err?.status === 401) {
      handleSessionExpired();
    } else {
      showToast(err?.message || '加载会话失败');
    }
  }
}

async function handleLoadMore({ afterPrepend } = {}) {
  if (!activeRoomToken.value || loadingMore.value || messages.value.length === 0) return;
  const oldestId = messages.value[0]?.id || 0;
  if (!oldestId) return;
  loadingMore.value = true;
  try {
    const res = await fetchRoomMessages(activeRoomToken.value, { limit: 50, beforeId: oldestId });
    const existing = new Set(messages.value.map((m) => m.id).filter(Boolean));
    const fresh = res.messages.filter((m) => !m.id || !existing.has(m.id));
    if (fresh.length > 0) {
      messages.value = [...fresh, ...messages.value];
    }
    hasMore.value = res.hasMore && fresh.length > 0;
    afterPrepend?.();
  } catch (err) {
    showToast(err?.message || '加载历史消息失败');
  } finally {
    loadingMore.value = false;
  }
}

async function handleSendText({ content, replyToId }) {
  if (!activeRoomToken.value || sending.value) return;
  sending.value = true;
  try {
    const sent = await sendTextMessage(activeRoomToken.value, {
      content,
      isAdmin: auth.value.isAdmin,
      replyToId
    });
    if (sent && sent.id) {
      const exists = messages.value.some((m) => m.id === sent.id);
      if (!exists) {
        messages.value = [...messages.value, sent];
      }
      workspaceRef.value?.scrollToBottom();
    }
  } catch (err) {
    if (err?.status === 401) handleSessionExpired();
    else showToast(err?.message || '发送失败');
  } finally {
    sending.value = false;
  }
}

async function handleUploadFile({ file, replyToId }) {
  if (!activeRoomToken.value || !file) return;
  sending.value = true;
  try {
    const sent = await uploadAttachmentMessage(activeRoomToken.value, file, {
      isAdmin: auth.value.isAdmin,
      replyToId
    });
    if (sent && sent.id) {
      const exists = messages.value.some((m) => m.id === sent.id);
      if (!exists) {
        messages.value = [...messages.value, sent];
      }
      workspaceRef.value?.scrollToBottom();
    }
  } catch (err) {
    if (err?.status === 401) handleSessionExpired();
    else showToast(err?.message || '上传附件失败');
  } finally {
    sending.value = false;
  }
}

function handleTogglePin(token) {
  const next = new Set(pinnedTokens.value);
  if (next.has(token)) {
    next.delete(token);
    showToast('已取消置顶');
  } else {
    next.add(token);
    showToast('已置顶会话');
  }
  pinnedTokens.value = next;
  savePinnedRoomTokens(next);
}

async function handleRemoveRoom(room) {
  if (!room?.token || auth.value.isAdmin) return;
  if (!window.confirm(`确定将「${room.name || room.token}」移出会话列表吗？`)) return;
  const ok = await removeUserRoom(room.token);
  if (ok) {
    rooms.value = rooms.value.filter((r) => r.token !== room.token);
    if (activeRoomToken.value === room.token) {
      activeRoomToken.value = '';
      messages.value = [];
      router.replace('/app').catch(() => {});
    }
    showToast('已移出会话列表');
  } else {
    showToast('移除失败，请稍后重试');
  }
}

function handleBackToList() {
  activeRoomToken.value = '';
  router.push('/app?view=workspace').catch(() => {});
}

function applyPostAuthLanding(preferredToken = '') {
  const targetToken = preferredToken || routeRoomToken.value;
  const landing = resolvePostLoginLanding({
    isAdmin: auth.value.isAdmin,
    needNickname: auth.value.needNickname,
    rooms: rooms.value
  });

  if (landing.action === LANDING_PROMPT_NICKNAME) {
    // Signal Electron desktop to expand to workspace while nickname modal displays
    if (route.path === '/app' && !route.query.view) {
      router.replace('/app?view=workspace').catch(() => {});
    }
    if (targetToken) {
      openRoom(targetToken, { pushRoute: false });
    }
    return;
  }

  if (targetToken) {
    openRoom(targetToken, { pushRoute: true });
    return;
  }

  if (landing.action === LANDING_OPEN_SINGLE_ROOM && landing.singleRoom) {
    openRoom(landing.singleRoom.token, { pushRoute: true });
    return;
  }

  // Multi-room or admin: on desktop open first active room if available, else show workspace shell
  const activeList = getActiveRooms(rooms.value);
  if (!isMobile.value && activeList.length > 0) {
    openRoom(activeList[0].token, { pushRoute: true });
  } else if (route.path === '/' || (route.path === '/app' && !route.query.view)) {
    router.replace('/app?view=workspace').catch(() => {});
  }
}

async function bootstrapSession(preferredToken = '', loginResult = null) {
  bootstrapping.value = true;
  try {
    const st = await fetchSessionState();
    if (st.authenticated) {
      if (loginResult?.needNickname && !st.isAdmin) {
        st.needNickname = true;
      }
      auth.value = st;
      if (st.isAdmin) {
        rooms.value = await fetchRooms(true).catch(() => []);
      } else {
        rooms.value = st.rooms.length > 0 ? st.rooms : await fetchRooms(false).catch(() => []);
      }
      sseManager.startGlobal(st.isAdmin);
      applyPostAuthLanding(preferredToken);
    } else {
      auth.value = st;
      rooms.value = [];
      activeRoomToken.value = '';
      sseManager.stop();
    }
  } finally {
    bootstrapping.value = false;
  }
}

function handleAuthenticated({ preferredRoomToken, loginResult } = {}) {
  bootstrapSession(preferredRoomToken || routeRoomToken.value, loginResult);
}

function handleNicknameSaved({ nickname }) {
  auth.value = {
    ...auth.value,
    nickname,
    needNickname: false
  };
  showToast(`称呼已保存：${nickname}`);
  if (!activeRoomToken.value) {
    applyPostAuthLanding();
  }
}

function handleSessionExpired() {
  sseManager.stop();
  auth.value = {
    authenticated: false,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
    nickname: '',
    rooms: []
  };
  rooms.value = [];
  activeRoomToken.value = '';
  messages.value = [];
  router.replace('/app').catch(() => {});
  showToast('登录状态已过期，请重新登录');
}

async function handleLogout() {
  const wasAdmin = auth.value.isAdmin;
  sseManager.stop();
  await logoutSession(wasAdmin);
  auth.value = {
    authenticated: false,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
    nickname: '',
    rooms: []
  };
  rooms.value = [];
  activeRoomToken.value = '';
  messages.value = [];
  router.replace('/app').catch(() => {});
}

function onWindowResize() {
  viewportWidth.value = window.innerWidth;
}

watch(routeRoomToken, (tok) => {
  if (auth.value.authenticated && tok && tok !== activeRoomToken.value) {
    openRoom(tok, { pushRoute: false });
  }
});

onMounted(() => {
  const currentTheme = document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light';
  themeMode.value = currentTheme;
  window.addEventListener('resize', onWindowResize);
  bootstrapSession();
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', onWindowResize);
  sseManager.stop();
  if (toastTimer) clearTimeout(toastTimer);
});
</script>

<template>
  <div v-if="bootstrapping" class="boot-screen">
    <div class="boot-spinner" />
    <span>正在加载舰桥…</span>
  </div>

  <LoginScreen
    v-else-if="!auth.authenticated"
    :route-room-token="routeRoomToken"
    @authenticated="handleAuthenticated"
  />

  <main v-else class="chat-shell">
    <RoomSidebar
      v-if="showSidebar"
      :auth="auth"
      :rooms="rooms"
      :pinned-tokens="pinnedTokens"
      :active-room-token="activeRoomToken"
      :self-mention-names="selfMentionNames"
      :theme-mode="themeMode"
      :sse-status="sseStatus"
      @select-room="(r) => openRoom(r.token)"
      @toggle-pin="handleTogglePin"
      @remove-room="handleRemoveRoom"
      @refresh="refreshRoomList(true)"
      @toggle-theme="toggleTheme"
      @logout="handleLogout"
    />

    <ChatWorkspace
      v-if="showChatPane"
      ref="workspaceRef"
      :auth="auth"
      :room="activeRoomSummary"
      :messages="messages"
      :has-more="hasMore"
      :loading-more="loadingMore"
      :sending="sending"
      :self-mention-names="selfMentionNames"
      :show-back-button="isMobile && !singleRoomMode"
      :show-standalone-controls="!showSidebar"
      :theme-mode="themeMode"
      :sse-status="sseStatus"
      :notification-permission="notificationPermission"
      @back="handleBackToList"
      @refresh="activeRoomToken && openRoom(activeRoomToken, { pushRoute: false })"
      @load-more="handleLoadMore"
      @send-text="handleSendText"
      @upload-file="handleUploadFile"
      @toggle-theme="toggleTheme"
      @request-notification="requestNotificationPermission"
      @logout="handleLogout"
    />

    <NicknameModal v-if="showNicknameModal" @saved="handleNicknameSaved" />
  </main>

  <div v-if="toastText" class="toast-banner">{{ toastText }}</div>
</template>

<style scoped>
.boot-screen {
  height: 100dvh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--text-muted);
  font-size: 13.5px;
}

.boot-spinner {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 3px solid var(--border);
  border-top-color: var(--accent);
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.chat-shell {
  height: 100dvh;
  width: 100%;
  display: flex;
  overflow: hidden;
  background: var(--bg-chat);
}

.toast-banner {
  position: fixed;
  top: 18px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 1500;
  background: rgba(15, 23, 42, 0.88);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
  padding: 8px 16px;
  border-radius: 999px;
  box-shadow: var(--shadow);
}
</style>
