<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import ChatShellApp from './components/ChatShellApp.vue';
import OfficialLandingPage from './components/OfficialLandingPage.vue';
import VideoPlayerWindow from './components/VideoPlayerWindow.vue';
import { APP_PAGE_TITLE, LANDING_PAGE_TITLE } from './utils/landing.js';
import { resolveTheme, THEME_STORAGE_KEY } from './utils/navigation.js';
import { resolveAppShellView } from './utils/videoPlayer.js';

const route = useRoute();
const router = useRouter();

const appView = computed(() =>
  resolveAppShellView(route, typeof window !== 'undefined' ? window.location : null)
);
const standaloneVideoParams = computed(() => appView.value.video);
const isLandingRoute = computed(() => appView.value.view === 'landing');
const themePreference = ref('system');
const effectiveTheme = ref('light');
let darkMediaQuery = null;

function syncDocumentChrome() {
  if (appView.value.view === 'pending') {
    return;
  }
  const standaloneVideo = standaloneVideoParams.value;
  if (appView.value.view === 'video' && standaloneVideo) {
    document.documentElement.dataset.page = 'video-player';
    document.title = `${standaloneVideo.fileName} - 舰桥视频播放`;
    const meta = document.getElementById('themeColorMeta');
    if (meta) {
      meta.setAttribute('content', '#0b0e14');
    }
    return;
  }
  const isLanding = isLandingRoute.value;
  document.documentElement.dataset.page = isLanding ? 'landing' : 'app';
  document.title = isLanding ? LANDING_PAGE_TITLE : APP_PAGE_TITLE;

  const meta = document.getElementById('themeColorMeta');
  if (meta) {
    if (isLanding) {
      meta.setAttribute('content', effectiveTheme.value === 'dark' ? '#000000' : '#ffffff');
    } else {
      meta.setAttribute('content', effectiveTheme.value === 'dark' ? '#111111' : '#ededed');
    }
  }
}

function applyThemePreference(pref, persist = true) {
  const sysDark = Boolean(darkMediaQuery?.matches);
  const resolved = resolveTheme(pref, sysDark);
  themePreference.value = resolved.preference;
  effectiveTheme.value = resolved.effective;
  document.documentElement.dataset.theme = resolved.effective;
  if (persist) {
    try {
      localStorage.setItem(THEME_STORAGE_KEY, resolved.preference);
    } catch {}
  }
  syncDocumentChrome();
}

function onSystemThemeChange() {
  if (themePreference.value === 'system') {
    applyThemePreference('system', false);
  }
}

function handleOpenWebApp() {
  router.push('/app').catch(() => {});
}

watch(appView, () => {
  syncDocumentChrome();
});

onMounted(() => {
  try {
    darkMediaQuery = window.matchMedia?.('(prefers-color-scheme: dark)') || null;
    darkMediaQuery?.addEventListener?.('change', onSystemThemeChange);
  } catch {}

  let savedTheme = 'system';
  try {
    savedTheme = localStorage.getItem(THEME_STORAGE_KEY) || 'system';
  } catch {}
  applyThemePreference(savedTheme, false);
});

onBeforeUnmount(() => {
  try {
    darkMediaQuery?.removeEventListener?.('change', onSystemThemeChange);
  } catch {}
});
</script>

<template>
  <VideoPlayerWindow
    v-if="appView.view === 'video' && standaloneVideoParams"
    mode="standalone"
    :src="standaloneVideoParams.src"
    :download-url="standaloneVideoParams.downloadUrl"
    :room-token="standaloneVideoParams.roomToken"
    :attachment-id="standaloneVideoParams.attachmentId"
    :file-name="standaloneVideoParams.fileName"
  />
  <OfficialLandingPage
    v-else-if="appView.view === 'landing'"
    :theme-preference="themePreference"
    :effective-theme="effectiveTheme"
    @select-theme="(pref) => applyThemePreference(pref, true)"
    @open-app="handleOpenWebApp"
  />
  <ChatShellApp v-else-if="appView.view === 'chat'" />
</template>
