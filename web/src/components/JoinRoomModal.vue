<script setup>
import { ref } from 'vue';
import { extractRoomTokenFromInput } from '../utils/onboarding.js';

const emit = defineEmits(['close', 'join']);

const rawInput = ref('');
const errorMsg = ref('');

function handleSubmit() {
  errorMsg.value = '';
  const token = extractRoomTokenFromInput(rawInput.value);
  if (!token) {
    errorMsg.value = '请粘贴有效的聊天室链接（如 https://chat.aibbm.cn/r/xxxxxxxx）或房间编号';
    return;
  }
  emit('join', token);
}
</script>

<template>
  <div id="joinRoomModal" class="modal-backdrop" @click.self="emit('close')">
    <div class="modal-card">
      <h3>加入其他聊天室</h3>
      <p>粘贴收到的聊天室链接（或链接末尾编号），即可直接添加到会话列表并一键切换。</p>
      <div class="field">
        <label for="joinRoomInput">聊天室链接</label>
        <input
          id="joinRoomInput"
          v-model="rawInput"
          type="text"
          placeholder="例如：https://chat.aibbm.cn/r/xxxxxxxx"
          @keyup.enter="handleSubmit"
        />
      </div>
      <div v-if="errorMsg" id="joinRoomErr" class="error-text">{{ errorMsg }}</div>
      <div class="modal-actions">
        <button id="cancelJoinRoomBtn" type="button" class="btn-secondary" @click="emit('close')">取消</button>
        <button id="confirmJoinRoomBtn" type="button" class="btn-primary" @click="handleSubmit">加入并切换</button>
      </div>
    </div>
  </div>
</template>
