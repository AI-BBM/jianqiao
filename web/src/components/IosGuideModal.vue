<script setup>
const emit = defineEmits(['close']);
</script>

<template>
  <div id="iosInstallModal" class="modal-backdrop" @click.self="emit('close')">
    <div class="modal-card">
      <h3>iPhone / iPad 安装舰桥桌面版并开启锁屏通知</h3>
      <p>iOS 16.4+ 需先将页面添加到主屏幕，才能开启全屏桌面体验与锁屏消息推送提醒：</p>
      <ol class="ios-guide-steps">
        <li>使用 <strong>Safari 浏览器</strong>打开本页面（如在微信中，请先点击右上角「⋯」→「在默认浏览器中打开」）。</li>
        <li>点击 Safari 底部工具栏的 <strong>「分享」按钮（□↑）</strong>。</li>
        <li>在菜单中选择 <strong>「添加到主屏幕」</strong>，点击右上角「添加」。</li>
        <li>从手机桌面打开「舰桥」图标，进入底部「配置」→「推送通知」开启提醒即可。</li>
      </ol>
      <div class="modal-actions">
        <button id="closeIosInstallBtn" type="button" class="btn-primary" @click="emit('close')">我知道了</button>
      </div>
    </div>
  </div>
</template>
