<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  deleteRoomMessage,
  fetchRoomDetail,
  fetchRoomMembers,
  fetchRoomMessages,
  fetchRooms,
  fetchSessionState,
  fetchUploadCapabilities,
  logoutSession,
  markRoomRead,
  removeUserRoom,
  requestGuestSession,
  ROOM_MESSAGE_PAGE_SIZE,
  sendTextMessage,
  uploadAttachmentMessage
} from '../api/client.js';
import { createSseManager } from '../api/sse.js';
import ChatWorkspace from './ChatWorkspace.vue';
import IosGuideModal from './IosGuideModal.vue';
import JoinRoomModal from './JoinRoomModal.vue';
import LoginScreen from './LoginScreen.vue';
import NicknameModal from './NicknameModal.vue';
import ReadReceiptModal from './ReadReceiptModal.vue';
import RoomMembersDrawer from './RoomMembersDrawer.vue';
import RoomSidebar from './RoomSidebar.vue';
import SettingsView from './SettingsView.vue';
import {
  disposeGentleChime,
  playGentleChime as triggerGentleChime,
  suspendGentleChime
} from '../utils/chime.js';
import { resolveDesktopWindowMode } from '../utils/clipboard.js';
import { formatUpdateCheckFeedback, shouldShowUpdateBanner } from '../utils/desktopUpdate.js';
import {
  detectClientInstallGuide,
  dismissInstallGuide,
  isInstallGuideDismissed
} from '../utils/installGuide.js';
import { dispatchIncomingNotification, isDesktopClient } from '../utils/notifications.js';
import {
  applyReadReceiptToRoomMembersData,
  mergeAssistantReadCursor,
  mergeRoomMembersReadCursors
} from '../utils/readReceipts.js';
import { stripMarkdownToPreview } from '../utils/markdown.js';
import {
  computeTotalUnread,
  createViewRouter,
  isDesktopViewport,
  resolveTheme,
  shouldShowSettingsBackButton,
  SOUND_STORAGE_KEY,
  THEME_STORAGE_KEY
} from '../utils/navigation.js';
import {
  buildSelfMentionNames,
  getActiveRooms,
  LANDING_OPEN_SINGLE_ROOM,
  LANDING_PROMPT_NICKNAME,
  resolvePostLoginLanding,
  shouldShowDesktopSidebar
} from '../utils/onboarding.js';
import {
  applyMessageToRoomList,
  buildRoomShareUrl,
  canCopyRoomUrl,
  formatUnreadBadge,
  getRoomDisplayName,
  loadPinnedRoomOrder,
  savePinnedRoomOrder,
  togglePinnedRoomOrder,
  truncateUnicodeSafe
} from '../utils/rooms.js';
import { extractRoomMemberCounts } from '../utils/members.js';
import {
  createChatLocalCache,
  mergeMessagesById,
  planOlderHistoryLoad,
  resolveAccountKey
} from '../utils/localCache.js';
import { mergeOlderMessagesPage } from '../utils/scroll.js';
import {
  SIDEBAR_DEFAULT_WIDTH,
  SIDEBAR_MIN_WIDTH,
  clampSidebarWidth,
  loadSavedSidebarWidth,
  resolveSidebarMaxWidth,
  saveSidebarWidth
} from '../utils/sidebarWidth.js';
import {
  BYTES_PER_MB,
  DEFAULT_MAX_UPLOAD_BYTES,
  createOptimisticUploadMessage,
  isImageUploadFile,
  mergeMessagesWithPendingUploads,
  validateUploadFileSize
} from '../utils/upload.js';
import {
  OFFLINE_BANNER_TEXT,
  OFFLINE_SEND_TIP,
  clearOfflineAuthSnapshot,
  loadOfflineAuthSnapshot,
  resolveOfflineBootstrapAction,
  saveOfflineAuthSnapshot
} from '../utils/offline.js';
import {
  WEB_UPDATE_POLL_INTERVAL_MS,
  WEB_UPDATE_THROTTLE_MS,
  canAutoReloadForAsset,
  checkForNewWebAssets,
  consumeRestoreRoomToken,
  isSafeToAutoReload,
  markAutoReloadedAsset,
  readCurrentEntryAssets,
  saveRestoreRoomToken
} from '../utils/webUpdate.js';
import { isSystemNotice } from '../utils/systemNotice.js';
import { clearStealthRooms } from '../utils/stealthMode.js';
import {
  DEFAULT_GUEST_PERMISSIONS,
  GUEST_BANNER_TEXT,
  getGuestLoginPrompt,
  isGuestLoginRequiredError,
  resolveGuestLoadFailureAction,
  shouldEnterGuestPreview
} from '../utils/guestMode.js';

const chatCache = createChatLocalCache();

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
  emailMasked: '',
  nickname: '',
  rooms: []
});

const rooms = ref([]);
const pinnedOrder = ref(loadPinnedRoomOrder());
const activeRoomToken = ref('');
const activeRoomDetail = ref(null);
const messages = ref([]);
const hasMore = ref(false);
const initialLoading = ref(false);
const loadingMore = ref(false);
const sending = ref(false);
const offlineMode = ref(false);
const reconnectingOffline = ref(false);
const guestMode = ref(false);
const guestRoomToken = ref('');
const guestPermissions = ref({ ...DEFAULT_GUEST_PERMISSIONS });
const guestExpiresAt = ref('');
const guestLoginModalOpen = ref(false);
const guestLoginPrompt = ref('');
const loginFallbackMessage = ref('');
const maxUploadBytes = ref(DEFAULT_MAX_UPLOAD_BYTES);
const directUploadEnabled = ref(false);
const pendingUploadsByRoom = ref({});
const uploadTasks = new Map();
let uploadSeq = 0;
let roomLoadSeq = 0;
const sseStatus = ref('disconnected');
const viewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1200);
const preferredSidebarWidth = ref(loadSavedSidebarWidth());
const isResizingSidebar = ref(false);
let resizeStartX = 0;
let resizeStartWidth = SIDEBAR_DEFAULT_WIDTH;

// 3-view WeChat navigation controller ('list' | 'chat' | 'settings')
const viewNav = createViewRouter({
  isDesktop: isDesktopViewport(viewportWidth.value),
  initialToken: ''
});
const navState = ref(viewNav.getState());

// Settings state: 3-way theme, sound toggle, admin as_staff toggle, modals
const themePreference = ref('system');
const soundEnabled = ref(true);
const asStaff = ref(true);
const joinModalOpen = ref(false);
const iosGuideOpen = ref(false);
const editNicknameModalOpen = ref(false);
const membersDrawerOpen = ref(false);
const membersLoading = ref(false);
const membersError = ref('');
const roomMembersData = ref(null);
const roomMembersMap = ref({});
const readReceiptModalMessage = ref(null);
const notificationPermission = ref(
  typeof Notification !== 'undefined' ? Notification.permission : 'denied'
);

const workspaceRef = ref(null);
const toastText = ref('');
const desktopUpdateState = ref(null);
const dismissedUpdateVersion = ref('');
const clientInstallGuide = ref(detectClientInstallGuide());
const installGuideDismissed = ref(
  clientInstallGuide.value ? isInstallGuideDismissed(clientInstallGuide.value.kind) : true
);
const webUpdateAvailableKey = ref('');
const webUpdateDismissedKey = ref('');
const showDesktopUpdateBanner = computed(() =>
  shouldShowUpdateBanner(desktopUpdateState.value, dismissedUpdateVersion.value)
);
const showWebUpdateBanner = computed(() =>
  Boolean(
    auth.value.authenticated &&
      webUpdateAvailableKey.value &&
      webUpdateAvailableKey.value !== webUpdateDismissedKey.value
  )
);
const showClientInstallGuide = computed(() =>
  Boolean(auth.value.authenticated && clientInstallGuide.value && !installGuideDismissed.value)
);
let toastTimer = null;
let presenceRefreshTimer = null;
let darkMediaQuery = null;
let webUpdatePollTimer = null;
let lastWebUpdateCheckAt = 0;
let webUpdateCheckInFlight = false;
let pendingRestoreRoomToken = '';
let currentWebEntryAssets = { js: '', css: '' };
let isUnmounted = false;

const routeRoomToken = computed(() => String(route.params?.token || '').trim());
const accountKey = computed(() =>
  !guestMode.value && auth.value.authenticated ? resolveAccountKey(auth.value) : ''
);
const selfMentionNames = computed(() => buildSelfMentionNames(auth.value));
const isDesktop = computed(() => isDesktopViewport(viewportWidth.value));
const desktopSidebarVisible = computed(() => {
  if (guestMode.value) return false;
  return shouldShowDesktopSidebar({
    isAdmin: auth.value.isAdmin,
    rooms: rooms.value,
    viewportWidth: viewportWidth.value
  });
});
const isSingleRoomDesktop = computed(() => isDesktop.value && !desktopSidebarVisible.value);
const sidebarMaxWidth = computed(() => resolveSidebarMaxWidth(viewportWidth.value));
const sidebarWidth = computed(() => clampSidebarWidth(preferredSidebarWidth.value, viewportWidth.value));
const chatAppStyle = computed(() =>
  desktopSidebarVisible.value ? { '--sidebar-width': `${sidebarWidth.value}px` } : undefined
);

const unreadSummary = computed(() =>
  computeTotalUnread(rooms.value, activeRoomToken.value, navState.value.view, isDesktop.value)
);

const settingsShowBack = computed(() =>
  shouldShowSettingsBackButton({
    isDesktop: isDesktop.value,
    settingsSource: navState.value.settingsSource,
    desktopSidebarVisible: desktopSidebarVisible.value,
    activeToken: activeRoomToken.value
  })
);

const showMandatoryNicknameModal = computed(
  () => auth.value.authenticated && !auth.value.isAdmin && auth.value.needNickname
);

const activeRoomSummary = computed(() => {
  const fromList = rooms.value.find((r) => r.token === activeRoomToken.value);
  if (activeRoomDetail.value && activeRoomDetail.value.token === activeRoomToken.value) {
    return { ...(fromList || {}), ...activeRoomDetail.value };
  }
  return fromList || activeRoomDetail.value || null;
});

const activeRoomDisplayName = computed(() =>
  activeRoomSummary.value ? getRoomDisplayName(activeRoomSummary.value) : '舰桥'
);

const activeRoomMembersList = computed(() => {
  if (!auth.value.isAdmin) return [];
  const tok = activeRoomToken.value;
  if (!tok) return [];
  const data = roomMembersMap.value[tok] || roomMembersData.value;
  return Array.isArray(data?.members) ? data.members : [];
});

const activeRoomAssistant = computed(() => {
  if (!auth.value.isAdmin) return null;
  const tok = activeRoomToken.value;
  if (!tok) return null;
  const data = roomMembersMap.value[tok] || roomMembersData.value;
  return data?.assistant || null;
});

const displayMessages = computed(() => {
  const pending = pendingUploadsByRoom.value[activeRoomToken.value] || [];
  return mergeMessagesWithPendingUploads(messages.value, pending);
});

function clearPresenceRefreshTimer() {
  if (presenceRefreshTimer) {
    clearTimeout(presenceRefreshTimer);
    presenceRefreshTimer = null;
  }
}

function applyPresenceCounts(token, counts) {
  const tok = String(token || '').trim();
  if (!tok || !counts) return;
  const memberCount = Number(counts.memberCount || 0);
  const onlineCount = Number(counts.onlineCount || 0);
  const offlineCount = Number(counts.offlineCount ?? Math.max(0, memberCount - onlineCount));

  const idx = rooms.value.findIndex((r) => r.token === tok);
  if (idx >= 0) {
    const copy = [...rooms.value];
    copy[idx] = {
      ...copy[idx],
      member_count: memberCount,
      online_count: onlineCount,
      offline_count: offlineCount
    };
    rooms.value = copy;
  }
  if (activeRoomDetail.value && activeRoomDetail.value.token === tok) {
    activeRoomDetail.value = {
      ...activeRoomDetail.value,
      member_count: memberCount,
      online_count: onlineCount,
      offline_count: offlineCount
    };
  }
}

function resetGuestState() {
  guestMode.value = false;
  guestRoomToken.value = '';
  guestPermissions.value = { ...DEFAULT_GUEST_PERMISSIONS };
  guestExpiresAt.value = '';
  guestLoginModalOpen.value = false;
  guestLoginPrompt.value = '';
}

function openGuestLoginModal(reason = 'manual') {
  if (auth.value.authenticated) return;
  guestLoginPrompt.value = getGuestLoginPrompt(reason);
  guestLoginModalOpen.value = true;
}

function fallbackGuestToFullscreenLogin(message = '') {
  resetGuestState();
  sseManager.stop();
  roomLoadSeq += 1;
  rooms.value = [];
  activeRoomToken.value = '';
  activeRoomDetail.value = null;
  messages.value = [];
  hasMore.value = false;
  initialLoading.value = false;
  loadingMore.value = false;
  loginFallbackMessage.value = String(message || '').trim();
}

async function renewGuestSession(token) {
  const clean = String(token || '').trim();
  if (!clean) return { status: 'failed', res: null };
  const res = await requestGuestSession(clean);
  if (isUnmounted) return { status: 'failed', res };
  if (res.outcome === 'guest_readonly') {
    guestPermissions.value = res.permissions || { ...DEFAULT_GUEST_PERMISSIONS };
    guestExpiresAt.value = res.expiresAt || '';
    return { status: 'renewed', res };
  }
  if (res.outcome === 'authenticated') {
    return { status: 'authenticated', res };
  }
  return { status: 'fallback_login', res };
}

async function enterGuestRoom(token) {
  if (isUnmounted) return false;
  const clean = String(token || '').trim();
  if (!clean) {
    fallbackGuestToFullscreenLogin('');
    return false;
  }

  const sessionRes = await requestGuestSession(clean);
  if (isUnmounted) return false;

  if (sessionRes.outcome === 'authenticated') {
    resetGuestState();
    loginFallbackMessage.value = '';
    await bootstrapSession(clean);
    return true;
  }

  if (sessionRes.outcome !== 'guest_readonly') {
    fallbackGuestToFullscreenLogin(sessionRes.error || '');
    return false;
  }

  const seq = ++roomLoadSeq;
  loginFallbackMessage.value = '';
  offlineMode.value = false;
  guestMode.value = true;
  guestRoomToken.value = clean;
  guestExpiresAt.value = sessionRes.expiresAt || '';
  guestPermissions.value = sessionRes.permissions || { ...DEFAULT_GUEST_PERMISSIONS };
  guestLoginModalOpen.value = false;
  guestLoginPrompt.value = '';
  rooms.value = [];
  activeRoomToken.value = clean;
  activeRoomDetail.value = {
    token: clean,
    guest_readonly: true,
    permissions: guestPermissions.value
  };
  syncNavState(viewNav.openChat(clean));
  messages.value = [];
  hasMore.value = false;
  initialLoading.value = true;
  loadingMore.value = false;
  sseManager.stop();
  bootstrapping.value = false;

  const loadGuestData = async (alreadyRetried = false) => {
    const [detailRes, msgRes] = await Promise.allSettled([
      fetchRoomDetail(clean),
      fetchRoomMessages(clean, { limit: ROOM_MESSAGE_PAGE_SIZE })
    ]);
    if (isUnmounted || seq !== roomLoadSeq || !guestMode.value || activeRoomToken.value !== clean) {
      return;
    }

    if (detailRes.status === 'fulfilled' && detailRes.value) {
      const detail = detailRes.value;
      const baseRoom = detail.room && typeof detail.room === 'object' ? detail.room : detail;
      activeRoomDetail.value = {
        ...baseRoom,
        token: baseRoom.token || clean,
        guest_readonly: true
      };
    }

    if (msgRes.status === 'fulfilled') {
      messages.value = msgRes.value.messages;
      hasMore.value = msgRes.value.hasMore;
      initialLoading.value = false;
      await nextTick();
      if (seq === roomLoadSeq && guestMode.value && activeRoomToken.value === clean) {
        workspaceRef.value?.resetScrollForRoom?.();
        const latestId =
          messages.value.length > 0 ? Number(messages.value[messages.value.length - 1]?.id || 0) : 0;
        sseManager.startRoomFallback(clean, latestId);
      }
      return;
    }

    const err = msgRes.reason || (detailRes.status === 'rejected' ? detailRes.reason : null);
    const recovery = resolveGuestLoadFailureAction({
      status: err?.status,
      code: err?.code,
      error: err?.message,
      alreadyRetried
    });

    if (recovery.action === 'retry_guest_session') {
      const renewed = await renewGuestSession(clean);
      if (isUnmounted || seq !== roomLoadSeq || !guestMode.value || activeRoomToken.value !== clean) {
        return;
      }
      if (renewed.status === 'renewed') {
        await loadGuestData(true);
        return;
      }
      if (renewed.status === 'authenticated') {
        resetGuestState();
        await bootstrapSession(clean);
        return;
      }
      if (renewed.res?.httpStatus === 404 || renewed.res?.code === 'ROOM_ARCHIVED') {
        fallbackGuestToFullscreenLogin(renewed.res?.error || '');
        return;
      }
      openGuestLoginModal('expired');
      return;
    }

    if (recovery.action === 'open_login_modal') {
      openGuestLoginModal(recovery.reason || 'expired');
      return;
    }

    if (recovery.action === 'fallback_fullscreen_login') {
      fallbackGuestToFullscreenLogin(recovery.message);
      return;
    }

    showToast(recovery.message);
    sseManager.startRoomFallback(clean, 0);
  };

  try {
    await loadGuestData(false);
  } finally {
    if (seq === roomLoadSeq) {
      initialLoading.value = false;
    }
  }
  return true;
}

async function loadRoomMembers(token, { silent = false } = {}) {
  if (guestMode.value || !auth.value.authenticated) return;
  const tok = String(token || activeRoomToken.value || '').trim();
  if (!tok) return;
  if (!silent) {
    membersLoading.value = true;
    membersError.value = '';
  }
  try {
    const data = await fetchRoomMembers(tok);
    const prevCached = roomMembersMap.value[tok];
    const mergedData =
      auth.value.isAdmin && prevCached
        ? {
            ...data,
            members: Array.isArray(prevCached.members)
              ? mergeRoomMembersReadCursors(prevCached.members, data.members)
              : data.members,
            assistant: mergeAssistantReadCursor(prevCached.assistant, data.assistant)
          }
        : data;
    if (auth.value.isAdmin) {
      roomMembersMap.value = {
        ...roomMembersMap.value,
        [tok]: mergedData
      };
    }
    if (activeRoomToken.value !== tok) return;
    roomMembersData.value = mergedData;
    membersError.value = '';
    applyPresenceCounts(tok, {
      memberCount: mergedData.totalCount,
      onlineCount: mergedData.onlineCount,
      offlineCount: mergedData.offlineCount
    });
  } catch (err) {
    if (activeRoomToken.value !== tok) return;
    if (err?.status === 401) {
      membersDrawerOpen.value = false;
      handleSessionExpired();
      return;
    }
    if (!silent || !roomMembersData.value) {
      membersError.value =
        err?.status === 404
          ? '当前服务暂未返回成员列表，请稍后重试'
          : err?.message || '成员信息加载失败，请点击重试';
    }
  } finally {
    if (!silent && activeRoomToken.value === tok) {
      membersLoading.value = false;
    }
  }
}

function handleOpenRoomInfo() {
  if (guestMode.value) {
    openGuestLoginModal('members');
    return;
  }
  if (!activeRoomToken.value) {
    handleOpenSettings(isDesktop.value ? 'desktop' : 'chat');
    return;
  }
  membersDrawerOpen.value = true;
  loadRoomMembers(activeRoomToken.value, { silent: false });
}

function handleOpenReadReceipt(msg) {
  if (guestMode.value || !auth.value.isAdmin || !msg || !msg.id) return;
  readReceiptModalMessage.value = msg;
  if (activeRoomToken.value && !roomMembersMap.value[activeRoomToken.value]) {
    loadRoomMembers(activeRoomToken.value, { silent: true });
  }
}

function handleOpenSettingsFromDrawer() {
  membersDrawerOpen.value = false;
  handleOpenSettings(isDesktop.value ? 'desktop' : 'chat');
}

async function copyTextToClipboard(text) {
  if (!text) return false;
  if (typeof navigator !== 'undefined' && navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {}
  }
  if (typeof document === 'undefined') return false;
  let ta = null;
  try {
    ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.top = '-9999px';
    ta.style.left = '-9999px';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.focus();
    ta.select();
    return Boolean(document.execCommand && document.execCommand('copy'));
  } catch {
    return false;
  } finally {
    if (ta && ta.parentNode) {
      ta.parentNode.removeChild(ta);
    }
  }
}

async function handleCopyRoomUrl() {
  if (!canCopyRoomUrl({ isAdmin: auth.value.isAdmin, roomToken: activeRoomToken.value })) {
    return;
  }
  const origin = typeof window !== 'undefined' ? window.location.origin : '';
  const url = buildRoomShareUrl(activeRoomToken.value, origin);
  if (!url) return;
  const ok = await copyTextToClipboard(url);
  if (ok) {
    showToast('已复制聊天室链接');
  } else {
    showToast('复制失败，请手动选中链接复制');
  }
}

function syncNavState(next) {
  navState.value = next || viewNav.getState();
}

function showToast(msg, durationMs = 2600) {
  toastText.value = msg;
  if (toastTimer) clearTimeout(toastTimer);
  const safeDuration = Math.max(1500, Number(durationMs) || 2600);
  toastTimer = setTimeout(() => {
    toastText.value = '';
  }, safeDuration);
}

function applyThemePreference(pref, persist = true) {
  const sysDark = Boolean(darkMediaQuery?.matches);
  const resolved = resolveTheme(pref, sysDark);
  themePreference.value = resolved.preference;
  document.documentElement.dataset.theme = resolved.effective;
  const meta = document.getElementById('themeColorMeta');
  if (meta) meta.setAttribute('content', resolved.themeColor);
  if (persist) {
    try {
      localStorage.setItem(THEME_STORAGE_KEY, resolved.preference);
    } catch {}
  }
}

function handleToggleSound(next) {
  soundEnabled.value = Boolean(next);
  if (!soundEnabled.value) {
    suspendGentleChime();
  }
  try {
    localStorage.setItem(SOUND_STORAGE_KEY, soundEnabled.value ? 'on' : 'off');
  } catch {}
  showToast(soundEnabled.value ? '已开启新消息提示音' : '已关闭新消息提示音');
}

function playGentleChime() {
  if (!soundEnabled.value) return;
  triggerGentleChime();
}

async function requestNotificationPermission() {
  if (isDesktopClient()) {
    showToast('桌面端已启用托盘与任务栏图标闪动提醒（不弹右下角窗口）');
    return;
  }
  if (typeof Notification === 'undefined') {
    showToast('当前浏览器暂不支持系统推送通知');
    return;
  }
  if (Notification.permission === 'granted') {
    showToast('系统推送通知已开启');
    return;
  }
  if (Notification.permission === 'denied') {
    showToast('通知权限已被浏览器拦截，请在地址栏设置中允许');
    return;
  }
  try {
    const res = await Notification.requestPermission();
    notificationPermission.value = res;
    if (res === 'granted') showToast('已开启系统消息通知');
  } catch {}
}

async function handleCheckUpdate() {
  if (typeof window !== 'undefined' && typeof window.jianqiaoDesktop?.checkForUpdates === 'function') {
    dismissedUpdateVersion.value = '';
    if (desktopUpdateState.value?.status === 'downloaded') {
      showToast(formatUpdateCheckFeedback(desktopUpdateState.value));
      return;
    }
    showToast('正在检查桌面端新版本…');
    try {
      const res = await window.jianqiaoDesktop.checkForUpdates();
      const nextState = res?.state || null;
      if (nextState) {
        desktopUpdateState.value = nextState;
        showToast(formatUpdateCheckFeedback(nextState));
      }
    } catch (err) {
      showToast(`检查更新失败：${err?.message || '请稍后重试'}`);
    }
    return;
  }
  showToast('当前已是最新 Web 端版本');
}

async function handleInstallDesktopUpdate() {
  if (typeof window === 'undefined' || typeof window.jianqiaoDesktop?.installDownloadedUpdate !== 'function') {
    return;
  }
  showToast('正在退出并启动新版本安装…');
  try {
    const res = await window.jianqiaoDesktop.installDownloadedUpdate();
    if (res && res.ok === false) {
      showToast(`启动更新失败：${res.error || '请稍后重试'}`);
    }
  } catch (err) {
    showToast(`启动更新失败：${err?.message || '请稍后重试'}`);
  }
}

function handleDismissUpdateBanner() {
  if (desktopUpdateState.value?.status === 'downloaded' && desktopUpdateState.value?.version) {
    dismissedUpdateVersion.value = desktopUpdateState.value.version;
  } else if (desktopUpdateState.value?.status === 'error') {
    desktopUpdateState.value = { ...desktopUpdateState.value, manual: false };
  }
}

function handleDismissInstallGuide() {
  if (clientInstallGuide.value?.kind) {
    dismissInstallGuide(clientInstallGuide.value.kind);
  }
  installGuideDismissed.value = true;
}

function hasAnyPendingUploads() {
  return Object.values(pendingUploadsByRoom.value).some((list) => Array.isArray(list) && list.length > 0);
}

function isIdleForWebAutoReload() {
  const hasActiveUploads = hasAnyPendingUploads();
  const hasDraftText = Boolean(workspaceRef.value?.hasDraftText?.());
  const hasOpenModal = Boolean(
    membersDrawerOpen.value ||
      readReceiptModalMessage.value ||
      joinModalOpen.value ||
      iosGuideOpen.value ||
      editNicknameModalOpen.value ||
      showMandatoryNicknameModal.value ||
      workspaceRef.value?.hasOpenLightbox?.() ||
      workspaceRef.value?.hasOpenVideoPlayer?.()
  );
  return isSafeToAutoReload({ hasActiveUploads, hasDraftText, hasOpenModal });
}

function triggerWebHotReload(assetKey) {
  if (isUnmounted) return;
  if (activeRoomToken.value) {
    saveRestoreRoomToken(activeRoomToken.value);
  }
  if (assetKey) {
    markAutoReloadedAsset(assetKey);
  }
  try {
    window.location.reload();
  } catch {}
}

function handleManualWebUpdateReload() {
  if (hasAnyPendingUploads()) {
    const ok = window.confirm('当前还有未完成的文件上传，确定立即刷新升级界面吗？');
    if (!ok) return;
  }
  triggerWebHotReload(webUpdateAvailableKey.value);
}

function handleDismissWebUpdateBanner() {
  webUpdateDismissedKey.value = webUpdateAvailableKey.value;
}

async function checkWebAppUpdate({ force = false } = {}) {
  if (
    isUnmounted ||
    typeof window === 'undefined' ||
    !auth.value.authenticated ||
    offlineMode.value ||
    !currentWebEntryAssets.js
  ) {
    return;
  }

  // If a newer web version was already detected while busy, auto-reload cleanly once idle
  if (webUpdateAvailableKey.value) {
    if (isIdleForWebAutoReload() && canAutoReloadForAsset(webUpdateAvailableKey.value)) {
      triggerWebHotReload(webUpdateAvailableKey.value);
    }
    return;
  }

  const now = Date.now();
  if (!force && now - lastWebUpdateCheckAt < WEB_UPDATE_THROTTLE_MS) {
    return;
  }
  if (webUpdateCheckInFlight) return;

  webUpdateCheckInFlight = true;
  lastWebUpdateCheckAt = now;
  try {
    const res = await checkForNewWebAssets({
      currentAssets: currentWebEntryAssets,
      nowMs: now
    });
    if (isUnmounted || !res.hasUpdate || !res.assetKey) return;

    webUpdateAvailableKey.value = res.assetKey;
    if (isIdleForWebAutoReload() && canAutoReloadForAsset(res.assetKey)) {
      triggerWebHotReload(res.assetKey);
    }
  } finally {
    webUpdateCheckInFlight = false;
  }
}

function clearDesktopIncomingAlert() {
  try {
    window.jianqiaoDesktop?.clearIncomingAlert?.();
  } catch {}
}

function maybeNotifyIncoming(msg, targetToken) {
  if (isSystemNotice(msg)) return;
  const isDocFocused =
    typeof document !== 'undefined' && document.visibilityState === 'visible' && document.hasFocus();
  const viewingThisRoom =
    isDocFocused && targetToken === activeRoomToken.value && navState.value.view === 'chat';
  if (viewingThisRoom) return;

  playGentleChime();

  const title = msg.sender_name || '舰桥新消息';
  const body =
    stripMarkdownToPreview(msg.content || '') ||
    (msg.attachment_name ? `[附件] ${msg.attachment_name}` : '收到新消息');

  dispatchIncomingNotification({
    title,
    body: truncateUnicodeSafe(body, 120),
    icon: '/logo.png',
    roomToken: targetToken,
    unreadCount: unreadSummary.value.total,
    onNotificationClick: () => {
      try {
        window.focus();
      } catch {}
      if (targetToken) {
        openRoom(targetToken);
      }
    }
  });
}

const sseManager = createSseManager({
  onStatusChange(status) {
    const prev = sseStatus.value;
    sseStatus.value = status;
    if (status === 'connected' && prev === 'reconnecting') {
      checkWebAppUpdate();
    }
  },
  onMessage(payload) {
    const msg = payload?.message || payload;
    if (!msg || typeof msg !== 'object') return;
    const tok = String(payload?.room_token || msg.room_token || activeRoomToken.value || '').trim();
    if (!tok) return;

    if (guestMode.value) {
      if (tok !== activeRoomToken.value) return;
      const idx = messages.value.findIndex((m) => msg.id > 0 && m.id === msg.id);
      if (idx >= 0) {
        messages.value[idx] = msg;
      } else {
        messages.value = [...messages.value, msg];
      }
      return;
    }

    const viewingActive = tok === activeRoomToken.value && navState.value.view === 'chat';
    if (accountKey.value && msg.id > 0) {
      chatCache.appendMessage(accountKey.value, tok, msg).catch(() => {});
    }
    if (tok === activeRoomToken.value) {
      const idx = messages.value.findIndex((m) => msg.id > 0 && m.id === msg.id);
      if (idx >= 0) {
        messages.value[idx] = msg;
      } else {
        messages.value = [...messages.value, msg];
      }
      if (viewingActive && msg.id > 0) {
        markRoomRead(auth.value.isAdmin, tok, msg.id).catch(() => {});
      }
    }

    if (rooms.value.some((r) => r.token === tok)) {
      const nextRooms = applyMessageToRoomList(rooms.value, tok, msg, {
        isViewingActive: viewingActive
      });
      rooms.value = nextRooms;
      if (accountKey.value) {
        chatCache.saveRooms(accountKey.value, nextRooms).catch(() => {});
      }
    } else {
      refreshRoomList(false);
    }

    maybeNotifyIncoming(msg, tok);
  },
  onMessageDeleted(payload) {
    const tok = String(payload?.room_token || '').trim();
    const msgId = Number(payload?.message_id || 0);
    if (!tok || msgId <= 0) return;
    applyMessageDeleted(tok, msgId);
  },
  onRead(payload) {
    if (guestMode.value) return;
    const tok = String(payload?.room_token || '').trim();
    if (!tok) return;
    const idx = rooms.value.findIndex((r) => r.token === tok);
    if (idx >= 0) {
      const copy = [...rooms.value];
      copy[idx] = {
        ...copy[idx],
        unread_count: Math.max(0, Number(payload?.unread_count || 0)),
        last_read_msg_id: Math.max(
          Number(copy[idx].last_read_msg_id || 0),
          Number(payload?.last_read_msg_id || 0)
        )
      };
      rooms.value = copy;
    }
  },
  onReadReceipt(payload) {
    if (guestMode.value || !auth.value.isAdmin || !payload || typeof payload !== 'object') return;
    const tok = String(payload.room_token || '').trim();
    if (!tok) return;
    const existing = roomMembersMap.value[tok] || (activeRoomToken.value === tok ? roomMembersData.value : null);
    if (existing && Array.isArray(existing.members)) {
      const applied = applyReadReceiptToRoomMembersData(existing, payload);
      if (applied.changed && applied.data) {
        roomMembersMap.value = {
          ...roomMembersMap.value,
          [tok]: applied.data
        };
        if (activeRoomToken.value === tok) {
          roomMembersData.value = applied.data;
        }
      }
      if (!applied.matched && activeRoomToken.value === tok) {
        loadRoomMembers(tok, { silent: true });
      }
    } else if (activeRoomToken.value === tok) {
      loadRoomMembers(tok, { silent: true });
    }
  },
  onPresence(payload) {
    if (guestMode.value) return;
    const tok = String(payload?.room_token || '').trim();
    if (!tok) return;
    const counts = extractRoomMemberCounts(payload);
    applyPresenceCounts(tok, counts);
    if (membersDrawerOpen.value && tok === activeRoomToken.value) {
      clearPresenceRefreshTimer();
      presenceRefreshTimer = setTimeout(() => {
        presenceRefreshTimer = null;
        if (membersDrawerOpen.value && activeRoomToken.value === tok) {
          loadRoomMembers(tok, { silent: true });
        }
      }, 500);
    }
  }
});

async function refreshRoomList(showFeedback = false) {
  if (!auth.value.authenticated) return;
  const key = accountKey.value;
  try {
    const list = await fetchRooms(auth.value.isAdmin);
    rooms.value = list;
    if (key) {
      chatCache.saveRooms(key, list).catch(() => {});
    }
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
  if (isUnmounted) return;
  const clean = String(token || '').trim();
  if (!clean) return;
  const seq = ++roomLoadSeq;
  const key = accountKey.value;
  if (activeRoomToken.value !== clean) {
    membersDrawerOpen.value = false;
    readReceiptModalMessage.value = null;
    roomMembersData.value = auth.value.isAdmin ? roomMembersMap.value[clean] || null : null;
    membersError.value = '';
    clearPresenceRefreshTimer();
  }
  activeRoomToken.value = clean;
  syncNavState(viewNav.openChat(clean));
  loadingMore.value = false;

  if (auth.value.isAdmin && !offlineMode.value) {
    // Non-blocking background prefetch of room members & customer read cursors
    loadRoomMembers(clean, { silent: true });
  }

  // L1 memory hot-cache hit: 0ms synchronous instant display without clearing screen or spinner
  const l1Snap = key ? chatCache.getRecentMessagesSync(key, clean, ROOM_MESSAGE_PAGE_SIZE) : null;
  let displayedFromCache = false;
  if (l1Snap && l1Snap.messages.length > 0) {
    messages.value = l1Snap.messages;
    hasMore.value = l1Snap.hasOlderLocal || l1Snap.hasMoreHistory;
    initialLoading.value = false;
    displayedFromCache = true;
    nextTick(() => {
      if (seq === roomLoadSeq && activeRoomToken.value === clean) {
        workspaceRef.value?.resetScrollForRoom?.();
      }
    });
  } else {
    messages.value = [];
    hasMore.value = false;
    initialLoading.value = true;
  }

  if (!isUnmounted && pushRoute && route.path !== `/r/${clean}`) {
    router.push(`/r/${clean}`).catch(() => {});
  }

  // Offline read-only mode: hydrate strictly from local L1/IndexedDB cache without network error toasts
  if (offlineMode.value) {
    try {
      if (!displayedFromCache && key) {
        const l2Snap = await chatCache.getRecentMessages(key, clean, ROOM_MESSAGE_PAGE_SIZE);
        if (seq !== roomLoadSeq || activeRoomToken.value !== clean) return;
        if (l2Snap && l2Snap.messages.length > 0) {
          messages.value = l2Snap.messages;
          hasMore.value = Boolean(l2Snap.hasOlderLocal);
          initialLoading.value = false;
          displayedFromCache = true;
          await nextTick();
          if (seq === roomLoadSeq && activeRoomToken.value === clean) {
            workspaceRef.value?.resetScrollForRoom?.();
          }
        }
      }
    } finally {
      if (seq === roomLoadSeq) {
        initialLoading.value = false;
      }
    }
    return;
  }

  // Decouple room detail metadata fetch from message rendering/sync so neither blocks the other
  fetchRoomDetail(clean)
    .then((detail) => {
      if (!detail || seq !== roomLoadSeq || activeRoomToken.value !== clean) return;
      const counts = extractRoomMemberCounts(detail);
      const baseRoom = detail.room && typeof detail.room === 'object' ? detail.room : { token: clean };
      const mergedRoom = {
        ...baseRoom,
        token: baseRoom.token || clean,
        ...(counts.memberCount > 0 || detail.member_count !== undefined || detail.room?.member_count !== undefined
          ? {
              member_count: counts.memberCount,
              online_count: counts.onlineCount,
              offline_count: counts.offlineCount
            }
          : {})
      };
      activeRoomDetail.value = mergedRoom;
      const existingIdx = rooms.value.findIndex((r) => r.token === clean);
      if (existingIdx < 0) {
        const nextRooms = [mergedRoom, ...rooms.value];
        rooms.value = nextRooms;
        if (key) chatCache.saveRooms(key, nextRooms).catch(() => {});
      } else if (counts.memberCount > 0) {
        applyPresenceCounts(clean, counts);
      }
    })
    .catch(() => {});

  try {
    // L2 IndexedDB hydration when L1 missed (e.g. cold app restart or page reload)
    if (!displayedFromCache && key) {
      const l2Snap = await chatCache.getRecentMessages(key, clean, ROOM_MESSAGE_PAGE_SIZE);
      if (seq !== roomLoadSeq || activeRoomToken.value !== clean) return;
      if (l2Snap && l2Snap.messages.length > 0) {
        messages.value = l2Snap.messages;
        hasMore.value = l2Snap.hasOlderLocal || l2Snap.hasMoreHistory;
        initialLoading.value = false;
        displayedFromCache = true;
        await nextTick();
        if (seq === roomLoadSeq && activeRoomToken.value === clean) {
          workspaceRef.value?.resetScrollForRoom?.();
        }
      }
    }

    // Background incremental after_id sync (or initial full page when room has no local cache)
    const syncRes = await chatCache.syncRoomMessages({
      accountKey: key,
      roomToken: clean,
      fetchRoomMessages,
      initialLimit: ROOM_MESSAGE_PAGE_SIZE
    });
    if (seq !== roomLoadSeq || activeRoomToken.value !== clean) return;

    if (!displayedFromCache) {
      messages.value = syncRes.messages;
      hasMore.value = syncRes.hasMoreHistory;
      initialLoading.value = false;
      await nextTick();
      if (seq === roomLoadSeq && activeRoomToken.value === clean) {
        workspaceRef.value?.resetScrollForRoom?.();
      }
    } else if (syncRes.replaced) {
      messages.value = syncRes.messages;
      hasMore.value = syncRes.hasMoreHistory;
      await nextTick();
      if (seq === roomLoadSeq && activeRoomToken.value === clean) {
        workspaceRef.value?.resetScrollForRoom?.();
      }
    } else if (syncRes.addedMessages.length > 0) {
      messages.value = mergeMessagesById(messages.value, syncRes.addedMessages);
      hasMore.value = hasMore.value || syncRes.hasMoreHistory;
    }

    const latestId = messages.value.length > 0 ? messages.value[messages.value.length - 1].id : 0;
    const idx = rooms.value.findIndex((r) => r.token === clean);
    if (idx >= 0) {
      const copy = [...rooms.value];
      copy[idx] = { ...copy[idx], unread_count: 0 };
      rooms.value = copy;
      if (key) chatCache.saveRooms(key, copy).catch(() => {});
    }
    if (latestId > 0) {
      markRoomRead(auth.value.isAdmin, clean, latestId).catch(() => {});
    }
  } catch (err) {
    if (seq !== roomLoadSeq || activeRoomToken.value !== clean) return;
    if (err?.status === 401) {
      handleSessionExpired();
    } else if (!displayedFromCache) {
      showToast(err?.message || '加载会话失败');
    }
  } finally {
    if (seq === roomLoadSeq) {
      initialLoading.value = false;
    }
  }
}

async function handleJoinRoom(token) {
  if (guestMode.value) {
    openGuestLoginModal('manual');
    return;
  }
  if (offlineMode.value) {
    showToast('当前处于离线状态，恢复网络后即可加入会话');
    return;
  }
  joinModalOpen.value = false;
  await openRoom(token, { pushRoute: true });
  refreshRoomList(false);
}

async function handleLoadMore({ beforePrepend, afterPrepend } = {}) {
  const targetToken = activeRoomToken.value;
  const seq = roomLoadSeq;
  if (
    !targetToken ||
    loadingMore.value ||
    initialLoading.value ||
    !hasMore.value ||
    messages.value.length === 0
  ) {
    return;
  }
  const oldestId = messages.value[0]?.id || 0;
  if (!oldestId) return;
  loadingMore.value = true;
  let prepended = false;

  if (guestMode.value) {
    const fetchGuestOlder = async (alreadyRetried = false) => {
      try {
        const res = await fetchRoomMessages(targetToken, {
          limit: ROOM_MESSAGE_PAGE_SIZE,
          beforeId: oldestId
        });
        if (seq !== roomLoadSeq || !guestMode.value || activeRoomToken.value !== targetToken) return;
        const merged = mergeOlderMessagesPage(messages.value, res.messages, res.hasMore);
        if (merged.prependedCount > 0) {
          beforePrepend?.();
          prepended = true;
          messages.value = merged.messages;
        }
        hasMore.value = merged.hasMore;
      } catch (err) {
        if (seq !== roomLoadSeq || !guestMode.value || activeRoomToken.value !== targetToken) return;
        const recovery = resolveGuestLoadFailureAction({
          status: err?.status,
          code: err?.code,
          error: err?.message,
          alreadyRetried
        });
        if (recovery.action === 'retry_guest_session') {
          const renewed = await renewGuestSession(targetToken);
          if (seq !== roomLoadSeq || !guestMode.value || activeRoomToken.value !== targetToken) return;
          if (renewed.status === 'renewed') {
            const latestId =
              messages.value.length > 0 ? Number(messages.value[messages.value.length - 1]?.id || 0) : 0;
            sseManager.startRoomFallback(targetToken, latestId);
            await fetchGuestOlder(true);
            return;
          }
          if (renewed.status === 'authenticated') {
            resetGuestState();
            await bootstrapSession(targetToken);
            return;
          }
          if (renewed.res?.httpStatus === 404 || renewed.res?.code === 'ROOM_ARCHIVED') {
            fallbackGuestToFullscreenLogin(renewed.res?.error || '');
            return;
          }
          openGuestLoginModal('expired');
          return;
        }
        if (recovery.action === 'open_login_modal') {
          openGuestLoginModal(recovery.reason || 'expired');
          return;
        }
        if (recovery.action === 'fallback_fullscreen_login') {
          fallbackGuestToFullscreenLogin(recovery.message);
          return;
        }
        showToast(recovery.message);
      }
    };

    try {
      await fetchGuestOlder(false);
    } finally {
      if (prepended) {
        afterPrepend?.({ cancelled: seq !== roomLoadSeq || activeRoomToken.value !== targetToken });
      }
      if (seq === roomLoadSeq) {
        loadingMore.value = false;
      }
    }
    return;
  }

  const key = accountKey.value;
  try {
    // Prefer local IndexedDB/L1 older messages first before hitting the network
    const localOlder = key
      ? await chatCache.getOlderMessages(key, targetToken, {
          beforeId: oldestId,
          limit: ROOM_MESSAGE_PAGE_SIZE
        })
      : { messages: [], remainingOlderCount: 0, hasMoreHistory: true };
    if (seq !== roomLoadSeq || activeRoomToken.value !== targetToken) return;

    const loadSource = planOlderHistoryLoad(
      localOlder.messages.length,
      ROOM_MESSAGE_PAGE_SIZE,
      localOlder.hasMoreHistory
    );
    if (loadSource === 'local_only' || offlineMode.value) {
      const nextHasMore = offlineMode.value
        ? localOlder.remainingOlderCount > 0
        : localOlder.remainingOlderCount > 0 || localOlder.hasMoreHistory;
      const merged = mergeOlderMessagesPage(messages.value, localOlder.messages, nextHasMore);
      if (merged.prependedCount > 0) {
        beforePrepend?.();
        prepended = true;
        messages.value = merged.messages;
      }
      hasMore.value = merged.hasMore;
      return;
    }

    const res = await fetchRoomMessages(targetToken, {
      limit: ROOM_MESSAGE_PAGE_SIZE,
      beforeId: oldestId
    });
    if (seq !== roomLoadSeq || activeRoomToken.value !== targetToken) return;
    if (key) {
      chatCache.upsertMessages(key, targetToken, res.messages, { hasMoreHistory: res.hasMore }).catch(() => {});
    }
    const merged = mergeOlderMessagesPage(messages.value, res.messages, res.hasMore);
    if (merged.prependedCount > 0) {
      beforePrepend?.();
      prepended = true;
      messages.value = merged.messages;
    }
    hasMore.value = merged.hasMore;
  } catch (err) {
    if (seq !== roomLoadSeq || activeRoomToken.value !== targetToken) return;
    if (err?.status === 401) {
      handleSessionExpired();
    } else {
      showToast(err?.message || '加载历史消息失败');
    }
  } finally {
    if (prepended) {
      afterPrepend?.({ cancelled: seq !== roomLoadSeq || activeRoomToken.value !== targetToken });
    }
    if (seq === roomLoadSeq) {
      loadingMore.value = false;
    }
  }
}

async function handleSendText({ content, replyToId, visibility = 'public', onSuccess, onError }) {
  if (guestMode.value) {
    openGuestLoginModal('send');
    onError?.(new Error(getGuestLoginPrompt('send')));
    return;
  }
  if (offlineMode.value) {
    showToast(OFFLINE_SEND_TIP);
    onError?.(new Error(OFFLINE_SEND_TIP));
    return;
  }
  if (!activeRoomToken.value || sending.value) {
    onError?.(new Error('当前正在发送，请稍候重试'));
    return;
  }
  sending.value = true;
  try {
    const sent = await sendTextMessage(activeRoomToken.value, {
      content,
      isAdmin: auth.value.isAdmin && asStaff.value,
      allowAdminOnly: auth.value.isAdmin,
      replyToId,
      visibility: auth.value.isAdmin && visibility === 'admin_only' ? 'admin_only' : 'public'
    });
    if (sent && sent.id) {
      const tok = activeRoomToken.value;
      const exists = messages.value.some((m) => m.id === sent.id);
      if (!exists) {
        messages.value = [...messages.value, sent];
      }
      const nextRooms = applyMessageToRoomList(rooms.value, tok, sent, {
        isViewingActive: true,
        isSelfSent: true
      });
      rooms.value = nextRooms;
      if (accountKey.value) {
        chatCache.appendMessage(accountKey.value, tok, sent).catch(() => {});
        chatCache.saveRooms(accountKey.value, nextRooms).catch(() => {});
      }
      await nextTick();
      workspaceRef.value?.forceScrollForSend?.();
    }
    onSuccess?.(sent);
  } catch (err) {
    if (isGuestLoginRequiredError(err)) openGuestLoginModal('send');
    else if (err?.status === 401) handleSessionExpired();
    else showToast(err?.message || '发送失败');
    onError?.(err);
  } finally {
    sending.value = false;
  }
}

function revokeUploadPreviewUrl(url) {
  if (!url) return;
  try {
    if (typeof URL !== 'undefined' && typeof URL.revokeObjectURL === 'function') {
      URL.revokeObjectURL(url);
    }
  } catch {}
}

function updatePendingUpload(roomToken, clientTempId, patch) {
  const list = pendingUploadsByRoom.value[roomToken];
  if (!Array.isArray(list) || list.length === 0) return;
  const idx = list.findIndex((item) => item.clientTempId === clientTempId);
  if (idx < 0) return;
  const nextList = [...list];
  nextList[idx] = { ...nextList[idx], ...patch };
  pendingUploadsByRoom.value = {
    ...pendingUploadsByRoom.value,
    [roomToken]: nextList
  };
}

function removePendingUpload(roomToken, clientTempId) {
  const task = uploadTasks.get(clientTempId);
  if (task) {
    revokeUploadPreviewUrl(task.previewUrl);
    uploadTasks.delete(clientTempId);
  }
  const list = pendingUploadsByRoom.value[roomToken];
  if (!Array.isArray(list) || list.length === 0) return;
  const nextList = list.filter((item) => item.clientTempId !== clientTempId);
  const nextMap = { ...pendingUploadsByRoom.value };
  if (nextList.length > 0) {
    nextMap[roomToken] = nextList;
  } else {
    delete nextMap[roomToken];
  }
  pendingUploadsByRoom.value = nextMap;
}

function cleanupRoomPendingUploads(roomToken) {
  const list = pendingUploadsByRoom.value[roomToken];
  if (!Array.isArray(list) || list.length === 0) return;
  for (const item of list) {
    const task = uploadTasks.get(item.clientTempId);
    if (task) {
      try {
        task.controller?.abort?.();
      } catch {}
      revokeUploadPreviewUrl(task.previewUrl);
      uploadTasks.delete(item.clientTempId);
    }
  }
  const nextMap = { ...pendingUploadsByRoom.value };
  delete nextMap[roomToken];
  pendingUploadsByRoom.value = nextMap;
}

function cleanupAllPendingUploads() {
  for (const task of uploadTasks.values()) {
    try {
      task.controller?.abort?.();
    } catch {}
    revokeUploadPreviewUrl(task.previewUrl);
  }
  uploadTasks.clear();
  pendingUploadsByRoom.value = {};
}

async function runPendingUploadTask(clientTempId) {
  const task = uploadTasks.get(clientTempId);
  if (!task || task.inFlight) return;
  const { roomToken: targetRoom, file, isAdmin, allowAdminOnly, replyToId, visibility } = task;
  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  task.controller = controller;
  task.inFlight = true;
  let lastProgressKey = '';

  try {
    const sent = await uploadAttachmentMessage(targetRoom, file, {
      isAdmin,
      allowAdminOnly,
      replyToId,
      visibility,
      maxBytes: maxUploadBytes.value,
      directUpload: directUploadEnabled.value,
      signal: controller ? controller.signal : null,
      onProgress(progress) {
        if (!uploadTasks.has(clientTempId)) return;
        const progressKey = `${progress.phase}:${progress.percent}:${progress.indeterminate}:${Math.floor(
          (progress.loaded || 0) / 65536
        )}`;
        if (progressKey === lastProgressKey) return;
        lastProgressKey = progressKey;
        updatePendingUpload(targetRoom, clientTempId, {
          uploadStatus: 'uploading',
          uploadPhase: progress.phase,
          uploadPercent: progress.percent,
          uploadLoaded: progress.loaded,
          uploadTotal: progress.total,
          uploadIndeterminate: progress.indeterminate
        });
      }
    });

    if (!uploadTasks.has(clientTempId)) return;
    removePendingUpload(targetRoom, clientTempId);

    if (sent && sent.id) {
      const stillViewingTarget = activeRoomToken.value === targetRoom;
      if (stillViewingTarget) {
        const exists = messages.value.some((m) => m.id === sent.id);
        if (!exists) {
          messages.value = [...messages.value, sent];
        }
      }
      const nextRooms = applyMessageToRoomList(rooms.value, targetRoom, sent, {
        isViewingActive: stillViewingTarget,
        isSelfSent: true
      });
      rooms.value = nextRooms;
      if (accountKey.value) {
        chatCache.appendMessage(accountKey.value, targetRoom, sent).catch(() => {});
        chatCache.saveRooms(accountKey.value, nextRooms).catch(() => {});
      }
    }
  } catch (err) {
    if (err?.aborted) {
      removePendingUpload(targetRoom, clientTempId);
      return;
    }
    if (isGuestLoginRequiredError(err)) {
      removePendingUpload(targetRoom, clientTempId);
      openGuestLoginModal('attachment');
      return;
    }
    if (err?.status === 401) {
      cleanupAllPendingUploads();
      handleSessionExpired();
      return;
    }
    if (!uploadTasks.has(clientTempId)) return;
    task.controller = null;
    task.inFlight = false;
    updatePendingUpload(targetRoom, clientTempId, {
      uploadStatus: 'failed',
      uploadPhase: 'uploading',
      uploadError: err?.message || '上传附件失败，请检查网络后重试'
    });
  }
}

async function handleUploadFile({ file, replyToId, visibility = 'public' }) {
  if (guestMode.value) {
    openGuestLoginModal('attachment');
    return;
  }
  if (offlineMode.value) {
    showToast(OFFLINE_SEND_TIP);
    return;
  }
  const targetRoom = activeRoomToken.value;
  if (!targetRoom || !file) return;
  const check = validateUploadFileSize(file, { maxBytes: maxUploadBytes.value });
  if (!check.ok) {
    showToast(check.message, 4500);
    return;
  }

  const clientTempId = `upload_${++uploadSeq}_${Date.now()}`;
  let previewUrl = '';
  if (isImageUploadFile(file) && typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
    try {
      previewUrl = URL.createObjectURL(file);
    } catch {
      previewUrl = '';
    }
  }

  const useAdminStaff = Boolean(auth.value.isAdmin && asStaff.value);
  const safeVisibility = auth.value.isAdmin && visibility === 'admin_only' ? 'admin_only' : 'public';
  const optimistic = createOptimisticUploadMessage({
    clientTempId,
    roomToken: targetRoom,
    file,
    auth: auth.value,
    asStaff: useAdminStaff,
    replyToId,
    visibility: safeVisibility,
    previewUrl
  });

  uploadTasks.set(clientTempId, {
    clientTempId,
    roomToken: targetRoom,
    file,
    isAdmin: useAdminStaff,
    allowAdminOnly: Boolean(auth.value.isAdmin),
    replyToId: Number(replyToId) > 0 ? Number(replyToId) : 0,
    visibility: safeVisibility,
    previewUrl,
    controller: null,
    inFlight: false
  });

  const existing = pendingUploadsByRoom.value[targetRoom] || [];
  pendingUploadsByRoom.value = {
    ...pendingUploadsByRoom.value,
    [targetRoom]: [...existing, optimistic]
  };

  await nextTick();
  if (activeRoomToken.value === targetRoom) {
    workspaceRef.value?.forceScrollForSend?.();
  }

  runPendingUploadTask(clientTempId);
}

function handleCancelUpload(clientTempId) {
  const task = uploadTasks.get(clientTempId);
  if (!task) return;
  const { roomToken, controller } = task;
  removePendingUpload(roomToken, clientTempId);
  try {
    controller?.abort?.();
  } catch {}
}

function handleRetryUpload(clientTempId) {
  const task = uploadTasks.get(clientTempId);
  if (!task || task.inFlight) return;
  const size = Math.max(0, Number(task.file?.size) || 0);
  updatePendingUpload(task.roomToken, clientTempId, {
    uploadStatus: 'uploading',
    uploadPhase: 'uploading',
    uploadPercent: 0,
    uploadLoaded: 0,
    uploadTotal: size,
    uploadIndeterminate: size <= 0,
    uploadError: ''
  });
  runPendingUploadTask(clientTempId);
}

function handleRemoveUpload(clientTempId) {
  const task = uploadTasks.get(clientTempId);
  if (!task) {
    // Defensive cleanup if task map was already cleared
    for (const [tok, list] of Object.entries(pendingUploadsByRoom.value)) {
      if (Array.isArray(list) && list.some((m) => m.clientTempId === clientTempId)) {
        removePendingUpload(tok, clientTempId);
        break;
      }
    }
    return;
  }
  removePendingUpload(task.roomToken, clientTempId);
}

function applyMessageDeleted(roomToken, messageId) {
  const tok = String(roomToken || '').trim();
  const targetId = Number(messageId || 0);
  if (!tok || targetId <= 0) return;

  if (activeRoomToken.value === tok) {
    messages.value = messages.value.filter((m) => Number(m?.id || 0) !== targetId);
  }
  if (Number(readReceiptModalMessage.value?.id || 0) === targetId) {
    readReceiptModalMessage.value = null;
  }
  workspaceRef.value?.handleMessageDeleted?.(tok, targetId);
  if (!guestMode.value && accountKey.value) {
    chatCache.deleteMessage(accountKey.value, tok, targetId).catch(() => {});
  }
  if (!guestMode.value) {
    const room = rooms.value.find((r) => r && r.token === tok);
    if (room && Number(room.last_message_id || 0) === targetId) {
      refreshRoomList(false);
    }
  }
}

async function handleDeleteMessage(msg) {
  if (guestMode.value) {
    openGuestLoginModal('send');
    return;
  }
  if (!auth.value.isAdmin || !msg || !msg.id) return;
  if (offlineMode.value) {
    showToast(OFFLINE_SEND_TIP);
    return;
  }
  const tok = String(msg.room_token || activeRoomToken.value || '').trim();
  if (!tok) return;
  try {
    await deleteRoomMessage(tok, msg.id);
    applyMessageDeleted(tok, msg.id);
    showToast('消息已删除');
  } catch (err) {
    if (err?.status === 401) {
      handleSessionExpired();
    } else {
      showToast(err?.message || '删除消息失败');
    }
  }
}

function handleTogglePin(token) {
  const { pinned, order } = togglePinnedRoomOrder(pinnedOrder.value, token);
  pinnedOrder.value = order;
  savePinnedRoomOrder(order);
  showToast(pinned ? '已置顶会话' : '已取消置顶');
}

async function handleRemoveRoom(room) {
  if (!room?.token || auth.value.isAdmin) return;
  if (offlineMode.value) {
    showToast('当前处于离线状态，恢复网络后可管理会话');
    return;
  }
  if (!window.confirm(`确定将「${room.name || room.token}」移出会话列表吗？`)) return;
  const ok = await removeUserRoom(room.token);
  if (ok) {
    cleanupRoomPendingUploads(room.token);
    if (accountKey.value) {
      chatCache.removeRoom(accountKey.value, room.token).catch(() => {});
    }
    rooms.value = rooms.value.filter((r) => r.token !== room.token);
    if (pinnedOrder.value.includes(room.token)) {
      const nextPins = pinnedOrder.value.filter((t) => t !== room.token);
      pinnedOrder.value = nextPins;
      savePinnedRoomOrder(nextPins);
    }
    if (activeRoomToken.value === room.token) {
      roomLoadSeq += 1;
      activeRoomToken.value = '';
      activeRoomDetail.value = null;
      messages.value = [];
      hasMore.value = false;
      initialLoading.value = false;
      loadingMore.value = false;
      syncNavState(viewNav.openList());
      router.replace('/app?view=workspace').catch(() => {});
    }
    showToast('已移出会话列表');
  } else {
    showToast('移除失败，请稍后重试');
  }
}

function handleBackToList() {
  if (guestMode.value) return;
  syncNavState(viewNav.openList());
  if (route.path !== '/app') {
    router.push('/app?view=workspace').catch(() => {});
  }
}

function handleOpenSettings(source) {
  if (guestMode.value) {
    openGuestLoginModal('manual');
    return;
  }
  syncNavState(viewNav.openSettings(source));
}

function handleBackFromSettings() {
  syncNavState(viewNav.goBackFromSettings());
}

function applyPostAuthLanding(preferredToken = '') {
  if (isUnmounted) return;
  const restoreTok =
    pendingRestoreRoomToken &&
    (rooms.value.length === 0 || rooms.value.some((r) => r.token === pendingRestoreRoomToken))
      ? pendingRestoreRoomToken
      : '';
  const targetToken = preferredToken || routeRoomToken.value || restoreTok;
  if (restoreTok) {
    pendingRestoreRoomToken = '';
  }
  const landing = resolvePostLoginLanding({
    isAdmin: auth.value.isAdmin,
    needNickname: auth.value.needNickname,
    rooms: rooms.value
  });

  if (landing.action === LANDING_PROMPT_NICKNAME) {
    if (route.path === '/app' && !route.query.view) {
      router.replace('/app?view=workspace').catch(() => {});
    }
    if (targetToken) {
      openRoom(targetToken, { pushRoute: false });
    } else {
      syncNavState(viewNav.openList());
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

  const activeList = getActiveRooms(rooms.value);
  if (isDesktop.value && activeList.length > 0) {
    openRoom(activeList[0].token, { pushRoute: true });
  } else {
    syncNavState(viewNav.openList());
    if (route.path === '/' || (route.path === '/app' && !route.query.view)) {
      router.replace('/app?view=workspace').catch(() => {});
    }
  }
}

async function bootstrapSession(preferredToken = '', loginResult = null) {
  if (isUnmounted) return;
  bootstrapping.value = true;
  try {
    const st = await fetchSessionState();
    if (isUnmounted) return;
    const action = resolveOfflineBootstrapAction(st, loadOfflineAuthSnapshot());

    if (action.mode === 'online') {
      resetGuestState();
      loginFallbackMessage.value = '';
      offlineMode.value = false;
      const authedState = action.auth;
      if (loginResult?.needNickname && !authedState.isAdmin) {
        authedState.needNickname = true;
      }
      if (!authedState.emailMasked && loginResult?.emailMasked && !authedState.isAdmin) {
        authedState.emailMasked = loginResult.emailMasked;
      }
      auth.value = authedState;
      asStaff.value = Boolean(authedState.isAdmin);
      saveOfflineAuthSnapshot(authedState);
      const key = resolveAccountKey(authedState);

      if (!authedState.isAdmin && authedState.rooms.length > 0) {
        rooms.value = authedState.rooms;
        chatCache.saveRooms(key, authedState.rooms).catch(() => {});
        sseManager.startGlobal(authedState.isAdmin);
        applyPostAuthLanding(preferredToken);
      } else {
        // Hydrate cached rooms immediately after confirmed authentication, then refresh in background
        const cachedRooms = await chatCache.getRooms(key);
        if (isUnmounted) return;
        if (cachedRooms.length > 0) {
          rooms.value = cachedRooms;
          sseManager.startGlobal(authedState.isAdmin);
          applyPostAuthLanding(preferredToken);
          fetchRooms(authedState.isAdmin)
            .then((freshRooms) => {
              if (isUnmounted || !auth.value.authenticated || resolveAccountKey(auth.value) !== key) return;
              rooms.value = freshRooms;
              chatCache.saveRooms(key, freshRooms).catch(() => {});
              if (!activeRoomToken.value) {
                applyPostAuthLanding(preferredToken);
              }
            })
            .catch((err) => {
              if (!isUnmounted && err?.status === 401) handleSessionExpired();
            });
        } else {
          const freshRooms = await fetchRooms(authedState.isAdmin).catch(() => []);
          if (isUnmounted) return;
          rooms.value = freshRooms;
          chatCache.saveRooms(key, freshRooms).catch(() => {});
          sseManager.startGlobal(authedState.isAdmin);
          applyPostAuthLanding(preferredToken);
        }
      }
    } else if (action.mode === 'offline') {
      resetGuestState();
      loginFallbackMessage.value = '';
      offlineMode.value = true;
      auth.value = action.auth;
      asStaff.value = Boolean(action.auth.isAdmin);
      const key = resolveAccountKey(action.auth);
      const cachedRooms = key ? await chatCache.getRooms(key) : [];
      if (isUnmounted) return;
      rooms.value = cachedRooms;
      sseManager.stop();
      applyPostAuthLanding(preferredToken);
    } else {
      offlineMode.value = false;
      if (action.shouldClearSnapshot) {
        clearOfflineAuthSnapshot();
        clearStealthRooms();
      }
      auth.value = st;
      rooms.value = [];
      activeRoomToken.value = '';
      activeRoomDetail.value = null;
      sseManager.stop();

      const candidateToken = String(preferredToken || routeRoomToken.value || '').trim();
      if (
        shouldEnterGuestPreview({
          authenticated: false,
          offlineMode: false,
          routeRoomToken: candidateToken,
          isDesktopApp: isDesktopClient()
        })
      ) {
        await enterGuestRoom(candidateToken);
      } else {
        resetGuestState();
        loginFallbackMessage.value = '';
      }
    }
  } finally {
    if (!isUnmounted) {
      bootstrapping.value = false;
    }
  }
}

function handleAuthenticated({ preferredRoomToken, loginResult } = {}) {
  const targetToken = String(preferredRoomToken || guestRoomToken.value || routeRoomToken.value || '').trim();
  const wasGuest = guestMode.value;
  resetGuestState();
  loginFallbackMessage.value = '';
  if (wasGuest) {
    sseManager.stop();
    roomLoadSeq += 1;
    activeRoomToken.value = '';
    activeRoomDetail.value = null;
    messages.value = [];
    hasMore.value = false;
  }
  bootstrapSession(targetToken, loginResult);
}

function handleNicknameSaved({ nickname }) {
  const wasMandatory = showMandatoryNicknameModal.value;
  editNicknameModalOpen.value = false;
  auth.value = {
    ...auth.value,
    nickname,
    needNickname: false
  };
  showToast(`称呼已保存：${nickname}`);
  if (wasMandatory && !activeRoomToken.value) {
    applyPostAuthLanding();
  }
}

function handleSessionExpired() {
  if (isUnmounted) return;
  resetGuestState();
  loginFallbackMessage.value = '';
  offlineMode.value = false;
  clearOfflineAuthSnapshot();
  clearStealthRooms();
  sseManager.stop();
  cleanupAllPendingUploads();
  chatCache.clearMemoryCache();
  membersDrawerOpen.value = false;
  readReceiptModalMessage.value = null;
  roomMembersData.value = null;
  roomMembersMap.value = {};
  membersError.value = '';
  clearPresenceRefreshTimer();
  auth.value = {
    authenticated: false,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
    emailMasked: '',
    nickname: '',
    rooms: []
  };
  roomLoadSeq += 1;
  rooms.value = [];
  activeRoomToken.value = '';
  activeRoomDetail.value = null;
  messages.value = [];
  hasMore.value = false;
  initialLoading.value = false;
  loadingMore.value = false;
  router.replace('/app').catch(() => {});
  showToast('登录状态已过期，请重新登录');
}

async function handleLogout() {
  const wasAdmin = auth.value.isAdmin;
  resetGuestState();
  loginFallbackMessage.value = '';
  offlineMode.value = false;
  clearOfflineAuthSnapshot();
  clearStealthRooms();
  sseManager.stop();
  cleanupAllPendingUploads();
  chatCache.clearMemoryCache();
  membersDrawerOpen.value = false;
  readReceiptModalMessage.value = null;
  roomMembersData.value = null;
  roomMembersMap.value = {};
  membersError.value = '';
  clearPresenceRefreshTimer();
  await logoutSession(wasAdmin);
  auth.value = {
    authenticated: false,
    isAdmin: false,
    needNickname: false,
    staffName: '',
    userId: '',
    phoneMasked: '',
    emailMasked: '',
    nickname: '',
    rooms: []
  };
  roomLoadSeq += 1;
  rooms.value = [];
  activeRoomToken.value = '';
  activeRoomDetail.value = null;
  messages.value = [];
  hasMore.value = false;
  initialLoading.value = false;
  loadingMore.value = false;
  router.replace('/app').catch(() => {});
}

function onWindowResize() {
  viewportWidth.value = window.innerWidth;
  syncNavState(viewNav.setDesktop(isDesktopViewport(viewportWidth.value)));
}

function cleanupSidebarResizeListeners() {
  if (typeof window !== 'undefined') {
    window.removeEventListener('pointermove', onSidebarPointerMove);
    window.removeEventListener('pointerup', finishSidebarResize);
    window.removeEventListener('pointercancel', finishSidebarResize);
    window.removeEventListener('blur', finishSidebarResize);
  }
  if (typeof document !== 'undefined') {
    document.body?.classList?.remove('is-resizing-sidebar');
  }
}

watch(desktopSidebarVisible, (visible) => {
  if (!visible && isResizingSidebar.value) {
    isResizingSidebar.value = false;
    cleanupSidebarResizeListeners();
  }
});

function onSidebarPointerMove(ev) {
  if (!isResizingSidebar.value) return;
  const deltaX = ev.clientX - resizeStartX;
  preferredSidebarWidth.value = clampSidebarWidth(resizeStartWidth + deltaX, viewportWidth.value);
}

function finishSidebarResize() {
  if (!isResizingSidebar.value) return;
  isResizingSidebar.value = false;
  cleanupSidebarResizeListeners();
  saveSidebarWidth(preferredSidebarWidth.value);
}

function handleSidebarResizeStart(ev) {
  if (!desktopSidebarVisible.value) return;
  if (ev.pointerType === 'mouse' && ev.button !== 0) return;
  ev.preventDefault();
  isResizingSidebar.value = true;
  resizeStartX = ev.clientX;
  resizeStartWidth = sidebarWidth.value;
  if (typeof document !== 'undefined') {
    document.body?.classList?.add('is-resizing-sidebar');
  }
  window.addEventListener('pointermove', onSidebarPointerMove);
  window.addEventListener('pointerup', finishSidebarResize);
  window.addEventListener('pointercancel', finishSidebarResize);
  window.addEventListener('blur', finishSidebarResize);
}

function handleSidebarResizeReset() {
  if (!desktopSidebarVisible.value) return;
  preferredSidebarWidth.value = SIDEBAR_DEFAULT_WIDTH;
  saveSidebarWidth(SIDEBAR_DEFAULT_WIDTH);
}

function handleSidebarResizeKeydown(ev) {
  if (!desktopSidebarVisible.value) return;
  const step = ev.shiftKey ? 32 : 12;
  if (ev.key === 'ArrowLeft') {
    ev.preventDefault();
    preferredSidebarWidth.value = clampSidebarWidth(sidebarWidth.value - step, viewportWidth.value);
    saveSidebarWidth(preferredSidebarWidth.value);
  } else if (ev.key === 'ArrowRight') {
    ev.preventDefault();
    preferredSidebarWidth.value = clampSidebarWidth(sidebarWidth.value + step, viewportWidth.value);
    saveSidebarWidth(preferredSidebarWidth.value);
  } else if (ev.key === 'Home') {
    ev.preventDefault();
    handleSidebarResizeReset();
  }
}

function onWindowFocus() {
  clearDesktopIncomingAlert();
  checkWebAppUpdate();
}

function onDocumentVisibilityChange() {
  if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
    checkWebAppUpdate();
  }
}

function refreshUploadCapabilities() {
  fetchUploadCapabilities()
    .then((caps) => {
      if (Number.isFinite(caps?.maxUploadMb) && caps.maxUploadMb > 0) {
        maxUploadBytes.value = Math.round(caps.maxUploadMb * BYTES_PER_MB);
      }
      directUploadEnabled.value = Boolean(caps?.directUpload);
    })
    .catch(() => {});
}

async function handleReconnectOnline({ manual = false } = {}) {
  if (reconnectingOffline.value) return;
  reconnectingOffline.value = true;
  try {
    const st = await fetchSessionState();
    if (st.authenticated) {
      offlineMode.value = false;
      auth.value = st;
      asStaff.value = Boolean(st.isAdmin);
      saveOfflineAuthSnapshot(st);
      sseManager.startGlobal(st.isAdmin);
      refreshUploadCapabilities();
      checkWebAppUpdate();
      refreshRoomList(false);

      const curRoom = activeRoomToken.value;
      const key = resolveAccountKey(st);
      if (curRoom) {
        if (st.isAdmin) {
          loadRoomMembers(curRoom, { silent: true });
        }
        const seq = roomLoadSeq;
        chatCache
          .syncRoomMessages({
            accountKey: key,
            roomToken: curRoom,
            fetchRoomMessages,
            initialLimit: ROOM_MESSAGE_PAGE_SIZE
          })
          .then((syncRes) => {
            if (seq !== roomLoadSeq || activeRoomToken.value !== curRoom) return;
            if (syncRes.replaced) {
              messages.value = syncRes.messages;
              hasMore.value = syncRes.hasMoreHistory;
            } else if (syncRes.addedMessages.length > 0) {
              messages.value = mergeMessagesById(messages.value, syncRes.addedMessages);
              hasMore.value = hasMore.value || syncRes.hasMoreHistory;
            }
            const latestId = messages.value.length > 0 ? messages.value[messages.value.length - 1].id : 0;
            if (latestId > 0) {
              markRoomRead(st.isAdmin, curRoom, latestId).catch(() => {});
            }
          })
          .catch((err) => {
            if (err?.status === 401) handleSessionExpired();
          });
      } else if (rooms.value.length === 0) {
        applyPostAuthLanding();
      }

      if (manual) {
        showToast('网络已恢复，已同步最新消息');
      }
      return;
    }

    if (!st.networkError) {
      clearOfflineAuthSnapshot();
      handleSessionExpired();
      return;
    }

    offlineMode.value = true;
    if (manual) {
      showToast('网络仍未恢复，请稍后重试');
    }
  } finally {
    reconnectingOffline.value = false;
  }
}

function onWindowOffline() {
  if (auth.value.authenticated) {
    offlineMode.value = true;
    sseManager.stop();
  }
}

function onWindowOnline() {
  if (auth.value.authenticated && offlineMode.value) {
    handleReconnectOnline({ manual: false });
    return;
  }
  checkWebAppUpdate();
  refreshUploadCapabilities();
}

watch(
  () => unreadSummary.value.total,
  (total) => {
    if (total === 0) {
      clearDesktopIncomingAlert();
    }
  }
);

function onSystemThemeChange() {
  if (themePreference.value === 'system') {
    applyThemePreference('system', false);
  }
}

watch(routeRoomToken, (tok) => {
  if (auth.value.authenticated) {
    if (tok && tok !== activeRoomToken.value) {
      openRoom(tok, { pushRoute: false });
    }
    return;
  }
  if (bootstrapping.value || isDesktopClient()) return;
  if (tok && tok !== guestRoomToken.value) {
    enterGuestRoom(tok);
  } else if (!tok && guestMode.value) {
    fallbackGuestToFullscreenLogin('');
  }
});

function syncChatShellViewportLock(active) {
  if (typeof document === 'undefined') return;
  const enabled = Boolean(active);
  document.documentElement?.classList?.toggle('is-chat-shell', enabled);
  document.body?.classList?.toggle('is-chat-shell', enabled);
}

watch(
  [bootstrapping, () => auth.value.authenticated, guestMode],
  ([isBoot, isAuthed, isGuest]) => {
    syncChatShellViewportLock(!isBoot && (Boolean(isAuthed) || Boolean(isGuest)));
    const mode = resolveDesktopWindowMode({ bootstrapping: isBoot, authenticated: isAuthed });
    try {
      window.jianqiaoDesktop?.setWindowMode?.(mode);
    } catch {}
  },
  { immediate: true }
);

let unsubscribeScreenshotCopied = null;
let unsubscribeScreenshotFailed = null;
let unsubscribeUpdateStatus = null;

onMounted(() => {
  try {
    darkMediaQuery = window.matchMedia?.('(prefers-color-scheme: dark)') || null;
    darkMediaQuery?.addEventListener?.('change', onSystemThemeChange);
  } catch {}
  let savedTheme = 'system';
  try {
    savedTheme = localStorage.getItem(THEME_STORAGE_KEY) || 'system';
    soundEnabled.value = localStorage.getItem(SOUND_STORAGE_KEY) !== 'off';
  } catch {}
  applyThemePreference(savedTheme, false);
  currentWebEntryAssets = readCurrentEntryAssets();
  pendingRestoreRoomToken = consumeRestoreRoomToken();
  window.addEventListener('resize', onWindowResize);
  window.addEventListener('focus', onWindowFocus);
  window.addEventListener('online', onWindowOnline);
  window.addEventListener('offline', onWindowOffline);
  window.addEventListener('beforeunload', disposeGentleChime);
  document.addEventListener('visibilitychange', onDocumentVisibilityChange);
  webUpdatePollTimer = setInterval(() => {
    if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
      checkWebAppUpdate();
    }
  }, WEB_UPDATE_POLL_INTERVAL_MS);
  if (typeof window.jianqiaoDesktop?.onScreenshotCopied === 'function') {
    unsubscribeScreenshotCopied = window.jianqiaoDesktop.onScreenshotCopied(() => {
      if (auth.value.authenticated && activeRoomToken.value) {
        workspaceRef.value?.focusInput?.();
        showToast('截图已复制到剪贴板，按 Ctrl+V 粘贴发送');
      } else {
        showToast('截图已复制到剪贴板');
      }
    });
  }
  if (typeof window.jianqiaoDesktop?.onScreenshotFailed === 'function') {
    unsubscribeScreenshotFailed = window.jianqiaoDesktop.onScreenshotFailed((payload) => {
      const msg = String(payload?.message || '').trim() || '截图复制到剪贴板失败，请重试';
      showToast(msg);
    });
  }
  if (typeof window.jianqiaoDesktop?.getUpdateState === 'function') {
    window.jianqiaoDesktop
      .getUpdateState()
      .then((res) => {
        if (res && res.ok && res.state) {
          desktopUpdateState.value = res.state;
        }
      })
      .catch(() => {});
  }
  if (typeof window.jianqiaoDesktop?.onUpdateStatus === 'function') {
    unsubscribeUpdateStatus = window.jianqiaoDesktop.onUpdateStatus((nextState) => {
      if (nextState && typeof nextState === 'object') {
        desktopUpdateState.value = nextState;
      }
    });
  }
  refreshUploadCapabilities();
  bootstrapSession();
});

onBeforeUnmount(() => {
  isUnmounted = true;
  syncChatShellViewportLock(false);
  isResizingSidebar.value = false;
  cleanupSidebarResizeListeners();
  window.removeEventListener('resize', onWindowResize);
  window.removeEventListener('focus', onWindowFocus);
  window.removeEventListener('online', onWindowOnline);
  window.removeEventListener('offline', onWindowOffline);
  window.removeEventListener('beforeunload', disposeGentleChime);
  document.removeEventListener('visibilitychange', onDocumentVisibilityChange);
  disposeGentleChime();
  if (webUpdatePollTimer) {
    clearInterval(webUpdatePollTimer);
    webUpdatePollTimer = null;
  }
  if (typeof unsubscribeScreenshotCopied === 'function') {
    unsubscribeScreenshotCopied();
    unsubscribeScreenshotCopied = null;
  }
  if (typeof unsubscribeScreenshotFailed === 'function') {
    unsubscribeScreenshotFailed();
    unsubscribeScreenshotFailed = null;
  }
  if (typeof unsubscribeUpdateStatus === 'function') {
    unsubscribeUpdateStatus();
    unsubscribeUpdateStatus = null;
  }
  try {
    darkMediaQuery?.removeEventListener?.('change', onSystemThemeChange);
  } catch {}
  sseManager.stop();
  cleanupAllPendingUploads();
  clearPresenceRefreshTimer();
  if (toastTimer) clearTimeout(toastTimer);
});
</script>

<template>
  <div v-if="bootstrapping" class="boot-screen">
    <div class="boot-spinner" />
    <span>正在加载舰桥…</span>
  </div>

  <LoginScreen
    v-else-if="!auth.authenticated && !guestMode"
    :route-room-token="routeRoomToken"
    :prompt-message="loginFallbackMessage"
    @authenticated="handleAuthenticated"
  />

  <div
    v-else
    id="chatApp"
    class="chat-app chat-shell"
    :class="{
      'is-single-room-desktop': isSingleRoomDesktop,
      'is-resizing-sidebar': isResizingSidebar,
      'is-guest-readonly': guestMode
    }"
    :style="chatAppStyle"
    :data-view="navState.view"
    :data-settings-source="navState.settingsSource"
  >
    <!-- Page 1 (Mobile Home) / Left Column (Desktop): WeChat Session List -->
    <RoomSidebar
      v-if="!guestMode"
      :auth="auth"
      :rooms="rooms"
      :pinned-order="pinnedOrder"
      :active-room-token="activeRoomToken"
      :self-mention-names="selfMentionNames"
      :settings-active="navState.view === 'settings'"
      @select-room="(r) => openRoom(r.token)"
      @toggle-pin="handleTogglePin"
      @remove-room="handleRemoveRoom"
      @open-join-modal="joinModalOpen = true"
      @open-settings="handleOpenSettings('desktop')"
    >
      <template #mobile-top-banner>
        <div
          v-if="!isDesktop && navState.view === 'list' && offlineMode"
          id="offlineMobileBanner"
          class="offline-mode-banner"
          role="status"
          aria-live="polite"
        >
          <span class="offline-mode-text">{{ OFFLINE_BANNER_TEXT }}</span>
          <button
            type="button"
            class="offline-reconnect-btn"
            :disabled="reconnectingOffline"
            @click="handleReconnectOnline({ manual: true })"
          >
            {{ reconnectingOffline ? '重连中…' : '立即重连' }}
          </button>
        </div>
        <div
          v-if="!isDesktop && navState.view === 'list' && showWebUpdateBanner"
          id="webUpdateMobileBanner"
          class="web-update-banner"
          role="status"
          aria-live="polite"
        >
          <span class="web-update-text">发现界面新版本，点击即可升级</span>
          <div class="web-update-actions">
            <button
              type="button"
              class="web-update-cta"
              @click="handleManualWebUpdateReload"
            >
              立即刷新
            </button>
            <button
              type="button"
              class="web-update-dismiss"
              @click="handleDismissWebUpdateBanner"
            >
              稍后
            </button>
          </div>
        </div>
        <div
          v-if="!isDesktop && navState.view === 'list' && showClientInstallGuide"
          id="clientInstallGuideMobileBanner"
          class="install-guide-banner"
          role="region"
          aria-label="客户端安装推荐"
        >
          <div class="install-guide-main">
            <span class="install-guide-badge">{{ clientInstallGuide.badge }}</span>
            <span class="install-guide-text">{{ clientInstallGuide.text }}</span>
          </div>
          <div class="install-guide-actions">
            <a
              :href="clientInstallGuide.downloadUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="install-guide-cta"
            >
              {{ clientInstallGuide.ctaLabel }}
            </a>
            <button
              type="button"
              class="install-guide-dismiss"
              @click="handleDismissInstallGuide"
            >
              暂不需要
            </button>
          </div>
        </div>
      </template>
    </RoomSidebar>

    <!-- Desktop draggable divider between session list and workspace/settings -->
    <div
      v-if="!guestMode && desktopSidebarVisible"
      id="sidebarResizeHandle"
      class="sidebar-resize-handle"
      :class="{ 'is-dragging': isResizingSidebar }"
      role="separator"
      aria-orientation="vertical"
      aria-label="拖动调节会话列表宽度（双击恢复默认宽度）"
      :aria-valuemin="SIDEBAR_MIN_WIDTH"
      :aria-valuemax="sidebarMaxWidth"
      :aria-valuenow="sidebarWidth"
      title="拖动调节宽度，双击恢复默认"
      tabindex="0"
      @pointerdown="handleSidebarResizeStart"
      @dblclick="handleSidebarResizeReset"
      @keydown="handleSidebarResizeKeydown"
    />

    <!-- Page 2 (Mobile Detail) / Right Column (Desktop): Minimal Chat Detail -->
    <ChatWorkspace
      ref="workspaceRef"
      :auth="auth"
      :room="activeRoomSummary"
      :messages="displayMessages"
      :has-more="hasMore"
      :initial-loading="initialLoading"
      :loading-more="loadingMore"
      :sending="sending"
      :offline-mode="offlineMode"
      :guest-mode="guestMode"
      :self-mention-names="selfMentionNames"
      :other-rooms-unread="unreadSummary.otherRooms"
      :sse-status="sseStatus"
      :room-members="activeRoomMembersList"
      :room-assistant="activeRoomAssistant"
      @back="handleBackToList"
      @load-more="handleLoadMore"
      @send-text="handleSendText"
      @upload-file="handleUploadFile"
      @cancel-upload="handleCancelUpload"
      @retry-upload="handleRetryUpload"
      @remove-upload="handleRemoveUpload"
      @open-settings="handleOpenSettings(isDesktop ? 'desktop' : 'chat')"
      @open-room-info="handleOpenRoomInfo"
      @open-read-receipt="handleOpenReadReceipt"
      @delete-message="handleDeleteMessage"
      @require-login="openGuestLoginModal"
      @notify="showToast"
    >
      <template #top-banner>
        <div
          v-if="guestMode"
          id="guestReadonlyBanner"
          class="guest-readonly-banner"
          role="status"
          aria-live="polite"
        >
          <span class="guest-readonly-banner-text">{{ GUEST_BANNER_TEXT }}</span>
          <button
            id="guestBannerLoginBtn"
            type="button"
            class="guest-readonly-login-btn"
            @click="openGuestLoginModal('manual')"
          >
            立即登录
          </button>
        </div>
        <div
          v-if="!guestMode && (isDesktop || navState.view === 'chat') && offlineMode"
          id="offlineBanner"
          class="offline-mode-banner"
          role="status"
          aria-live="polite"
        >
          <span class="offline-mode-text">{{ OFFLINE_BANNER_TEXT }}</span>
          <button
            id="offlineReconnectBtn"
            type="button"
            class="offline-reconnect-btn"
            :disabled="reconnectingOffline"
            @click="handleReconnectOnline({ manual: true })"
          >
            {{ reconnectingOffline ? '重连中…' : '立即重连' }}
          </button>
        </div>
        <div
          v-if="(isDesktop || navState.view === 'chat') && showWebUpdateBanner"
          id="webUpdateBanner"
          class="web-update-banner"
          role="status"
          aria-live="polite"
        >
          <span class="web-update-text">发现界面新版本，点击即可升级</span>
          <div class="web-update-actions">
            <button
              id="webUpdateReloadBtn"
              type="button"
              class="web-update-cta"
              @click="handleManualWebUpdateReload"
            >
              立即刷新
            </button>
            <button
              id="webUpdateDismissBtn"
              type="button"
              class="web-update-dismiss"
              @click="handleDismissWebUpdateBanner"
            >
              稍后
            </button>
          </div>
        </div>
        <div
          v-if="(isDesktop || navState.view === 'chat') && showClientInstallGuide"
          id="clientInstallGuideBanner"
          class="install-guide-banner"
          role="region"
          aria-label="客户端安装推荐"
        >
          <div class="install-guide-main">
            <span class="install-guide-badge">{{ clientInstallGuide.badge }}</span>
            <span class="install-guide-text">{{ clientInstallGuide.text }}</span>
          </div>
          <div class="install-guide-actions">
            <a
              id="clientInstallGuideCta"
              :href="clientInstallGuide.downloadUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="install-guide-cta"
            >
              {{ clientInstallGuide.ctaLabel }}
            </a>
            <button
              id="clientInstallGuideDismissBtn"
              type="button"
              class="install-guide-dismiss"
              @click="handleDismissInstallGuide"
            >
              暂不需要
            </button>
          </div>
        </div>
      </template>
    </ChatWorkspace>

    <!-- Page 3: Independent WeChat-style Settings Page -->
    <SettingsView
      v-if="!guestMode"
      :auth="auth"
      :show-back-button="settingsShowBack"
      :as-staff="asStaff"
      :sound-enabled="soundEnabled"
      :theme-preference="themePreference"
      :notification-permission="notificationPermission"
      :desktop-update-state="desktopUpdateState"
      @back="handleBackFromSettings"
      @edit-nickname="editNicknameModalOpen = true"
      @toggle-staff="(v) => (asStaff = Boolean(v))"
      @request-notification="requestNotificationPermission"
      @toggle-sound="handleToggleSound"
      @select-theme="(pref) => applyThemePreference(pref, true)"
      @check-update="handleCheckUpdate"
      @open-ios-guide="iosGuideOpen = true"
      @logout="handleLogout"
    />

    <!-- Mobile Bottom Tab Bar (visible on Home List & Tab-entered Settings) -->
    <nav v-if="!guestMode" id="mobileTabbar" class="mobile-tabbar" aria-label="主导航">
      <button
        id="tabMessagesBtn"
        type="button"
        class="tabbar-item"
        :class="{ active: navState.view === 'list' }"
        aria-label="消息"
        @click="handleBackToList"
      >
        <span class="tabbar-icon-wrap">
          <svg
            viewBox="0 0 24 24"
            width="22"
            height="22"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path
              d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z"
            />
          </svg>
          <span v-if="unreadSummary.total > 0" id="tabMessagesBadge" class="tabbar-badge">
            {{ formatUnreadBadge(unreadSummary.total) }}
          </span>
        </span>
        <span class="tabbar-label">消息</span>
      </button>

      <button
        id="tabSettingsBtn"
        type="button"
        class="tabbar-item"
        :class="{ active: navState.view === 'settings' }"
        aria-label="配置"
        @click="handleOpenSettings('tab')"
      >
        <span class="tabbar-icon-wrap">
          <svg
            viewBox="0 0 24 24"
            width="22"
            height="22"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <circle cx="12" cy="12" r="3" />
            <path
              d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.85 1 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"
            />
          </svg>
        </span>
        <span class="tabbar-label">配置</span>
      </button>
    </nav>

    <NicknameModal
      v-if="!guestMode && (showMandatoryNicknameModal || editNicknameModalOpen)"
      :initial-nickname="auth.nickname"
      :dismissible="!showMandatoryNicknameModal"
      @close="editNicknameModalOpen = false"
      @saved="handleNicknameSaved"
    />

    <JoinRoomModal
      v-if="!guestMode && joinModalOpen"
      @close="joinModalOpen = false"
      @join="handleJoinRoom"
    />

    <IosGuideModal v-if="!guestMode && iosGuideOpen" @close="iosGuideOpen = false" />

    <RoomMembersDrawer
      v-if="!guestMode"
      :open="membersDrawerOpen"
      :room-name="activeRoomDisplayName"
      :room-token="activeRoomToken"
      :is-admin="auth.isAdmin"
      :loading="membersLoading"
      :error="membersError"
      :members-data="roomMembersData"
      @close="membersDrawerOpen = false"
      @refresh="loadRoomMembers(activeRoomToken, { silent: false })"
      @open-settings="handleOpenSettingsFromDrawer"
      @copy-room-url="handleCopyRoomUrl"
    />

    <ReadReceiptModal
      v-if="!guestMode && auth.isAdmin"
      :open="Boolean(readReceiptModalMessage)"
      :message="readReceiptModalMessage"
      :members="activeRoomMembersList"
      :assistant="activeRoomAssistant"
      @close="readReceiptModalMessage = null"
    />

    <LoginScreen
      v-if="guestMode && guestLoginModalOpen"
      :modal="true"
      :route-room-token="guestRoomToken || routeRoomToken"
      :prompt-message="guestLoginPrompt"
      @close="guestLoginModalOpen = false"
      @authenticated="handleAuthenticated"
    />
  </div>

  <div
    v-if="showDesktopUpdateBanner"
    id="desktopUpdateBanner"
    class="desktop-update-banner"
    :class="`is-${desktopUpdateState?.status || 'idle'}`"
    role="status"
    aria-live="polite"
  >
    <div class="desktop-update-banner-row">
      <template v-if="desktopUpdateState?.status === 'downloading'">
        <span class="desktop-update-banner-text">
          正在后台下载舰桥新版本 v{{ desktopUpdateState.version }}（{{ Math.round(desktopUpdateState.percent || 0) }}%）…
        </span>
      </template>

      <template v-else-if="desktopUpdateState?.status === 'downloaded'">
        <span class="desktop-update-banner-text">
          舰桥新版本 v{{ desktopUpdateState.version }} 已下载就绪
        </span>
        <div class="desktop-update-banner-actions">
          <button
            id="desktopInstallUpdateBtn"
            type="button"
            class="desktop-update-btn primary"
            @click="handleInstallDesktopUpdate"
          >
            立即重启更新
          </button>
          <button
            id="desktopDismissUpdateBtn"
            type="button"
            class="desktop-update-btn"
            @click="handleDismissUpdateBanner"
          >
            稍后
          </button>
        </div>
      </template>

      <template v-else-if="desktopUpdateState?.status === 'error'">
        <span class="desktop-update-banner-text">
          自动更新失败：{{ desktopUpdateState.error || '请稍后重试' }}
        </span>
        <div class="desktop-update-banner-actions">
          <button
            type="button"
            class="desktop-update-btn"
            @click="handleDismissUpdateBanner"
          >
            关闭
          </button>
        </div>
      </template>
    </div>

    <div v-if="desktopUpdateState?.status === 'downloading'" class="desktop-update-progress-track">
      <div
        class="desktop-update-progress-fill"
        :style="{ width: `${Math.max(4, Math.min(100, Math.round(desktopUpdateState.percent || 0)))}%` }"
      />
    </div>
  </div>

  <div v-if="toastText" id="toast" class="toast">{{ toastText }}</div>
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
</style>
