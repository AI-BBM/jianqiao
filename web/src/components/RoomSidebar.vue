<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { resolveRoomAvatar, resolveSenderAvatar } from '../utils/avatar.js';
import {
  filterAndSortRooms,
  formatRoomPreview,
  formatRoomTime,
  formatUnreadBadge,
  getRoomDisplayName,
  hasRoomPreview,
  hasUnreadSelfMention,
  isRoomPinned
} from '../utils/rooms.js';

const props = defineProps({
  auth: { type: Object, required: true },
  rooms: { type: Array, default: () => [] },
  pinnedOrder: { type: Array, default: () => [] },
  activeRoomToken: { type: String, default: '' },
  selfMentionNames: { type: Array, default: () => [] },
  settingsActive: { type: Boolean, default: false }
});

const emit = defineEmits(['select-room', 'toggle-pin', 'remove-room', 'open-join-modal', 'open-settings']);

const searchQuery = ref('');
const mobileSearchOpen = ref(false);
const searchInputRef = ref(null);

// Desktop right-click context menu state
const contextMenu = ref(null); // { room, x, y }
// Mobile long-press bottom action sheet state
const actionSheetRoom = ref(null);

let longPressTimer = null;
let touchStartX = 0;
let touchStartY = 0;
let suppressNextClick = false;
const LONG_PRESS_MS = 450;
const LONG_PRESS_MOVE_PX = 10;

const visibleRooms = computed(() =>
  filterAndSortRooms(props.rooms, props.pinnedOrder, searchQuery.value)
);

const footName = computed(() => {
  if (props.auth.isAdmin) {
    return props.auth.staffName || '管理员';
  }
  return props.auth.nickname || props.auth.phoneMasked || props.auth.emailMasked || '配置';
});

const footAvatar = computed(() =>
  resolveSenderAvatar(footName.value, props.auth.isAdmin ? 'staff' : 'customer', true)
);

function pinned(token) {
  return isRoomPinned(props.pinnedOrder, token);
}

function toggleMobileSearch() {
  mobileSearchOpen.value = !mobileSearchOpen.value;
  if (mobileSearchOpen.value) {
    nextTick(() => searchInputRef.value?.focus());
  } else {
    searchQuery.value = '';
  }
}

function cancelMobileSearch() {
  mobileSearchOpen.value = false;
  searchQuery.value = '';
}

function closeMenus() {
  contextMenu.value = null;
  actionSheetRoom.value = null;
}

function openContextMenu(ev, room) {
  const menuW = 168;
  const menuH = props.auth.isAdmin ? 52 : 96;
  const vw = typeof window !== 'undefined' ? window.innerWidth : 1200;
  const vh = typeof window !== 'undefined' ? window.innerHeight : 800;
  const x = Math.max(8, Math.min(ev.clientX, vw - menuW - 8));
  const y = Math.max(8, Math.min(ev.clientY, vh - menuH - 8));
  actionSheetRoom.value = null;
  contextMenu.value = { room, x, y };
}

function clearLongPressTimer() {
  if (longPressTimer) {
    clearTimeout(longPressTimer);
    longPressTimer = null;
  }
}

function handleTouchStart(ev, room) {
  if (!ev.touches || ev.touches.length !== 1) return;
  clearLongPressTimer();
  const touch = ev.touches[0];
  touchStartX = touch.clientX;
  touchStartY = touch.clientY;
  suppressNextClick = false;
  longPressTimer = setTimeout(() => {
    longPressTimer = null;
    suppressNextClick = true;
    contextMenu.value = null;
    actionSheetRoom.value = room;
  }, LONG_PRESS_MS);
}

function handleTouchMove(ev) {
  if (!longPressTimer || !ev.touches || ev.touches.length !== 1) return;
  const touch = ev.touches[0];
  if (
    Math.abs(touch.clientX - touchStartX) > LONG_PRESS_MOVE_PX ||
    Math.abs(touch.clientY - touchStartY) > LONG_PRESS_MOVE_PX
  ) {
    clearLongPressTimer();
  }
}

function handleTouchEnd() {
  clearLongPressTimer();
}

function handleRoomClick(room) {
  if (suppressNextClick) {
    suppressNextClick = false;
    return;
  }
  closeMenus();
  emit('select-room', room);
}

function triggerPinFromMenu(room) {
  if (!room) return;
  closeMenus();
  emit('toggle-pin', room.token);
}

function triggerRemoveFromMenu(room) {
  if (!room) return;
  closeMenus();
  emit('remove-room', room);
}

function onGlobalPointerDown(ev) {
  if (contextMenu.value && !ev.target?.closest?.('.room-context-menu')) {
    contextMenu.value = null;
  }
}

function onGlobalKeyDown(ev) {
  if (ev.key === 'Escape') {
    closeMenus();
  }
}

onMounted(() => {
  window.addEventListener('pointerdown', onGlobalPointerDown);
  window.addEventListener('keydown', onGlobalKeyDown);
});

onBeforeUnmount(() => {
  clearLongPressTimer();
  window.removeEventListener('pointerdown', onGlobalPointerDown);
  window.removeEventListener('keydown', onGlobalKeyDown);
});
</script>

<template>
  <aside id="chatSidebar" class="chat-sidebar" aria-label="会话列表">
    <header class="sidebar-header">
      <div class="sidebar-header-spacer" aria-hidden="true" />
      <div class="sidebar-brand">
        <span id="homeTitle" class="sidebar-brand-title">舰桥</span>
      </div>
      <div class="sidebar-header-actions">
        <button
          id="toggleSearchBtn"
          type="button"
          class="chrome-icon-btn"
          aria-label="搜索会话"
          title="搜索会话"
          @click="toggleMobileSearch"
        >
          <svg
            viewBox="0 0 24 24"
            width="20"
            height="20"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <circle cx="11" cy="11" r="7" />
            <line x1="20" y1="20" x2="16.65" y2="16.65" />
          </svg>
        </button>
        <button
          id="joinRoomBtn"
          type="button"
          class="chrome-icon-btn"
          aria-label="加入会话"
          title="加入其他聊天室"
          @click="emit('open-join-modal')"
        >
          <svg
            viewBox="0 0 24 24"
            width="20"
            height="20"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <circle cx="12" cy="12" r="9" />
            <line x1="12" y1="8" x2="12" y2="16" />
            <line x1="8" y1="12" x2="16" y2="12" />
          </svg>
        </button>
      </div>
    </header>

    <div
      id="sidebarSearchWrap"
      class="sidebar-search-wrap"
      :class="{ 'search-open': mobileSearchOpen }"
    >
      <div class="sidebar-search-row">
        <input
          id="sidebarSearch"
          ref="searchInputRef"
          v-model="searchQuery"
          type="search"
          class="sidebar-search"
          placeholder="搜索会话或消息..."
        />
        <button
          id="cancelSearchBtn"
          type="button"
          class="search-cancel-btn mobile-only"
          @click="cancelMobileSearch"
        >
          取消
        </button>
      </div>
    </div>

    <slot name="mobile-top-banner" />

    <div id="sidebarList" class="sidebar-list" @scroll="contextMenu = null">
      <div v-if="visibleRooms.length === 0" class="sidebar-empty">
        {{ searchQuery.trim() ? '未找到匹配的会话' : '暂无会话' }}
      </div>

      <div
        v-for="room in visibleRooms"
        :key="room.token"
        class="sidebar-item"
        :class="{
          active: room.token === activeRoomToken && !settingsActive,
          'has-unread': Number(room.unread_count || 0) > 0,
          'is-pinned': pinned(room.token)
        }"
        @click="handleRoomClick(room)"
        @contextmenu.prevent="openContextMenu($event, room)"
        @touchstart.passive="handleTouchStart($event, room)"
        @touchmove.passive="handleTouchMove"
        @touchend="handleTouchEnd"
        @touchcancel="handleTouchEnd"
      >
        <div class="sidebar-avatar-wrap">
          <div class="sidebar-avatar" :style="{ background: resolveRoomAvatar(room).color }">
            {{ resolveRoomAvatar(room).label }}
          </div>
          <span v-if="Number(room.unread_count || 0) > 0" class="sidebar-unread">
            {{ formatUnreadBadge(room.unread_count) }}
          </span>
        </div>

        <div class="sidebar-item-body">
          <div class="sidebar-item-top">
            <span class="sidebar-item-name-wrap">
              <span v-if="pinned(room.token)" class="sidebar-pin-tag" title="已置顶" aria-label="已置顶">
                <svg
                  viewBox="0 0 24 24"
                  width="12"
                  height="12"
                  fill="currentColor"
                  aria-hidden="true"
                >
                  <path d="M16 3l5 5-2 2-1.5-1.5L13 13l1.5 5.5-2 2-3.7-3.7L4 21.6 2.4 20l4.8-4.8-3.7-3.7 2-2L11 11l4.5-4.5L14 5l2-2z" />
                </svg>
              </span>
              <span class="sidebar-item-name">{{ getRoomDisplayName(room) }}</span>
            </span>
            <span v-if="hasRoomPreview(room)" class="sidebar-item-time">
              {{ formatRoomTime(room.last_message_at || room.updated_at) }}
            </span>
          </div>
          <div class="sidebar-item-preview">
            <span v-if="hasUnreadSelfMention(room, selfMentionNames)" class="sidebar-mention-alert">
              [有人@我]
            </span>
            <span>{{ formatRoomPreview(room) }}</span>
          </div>
        </div>

        <div class="sidebar-item-ops" @click.stop>
          <button
            type="button"
            class="sidebar-item-pin"
            :aria-label="pinned(room.token) ? '取消置顶' : '置顶聊天'"
            :title="pinned(room.token) ? '取消置顶' : '置顶聊天'"
            @click="emit('toggle-pin', room.token)"
          >
            <svg
              viewBox="0 0 24 24"
              width="13"
              height="13"
              :fill="pinned(room.token) ? 'currentColor' : 'none'"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M16 3l5 5-2 2-1.5-1.5L13 13l1.5 5.5-2 2-3.7-3.7L4 21.6 2.4 20l4.8-4.8-3.7-3.7 2-2L11 11l4.5-4.5L14 5l2-2z" />
            </svg>
          </button>
          <button
            v-if="!auth.isAdmin"
            type="button"
            class="sidebar-item-remove"
            aria-label="移出列表"
            title="移出列表"
            @click="emit('remove-room', room)"
          >
            ✕
          </button>
        </div>
      </div>
    </div>

    <!-- Desktop Left Footer: clean profile + single Settings entry -->
    <footer id="sidebarDesktopFoot" class="sidebar-desktop-foot">
      <button
        id="desktopSettingsBtn"
        type="button"
        class="desktop-settings-btn"
        :class="{ active: settingsActive }"
        title="打开配置页"
        @click="emit('open-settings')"
      >
        <span
          id="desktopFootAvatar"
          class="desktop-foot-avatar"
          :style="{ background: footAvatar.color }"
        >
          {{ footAvatar.label }}
        </span>
        <span class="desktop-foot-meta">
          <span id="desktopFootName" class="desktop-foot-name">{{ footName }}</span>
          <span id="desktopFootSub" class="desktop-foot-sub">账号、通知、主题与版本</span>
        </span>
        <svg
          class="desktop-foot-gear"
          viewBox="0 0 24 24"
          width="18"
          height="18"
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
      </button>
    </footer>

    <!-- Desktop Right-Click Context Menu -->
    <div
      v-if="contextMenu"
      class="room-context-menu"
      role="menu"
      :style="{ left: `${contextMenu.x}px`, top: `${contextMenu.y}px` }"
    >
      <button
        type="button"
        class="room-context-item"
        role="menuitem"
        @click="triggerPinFromMenu(contextMenu.room)"
      >
        {{ pinned(contextMenu.room.token) ? '取消置顶' : '置顶聊天' }}
      </button>
      <button
        v-if="!auth.isAdmin"
        type="button"
        class="room-context-item is-danger"
        role="menuitem"
        @click="triggerRemoveFromMenu(contextMenu.room)"
      >
        移出会话列表
      </button>
    </div>

    <!-- Mobile Long-Press Bottom Action Sheet -->
    <div
      v-if="actionSheetRoom"
      class="room-sheet-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label="会话操作"
      @click.self="actionSheetRoom = null"
    >
      <div class="room-action-sheet">
        <div class="room-sheet-title">{{ getRoomDisplayName(actionSheetRoom) }}</div>
        <button
          type="button"
          class="room-sheet-btn"
          @click="triggerPinFromMenu(actionSheetRoom)"
        >
          {{ pinned(actionSheetRoom.token) ? '取消置顶' : '置顶聊天' }}
        </button>
        <button
          v-if="!auth.isAdmin"
          type="button"
          class="room-sheet-btn is-danger"
          @click="triggerRemoveFromMenu(actionSheetRoom)"
        >
          移出会话列表
        </button>
        <div class="room-sheet-gap" />
        <button
          type="button"
          class="room-sheet-btn room-sheet-cancel"
          @click="actionSheetRoom = null"
        >
          取消
        </button>
      </div>
    </div>
  </aside>
</template>
