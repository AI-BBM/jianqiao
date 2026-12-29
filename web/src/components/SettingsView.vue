<script setup>
import { computed } from 'vue';
import { resolveSenderAvatar } from '../utils/avatar.js';
import { getDesktopVersionLabel } from '../utils/desktopUpdate.js';
import { isDesktopClient, resolveNotificationSettingsStatus } from '../utils/notifications.js';

const props = defineProps({
  auth: { type: Object, required: true },
  showBackButton: { type: Boolean, default: false },
  asStaff: { type: Boolean, default: true },
  soundEnabled: { type: Boolean, default: true },
  themePreference: { type: String, default: 'system' },
  notificationPermission: { type: String, default: 'default' },
  desktopUpdateState: { type: Object, default: null }
});

const emit = defineEmits([
  'back',
  'edit-nickname',
  'toggle-staff',
  'request-notification',
  'toggle-sound',
  'select-theme',
  'check-update',
  'open-ios-guide',
  'logout'
]);

const displayName = computed(() => {
  if (props.auth.isAdmin) {
    return props.auth.staffName || '官方管理员';
  }
  return props.auth.nickname || props.auth.phoneMasked || props.auth.emailMasked || '客户账号';
});

const displaySub = computed(() => {
  if (props.auth.isAdmin) {
    return '管理员账号 · 已同步全部会话';
  }
  if (props.auth.phoneMasked) {
    return `已绑定手机号 ${props.auth.phoneMasked}`;
  }
  if (props.auth.emailMasked) {
    return `已绑定邮箱 ${props.auth.emailMasked}`;
  }
  return '已通过安全认证 · 多端同步会话';
});

const avatarMeta = computed(() =>
  resolveSenderAvatar(displayName.value, props.auth.isAdmin ? 'staff' : 'customer', true)
);

const notifyStatus = computed(() =>
  resolveNotificationSettingsStatus({
    isDesktop: isDesktopClient(),
    notificationSupported: typeof Notification !== 'undefined',
    permission: props.notificationPermission
  })
);

const versionLabel = computed(() =>
  getDesktopVersionLabel(typeof window !== 'undefined' ? window.jianqiaoDesktop : null)
);

const updateBadgeText = computed(() => {
  const st = props.desktopUpdateState;
  if (!st || !isDesktopClient()) return '';
  if (st.status === 'downloaded' && st.version) {
    return `有新版本 v${st.version}`;
  }
  if (st.status === 'downloading') {
    return `下载中 ${Math.round(st.percent || 0)}%`;
  }
  return '';
});
</script>

<template>
  <section id="settingsView" class="settings-view" aria-label="配置">
    <header class="settings-header">
      <div class="settings-header-left">
        <button
          id="settingsBackBtn"
          type="button"
          class="back-nav-btn"
          :class="{ hidden: !showBackButton }"
          aria-label="返回"
          title="返回"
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
          <span class="back-nav-text">返回</span>
        </button>
      </div>
      <h2 class="settings-title">配置</h2>
      <div class="settings-header-right" aria-hidden="true" />
    </header>

    <div class="settings-scroll">
      <!-- Group 1: Account & Identity -->
      <div class="settings-group-label">账号与身份</div>
      <div class="settings-group">
        <button
          id="settingsProfileRow"
          type="button"
          class="settings-profile-row"
          @click="!auth.isAdmin && emit('edit-nickname')"
        >
          <span
            id="settingsAvatar"
            class="settings-profile-avatar"
            :style="{ background: avatarMeta.color }"
          >
            {{ avatarMeta.label }}
          </span>
          <span class="settings-profile-info">
            <span id="settingsUserName" class="settings-profile-name">{{ displayName }}</span>
            <span id="settingsUserSub" class="settings-profile-sub">{{ displaySub }}</span>
          </span>
          <span v-if="!auth.isAdmin" class="settings-chevron" aria-hidden="true">›</span>
        </button>

        <div v-if="auth.isAdmin" id="settingsStaffRow" class="settings-row">
          <div class="settings-row-main">
            <div class="settings-row-title">官方身份发言</div>
            <div id="settingsStaffSub" class="settings-row-sub">
              {{ asStaff ? '当前以官方身份回复消息' : '关闭后以普通成员视角发言' }}
            </div>
          </div>
          <label class="wx-switch">
            <input
              id="settingsStaffSwitch"
              type="checkbox"
              :checked="asStaff"
              @change="emit('toggle-staff', $event.target.checked)"
            />
            <span class="wx-switch-track" />
          </label>
        </div>

        <a
          v-if="auth.isAdmin"
          id="settingsAdminRow"
          class="settings-row settings-row-link"
          href="/admin"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">管理员控制台</div>
            <div class="settings-row-sub">新建 / 编辑会话与复制永久邀请链接</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </a>

        <button
          v-if="!auth.isAdmin"
          id="settingsPhoneActionRow"
          type="button"
          class="settings-row settings-row-btn"
          @click="emit('edit-nickname')"
        >
          <div class="settings-row-main">
            <div id="settingsPhoneActionTitle" class="settings-row-title">修改昵称 / 称呼</div>
            <div id="settingsPhoneActionSub" class="settings-row-sub">更新在各项目会话中展示的称呼</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </button>

        <button
          id="settingsLogoutRow"
          type="button"
          class="settings-row settings-row-btn"
          @click="emit('logout')"
        >
          <div class="settings-row-main">
            <div class="settings-row-title is-danger">切换账号 / 退出登录</div>
            <div class="settings-row-sub">退出当前登录态并返回手机号、邮箱或扫码登录</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </button>
      </div>

      <!-- Group 2: Notifications & Sound -->
      <div class="settings-group-label">消息与通知</div>
      <div class="settings-group">
        <button
          id="settingsNotifyRow"
          type="button"
          class="settings-row settings-row-btn"
          @click="emit('request-notification')"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">推送通知</div>
            <div id="settingsNotifySub" class="settings-row-sub">{{ notifyStatus.sub }}</div>
          </div>
          <span
            id="settingsNotifyStatus"
            class="settings-row-value"
            :class="{ 'is-active': notifyStatus.active }"
          >
            {{ notifyStatus.text }}
          </span>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </button>

        <div id="settingsSoundRow" class="settings-row">
          <div class="settings-row-main">
            <div class="settings-row-title">新消息提示音</div>
            <div class="settings-row-sub">收到新消息时播放轻柔提示音</div>
          </div>
          <label class="wx-switch">
            <input
              id="settingsSoundSwitch"
              type="checkbox"
              :checked="soundEnabled"
              @change="emit('toggle-sound', $event.target.checked)"
            />
            <span class="wx-switch-track" />
          </label>
        </div>
      </div>

      <!-- Group 3: Appearance & Theme -->
      <div class="settings-group-label">外观主题</div>
      <div class="settings-group">
        <div class="settings-row settings-theme-row">
          <div class="settings-row-main">
            <div class="settings-row-title">主题模式</div>
            <div class="settings-row-sub">支持仿微信深色模式，默认跟随系统</div>
          </div>
          <div id="themeSegment" class="theme-segment" role="radiogroup" aria-label="主题模式">
            <button
              type="button"
              class="theme-seg-btn"
              data-theme-pref="system"
              :class="{ active: themePreference === 'system' }"
              @click="emit('select-theme', 'system')"
            >
              跟随系统
            </button>
            <button
              type="button"
              class="theme-seg-btn"
              data-theme-pref="light"
              :class="{ active: themePreference === 'light' }"
              @click="emit('select-theme', 'light')"
            >
              浅色
            </button>
            <button
              type="button"
              class="theme-seg-btn"
              data-theme-pref="dark"
              :class="{ active: themePreference === 'dark' }"
              @click="emit('select-theme', 'dark')"
            >
              深色
            </button>
          </div>
        </div>
      </div>

      <!-- Group 4: Client & Version -->
      <div class="settings-group-label">客户端与版本</div>
      <div class="settings-group">
        <button
          id="settingsUpdateRow"
          type="button"
          class="settings-row settings-row-btn"
          @click="emit('check-update')"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">检查更新</div>
            <div id="settingsUpdateSub" class="settings-row-sub">查看当前桌面版与安卓客户端最新版本</div>
          </div>
          <span
            id="settingsVersionText"
            class="settings-row-value"
            :class="{ 'is-active': Boolean(updateBadgeText) }"
          >
            {{ updateBadgeText || versionLabel }}
          </span>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </button>

        <a
          id="settingsPcDownloadRow"
          class="settings-row settings-row-link"
          href="/download/desktop"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">下载 Windows 桌面版</div>
            <div class="settings-row-sub">托盘常驻、图标闪动提醒与自动升级</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </a>

        <a
          id="settingsAndroidDownloadRow"
          class="settings-row settings-row-link"
          href="/download/android"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">下载安卓客户端 (.apk)</div>
            <div class="settings-row-sub">后台常驻推送、原生文件打开与自动升级</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </a>

        <button
          id="settingsIosGuideRow"
          type="button"
          class="settings-row settings-row-btn"
          @click="emit('open-ios-guide')"
        >
          <div class="settings-row-main">
            <div class="settings-row-title">iPhone 添加到主屏幕指引</div>
            <div class="settings-row-sub">iOS 16.4+ 全屏桌面版与锁屏推送通知</div>
          </div>
          <span class="settings-chevron" aria-hidden="true">›</span>
        </button>
      </div>
    </div>
  </section>
</template>
