import { h } from 'vue';
import { createRouter, createWebHistory } from 'vue-router';

const EmptyView = { render: () => h('div') };

export const router = createRouter({
  history: createWebHistory('/'),
  routes: [
    { path: '/', name: 'home', component: EmptyView },
    { path: '/app', name: 'app', component: EmptyView },
    { path: '/app/', redirect: '/app' },
    { path: '/r/:token', name: 'room', component: EmptyView },
    { path: '/:pathMatch(.*)*', redirect: '/app' }
  ]
});
