<script setup>
import { computed, ref } from 'vue';
import { resolveRoomAvatar } from '../utils/avatar.js';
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
  themeMode: { type: String, default: 'light' },
  sseStatus: { type: String, default: 'connected' }
});

const emit = defineEmits(['select-room', 'toggle-pin', 'remove-room', 'refresh', 'toggle-theme', 'logout']);

const activeTab = ref(TAB_ALL);
const searchQuery = ref('');

const summary = computed(() => summarizeRoomTabs(props.rooms, props.pinnedTokens));
const visibleRooms = computed(() =>
  filterAndSortRooms(props.rooms, props.pinnedTokens, activeTab.value, searchQuery.value)
);

const identityLabel = computed(() => {
  if (props.auth.isAdmin) {
    return props.auth.staffName ? `客服 · ${props.auth.staffName}` : '客服管理员';
  }
  return props.auth.nickname || props.auth.phoneMasked || '客户';
});
</script>

<template>
  <aside class="sidebar">
    <div class="sidebar-header">
      <div class="sidebar-brand">
        <img src="/icon.svg" alt="舰桥" class="brand-logo" />
        <div class="brand-meta">
          <div class="brand-title-row">
            <span class="brand-name">舰桥</span>
            <span
              class="conn-dot"
              :class="{ 'is-warn': sseStatus !== 'connected' }"
              :title="sseStatus === 'connected' ? '实时连接正常' : '连接重连中…'"
            />
          </div>
          <span class="brand-identity">{{ identityLabel }}</span>
        </div>
      </div>

      <div class="sidebar-actions">
        <button type="button" class="icon-btn" title="刷新会话列表" @click="emit('refresh')">↻</button>
        <button
          type="button"
          class="icon-btn"
          :title="themeMode === 'dark' ? '切换浅色主题' : '切换深色主题'"
          @click="emit('toggle-theme')"
        >
          {{ themeMode === 'dark' ? '☀' : '☾' }}
        </button>
        <button type="button" class="icon-btn" title="退出登录" @click="emit('logout')">退出</button>
      </div>
    </div>

    <div class="sidebar-search">
      <input
        v-model="searchQuery"
        type="search"
        class="search-input"
        placeholder="搜索会话名称或消息…"
      />
    </div>

    <div class="tab-track-wrap">
      <div class="tab-track">
        <button
          type="button"
          class="tab-pill"
          :class="{ active: activeTab === TAB_ALL }"
          @click="activeTab = TAB_ALL"
        >
          <span>全部({{ summary.allCount }})</span>
        </button>
        <button
          type="button"
          class="tab-pill"
          :class="{ active: activeTab === TAB_FREQUENT }"
          @click="activeTab = TAB_FREQUENT"
        >
          <span>常用({{ summary.frequentCount }})</span>
          <span v-if="summary.frequentUnread > 0" class="tab-badge">
            {{ formatUnreadBadge(summary.frequentUnread) }}
          </span>
        </button>
        <button
          type="button"
          class="tab-pill"
          :class="{ active: activeTab === TAB_INFREQUENT }"
          @click="activeTab = TAB_INFREQUENT"
        >
          <span>不常用({{ summary.infrequentCount }})</span>
          <span v-if="summary.infrequentUnread > 0" class="tab-badge">
            {{ formatUnreadBadge(summary.infrequentUnread) }}
          </span>
        </button>
      </div>
    </div>

    <div class="room-list">
      <div v-if="visibleRooms.length === 0" class="room-empty">
        {{ searchQuery.trim() ? '未找到匹配的会话' : '当前分组暂无会话' }}
      </div>

      <div
        v-for="room in visibleRooms"
        :key="room.token"
        class="room-item"
        :class="{
          active: room.token === activeRoomToken,
          pinned: pinnedTokens.has(room.token)
        }"
        @click="emit('select-room', room)"
      >
        <div class="room-avatar-wrap">
          <div class="room-avatar" :style="{ background: resolveRoomAvatar(room).color }">
            {{ resolveRoomAvatar(room).label }}
          </div>
          <span v-if="Number(room.unread_count || 0) > 0" class="room-unread-badge">
            {{ formatUnreadBadge(room.unread_count) }}
          </span>
        </div>

        <div class="room-body">
          <div class="room-top">
            <span class="room-title">{{ getRoomDisplayName(room) }}</span>
            <span v-if="hasRoomPreview(room)" class="room-time">
              {{ formatRoomTime(room.last_message_at || room.updated_at) }}
            </span>
          </div>
          <div class="room-bottom">
            <div class="room-preview">
              <span v-if="hasUnreadSelfMention(room, selfMentionNames)" class="mention-alert">[有人@我] </span>
              <span>{{ formatRoomPreview(room) }}</span>
            </div>
            <div class="room-item-ops" @click.stop>
              <button
                type="button"
                class="mini-op-btn"
                :title="pinnedTokens.has(room.token) ? '取消置顶' : '置顶会话'"
                @click="emit('toggle-pin', room.token)"
              >
                {{ pinnedTokens.has(room.token) ? '★' : '☆' }}
              </button>
              <button
                v-if="!auth.isAdmin"
                type="button"
                class="mini-op-btn mini-op-danger"
                title="移出列表"
                @click="emit('remove-room', room)"
              >
                ✕
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  </aside>
</template>

<style scoped>
.sidebar {
  width: 308px;
  flex-shrink: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-sidebar);
  border-right: 1px solid var(--border);
}

@media (max-width: 767px) {
  .sidebar {
    width: 100%;
    border-right: none;
  }
}

.sidebar-header {
  height: 56px;
  padding: 0 12px;
  background: var(--bg-header);
  border-bottom: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.sidebar-brand {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.brand-logo {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  flex-shrink: 0;
}

.brand-meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.brand-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.brand-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--text);
}

.conn-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--accent);
}

.conn-dot.is-warn {
  background: #f59e0b;
}

.brand-identity {
  font-size: 11.5px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.icon-btn {
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text-secondary);
  border-radius: 8px;
  height: 30px;
  padding: 0 8px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.icon-btn:hover {
  background: var(--surface-hover);
  color: var(--text);
}

.sidebar-search {
  padding: 10px 12px 6px;
  background: var(--bg-secondary);
}

.search-input {
  width: 100%;
  height: 34px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text);
  font-size: 13px;
  outline: none;
}

.search-input:focus {
  border-color: var(--accent);
}

.tab-track-wrap {
  padding: 6px 12px 10px;
  background: var(--bg-secondary);
  border-bottom: 1px solid var(--border);
}

.tab-track {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 3px;
  padding: 3px;
  border-radius: 10px;
  background: var(--surface-subtle);
}

.tab-pill {
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 12px;
  font-weight: 600;
  height: 30px;
  border-radius: 8px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

.tab-pill.active {
  background: var(--surface);
  color: var(--text);
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.08);
}

.tab-badge {
  font-size: 10px;
  font-weight: 700;
  color: #ffffff;
  background: var(--danger);
  border-radius: 999px;
  padding: 0 5px;
  line-height: 15px;
}

.room-list {
  flex: 1;
  overflow-y: auto;
}

.room-empty {
  padding: 36px 16px;
  text-align: center;
  font-size: 13px;
  color: var(--text-muted);
}

.room-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 11px 12px;
  cursor: pointer;
  border-bottom: 1px solid var(--border);
  transition: background 0.12s ease;
}

.room-item:hover {
  background: var(--surface-hover);
}

.room-item.active {
  background: var(--surface-active);
}

.room-avatar-wrap {
  position: relative;
  width: 44px;
  height: 44px;
  flex-shrink: 0;
}

.room-avatar {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  color: #ffffff;
  font-size: 14px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.room-unread-badge {
  position: absolute;
  top: -5px;
  right: -6px;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--danger);
  color: #ffffff;
  font-size: 10px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.room-body {
  flex: 1;
  min-width: 0;
}

.room-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.room-title {
  font-size: 14.5px;
  font-weight: 700;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.room-time {
  font-size: 11.5px;
  color: var(--text-muted);
  flex-shrink: 0;
}

.room-bottom {
  margin-top: 4px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.room-preview {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mention-alert {
  color: var(--danger);
  font-weight: 700;
}

.room-item-ops {
  display: flex;
  align-items: center;
  gap: 2px;
  opacity: 0.35;
  transition: opacity 0.12s ease;
}

.room-item:hover .room-item-ops,
.room-item.pinned .room-item-ops {
  opacity: 1;
}

.mini-op-btn {
  border: none;
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font-size: 12px;
  padding: 2px 4px;
  border-radius: 4px;
}

.mini-op-btn:hover {
  background: var(--surface-subtle);
  color: var(--text);
}

.mini-op-danger:hover {
  color: var(--danger);
}
</style>
