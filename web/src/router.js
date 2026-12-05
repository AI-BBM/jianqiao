import { h } from 'vue';
import { createMemoryHistory, createRouter, createWebHistory } from 'vue-router';

const EmptyView = { render: () => h('div') };

export const appRoutes = [
  { path: '/', name: 'home', alias: ['/home', '/download-page'], component: EmptyView },
  { path: '/app', name: 'app', component: EmptyView },
  { path: '/r/:token', name: 'room', component: EmptyView },
  { path: '/:pathMatch(.*)*', redirect: '/app' }
];

export function createAppRouter(
  history = typeof window !== 'undefined' ? createWebHistory('/') : createMemoryHistory('/')
) {
  return createRouter({
    history,
    routes: appRoutes,
    scrollBehavior(to) {
      if (to.hash) {
        return { el: to.hash, behavior: 'smooth', top: 88 };
      }
      return { top: 0 };
    }
  });
}

export const router = createAppRouter();
export default router;
