<script setup>
import { ref } from 'vue';
import { updateUserNickname } from '../api/client.js';
import { MAX_NICKNAME_LENGTH, validateNicknameInput } from '../utils/onboarding.js';

const props = defineProps({
  initialNickname: { type: String, default: '' },
  dismissible: { type: Boolean, default: false }
});

const emit = defineEmits(['saved', 'close']);

const nickname = ref(props.initialNickname || '');
const errorMsg = ref('');
const saving = ref(false);

async function handleSave() {
  if (saving.value) return;
  errorMsg.value = '';
  const check = validateNicknameInput(nickname.value);
  if (!check.valid) {
    errorMsg.value = check.errorMessage;
    return;
  }
  saving.value = true;
  try {
    const res = await updateUserNickname(check.normalized);
    if (!res.ok) {
      errorMsg.value = res.error || '保存昵称失败，请重试';
      return;
    }
    emit('saved', { nickname: res.nickname || check.normalized, user: res.user });
  } catch (err) {
    errorMsg.value = `网络异常：${err?.message || '请稍后重试'}`;
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <div class="modal-backdrop" @click.self="dismissible && emit('close')">
    <div class="modal-card">
      <h3 class="modal-title">{{ dismissible ? '修改称呼 / 昵称' : '请设置您的称呼' }}</h3>
      <p class="modal-desc">
        {{
          dismissible
            ? '修改后的称呼将同步展示在您加入的全部项目聊天室中（请勿包含完整手机号）。'
            : '首次登录请设置您在项目沟通中的称呼或昵称，方便团队成员识别与 @ 提醒（请勿包含完整手机号）。'
        }}
      </p>
      <div class="field">
        <input
          v-model="nickname"
          type="text"
          class="modal-input"
          :maxlength="MAX_NICKNAME_LENGTH"
          placeholder="例如：张总 / 李老师 / 王工"
          autofocus
          @keyup.enter="handleSave"
        />
      </div>
      <p v-if="errorMsg" class="modal-error">{{ errorMsg }}</p>
      <div class="modal-actions">
        <button v-if="dismissible" type="button" class="btn-secondary" :disabled="saving" @click="emit('close')">
          取消
        </button>
        <button type="button" class="btn-primary" :disabled="saving" @click="handleSave">
          {{ saving ? '正在保存…' : dismissible ? '保存修改' : '保存并进入' }}
        </button>
      </div>
    </div>
  </div>
</template>
