import { createApp } from 'vue';
import App from './App.vue';
import { router } from './router.js';
import { registerOfflineServiceWorker } from './utils/offline.js';
import { parseStandaloneVideoLocation } from './utils/videoPlayer.js';
import './styles/tokens.css';
import './styles/legacy.css';
import './styles/markdown.css';
import './styles/landing.css';

const app = createApp(App);
app.use(router);

// Wait for vue-router initial resolution before mounting so App.vue never mounts
// ChatShellApp prematurely on START_LOCATION (e.g. standalone video windows).
router.isReady().finally(() => {
  app.mount('#app');
});

const isStandaloneVideoWindow =
  typeof window !== 'undefined' && Boolean(parseStandaloneVideoLocation(window.location));
if (!isStandaloneVideoWindow) {
  registerOfflineServiceWorker();
}
