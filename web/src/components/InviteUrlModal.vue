<script setup>
import { computed, ref } from 'vue';
import { sendEmailCode, sendSmsCode } from '../api/client.js';
import {
  extractRoomTokenFromInput,
  formatEmailAuthError,
  normalizeEmailInput
} from '../utils/onboarding.js';

const props = defineProps({
  mode: {
    type: String,
    default: 'phone',
    validator: (v) => v === 'phone' || v === 'email'
  },
  phone: { type: String, default: '' },
  email: { type: String, default: '' },
  initialUrl: { type: String, default: '' },
  initialError: { type: String, default: '' }
});

const emit = defineEmits(['close', 'sent']);

const isEmailMode = computed(() => props.mode === 'email');
const roomInput = ref(props.initialUrl || '');
const errorText = ref(props.initialError || '');
const submitting = ref(false);

async function submitInvite() {
  if (submitting.value) return;
  const raw = String(roomInput.value || '').trim();
  const token = extractRoomTokenFromInput(raw);
  if (!raw || !token) {
    errorText.value = '请粘贴有效的专属项目/房间链接（如 https://chat.aibbm.cn/r/xxxx）';
    return;
  }
  errorText.value = '';
  submitting.value = true;
  try {
    if (isEmailMode.value) {
      const normEmail = normalizeEmailInput(props.email);
      const res = await sendEmailCode({
        email: normEmail,
        roomUrlOrToken: raw
      });
      if (res.ok) {
        emit('sent', { mode: 'email', email: normEmail, roomUrlOrToken: raw, result: res });
        return;
      }
      errorText.value = formatEmailAuthError(res, '专属链接无效或已归档，请核对后重新输入');
      return;
    }

    const res = await sendSmsCode({
      phone: props.phone,
      roomUrlOrToken: raw
    });
    if (res.ok) {
      emit('sent', { mode: 'phone', phone: props.phone, roomUrlOrToken: raw, result: res });
      return;
    }
    errorText.value = res.error || '专属链接无效或已归档，请核对后重新输入';
  } catch (err) {
    errorText.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <div class="modal-backdrop" @click.self="!submitting && emit('close')">
    <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="inviteModalTitle">
      <h2 id="inviteModalTitle" class="modal-title">绑定专属项目链接</h2>
      <p class="modal-desc">
        <template v-if="isEmailMode">
          该邮箱尚未绑定项目，请粘贴收到的专属项目/房间 URL 链接后自动发送邮箱验证码：
        </template>
        <template v-else>
          该手机号尚未绑定项目，请粘贴收到的专属项目/房间 URL 链接后自动获取验证码：
        </template>
      </p>
      <input
        v-model="roomInput"
        type="text"
        class="modal-input"
        placeholder="https://chat.aibbm.cn/r/xxxx"
        autocomplete="off"
        @keydown.enter.prevent="submitInvite"
      />
      <p v-if="errorText" class="modal-error">{{ errorText }}</p>
      <div class="modal-actions">
        <button type="button" class="btn btn-ghost" :disabled="submitting" @click="emit('close')">取消</button>
        <button type="button" class="btn btn-primary" :disabled="submitting" @click="submitInvite">
          {{ submitting ? '发送中…' : '确认并发送验证码' }}
        </button>
      </div>
    </div>
  </div>
</template>
