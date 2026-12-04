<script setup>
import { ref } from 'vue';
import { updateUserNickname } from '../api/client.js';
import { MAX_NICKNAME_LENGTH, validateNicknameInput } from '../utils/onboarding.js';

const emit = defineEmits(['saved']);

const nickname = ref('');
const errorText = ref('');
const saving = ref(false);

async function submitNickname() {
  if (saving.value) return;
  const check = validateNicknameInput(nickname.value);
  if (!check.valid) {
    errorText.value = check.errorMessage;
    return;
  }
  errorText.value = '';
  saving.value = true;
  try {
    const res = await updateUserNickname(check.normalized);
    if (!res.ok) {
      errorText.value = res.error || '保存昵称失败，请重试';
      return;
    }
    emit('saved', { nickname: res.nickname || check.normalized });
  } catch (err) {
    errorText.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <div class="modal-backdrop">
    <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="nickModalTitle">
      <h2 id="nickModalTitle" class="modal-title">设置您的称呼 / 昵称</h2>
      <p class="modal-desc">
        首次登录请设置您的称呼或昵称，方便项目成员识别您（1~32 字符，不可包含完整 11 位手机号）：
      </p>
      <input
        v-model="nickname"
        type="text"
        class="modal-input"
        :maxlength="MAX_NICKNAME_LENGTH"
        placeholder="例如：王总 / 李老师"
        autocomplete="nickname"
        @keydown.enter.prevent="submitNickname"
      />
      <p v-if="errorText" class="modal-error">{{ errorText }}</p>
      <div class="modal-actions">
        <button type="button" class="btn btn-primary" :disabled="saving" @click="submitNickname">
          {{ saving ? '保存中…' : '保存并进入' }}
        </button>
      </div>
    </div>
  </div>
</template>
