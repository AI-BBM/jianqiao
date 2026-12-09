import { createApp } from 'vue';
import App from './App.vue';
import { router } from './router.js';
import { registerOfflineServiceWorker } from './utils/offline.js';
import './styles/tokens.css';
import './styles/legacy.css';
import './styles/markdown.css';
import './styles/landing.css';

const app = createApp(App);
app.use(router);
app.mount('#app');

registerOfflineServiceWorker();
