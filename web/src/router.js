import { h } from 'vue';
import { createMemoryHistory, createRouter, createWebHistory } from 'vue-router';

const EmptyView = { render: () => h('div') };

export const appRoutes = [
  { path: '/', name: 'home', component: EmptyView },
  { path: '/app', name: 'app', component: EmptyView },
  { path: '/r/:token', name: 'room', component: EmptyView },
  { path: '/:pathMatch(.*)*', redirect: '/app' }
];

export function createAppRouter(
  history = typeof window !== 'undefined' ? createWebHistory('/') : createMemoryHistory('/')
) {
  return createRouter({
    history,
    routes: appRoutes
  });
}

export const router = createAppRouter();
export default router;
