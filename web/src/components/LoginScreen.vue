<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import {
  createQrLogin,
  loginWithEmail,
  loginWithSms,
  pollQrLoginStatus,
  sendEmailCode,
  sendSmsCode
} from '../api/client.js';
import {
  classifyAuthSendError,
  formatEmailAuthError,
  isValidChinaMobile,
  isValidEmail,
  normalizeEmailInput,
  normalizePhoneInput,
  SMS_ERROR_INVALID_INVITE,
  SMS_ERROR_NEED_INVITE
} from '../utils/onboarding.js';
import InviteUrlModal from './InviteUrlModal.vue';

const props = defineProps({
  routeRoomToken: {
    type: String,
    default: ''
  },
  modal: {
    type: Boolean,
    default: false
  },
  promptMessage: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['authenticated', 'close']);

const activeTab = ref('phone');
const phone = ref('');
const smsCode = ref('');
const sendingSms = ref(false);
const loggingIn = ref(false);
const cooldownSec = ref(0);
const infoMsg = ref('');
const errorMsg = ref('');

// Email login state (independent from phone tab)
const email = ref('');
const emailCode = ref('');
const sendingEmail = ref(false);
const loggingInEmail = ref(false);
const emailCooldownSec = ref(0);
const emailInfoMsg = ref('');
const emailErrorMsg = ref('');

// Invite URL state (persisted per phone/email until login succeeds or input changes)
const inviteModalOpen = ref(false);
const inviteModalMode = ref('phone');
const inviteInitialError = ref('');
const pendingInvitePhone = ref('');
const pendingInviteInput = ref('');
const pendingInviteEmail = ref('');
const pendingInviteEmailInput = ref('');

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
let emailTimer = null;
let qrSessionSeq = 0;
let isUnmounted = false;

const effectiveInviteForPhone = computed(() => {
  const norm = normalizePhoneInput(phone.value);
  if (pendingInvitePhone.value && pendingInvitePhone.value === norm && pendingInviteInput.value) {
    return pendingInviteInput.value;
  }
  if (props.routeRoomToken) return props.routeRoomToken;
  return '';
});

const effectiveInviteForEmail = computed(() => {
  const norm = normalizeEmailInput(email.value);
  if (pendingInviteEmail.value && pendingInviteEmail.value === norm && pendingInviteEmailInput.value) {
    return pendingInviteEmailInput.value;
  }
  if (props.routeRoomToken) return props.routeRoomToken;
  return '';
});

watch(phone, (val) => {
  const norm = normalizePhoneInput(val);
  if (pendingInvitePhone.value && pendingInvitePhone.value !== norm) {
    pendingInvitePhone.value = '';
    pendingInviteInput.value = '';
  }
});

watch(email, (val) => {
  const norm = normalizeEmailInput(val);
  if (pendingInviteEmail.value && pendingInviteEmail.value !== norm) {
    pendingInviteEmail.value = '';
    pendingInviteEmailInput.value = '';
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

function startEmailCooldown(sec) {
  const total = Math.max(1, Number(sec) || 60);
  if (emailTimer) clearInterval(emailTimer);
  emailCooldownSec.value = total;
  emailTimer = setInterval(() => {
    emailCooldownSec.value -= 1;
    if (emailCooldownSec.value <= 0) {
      clearInterval(emailTimer);
      emailTimer = null;
      emailCooldownSec.value = 0;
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
    const kind = classifyAuthSendError(res.httpStatus, res.code, res.reason);
    if (kind === SMS_ERROR_NEED_INVITE) {
      inviteModalMode.value = 'phone';
      inviteInitialError.value = '';
      inviteModalOpen.value = true;
    } else if (kind === SMS_ERROR_INVALID_INVITE) {
      inviteModalMode.value = 'phone';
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

async function handleSendEmail() {
  if (sendingEmail.value || emailCooldownSec.value > 0) return;
  emailErrorMsg.value = '';
  emailInfoMsg.value = '';
  const norm = normalizeEmailInput(email.value);
  if (!isValidEmail(norm)) {
    emailErrorMsg.value = '请输入正确的邮箱地址';
    return;
  }
  sendingEmail.value = true;
  try {
    const res = await sendEmailCode({
      email: norm,
      roomUrlOrToken: effectiveInviteForEmail.value
    });
    if (res.ok) {
      const mins = Math.max(1, Math.round((res.expiresIn || 300) / 60));
      emailInfoMsg.value = `验证码已发送至 ${res.emailMasked || norm}，${mins} 分钟内有效（若未收到请检查垃圾邮件箱）`;
      startEmailCooldown(res.cooldownSeconds || 60);
      return;
    }
    const normCode = String(res.code || '').trim().toUpperCase();
    if (res.retryAfter > 0 && (normCode === 'EMAIL_COOLDOWN' || normCode === 'EMAIL_RATE_LIMITED')) {
      startEmailCooldown(res.retryAfter);
    }
    const kind = classifyAuthSendError(res.httpStatus, res.code, res.reason);
    if (kind === SMS_ERROR_NEED_INVITE) {
      inviteModalMode.value = 'email';
      inviteInitialError.value = '';
      inviteModalOpen.value = true;
    } else if (kind === SMS_ERROR_INVALID_INVITE) {
      inviteModalMode.value = 'email';
      inviteInitialError.value = formatEmailAuthError(res, '专属项目链接无效或已归档，请重新输入');
      inviteModalOpen.value = true;
    } else {
      emailErrorMsg.value = formatEmailAuthError(res, '验证码发送失败，请稍后重试');
    }
  } catch (err) {
    emailErrorMsg.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    sendingEmail.value = false;
  }
}

function handleInviteSent(payload) {
  const { mode = 'phone', phone: sentPhone, email: sentEmail, roomUrlOrToken, result } = payload || {};
  inviteModalOpen.value = false;
  inviteInitialError.value = '';
  const mins = Math.max(1, Math.round((result?.expiresIn || 300) / 60));
  if (mode === 'email') {
    pendingInviteEmail.value = sentEmail;
    pendingInviteEmailInput.value = roomUrlOrToken;
    emailErrorMsg.value = '';
    emailInfoMsg.value = `已关联项目，验证码已发送至 ${result?.emailMasked || sentEmail}，${mins} 分钟内有效（若未收到请检查垃圾邮件箱）`;
    startEmailCooldown(result?.cooldownSeconds || 60);
    return;
  }
  pendingInvitePhone.value = sentPhone;
  pendingInviteInput.value = roomUrlOrToken;
  errorMsg.value = '';
  infoMsg.value = `已关联项目，验证码已发送至 ${result?.phoneMasked || sentPhone}，${mins} 分钟内有效`;
  startSmsCooldown(result?.cooldownSeconds || 60);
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

async function handleEmailLogin() {
  if (loggingInEmail.value) return;
  emailErrorMsg.value = '';
  const norm = normalizeEmailInput(email.value);
  const code = String(emailCode.value || '').trim();
  if (!isValidEmail(norm)) {
    emailErrorMsg.value = '请输入正确的邮箱地址';
    return;
  }
  if (!code) {
    emailErrorMsg.value = '请输入 6 位邮箱验证码';
    return;
  }
  if (!/^\d{6}$/.test(code)) {
    emailErrorMsg.value = '验证码格式不正确，请输入 6 位数字';
    return;
  }
  loggingInEmail.value = true;
  try {
    const res = await loginWithEmail({
      email: norm,
      code,
      roomUrlOrToken: effectiveInviteForEmail.value
    });
    if (!res.ok) {
      const kind = classifyAuthSendError(res.httpStatus, res.code, res.reason);
      if (kind === SMS_ERROR_NEED_INVITE) {
        inviteModalMode.value = 'email';
        inviteInitialError.value = '';
        inviteModalOpen.value = true;
        return;
      }
      if (kind === SMS_ERROR_INVALID_INVITE) {
        inviteModalMode.value = 'email';
        inviteInitialError.value = formatEmailAuthError(res, '专属项目链接无效或已归档，请重新输入');
        inviteModalOpen.value = true;
        return;
      }
      emailErrorMsg.value = formatEmailAuthError(res, '登录失败，请检查验证码');
      return;
    }
    pendingInviteEmail.value = '';
    pendingInviteEmailInput.value = '';
    emit('authenticated', {
      loginResult: res,
      preferredRoomToken: props.routeRoomToken
    });
  } catch (err) {
    emailErrorMsg.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    loggingInEmail.value = false;
  }
}

function stopQrPolling() {
  qrSessionSeq += 1;
  qrId = '';
  qrPollSecret = '';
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
  const seq = qrSessionSeq;
  qrLoading.value = true;
  qrExpired.value = false;
  qrHighlight.value = false;
  qrImageUrl.value = '';
  qrStatusText.value = '正在获取登录二维码…';
  try {
    const res = await createQrLogin('web', props.routeRoomToken);
    if (isUnmounted || seq !== qrSessionSeq || activeTab.value !== 'qr') return;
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
      if (isUnmounted || seq !== qrSessionSeq) {
        stopQrPolling();
        return;
      }
      if (qrCountdownSec.value > 0) {
        qrCountdownSec.value -= 1;
      }
      if (qrCountdownSec.value <= 0) {
        qrExpired.value = true;
        qrStatusText.value = '二维码已过期，请点击刷新';
        stopQrPolling();
      }
    }, 1000);

    scheduleQrPoll(seq);
  } catch {
    if (isUnmounted || seq !== qrSessionSeq) return;
    qrExpired.value = true;
    qrStatusText.value = '网络异常，无法获取二维码';
  } finally {
    if (!isUnmounted && seq === qrSessionSeq) {
      qrLoading.value = false;
    }
  }
}

function scheduleQrPoll(seq = qrSessionSeq) {
  if (isUnmounted || seq !== qrSessionSeq || activeTab.value !== 'qr' || !qrId || !qrPollSecret) return;
  qrPollTimer = setTimeout(async () => {
    qrPollTimer = null;
    if (isUnmounted || seq !== qrSessionSeq || activeTab.value !== 'qr') return;
    try {
      const st = await pollQrLoginStatus(qrId, qrPollSecret);
      if (isUnmounted || seq !== qrSessionSeq || activeTab.value !== 'qr') return;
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
    if (isUnmounted || seq !== qrSessionSeq || activeTab.value !== 'qr') return;
    scheduleQrPoll(seq);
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

function handleCloseModal() {
  if (!props.modal) return;
  stopQrPolling();
  emit('close');
}

function handleModalKeydown(ev) {
  if (!props.modal || inviteModalOpen.value) return;
  if (ev?.key === 'Escape') {
    ev.preventDefault();
    handleCloseModal();
  }
}

onMounted(() => {
  if (typeof window !== 'undefined') {
    window.addEventListener('keydown', handleModalKeydown);
  }
});

onBeforeUnmount(() => {
  isUnmounted = true;
  if (typeof window !== 'undefined') {
    window.removeEventListener('keydown', handleModalKeydown);
  }
  if (smsTimer) {
    clearInterval(smsTimer);
    smsTimer = null;
  }
  if (emailTimer) {
    clearInterval(emailTimer);
    emailTimer = null;
  }
  stopQrPolling();
});
</script>

<template>
  <div
    class="app-entry-wrap"
    :class="{ 'is-modal-overlay': modal }"
    :role="modal ? 'dialog' : undefined"
    :aria-modal="modal ? 'true' : undefined"
    :aria-label="modal ? '登录舰桥' : undefined"
    @click.self="modal && handleCloseModal()"
  >
    <div class="app-entry-card">
      <button
        v-if="modal"
        id="loginModalCloseBtn"
        type="button"
        class="login-modal-close-btn"
        aria-label="关闭登录弹窗，返回只读浏览"
        title="关闭并返回只读浏览"
        @click="handleCloseModal"
      >
        ×
      </button>

      <div class="app-brand">
        <img src="/logo.png" alt="舰桥" />
        <div>
          <h1>舰桥</h1>
          <p>实时沟通 · 跨端同步 · 后台消息提醒</p>
        </div>
      </div>

      <div v-if="promptMessage" id="loginPromptBanner" class="login-prompt-banner" role="status">
        {{ promptMessage }}
      </div>

      <div class="entry-tabs" role="tablist">
        <button
          id="tabPhone"
          type="button"
          role="tab"
          :aria-selected="activeTab === 'phone'"
          class="entry-tab"
          :class="{ active: activeTab === 'phone' }"
          @click="switchTab('phone')"
        >
          手机号登录
        </button>
        <button
          id="tabEmail"
          type="button"
          role="tab"
          :aria-selected="activeTab === 'email'"
          class="entry-tab"
          :class="{ active: activeTab === 'email' }"
          @click="switchTab('email')"
        >
          邮箱登录
        </button>
        <button
          id="tabQr"
          type="button"
          role="tab"
          :aria-selected="activeTab === 'qr'"
          class="entry-tab"
          :class="{ active: activeTab === 'qr' }"
          @click="switchTab('qr')"
        >
          扫码登录
        </button>
      </div>

      <form v-if="activeTab === 'phone'" id="phonePanel" @submit.prevent="handleSmsLogin">
        <div class="field">
          <label for="cPhone">手机号（自动识别身份并同步全部聊天室）</label>
          <input
            id="cPhone"
            v-model="phone"
            type="tel"
            inputmode="numeric"
            maxlength="18"
            autocomplete="tel"
            placeholder="请输入 11 位手机号"
          />
        </div>

        <div class="field">
          <label for="cCode">短信验证码（6 位数字）</label>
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

        <div class="modal-actions">
          <button id="cSubmit" type="submit" class="btn-primary submit-btn" :disabled="loggingIn">
            {{ loggingIn ? '正在登录…' : '验证码登录并进入' }}
          </button>
        </div>
      </form>

      <form v-else-if="activeTab === 'email'" id="emailPanel" @submit.prevent="handleEmailLogin">
        <div class="field">
          <label for="cEmail">邮箱地址（海外用户免国内手机号，跨端同步全部聊天室）</label>
          <input
            id="cEmail"
            v-model="email"
            type="email"
            inputmode="email"
            maxlength="254"
            autocomplete="email"
            placeholder="请输入邮箱地址（如 name@example.com）"
          />
        </div>

        <div class="field">
          <label for="cEmailCode">邮箱验证码（6 位数字）</label>
          <div class="sms-code-row">
            <input
              id="cEmailCode"
              v-model="emailCode"
              type="text"
              inputmode="numeric"
              maxlength="6"
              autocomplete="one-time-code"
              placeholder="请输入 6 位验证码"
            />
            <button
              id="cSendEmailCode"
              type="button"
              class="sms-send-btn"
              :disabled="sendingEmail || emailCooldownSec > 0"
              @click="handleSendEmail"
            >
              <template v-if="sendingEmail">发送中…</template>
              <template v-else-if="emailCooldownSec > 0">{{ emailCooldownSec }}s 后重发</template>
              <template v-else>获取验证码</template>
            </button>
          </div>
          <div v-if="emailInfoMsg" id="cEmailHint" class="sms-hint-text">{{ emailInfoMsg }}</div>
        </div>

        <div v-if="routeRoomToken" class="invite-badge">
          已识别当前专属项目链接，登录后自动加入
        </div>

        <div v-if="emailErrorMsg" id="cEmailErr" class="error-text">{{ emailErrorMsg }}</div>

        <div class="modal-actions">
          <button id="cEmailSubmit" type="submit" class="btn-primary submit-btn" :disabled="loggingInEmail">
            {{ loggingInEmail ? '正在登录…' : '邮箱验证码登录并进入' }}
          </button>
        </div>
      </form>

      <div v-else id="qrPanel" class="qr-panel">
        <div class="qr-stage">
          <img
            v-if="qrImageUrl && !qrLoading"
            id="qrImg"
            :src="qrImageUrl"
            class="qr-img"
            alt="舰桥扫码登录二维码"
          />
          <div v-if="qrLoading" id="qrLoading" class="qr-loading">正在获取登录二维码…</div>
          <div v-if="qrExpired" id="qrOverlay" class="qr-overlay">
            <div id="qrOverlayText" class="qr-overlay-text">{{ qrStatusText }}</div>
            <button id="qrRefreshBtn" type="button" class="qr-refresh-btn" @click="startQrSession">
              点击刷新二维码
            </button>
          </div>
        </div>
        <div id="qrStatusBox" class="qr-status-box" :class="{ 'is-highlight': qrHighlight }">
          <div id="qrStatusText" class="qr-status-text">{{ qrStatusText }}</div>
          <div v-if="qrCountdownSec > 0 && !qrExpired" id="qrCountdown" class="qr-countdown">
            有效期剩余 {{ qrCountdownSec }} 秒
          </div>
        </div>
        <div class="qr-sub-tip">支持管理员与客户账号扫码，电脑端退出不影响手机登录态</div>
      </div>
    </div>

    <InviteUrlModal
      v-if="inviteModalOpen"
      :mode="inviteModalMode"
      :phone="normalizePhoneInput(phone)"
      :email="normalizeEmailInput(email)"
      :initial-url="inviteModalMode === 'email' ? pendingInviteEmailInput : pendingInviteInput"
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
  gap: 14px;
  padding: calc(20px + env(safe-area-inset-top)) calc(16px + env(safe-area-inset-right))
    calc(24px + env(safe-area-inset-bottom)) calc(16px + env(safe-area-inset-left));
  background: var(--bg);
}

.app-entry-wrap.is-modal-overlay {
  position: fixed;
  inset: 0;
  min-height: 0;
  z-index: 60;
  background: rgba(0, 0, 0, 0.56);
  backdrop-filter: blur(3px);
  -webkit-backdrop-filter: blur(3px);
  overflow-y: auto;
}

.app-entry-wrap.is-modal-overlay :deep(.modal-backdrop) {
  z-index: 70;
}

.app-entry-card {
  position: relative;
  width: 100%;
  max-width: 400px;
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 20px;
  padding: 26px 22px;
  box-shadow: var(--shadow);
}

.app-entry-wrap.is-modal-overlay .app-entry-card {
  box-shadow: var(--modal-shadow);
}

.login-modal-close-btn {
  position: absolute;
  top: 14px;
  right: 14px;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-muted);
  font-size: 22px;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}

.login-modal-close-btn:hover {
  background: var(--surface-hover);
  color: var(--text);
}

.login-prompt-banner {
  margin-bottom: 14px;
  padding: 9px 12px;
  border-radius: 10px;
  font-size: 12.5px;
  font-weight: 500;
  line-height: 1.45;
  color: var(--text);
  background: var(--accent-soft);
  border: 1px solid rgba(7, 193, 96, 0.32);
}

.app-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 18px;
}

.app-brand img {
  width: 46px;
  height: 46px;
  border-radius: 12px;
  object-fit: cover;
  box-shadow: 0 4px 14px rgba(12, 20, 56, 0.24);
  flex-shrink: 0;
}

.app-brand h1 {
  font-size: 19px;
  font-weight: 700;
  color: var(--text);
}

.app-brand p {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}

.entry-tabs {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 4px;
  padding: 4px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
  border-radius: 11px;
  margin-bottom: 18px;
}

.entry-tab {
  min-width: 0;
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 12.5px;
  font-weight: 600;
  padding: 8px 4px;
  border-radius: 8px;
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: background 0.15s ease, color 0.15s ease;
}

@media (max-width: 360px) {
  .entry-tab {
    font-size: 12px;
    padding: 7px 2px;
  }
}

.entry-tab.active {
  background: var(--surface);
  color: var(--accent);
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.1);
}

.invite-badge {
  margin-bottom: 10px;
  padding: 8px 10px;
  border-radius: 9px;
  font-size: 12px;
  color: var(--accent);
  background: var(--accent-soft);
  border: 1px solid rgba(7, 193, 96, 0.3);
}

.submit-btn {
  width: 100%;
  padding: 11px;
}

.qr-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.qr-stage {
  width: 216px;
  height: 216px;
  margin: 4px auto 14px;
  position: relative;
  border-radius: 14px;
  background: #ffffff;
  border: 1px solid var(--border);
  padding: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  box-shadow: 0 2px 10px rgba(15, 23, 42, 0.06);
}

.qr-img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: contain;
}

.qr-loading {
  font-size: 13px;
  color: #64748b;
  font-weight: 500;
}

.qr-overlay {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.78);
  backdrop-filter: blur(2px);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 16px;
  color: #ffffff;
}

.qr-overlay-text {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.45;
}

.qr-refresh-btn {
  border: none;
  border-radius: 999px;
  background: var(--accent);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
  padding: 8px 16px;
  cursor: pointer;
}

.qr-refresh-btn:hover {
  background: var(--accent-hover);
}

.qr-status-box {
  width: 100%;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--surface-subtle);
  border: 1px solid var(--border);
  transition: background 0.18s ease, border-color 0.18s ease;
}

.qr-status-box.is-highlight {
  background: var(--accent-soft);
  border-color: rgba(7, 193, 96, 0.42);
}

.qr-status-text {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text);
  line-height: 1.45;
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
  line-height: 1.5;
}
</style>
