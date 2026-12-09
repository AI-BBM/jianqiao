<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { resolveSenderAvatar } from '../utils/avatar.js';
import {
  formatLastSeen,
  getMemberClientTypeBadges,
  groupAndSortMembers,
  isOfficialMember
} from '../utils/members.js';
import { buildRoomShareUrl, canCopyRoomUrl } from '../utils/rooms.js';

const props = defineProps({
  open: { type: Boolean, default: false },
  roomName: { type: String, default: '舰桥' },
  roomToken: { type: String, default: '' },
  isAdmin: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' },
  membersData: { type: Object, default: null }
});

const emit = defineEmits(['close', 'refresh', 'open-settings', 'copy-room-url']);

const copiedRecently = ref(false);
let copiedTimer = null;

const showCopyRoomUrlCard = computed(() =>
  canCopyRoomUrl({ isAdmin: props.isAdmin, roomToken: props.roomToken })
);
const roomShareUrlPreview = computed(() => {
  if (!showCopyRoomUrlCard.value) return '';
  const origin = typeof window !== 'undefined' ? window.location.origin : '';
  return buildRoomShareUrl(props.roomToken, origin);
});

function handleCopyRoomUrlClick() {
  if (!showCopyRoomUrlCard.value) return;
  emit('copy-room-url');
  copiedRecently.value = true;
  if (copiedTimer) clearTimeout(copiedTimer);
  copiedTimer = setTimeout(() => {
    copiedRecently.value = false;
    copiedTimer = null;
  }, 2000);
}

watch(
  () => [props.open, props.roomToken],
  () => {
    copiedRecently.value = false;
    if (copiedTimer) {
      clearTimeout(copiedTimer);
      copiedTimer = null;
    }
  }
);

const grouped = computed(() => groupAndSortMembers(props.membersData?.members || []));
const onlineMembers = computed(() => grouped.value.onlineMembers);
const offlineMembers = computed(() => grouped.value.offlineMembers);
const assistant = computed(() => props.membersData?.assistant || null);

const totalCount = computed(() => props.membersData?.totalCount ?? 0);
const onlineCount = computed(() => props.membersData?.onlineCount ?? onlineMembers.value.length);
const offlineCount = computed(() => props.membersData?.offlineCount ?? offlineMembers.value.length);
const hasLoadedData = computed(() => Boolean(props.membersData));

function memberAvatar(member) {
  return resolveSenderAvatar(member.name, member.role, member.isSelf);
}

function assistantAvatar(ai) {
  return resolveSenderAvatar(ai?.name || '项目助手', ai?.role || 'ai', false);
}

function formatOfflineMeta(member) {
  const rel = formatLastSeen(member?.lastSeenAt);
  return rel ? `${rel}活跃` : '离线';
}

function memberClientBadges(member) {
  return getMemberClientTypeBadges(member, { isAdmin: props.isAdmin });
}

function handleKeydown(ev) {
  if (props.open && ev.key === 'Escape') {
    ev.preventDefault();
    emit('close');
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleKeydown);
});

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown);
  if (copiedTimer) {
    clearTimeout(copiedTimer);
    copiedTimer = null;
  }
});
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open"
      id="roomMembersBackdrop"
      class="rmd-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label="聊天室信息与成员"
      @click.self="emit('close')"
    >
      <aside id="roomMembersDrawer" class="rmd-panel">
        <header class="rmd-header">
          <div class="rmd-header-title-wrap">
            <h2 class="rmd-title">聊天室信息</h2>
            <span class="rmd-subtitle">{{ roomName }}</span>
          </div>
          <div class="rmd-header-actions">
            <button
              id="refreshMembersBtn"
              type="button"
              class="rmd-icon-btn"
              :disabled="loading"
              aria-label="刷新成员状态"
              title="刷新成员状态"
              @click="emit('refresh')"
            >
              <svg
                class="rmd-refresh-icon"
                :class="{ spinning: loading }"
                viewBox="0 0 24 24"
                width="18"
                height="18"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <polyline points="23 4 23 10 17 10" />
                <polyline points="1 20 1 14 7 14" />
                <path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15" />
              </svg>
            </button>
            <button
              id="closeMembersDrawerBtn"
              type="button"
              class="rmd-icon-btn"
              aria-label="关闭"
              title="关闭"
              @click="emit('close')"
            >
              <svg
                viewBox="0 0 24 24"
                width="18"
                height="18"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <line x1="18" y1="6" x2="6" y2="18" />
                <line x1="6" y1="6" x2="18" y2="18" />
              </svg>
            </button>
          </div>
        </header>

        <div class="rmd-body">
          <!-- 3-column summary stats card -->
          <section class="rmd-stats-card" aria-label="真人成员统计">
            <div class="rmd-stat-item">
              <div id="memberStatTotal" class="rmd-stat-value">{{ hasLoadedData ? totalCount : '—' }}</div>
              <div class="rmd-stat-label">已加入</div>
            </div>
            <div class="rmd-stat-divider" />
            <div class="rmd-stat-item">
              <div id="memberStatOnline" class="rmd-stat-value is-online">
                {{ hasLoadedData ? onlineCount : '—' }}
              </div>
              <div class="rmd-stat-label">在线</div>
            </div>
            <div class="rmd-stat-divider" />
            <div class="rmd-stat-item">
              <div id="memberStatOffline" class="rmd-stat-value is-offline">
                {{ hasLoadedData ? offlineCount : '—' }}
              </div>
              <div class="rmd-stat-label">离线</div>
            </div>
          </section>

          <!-- Admin-only room URL copy card (never rendered for regular users) -->
          <section v-if="showCopyRoomUrlCard" id="adminRoomUrlCard" class="rmd-admin-url-card" aria-label="聊天室直达链接">
            <div class="rmd-admin-url-head">
              <span class="rmd-admin-url-title">聊天室直达链接</span>
              <span class="rmd-badge is-official">仅管理员</span>
            </div>
            <div class="rmd-admin-url-row">
              <span class="rmd-admin-url-text" :title="roomShareUrlPreview">{{ roomShareUrlPreview }}</span>
              <button
                id="copyRoomUrlBtn"
                type="button"
                class="rmd-copy-url-btn"
                :class="{ 'is-copied': copiedRecently }"
                @click="handleCopyRoomUrlClick"
              >
                {{ copiedRecently ? '已复制' : '复制链接' }}
              </button>
            </div>
          </section>

          <div v-if="loading && !hasLoadedData" class="rmd-state-box">
            <span class="rmd-spinner" />
            <span>正在加载成员列表…</span>
          </div>

          <div v-else-if="error && !hasLoadedData" class="rmd-state-box is-error">
            <p class="rmd-error-text">{{ error }}</p>
            <button type="button" class="rmd-retry-btn" @click="emit('refresh')">重新加载</button>
          </div>

          <template v-else>
            <div v-if="error" class="rmd-inline-warn">
              <span>{{ error }}</span>
              <button type="button" class="rmd-inline-retry" @click="emit('refresh')">重试</button>
            </div>

            <!-- Online members -->
            <section class="rmd-section">
              <div class="rmd-section-head">
                <span class="rmd-section-title">在线成员 ({{ onlineMembers.length }})</span>
              </div>
              <div v-if="onlineMembers.length === 0" class="rmd-empty-hint">暂无真人成员在线</div>
              <div v-else class="rmd-list">
                <div
                  v-for="m in onlineMembers"
                  :key="m.memberId"
                  class="rmd-member-row"
                >
                  <div class="rmd-avatar-wrap">
                    <div
                      class="rmd-avatar"
                      :style="{ background: memberAvatar(m).color }"
                    >
                      {{ memberAvatar(m).label }}
                    </div>
                    <span class="rmd-presence-dot is-online" title="在线" />
                  </div>
                  <div class="rmd-member-info">
                    <div class="rmd-member-name-row">
                      <span class="rmd-member-name">{{ m.name }}</span>
                      <span v-if="isOfficialMember(m)" class="rmd-badge is-official">官方</span>
                      <span v-if="m.isSelf" class="rmd-badge is-self">我</span>
                    </div>
                    <div class="rmd-member-sub-row">
                      <span class="rmd-member-sub is-online-text">在线</span>
                      <span
                        v-for="badge in memberClientBadges(m)"
                        :key="badge.type"
                        class="rmd-client-pill is-online"
                        :data-client-type="badge.type"
                      >
                        {{ badge.label }}
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            </section>

            <!-- Offline members -->
            <section class="rmd-section">
              <div class="rmd-section-head">
                <span class="rmd-section-title">离线成员 ({{ offlineMembers.length }})</span>
              </div>
              <div v-if="offlineMembers.length === 0" class="rmd-empty-hint">暂无离线成员</div>
              <div v-else class="rmd-list">
                <div
                  v-for="m in offlineMembers"
                  :key="m.memberId"
                  class="rmd-member-row is-offline-row"
                >
                  <div class="rmd-avatar-wrap">
                    <div
                      class="rmd-avatar is-muted"
                      :style="{ background: memberAvatar(m).color }"
                    >
                      {{ memberAvatar(m).label }}
                    </div>
                    <span class="rmd-presence-dot is-offline" title="离线" />
                  </div>
                  <div class="rmd-member-info">
                    <div class="rmd-member-name-row">
                      <span class="rmd-member-name">{{ m.name }}</span>
                      <span v-if="isOfficialMember(m)" class="rmd-badge is-official">官方</span>
                      <span v-if="m.isSelf" class="rmd-badge is-self">我</span>
                    </div>
                    <div class="rmd-member-sub-row">
                      <span class="rmd-member-sub">{{ formatOfflineMeta(m) }}</span>
                      <span
                        v-for="badge in memberClientBadges(m)"
                        :key="badge.type"
                        class="rmd-client-pill is-offline"
                        :data-client-type="badge.type"
                      >
                        {{ badge.label }}
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            </section>

            <!-- AI assistant (separate from human counts) -->
            <section v-if="assistant" class="rmd-section rmd-assistant-section">
              <div class="rmd-section-head">
                <span class="rmd-section-title">常驻助手</span>
                <span class="rmd-section-note">不计入真人人数</span>
              </div>
              <div class="rmd-list">
                <div class="rmd-member-row">
                  <div class="rmd-avatar-wrap">
                    <div
                      class="rmd-avatar"
                      :style="{ background: assistantAvatar(assistant).color }"
                    >
                      {{ assistantAvatar(assistant).label }}
                    </div>
                    <span
                      class="rmd-presence-dot"
                      :class="assistant.online ? 'is-online' : 'is-offline'"
                    />
                  </div>
                  <div class="rmd-member-info">
                    <div class="rmd-member-name-row">
                      <span class="rmd-member-name">{{ assistant.name }}</span>
                      <span class="rmd-badge is-ai">常驻服务</span>
                    </div>
                    <div class="rmd-member-sub">随时响应项目需求与消息协作</div>
                  </div>
                </div>
              </div>
            </section>
          </template>
        </div>

        <footer class="rmd-footer">
          <button
            id="drawerOpenSettingsBtn"
            type="button"
            class="rmd-settings-entry"
            @click="emit('open-settings')"
          >
            <span class="rmd-settings-entry-label">全局配置与账号设置</span>
            <span class="rmd-settings-entry-arrow" aria-hidden="true">›</span>
          </button>
        </footer>
      </aside>
    </div>
  </Teleport>
</template>

<style scoped>
.rmd-backdrop {
  position: fixed;
  inset: 0;
  z-index: 1200;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  justify-content: flex-end;
  align-items: stretch;
  animation: rmd-fade-in 0.16s ease-out;
}

.rmd-panel {
  width: 360px;
  max-width: 92vw;
  height: 100dvh;
  background: var(--bg);
  color: var(--text);
  display: flex;
  flex-direction: column;
  box-shadow: var(--shadow-lg);
  border-left: 1px solid var(--divider);
  overflow: hidden;
  animation: rmd-slide-in-right 0.2s var(--ease-ui, ease-out);
}

.rmd-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 14px 16px;
  background: var(--header-bg);
  border-bottom: 1px solid var(--divider);
  flex-shrink: 0;
}

.rmd-header-title-wrap {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rmd-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
  line-height: 1.25;
}

.rmd-subtitle {
  font-size: 12px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rmd-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.rmd-icon-btn {
  width: 34px;
  height: 34px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-secondary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}

.rmd-icon-btn:hover:not(:disabled) {
  background: var(--surface-hover);
  color: var(--text);
}

.rmd-icon-btn:disabled {
  opacity: 0.55;
  cursor: default;
}

.rmd-refresh-icon.spinning {
  animation: rmd-spin 0.8s linear infinite;
}

.rmd-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rmd-stats-card {
  display: flex;
  align-items: center;
  background: var(--surface);
  border: 1px solid var(--divider);
  border-radius: 12px;
  padding: 14px 8px;
}

.rmd-stat-item {
  flex: 1;
  text-align: center;
  min-width: 0;
}

.rmd-stat-value {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--text);
}

.rmd-stat-value.is-online {
  color: var(--accent);
}

.rmd-stat-value.is-offline {
  color: var(--text-muted);
}

.rmd-stat-label {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-muted);
}

.rmd-stat-divider {
  width: 1px;
  height: 28px;
  background: var(--divider);
  flex-shrink: 0;
}

.rmd-admin-url-card {
  background: var(--surface);
  border: 1px solid var(--divider);
  border-radius: 12px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rmd-admin-url-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.rmd-admin-url-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}

.rmd-admin-url-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.rmd-admin-url-text {
  flex: 1;
  min-width: 0;
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--text-muted);
  background: var(--surface-subtle);
  border: 1px solid var(--divider);
  border-radius: 8px;
  padding: 6px 8px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  user-select: all;
}

.rmd-copy-url-btn {
  flex-shrink: 0;
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid var(--accent);
  background: var(--accent);
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.15s ease, opacity 0.15s ease;
}

.rmd-copy-url-btn:hover {
  background: var(--accent-hover);
}

.rmd-copy-url-btn.is-copied {
  background: var(--accent-soft);
  color: var(--accent);
}

.rmd-state-box {
  background: var(--surface);
  border: 1px solid var(--divider);
  border-radius: 12px;
  padding: 28px 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: var(--text-muted);
  font-size: 13px;
  text-align: center;
}

.rmd-error-text {
  color: var(--text-secondary);
  line-height: 1.5;
}

.rmd-retry-btn {
  padding: 6px 16px;
  border-radius: 8px;
  border: 1px solid var(--accent);
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.rmd-inline-warn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 10px;
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 12px;
}

.rmd-inline-retry {
  border: none;
  background: transparent;
  color: inherit;
  font-weight: 600;
  font-size: 12px;
  cursor: pointer;
  flex-shrink: 0;
  text-decoration: underline;
}

.rmd-section {
  background: var(--surface);
  border: 1px solid var(--divider);
  border-radius: 12px;
  overflow: hidden;
}

.rmd-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 14px 8px;
  border-bottom: 1px solid var(--divider);
  background: var(--surface-subtle);
}

.rmd-section-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}

.rmd-section-note {
  font-size: 11px;
  color: var(--text-muted);
}

.rmd-empty-hint {
  padding: 14px;
  font-size: 12.5px;
  color: var(--text-muted);
  text-align: center;
}

.rmd-list {
  display: flex;
  flex-direction: column;
}

.rmd-member-row {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--divider);
}

.rmd-member-row:last-child {
  border-bottom: none;
}

.rmd-avatar-wrap {
  position: relative;
  width: 38px;
  height: 38px;
  flex-shrink: 0;
}

.rmd-avatar {
  width: 38px;
  height: 38px;
  border-radius: 8px;
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  user-select: none;
}

.rmd-avatar.is-muted {
  opacity: 0.65;
  filter: saturate(0.75);
}

.rmd-presence-dot {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 11px;
  height: 11px;
  border-radius: 50%;
  border: 2px solid var(--surface);
}

.rmd-presence-dot.is-online {
  background: var(--accent);
}

.rmd-presence-dot.is-offline {
  background: #9ca3af;
}

.rmd-member-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rmd-member-name-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.rmd-member-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rmd-member-row.is-offline-row .rmd-member-name {
  color: var(--text-secondary);
}

.rmd-badge {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
  flex-shrink: 0;
}

.rmd-badge.is-official {
  background: var(--badge-official-bg);
  color: var(--badge-official-text);
}

.rmd-badge.is-self {
  background: var(--badge-member-bg);
  color: var(--badge-member-text);
}

.rmd-badge.is-ai {
  background: var(--badge-ai-bg);
  color: var(--badge-ai-text);
}

.rmd-member-sub-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px 6px;
  min-width: 0;
}

.rmd-member-sub {
  font-size: 12px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rmd-member-sub.is-online-text {
  color: var(--accent);
}

.rmd-client-pill {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 500;
  line-height: 1.45;
  flex-shrink: 0;
  white-space: nowrap;
}

.rmd-client-pill.is-online {
  background: rgba(7, 193, 96, 0.12);
  color: var(--accent);
  border: 1px solid rgba(7, 193, 96, 0.24);
}

.rmd-client-pill.is-offline {
  background: var(--surface-subtle);
  color: var(--text-muted);
  border: 1px solid var(--divider);
}

.rmd-footer {
  padding: 10px 14px calc(12px + env(safe-area-inset-bottom));
  background: var(--surface);
  border-top: 1px solid var(--divider);
  flex-shrink: 0;
}

.rmd-settings-entry {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 11px 14px;
  border: 1px solid var(--divider);
  border-radius: 10px;
  background: var(--surface-subtle);
  color: var(--text);
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.15s ease;
}

.rmd-settings-entry:hover {
  background: var(--surface-hover);
}

.rmd-settings-entry-arrow {
  font-size: 18px;
  line-height: 1;
  color: var(--text-muted);
}

.rmd-spinner {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 2.5px solid var(--border);
  border-top-color: var(--accent);
  animation: rmd-spin 0.8s linear infinite;
}

@keyframes rmd-spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes rmd-fade-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes rmd-slide-in-right {
  from {
    transform: translateX(24px);
    opacity: 0.7;
  }
  to {
    transform: translateX(0);
    opacity: 1;
  }
}

@keyframes rmd-slide-in-up {
  from {
    transform: translateY(28px);
    opacity: 0.8;
  }
  to {
    transform: translateY(0);
    opacity: 1;
  }
}

@media (max-width: 767px) {
  .rmd-backdrop {
    align-items: flex-end;
    justify-content: center;
  }

  .rmd-panel {
    width: 100%;
    max-width: 100%;
    height: auto;
    max-height: 86dvh;
    border-left: none;
    border-top: 1px solid var(--divider);
    border-radius: 16px 16px 0 0;
    animation: rmd-slide-in-up 0.2s var(--ease-ui, ease-out);
  }
}
</style>
