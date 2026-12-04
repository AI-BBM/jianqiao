<script setup>
import { computed, nextTick, ref } from 'vue';
import { resolveRoomAvatar, resolveSenderAvatar } from '../utils/avatar.js';
import {
  filterAndSortRooms,
  formatRoomPreview,
  formatRoomTime,
  formatUnreadBadge,
  getRoomDisplayName,
  hasRoomPreview,
  hasUnreadSelfMention,
  summarizeRoomTabs,
  TAB_ALL,
  TAB_FREQUENT,
  TAB_INFREQUENT
} from '../utils/rooms.js';

const props = defineProps({
  auth: { type: Object, required: true },
  rooms: { type: Array, default: () => [] },
  pinnedTokens: { type: Object, required: true },
  activeRoomToken: { type: String, default: '' },
  selfMentionNames: { type: Array, default: () => [] },
  settingsActive: { type: Boolean, default: false }
});

const emit = defineEmits(['select-room', 'toggle-pin', 'remove-room', 'open-join-modal', 'open-settings']);

const activeTab = ref(TAB_ALL);
const searchQuery = ref('');
const mobileSearchOpen = ref(false);
const searchInputRef = ref(null);

const summary = computed(() => summarizeRoomTabs(props.rooms, props.pinnedTokens));
const visibleRooms = computed(() =>
  filterAndSortRooms(props.rooms, props.pinnedTokens, activeTab.value, searchQuery.value)
);

const footName = computed(() => {
  if (props.auth.isAdmin) {
    return props.auth.staffName || '管理员';
  }
  return props.auth.nickname || props.auth.phoneMasked || '配置';
});

const footAvatar = computed(() =>
  resolveSenderAvatar(footName.value, props.auth.isAdmin ? 'staff' : 'customer', true)
);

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
      class="sidebar-search-wrap has-tabs"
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

      <div id="sidebarTabs" class="sidebar-tabs" role="tablist" aria-label="会话分类">
        <button
          id="tabAllBtn"
          type="button"
          class="sidebar-tab"
          data-tab="all"
          role="tab"
          :class="{ active: activeTab === TAB_ALL }"
          :aria-selected="activeTab === TAB_ALL"
          @click="activeTab = TAB_ALL"
        >
          <span id="tabAllLabel" class="sidebar-tab-label">全部</span>
          <span v-if="summary.allUnread > 0" id="tabAllBadge" class="sidebar-tab-badge">
            {{ formatUnreadBadge(summary.allUnread) }}
          </span>
        </button>
        <button
          id="tabFrequentBtn"
          type="button"
          class="sidebar-tab"
          data-tab="frequent"
          role="tab"
          :class="{ active: activeTab === TAB_FREQUENT }"
          :aria-selected="activeTab === TAB_FREQUENT"
          @click="activeTab = TAB_FREQUENT"
        >
          <span id="tabFrequentLabel" class="sidebar-tab-label">常用</span>
          <span v-if="summary.frequentUnread > 0" id="tabFrequentBadge" class="sidebar-tab-badge">
            {{ formatUnreadBadge(summary.frequentUnread) }}
          </span>
        </button>
        <button
          id="tabInfrequentBtn"
          type="button"
          class="sidebar-tab"
          data-tab="infrequent"
          role="tab"
          :class="{ active: activeTab === TAB_INFREQUENT }"
          :aria-selected="activeTab === TAB_INFREQUENT"
          @click="activeTab = TAB_INFREQUENT"
        >
          <span id="tabInfrequentLabel" class="sidebar-tab-label">不常用</span>
          <span v-if="summary.infrequentUnread > 0" id="tabInfrequentBadge" class="sidebar-tab-badge">
            {{ formatUnreadBadge(summary.infrequentUnread) }}
          </span>
        </button>
      </div>
    </div>

    <div id="sidebarList" class="sidebar-list">
      <div v-if="visibleRooms.length === 0" class="sidebar-empty">
        {{ searchQuery.trim() ? '未找到匹配的会话' : '当前分组暂无会话' }}
      </div>

      <div
        v-for="room in visibleRooms"
        :key="room.token"
        class="sidebar-item"
        :class="{
          active: room.token === activeRoomToken && !settingsActive,
          'has-unread': Number(room.unread_count || 0) > 0,
          'is-pinned': pinnedTokens.has(room.token)
        }"
        @click="emit('select-room', room)"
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
            <span class="sidebar-item-name">{{ getRoomDisplayName(room) }}</span>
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
            :title="pinnedTokens.has(room.token) ? '取消置顶' : '置顶会话'"
            @click="emit('toggle-pin', room.token)"
          >
            {{ pinnedTokens.has(room.token) ? '★' : '☆' }}
          </button>
          <button
            v-if="!auth.isAdmin"
            type="button"
            class="sidebar-item-remove"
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
  </aside>
</template>
