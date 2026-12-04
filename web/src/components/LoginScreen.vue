<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { createQrLogin, loginWithSms, pollQrLoginStatus, sendSmsCode } from '../api/client.js';
import {
  classifySmsSendError,
  isValidChinaMobile,
  normalizePhoneInput,
  SMS_ERROR_INVALID_INVITE,
  SMS_ERROR_NEED_INVITE
} from '../utils/onboarding.js';
import InviteUrlModal from './InviteUrlModal.vue';

const props = defineProps({
  routeRoomToken: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['authenticated']);

const activeTab = ref('phone');
const phone = ref('');
const smsCode = ref('');
const sendingSms = ref(false);
const loggingIn = ref(false);
const cooldownSec = ref(0);
const infoMsg = ref('');
const errorMsg = ref('');

// Invite URL state (persisted per phone until login succeeds or phone changes)
const inviteModalOpen = ref(false);
const inviteInitialError = ref('');
const pendingInvitePhone = ref('');
const pendingInviteInput = ref('');

// QR login state
const qrImageUrl = ref('');
const qrStatusText = ref('请使用舰桥 Android App 扫一扫登录');
const qrLoading = ref(false);
const qrExpired = ref(false);
const qrHighlight = ref(false);
const qrCountdownSec = ref(0);
let qrId = '';
let qrPollSecret = '';
let qrPollTimer = null;
let qrCountTimer = null;
let smsTimer = null;

const effectiveInviteForPhone = computed(() => {
  const norm = normalizePhoneInput(phone.value);
  if (props.routeRoomToken) return props.routeRoomToken;
  if (pendingInvitePhone.value && pendingInvitePhone.value === norm) {
    return pendingInviteInput.value;
  }
  return '';
});

watch(phone, (val) => {
  const norm = normalizePhoneInput(val);
  if (pendingInvitePhone.value && pendingInvitePhone.value !== norm) {
    pendingInvitePhone.value = '';
    pendingInviteInput.value = '';
  }
});

function startSmsCooldown(sec) {
  const total = Math.max(1, Number(sec) || 60);
  if (smsTimer) clearInterval(smsTimer);
  cooldownSec.value = total;
  smsTimer = setInterval(() => {
    cooldownSec.value -= 1;
    if (cooldownSec.value <= 0) {
      clearInterval(smsTimer);
      smsTimer = null;
      cooldownSec.value = 0;
    }
  }, 1000);
}

async function handleSendSms() {
  if (sendingSms.value || cooldownSec.value > 0) return;
  errorMsg.value = '';
  infoMsg.value = '';
  const norm = normalizePhoneInput(phone.value);
  if (!isValidChinaMobile(norm)) {
    errorMsg.value = '请输入正确的 11 位中国大陆手机号';
    return;
  }
  sendingSms.value = true;
  try {
    const res = await sendSmsCode({
      phone: norm,
      roomUrlOrToken: effectiveInviteForPhone.value
    });
    if (res.ok) {
      const mins = Math.max(1, Math.round((res.expiresIn || 300) / 60));
      infoMsg.value = `验证码已发送至 ${res.phoneMasked || norm}，${mins} 分钟内有效`;
      startSmsCooldown(res.cooldownSeconds || 60);
      return;
    }
    if (res.retryAfter > 0 && res.code === 'SMS_COOLDOWN') {
      startSmsCooldown(res.retryAfter);
    }
    const kind = classifySmsSendError(res.httpStatus, res.code, res.reason);
    if (kind === SMS_ERROR_NEED_INVITE) {
      inviteInitialError.value = '';
      inviteModalOpen.value = true;
    } else if (kind === SMS_ERROR_INVALID_INVITE) {
      inviteInitialError.value = res.error || '专属项目链接无效或已归档，请重新输入';
      inviteModalOpen.value = true;
    } else {
      errorMsg.value = res.error || '验证码发送失败，请稍后重试';
    }
  } catch (err) {
    errorMsg.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    sendingSms.value = false;
  }
}

function handleInviteSent({ phone: sentPhone, roomUrlOrToken, result }) {
  pendingInvitePhone.value = sentPhone;
  pendingInviteInput.value = roomUrlOrToken;
  inviteModalOpen.value = false;
  inviteInitialError.value = '';
  errorMsg.value = '';
  const mins = Math.max(1, Math.round((result.expiresIn || 300) / 60));
  infoMsg.value = `已关联项目，验证码已发送至 ${result.phoneMasked || sentPhone}，${mins} 分钟内有效`;
  startSmsCooldown(result.cooldownSeconds || 60);
}

async function handleSmsLogin() {
  if (loggingIn.value) return;
  errorMsg.value = '';
  const norm = normalizePhoneInput(phone.value);
  const code = String(smsCode.value || '').trim();
  if (!isValidChinaMobile(norm)) {
    errorMsg.value = '请输入正确的 11 位中国大陆手机号';
    return;
  }
  if (!code) {
    errorMsg.value = '请输入 6 位短信验证码';
    return;
  }
  loggingIn.value = true;
  try {
    const res = await loginWithSms({
      phone: norm,
      code,
      roomUrlOrToken: effectiveInviteForPhone.value
    });
    if (!res.ok) {
      errorMsg.value = res.error || '登录失败，请检查验证码';
      return;
    }
    pendingInvitePhone.value = '';
    pendingInviteInput.value = '';
    emit('authenticated', {
      loginResult: res,
      preferredRoomToken: props.routeRoomToken
    });
  } catch (err) {
    errorMsg.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    loggingIn.value = false;
  }
}

function stopQrPolling() {
  if (qrPollTimer) {
    clearTimeout(qrPollTimer);
    qrPollTimer = null;
  }
  if (qrCountTimer) {
    clearInterval(qrCountTimer);
    qrCountTimer = null;
  }
}

async function startQrSession() {
  stopQrPolling();
  qrLoading.value = true;
  qrExpired.value = false;
  qrHighlight.value = false;
  qrImageUrl.value = '';
  qrStatusText.value = '正在获取登录二维码…';
  try {
    const res = await createQrLogin();
    if (!res.ok) {
      qrExpired.value = true;
      qrStatusText.value = res.error || '获取二维码失败，请刷新重试';
      return;
    }
    qrId = res.qrId;
    qrPollSecret = res.pollSecret;
    qrImageUrl.value = res.qrImageUrl;
    qrStatusText.value = '请使用舰桥 Android App 扫一扫登录';
    qrCountdownSec.value = Math.max(10, res.expiresIn || 180);

    qrCountTimer = setInterval(() => {
      if (qrCountdownSec.value > 0) {
        qrCountdownSec.value -= 1;
      }
      if (qrCountdownSec.value <= 0) {
        qrExpired.value = true;
        qrStatusText.value = '二维码已过期，请点击刷新';
        stopQrPolling();
      }
    }, 1000);

    scheduleQrPoll();
  } catch {
    qrExpired.value = true;
    qrStatusText.value = '网络异常，无法获取二维码';
  } finally {
    qrLoading.value = false;
  }
}

function scheduleQrPoll() {
  if (activeTab.value !== 'qr' || !qrId || !qrPollSecret) return;
  qrPollTimer = setTimeout(async () => {
    if (activeTab.value !== 'qr') return;
    try {
      const st = await pollQrLoginStatus(qrId, qrPollSecret);
      if (!st.ok || st.status === 'expired' || st.status === 'cancelled') {
        qrExpired.value = true;
        qrHighlight.value = false;
        qrStatusText.value = st.status === 'cancelled' ? '已在手机端取消登录' : '二维码已过期，请点击刷新';
        stopQrPolling();
        return;
      }
      if (st.status === 'scanned') {
        qrHighlight.value = true;
        qrStatusText.value = '已扫码，请在手机端点击确认登录';
      } else if (st.status === 'confirmed') {
        qrHighlight.value = true;
        qrStatusText.value = '登录成功，正在进入舰桥…';
        stopQrPolling();
        emit('authenticated', { preferredRoomToken: props.routeRoomToken });
        return;
      }
    } catch {}
    scheduleQrPoll();
  }, 1500);
}

function switchTab(tab) {
  if (activeTab.value === tab) return;
  activeTab.value = tab;
  if (tab === 'qr') {
    startQrSession();
  } else {
    stopQrPolling();
  }
}

onBeforeUnmount(() => {
  if (smsTimer) clearInterval(smsTimer);
  stopQrPolling();
});
</script>

<template>
  <div class="app-entry-wrap">
    <div class="app-entry-card">
      <div class="app-brand">
        <img src="/icon.svg" alt="舰桥" />
        <div>
          <h1>舰桥</h1>
          <p>实时沟通 · 跨端同步 · 极速协作</p>
        </div>
      </div>

      <div class="entry-tabs" role="tablist">
        <button
          id="tabPhone"
          type="button"
          class="entry-tab"
          :class="{ active: activeTab === 'phone' }"
          @click="switchTab('phone')"
        >
          手机号登录
        </button>
        <button
          id="tabQr"
          type="button"
          class="entry-tab"
          :class="{ active: activeTab === 'qr' }"
          @click="switchTab('qr')"
        >
          扫码登录
        </button>
      </div>

      <form v-if="activeTab === 'phone'" id="phonePanel" class="phone-form" @submit.prevent="handleSmsLogin">
        <div class="field">
          <label for="cPhone">手机号</label>
          <input
            id="cPhone"
            v-model="phone"
            type="tel"
            inputmode="numeric"
            maxlength="18"
            autocomplete="tel"
            placeholder="请输入 11 位中国大陆手机号"
          />
        </div>

        <div class="field">
          <label for="cCode">短信验证码</label>
          <div class="sms-code-row">
            <input
              id="cCode"
              v-model="smsCode"
              type="text"
              inputmode="numeric"
              maxlength="6"
              autocomplete="one-time-code"
              placeholder="请输入 6 位验证码"
            />
            <button
              id="cSendCode"
              type="button"
              class="sms-send-btn"
              :disabled="sendingSms || cooldownSec > 0"
              @click="handleSendSms"
            >
              <template v-if="sendingSms">发送中…</template>
              <template v-else-if="cooldownSec > 0">{{ cooldownSec }}s 后重发</template>
              <template v-else>获取验证码</template>
            </button>
          </div>
          <div v-if="infoMsg" id="cSmsHint" class="sms-hint-text">{{ infoMsg }}</div>
        </div>

        <div v-if="routeRoomToken" class="invite-badge">
          已识别当前专属项目链接，登录后自动加入
        </div>

        <div v-if="errorMsg" id="cErr" class="error-text">{{ errorMsg }}</div>

        <button id="cSubmit" type="submit" class="btn btn-primary submit-btn" :disabled="loggingIn">
          {{ loggingIn ? '正在登录…' : '验证码登录并进入' }}
        </button>
      </form>

      <div v-else id="qrPanel" class="qr-panel">
        <div class="qr-stage">
          <img v-if="qrImageUrl && !qrLoading" id="qrImg" :src="qrImageUrl" class="qr-img" alt="舰桥扫码登录二维码" />
          <div v-if="qrLoading" id="qrLoading" class="qr-loading">正在获取登录二维码…</div>
          <div v-if="qrExpired" id="qrOverlay" class="qr-overlay">
            <div class="qr-overlay-text">{{ qrStatusText }}</div>
            <button type="button" class="qr-refresh-btn" @click="startQrSession">点击刷新二维码</button>
          </div>
        </div>
        <div class="qr-status-box" :class="{ 'is-highlight': qrHighlight }">
          <div class="qr-status-text">{{ qrStatusText }}</div>
          <div v-if="qrCountdownSec > 0 && !qrExpired" class="qr-countdown">
            有效期剩余 {{ qrCountdownSec }} 秒
          </div>
        </div>
        <div class="qr-sub-tip">支持管理员与客户账号扫码，电脑端退出不影响手机登录态</div>
      </div>
    </div>

    <InviteUrlModal
      v-if="inviteModalOpen"
      :phone="normalizePhoneInput(phone)"
      :initial-url="pendingInviteInput"
      :initial-error="inviteInitialError"
      @close="inviteModalOpen = false"
      @sent="handleInviteSent"
    />
  </div>
</template>

<style scoped>
.app-entry-wrap {
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background: var(--bg-page);
}

.app-entry-card {
  width: 100%;
  max-width: 396px;
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 20px;
  padding: 28px 24px 24px;
  box-shadow: var(--shadow);
}

.app-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}

.app-brand img {
  width: 44px;
  height: 44px;
  border-radius: 12px;
}

.app-brand h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
}

.app-brand p {
  margin: 3px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.entry-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  padding: 4px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
  border-radius: 11px;
  margin-bottom: 20px;
}

.entry-tab {
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 13px;
  font-weight: 600;
  padding: 8px 6px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}

.entry-tab.active {
  background: var(--surface);
  color: var(--accent);
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.1);
}

.phone-form .field {
  margin-bottom: 14px;
}

.phone-form label {
  display: block;
  margin-bottom: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}

.phone-form input {
  width: 100%;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--border-strong);
  background: var(--surface-subtle);
  color: var(--text);
  font-size: 14.5px;
  outline: none;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.phone-form input:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.sms-code-row {
  display: flex;
  gap: 8px;
}

.sms-code-row input {
  flex: 1;
  min-width: 0;
}

.sms-send-btn {
  flex-shrink: 0;
  min-width: 104px;
  border: none;
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--accent);
  border: 1px solid rgba(7, 193, 96, 0.35);
  font-size: 12.5px;
  font-weight: 700;
  padding: 0 12px;
  cursor: pointer;
  transition: background 0.15s ease, opacity 0.15s ease;
}

.sms-send-btn:hover:not(:disabled) {
  background: rgba(7, 193, 96, 0.2);
}

.sms-send-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.sms-hint-text {
  margin-top: 7px;
  font-size: 12px;
  color: var(--accent);
}

.invite-badge {
  margin-bottom: 12px;
  padding: 8px 10px;
  border-radius: 9px;
  font-size: 12px;
  color: var(--accent);
  background: var(--accent-soft);
  border: 1px solid rgba(7, 193, 96, 0.3);
}

.error-text {
  margin-bottom: 12px;
  font-size: 12.5px;
  color: var(--danger);
  line-height: 1.45;
}

.submit-btn {
  width: 100%;
  padding: 11px 16px;
  margin-top: 4px;
  font-size: 14.5px;
}

.qr-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.qr-stage {
  width: 212px;
  height: 212px;
  margin: 2px auto 14px;
  position: relative;
  border-radius: 14px;
  background: #ffffff;
  border: 1px solid var(--border);
  padding: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.qr-img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.qr-loading {
  font-size: 13px;
  color: #64748b;
}

.qr-overlay {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.78);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 14px;
  color: #ffffff;
}

.qr-overlay-text {
  font-size: 13px;
  font-weight: 600;
}

.qr-refresh-btn {
  border: none;
  border-radius: 999px;
  background: var(--accent);
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 600;
  padding: 7px 14px;
  cursor: pointer;
}

.qr-status-box {
  width: 100%;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
}

.qr-status-box.is-highlight {
  background: var(--accent-soft);
  border-color: rgba(7, 193, 96, 0.4);
}

.qr-status-text {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.qr-status-box.is-highlight .qr-status-text {
  color: var(--accent);
}

.qr-countdown {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-muted);
}

.qr-sub-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--text-muted);
}
</style>
