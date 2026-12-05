<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import {
  buildAndroidDownloadAbsoluteUrl,
  FAQ_ITEMS,
  FEATURE_HIGHLIGHTS,
  fetchClientVersion,
  GUIDE_TABS,
  HERO_PREVIEW_ROOMS,
  normalizeClientVersionPayload,
  TAGLINE_SEGMENTS
} from '../utils/landing.js';
import { generateQrSvg } from '../utils/qrcode.js';

const props = defineProps({
  themePreference: {
    type: String,
    default: 'system'
  },
  effectiveTheme: {
    type: String,
    default: 'light'
  }
});

const emit = defineEmits(['select-theme', 'open-app']);

const navLinks = [
  { id: 'features', label: '核心特性', href: '#features' },
  { id: 'download', label: '下载客户端', href: '#download' },
  { id: 'guide', label: '上手指南', href: '#guide' },
  { id: 'faq', label: '常见问题', href: '#faq' }
];

const mobileMenuOpen = ref(false);
const activeSection = ref('features');
const activeGuideId = ref(GUIDE_TABS[0].id);
const openFaqIds = ref([FAQ_ITEMS[0].id]);

const loadingVersions = ref(true);
const versionSource = ref('fallback');
const clientVersions = ref(normalizeClientVersionPayload(null));
const androidShaOpen = ref(false);
const desktopShaOpen = ref(false);
const copiedKey = ref('');
let copiedTimer = null;

const taglineRef = ref(null);
const taglineLitCount = ref(0);
const revealedSections = ref({
  features: false,
  download: false,
  guide: false,
  faq: false,
  closing: false
});

let revealObserver = null;
let navObserver = null;
let taglineObserver = null;
let taglineVisible = false;
let scrollRafId = null;

const activeGuideTab = computed(
  () => GUIDE_TABS.find((t) => t.id === activeGuideId.value) || GUIDE_TABS[0]
);

const androidDownloadAbsoluteUrl = computed(() => {
  const origin = typeof window !== 'undefined' ? window.location.origin : '';
  return buildAndroidDownloadAbsoluteUrl(origin);
});

const androidQrSvg = computed(() =>
  generateQrSvg(androidDownloadAbsoluteUrl.value, {
    margin: 3,
    darkColor: '#111111',
    lightColor: '#FFFFFF',
    label: '手机扫一扫下载舰桥安卓 APK'
  })
);

function toggleTheme() {
  const next = props.effectiveTheme === 'dark' ? 'light' : 'dark';
  emit('select-theme', next);
}

function openWebApp() {
  mobileMenuOpen.value = false;
  emit('open-app');
}

function scrollToSection(sectionId) {
  mobileMenuOpen.value = false;
  if (typeof document === 'undefined') return;
  const el = document.getElementById(sectionId);
  if (!el) return;
  const prefersReduced =
    typeof window !== 'undefined' &&
    window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  el.scrollIntoView({ behavior: prefersReduced ? 'auto' : 'smooth', block: 'start' });
}

function jumpToIphoneGuide() {
  activeGuideId.value = 'iphone';
  scrollToSection('guide');
}

function toggleFaq(id) {
  if (openFaqIds.value.includes(id)) {
    openFaqIds.value = openFaqIds.value.filter((item) => item !== id);
  } else {
    openFaqIds.value = [...openFaqIds.value, id];
  }
}

async function copySha256(key, value) {
  if (!value) return;
  try {
    if (navigator?.clipboard?.writeText) {
      await navigator.clipboard.writeText(value);
    } else {
      const textarea = document.createElement('textarea');
      textarea.value = value;
      textarea.setAttribute('readonly', '');
      textarea.style.position = 'fixed';
      textarea.style.opacity = '0';
      document.body.appendChild(textarea);
      textarea.select();
      document.execCommand('copy');
      document.body.removeChild(textarea);
    }
    copiedKey.value = key;
    if (copiedTimer) clearTimeout(copiedTimer);
    copiedTimer = setTimeout(() => {
      copiedKey.value = '';
    }, 2200);
  } catch {
    copiedKey.value = '';
  }
}

function updateTaglineProgress() {
  scrollRafId = null;
  const el = taglineRef.value;
  if (!el || typeof window === 'undefined') return;
  const rect = el.getBoundingClientRect();
  const vh = window.innerHeight || 800;
  // Smoothly illuminate segments from when section enters lower 82% of viewport until upper 34%
  const startY = vh * 0.84;
  const endY = vh * 0.28;
  const progress = Math.max(0, Math.min(1, (startY - rect.top) / (startY - endY + rect.height * 0.35)));
  const count = Math.round(progress * TAGLINE_SEGMENTS.length);
  taglineLitCount.value = Math.max(taglineLitCount.value, count);
}

function scheduleTaglineUpdate() {
  if (!taglineVisible || scrollRafId !== null) return;
  scrollRafId = window.requestAnimationFrame(updateTaglineProgress);
}

function onKeydown(e) {
  if (e.key === 'Escape' && mobileMenuOpen.value) {
    mobileMenuOpen.value = false;
  }
}

async function loadVersions() {
  loadingVersions.value = true;
  const result = await fetchClientVersion();
  clientVersions.value = result.data;
  versionSource.value = result.source;
  loadingVersions.value = false;
}

onMounted(() => {
  loadVersions();
  window.addEventListener('keydown', onKeydown);

  const prefersReduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  if (prefersReduced || typeof IntersectionObserver === 'undefined') {
    revealedSections.value = {
      features: true,
      download: true,
      guide: true,
      faq: true,
      closing: true
    };
    taglineLitCount.value = TAGLINE_SEGMENTS.length;
    return;
  }

  // One-shot section scroll reveals
  revealObserver = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) {
          const key = entry.target.getAttribute('data-reveal-section');
          if (key) {
            revealedSections.value = { ...revealedSections.value, [key]: true };
          }
          revealObserver.unobserve(entry.target);
        }
      }
    },
    { threshold: 0.12, rootMargin: '0px 0px -48px 0px' }
  );

  document.querySelectorAll('[data-reveal-section]').forEach((node) => {
    revealObserver.observe(node);
  });

  // Active nav indicator
  navObserver = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting && entry.target.id) {
          activeSection.value = entry.target.id;
        }
      }
    },
    { rootMargin: '-30% 0px -55% 0px', threshold: 0 }
  );

  for (const link of navLinks) {
    const target = document.getElementById(link.id);
    if (target) navObserver.observe(target);
  }

  // Tagline sequential reveal via IntersectionObserver + rAF-throttled scroll while visible
  if (taglineRef.value) {
    taglineObserver = new IntersectionObserver(
      (entries) => {
        const entry = entries[0];
        taglineVisible = Boolean(entry?.isIntersecting);
        if (taglineVisible) {
          updateTaglineProgress();
          window.addEventListener('scroll', scheduleTaglineUpdate, { passive: true });
        } else {
          window.removeEventListener('scroll', scheduleTaglineUpdate);
        }
      },
      { threshold: 0, rootMargin: '120px 0px 120px 0px' }
    );
    taglineObserver.observe(taglineRef.value);
  }
});

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown);
  window.removeEventListener('scroll', scheduleTaglineUpdate);
  if (scrollRafId !== null) window.cancelAnimationFrame(scrollRafId);
  if (copiedTimer) clearTimeout(copiedTimer);
  revealObserver?.disconnect();
  navObserver?.disconnect();
  taglineObserver?.disconnect();
});
</script>

<template>
  <div class="lp-root">
    <a class="lp-skip-link" href="#main-content">跳至正文</a>

    <!-- Floating Translucent Top Navbar -->
    <header class="lp-header" role="banner">
      <nav class="lp-nav" aria-label="官网主导航">
        <a
          class="lp-brand"
          href="#top"
          aria-label="舰桥首页"
          @click.prevent="scrollToSection('top')"
        >
          <span class="lp-brand-mark" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none">
              <path
                d="M4.5 14.5C4.5 9.8 7.9 6 12 6s7.5 3.8 7.5 8.5"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
              />
              <path
                d="M3 16.5h18"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
              />
              <circle cx="12" cy="11.5" r="2" fill="currentColor" />
            </svg>
          </span>
          <span class="lp-brand-name">舰桥</span>
        </a>

        <div class="lp-nav-links">
          <a
            v-for="link in navLinks"
            :key="link.id"
            :href="link.href"
            class="lp-nav-link"
            :class="{ 'is-active': activeSection === link.id }"
            :aria-current="activeSection === link.id ? 'location' : undefined"
            @click.prevent="scrollToSection(link.id)"
          >
            {{ link.label }}
          </a>
        </div>

        <div class="lp-nav-actions">
          <button
            type="button"
            class="lp-icon-btn"
            :aria-label="effectiveTheme === 'dark' ? '切换至浅色外观' : '切换至深色外观'"
            :title="effectiveTheme === 'dark' ? '切换浅色外观' : '切换深色外观'"
            @click="toggleTheme"
          >
            <svg
              v-if="effectiveTheme === 'dark'"
              viewBox="0 0 24 24"
              width="18"
              height="18"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <circle cx="12" cy="12" r="4" />
              <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" />
            </svg>
            <svg
              v-else
              viewBox="0 0 24 24"
              width="18"
              height="18"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M21 12.79A9 9 0 1 1 11.21 3a7 7 0 0 0 9.79 9.79z" />
            </svg>
          </button>

          <a href="/app" class="lp-btn lp-btn-primary lp-btn-nav" @click.prevent="openWebApp">
            打开网页版
          </a>

          <button
            type="button"
            class="lp-icon-btn lp-menu-toggle"
            :class="{ 'is-open': mobileMenuOpen }"
            :aria-expanded="mobileMenuOpen ? 'true' : 'false'"
            aria-controls="mobileNavDrawer"
            aria-label="展开或收起导航菜单"
            @click="mobileMenuOpen = !mobileMenuOpen"
          >
            <span class="lp-burger-line lp-burger-top" />
            <span class="lp-burger-line lp-burger-mid" />
            <span class="lp-burger-line lp-burger-bot" />
          </button>
        </div>
      </nav>
    </header>

    <!-- Full-Height Frosted Mobile Drawer -->
    <div
      id="mobileNavDrawer"
      class="lp-mobile-drawer"
      :class="{ 'is-open': mobileMenuOpen }"
      :aria-hidden="!mobileMenuOpen"
    >
      <div class="lp-mobile-drawer-inner">
        <a
          v-for="(link, index) in navLinks"
          :key="link.id"
          :href="link.href"
          class="lp-mobile-link"
          :style="{ '--stagger': `${Math.min(index * 60, 360)}ms` }"
          @click.prevent="scrollToSection(link.id)"
        >
          <span>{{ link.label }}</span>
          <svg
            viewBox="0 0 24 24"
            width="18"
            height="18"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path d="M9 18l6-6-6-6" />
          </svg>
        </a>

        <div class="lp-mobile-actions" :style="{ '--stagger': '240ms' }">
          <a href="/app" class="lp-btn lp-btn-primary lp-btn-block" @click.prevent="openWebApp">
            立即打开网页版
          </a>
          <a
            href="#download"
            class="lp-btn lp-btn-secondary lp-btn-block"
            @click.prevent="scrollToSection('download')"
          >
            下载客户端
          </a>
        </div>
      </div>
    </div>

    <main id="main-content" class="lp-main">
      <!-- Section 1: Hero -->
      <section id="top" class="lp-hero">
        <div class="lp-container lp-hero-copy">
          <div class="lp-eyebrow-pill">
            <span class="lp-status-dot" aria-hidden="true" />
            <span v-if="loadingVersions" class="lp-skeleton lp-skeleton-pill" aria-label="正在获取最新版本" />
            <span v-else>
              四端实时同步 · 最新版本 Android {{ clientVersions.android.version }} / Windows
              {{ clientVersions.desktop.version }}
            </span>
          </div>

          <h1 class="lp-hero-title">
            项目沟通与交付，<br />
            四端同频直达
          </h1>

          <p class="lp-hero-sub">
            面向软件定制与工程协作的专属实时工作台。电脑桌面端、安卓原生应用、浏览器与
            iPhone 主屏幕全端覆盖，让需求评审、原型确认与文件交付始终清晰高效。
          </p>

          <div class="lp-hero-cta-group">
            <a href="/app" class="lp-btn lp-btn-primary lp-btn-hero" @click.prevent="openWebApp">
              <span>立即打开网页版</span>
              <svg
                viewBox="0 0 24 24"
                width="18"
                height="18"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="M5 12h14M13 6l6 6-6 6" />
              </svg>
            </a>

            <a
              href="#download"
              class="lp-btn lp-btn-secondary lp-btn-hero"
              @click.prevent="scrollToSection('download')"
            >
              <span>下载客户端</span>
              <span v-if="!loadingVersions" class="lp-btn-badge">
                {{ clientVersions.android.version }}
              </span>
            </a>
          </div>

          <ul class="lp-proof-strip" aria-label="服务特性摘要">
            <li>HTTPS 全链路加密</li>
            <li>按项目独立空间隔离</li>
            <li>凭专属链接即刻加入</li>
          </ul>
        </div>

        <!-- High-Fidelity Pure HTML/CSS Product Interface Preview -->
        <div class="lp-container">
          <div class="lp-preview-frame" role="region" aria-label="舰桥工作台界面预览">
            <div class="lp-preview-topbar">
              <div class="lp-preview-dots" aria-hidden="true">
                <span />
                <span />
                <span />
              </div>
              <div class="lp-preview-title">舰桥工作台 · 华东智慧园区一期交付</div>
              <div class="lp-preview-conn">
                <span class="lp-status-dot" aria-hidden="true" />
                <span>实时同步中</span>
              </div>
            </div>

            <div class="lp-preview-body">
              <!-- Sidebar Preview -->
              <aside class="lp-preview-sidebar" aria-label="置顶会话列表示例">
                <div class="lp-preview-search">搜索项目或联系人</div>
                <div
                  v-for="room in HERO_PREVIEW_ROOMS"
                  :key="room.id"
                  class="lp-preview-room"
                  :class="{ 'is-pinned': room.pinned, 'is-active': room.active }"
                >
                  <span
                    class="lp-preview-avatar"
                    :style="{ backgroundColor: room.avatarBg }"
                    aria-hidden="true"
                  >
                    {{ room.avatar }}
                  </span>
                  <div class="lp-preview-room-meta">
                    <div class="lp-preview-room-head">
                      <span class="lp-preview-room-name">{{ room.title }}</span>
                      <span class="lp-preview-room-time">{{ room.time }}</span>
                    </div>
                    <div class="lp-preview-room-foot">
                      <span class="lp-preview-room-msg">{{ room.preview }}</span>
                      <span v-if="room.pinned" class="lp-pin-tag">置顶</span>
                      <span v-if="room.unread > 0" class="lp-unread-pill">{{ room.unread }}</span>
                    </div>
                  </div>
                </div>
              </aside>

              <!-- Chat Stream Preview -->
              <div class="lp-preview-chat">
                <div class="lp-preview-msg">
                  <span class="lp-preview-avatar lp-avatar-sm" style="background-color: #07c160" aria-hidden="true">
                    林
                  </span>
                  <div class="lp-preview-msg-body">
                    <div class="lp-preview-sender">
                      <span>林工</span>
                      <span class="lp-sender-role">项目交付</span>
                      <span class="lp-msg-time">10:16</span>
                    </div>
                    <div class="lp-preview-bubble">
                      <span class="lp-mention">@周经理</span> 本周移动端验收图与模块排期已整理完毕，图片支持双指放大看细节，宽表格可左右滑动或全屏核对。
                    </div>
                    <!-- Mini Pure CSS High-Res Chart Preview Card -->
                    <div class="lp-preview-media-card">
                      <div class="lp-preview-media-head">
                        <span>模块验收进度对比图.png</span>
                        <span class="lp-mini-chip">高清原图</span>
                      </div>
                      <div class="lp-mini-bars" aria-hidden="true">
                        <div class="lp-mini-bar-row">
                          <span>登录鉴权</span>
                          <div class="lp-mini-track"><i style="width: 100%" /></div>
                          <b>100%</b>
                        </div>
                        <div class="lp-mini-bar-row">
                          <span>多端推送</span>
                          <div class="lp-mini-track"><i style="width: 94%" /></div>
                          <b>94%</b>
                        </div>
                        <div class="lp-mini-bar-row">
                          <span>报表导出</span>
                          <div class="lp-mini-track"><i style="width: 87%" /></div>
                          <b>87%</b>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>

                <!-- Mini Horizontally Scrollable Table Card -->
                <div class="lp-preview-msg">
                  <span class="lp-preview-avatar lp-avatar-sm" style="background-color: #2563eb" aria-hidden="true">
                    陈
                  </span>
                  <div class="lp-preview-msg-body">
                    <div class="lp-preview-sender">
                      <span>陈工</span>
                      <span class="lp-msg-time">10:18</span>
                    </div>
                    <div class="lp-preview-table-card">
                      <div class="lp-preview-table-head">
                        <span>联调验收里程碑</span>
                        <span class="lp-mini-chip">支持横滑与全屏</span>
                      </div>
                      <div class="lp-preview-table-scroll">
                        <table class="lp-mini-table">
                          <thead>
                            <tr>
                              <th>交付项</th>
                              <th>负责人</th>
                              <th>状态</th>
                              <th>验收节点</th>
                            </tr>
                          </thead>
                          <tbody>
                            <tr>
                              <td>安卓后台保活</td>
                              <td>陈工</td>
                              <td>已通过</td>
                              <td>周四 14:30</td>
                            </tr>
                            <tr>
                              <td>宽表全屏看表</td>
                              <td>林工</td>
                              <td>已通过</td>
                              <td>周五 11:00</td>
                            </tr>
                          </tbody>
                        </table>
                      </div>
                    </div>
                  </div>
                </div>

                <!-- Self Reply Bubble -->
                <div class="lp-preview-msg lp-preview-msg-me">
                  <div class="lp-preview-bubble lp-preview-bubble-me">
                    排期和实机数据核对无误，下午 15:30 准时过终版交付。
                  </div>
                  <span class="lp-preview-avatar lp-avatar-sm" style="background-color: #52525b" aria-hidden="true">
                    周
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 2: Core Outcome-Driven Highlights -->
      <section
        id="features"
        class="lp-section lp-reveal"
        :class="{ 'is-revealed': revealedSections.features }"
        data-reveal-section="features"
      >
        <div class="lp-container">
          <div class="lp-section-head">
            <span class="lp-section-kicker">核心能力</span>
            <h2 class="lp-section-title">专为项目交付打磨的每一处细节</h2>
            <p class="lp-section-desc">
              去掉繁杂社交干扰，只保留工程协作真正高频依赖的同步、看图、看表与文件沉淀能力。
            </p>
          </div>

          <div class="lp-feature-grid">
            <article v-for="item in FEATURE_HIGHLIGHTS" :key="item.id" class="lp-feature-card">
              <div class="lp-feature-icon" aria-hidden="true">
                <svg
                  v-if="item.icon === 'devices'"
                  viewBox="0 0 24 24"
                  width="22"
                  height="22"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <rect x="2" y="4" width="14" height="10" rx="2" />
                  <path d="M6 18h6M9 14v4" />
                  <rect x="16" y="9" width="6" height="11" rx="1.5" />
                </svg>
                <svg
                  v-else-if="item.icon === 'table'"
                  viewBox="0 0 24 24"
                  width="22"
                  height="22"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <rect x="3" y="4" width="18" height="16" rx="2" />
                  <path d="M3 10h18M9 4v16M15 10v10" />
                </svg>
                <svg
                  v-else-if="item.icon === 'key'"
                  viewBox="0 0 24 24"
                  width="22"
                  height="22"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <path d="M10 13a5 5 0 0 0 7.54.54l2.92-2.92a5 5 0 0 0-7.07-7.07l-1.67 1.67" />
                  <path d="M14 11a5 5 0 0 0-7.54-.54L3.54 13.38a5 5 0 0 0 7.07 7.07l1.66-1.66" />
                </svg>
                <svg
                  v-else
                  viewBox="0 0 24 24"
                  width="22"
                  height="22"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <path d="M3 7a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z" />
                  <path d="M12 11v5M9.5 13.5L12 11l2.5 2.5" />
                </svg>
              </div>
              <h3 class="lp-feature-title">{{ item.title }}</h3>
              <p class="lp-feature-desc">{{ item.description }}</p>
            </article>
          </div>
        </div>
      </section>

      <!-- Section 3: Scroll-Triggered Progressive Tagline Reveal (B11) -->
      <section class="lp-tagline-section" aria-label="舰桥核心价值宣言">
        <div class="lp-container">
          <p ref="taglineRef" class="lp-tagline-text">
            <span
              v-for="(seg, idx) in TAGLINE_SEGMENTS"
              :key="idx"
              class="lp-tagline-seg"
              :class="{ 'is-lit': idx < taglineLitCount }"
            >
              {{ seg }}
            </span>
          </p>
        </div>
      </section>

      <!-- Section 4: 4-Platform Dynamic Download Center -->
      <section
        id="download"
        class="lp-section lp-reveal"
        :class="{ 'is-revealed': revealedSections.download }"
        data-reveal-section="download"
      >
        <div class="lp-container">
          <div class="lp-section-head">
            <span class="lp-section-kicker">全平台下载</span>
            <h2 class="lp-section-title">一次绑定账号，四端无缝衔接</h2>
            <p class="lp-section-desc">
              页面自动对接官方版本服务获取最新安装包。电脑访客可直接扫描下方二维码在手机端快速安装。
            </p>
            <p v-if="!loadingVersions && versionSource === 'fallback'" class="lp-fallback-note">
              当前展示默认版本说明，点击下载按钮仍会自动获取服务端最新安装包。
            </p>
          </div>

          <div class="lp-download-grid">
            <!-- Android Native APK Card -->
            <article class="lp-download-card lp-download-card-featured">
              <div class="lp-download-card-top">
                <div class="lp-platform-header">
                  <div class="lp-platform-icon" aria-hidden="true">
                    <svg
                      viewBox="0 0 24 24"
                      width="22"
                      height="22"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.8"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                    >
                      <rect x="6" y="2.5" width="12" height="19" rx="2.5" />
                      <path d="M10 18h4" />
                    </svg>
                  </div>
                  <div>
                    <div class="lp-platform-title-row">
                      <h3 class="lp-platform-title">Android 原生客户端</h3>
                      <span v-if="loadingVersions" class="lp-skeleton lp-skeleton-badge" />
                      <span v-else class="lp-version-chip">{{ clientVersions.android.version }}</span>
                    </div>
                    <p class="lp-platform-sub">支持 Android 8.0 及以上 · 原生后台推送</p>
                  </div>
                </div>

                <div class="lp-android-body">
                  <div class="lp-android-info">
                    <div v-if="loadingVersions" class="lp-skeleton-lines" aria-hidden="true">
                      <span class="lp-skeleton lp-skeleton-line" />
                      <span class="lp-skeleton lp-skeleton-line lp-skeleton-short" />
                    </div>
                    <p v-else class="lp-release-notes">
                      {{ clientVersions.android.releaseNotes }}
                    </p>

                    <div class="lp-download-actions">
                      <a
                        :href="clientVersions.android.downloadPath"
                        class="lp-btn lp-btn-primary"
                      >
                        <svg
                          viewBox="0 0 24 24"
                          width="17"
                          height="17"
                          fill="none"
                          stroke="currentColor"
                          stroke-width="2"
                          stroke-linecap="round"
                          stroke-linejoin="round"
                          aria-hidden="true"
                        >
                          <path d="M12 3v12m0 0l-4-4m4 4l4-4M4 19h16" />
                        </svg>
                        <span>下载安卓 APK</span>
                      </a>
                    </div>
                  </div>

                  <!-- Pure Frontend Offline SVG QR Code -->
                  <div class="lp-qr-box">
                    <div class="lp-qr-canvas" v-html="androidQrSvg" />
                    <span class="lp-qr-caption">手机扫一扫直接下载</span>
                  </div>
                </div>
              </div>

              <div class="lp-sha-block">
                <button
                  type="button"
                  class="lp-sha-toggle"
                  :aria-expanded="androidShaOpen ? 'true' : 'false'"
                  @click="androidShaOpen = !androidShaOpen"
                >
                  <span>SHA-256 完整性校验值</span>
                  <svg
                    class="lp-chevron"
                    :class="{ 'is-open': androidShaOpen }"
                    viewBox="0 0 24 24"
                    width="16"
                    height="16"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M6 9l6 6 6-6" />
                  </svg>
                </button>
                <div v-if="androidShaOpen" class="lp-sha-panel">
                  <template v-if="clientVersions.android.sha256">
                    <code class="lp-sha-code">{{ clientVersions.android.sha256 }}</code>
                    <button
                      type="button"
                      class="lp-copy-btn"
                      @click="copySha256('android', clientVersions.android.sha256)"
                    >
                      {{ copiedKey === 'android' ? '已复制校验值' : '复制' }}
                    </button>
                  </template>
                  <span v-else class="lp-sha-empty">
                    版本校验值随线上发版清单实时同步，请以当前页面最新拉取结果为准。
                  </span>
                </div>
              </div>
            </article>

            <!-- Windows Desktop EXE Card -->
            <article class="lp-download-card">
              <div class="lp-download-card-top">
                <div class="lp-platform-header">
                  <div class="lp-platform-icon" aria-hidden="true">
                    <svg
                      viewBox="0 0 24 24"
                      width="22"
                      height="22"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.8"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                    >
                      <rect x="2.5" y="4" width="19" height="12.5" rx="2" />
                      <path d="M8 20h8M12 16.5V20" />
                    </svg>
                  </div>
                  <div>
                    <div class="lp-platform-title-row">
                      <h3 class="lp-platform-title">Windows 独立桌面端</h3>
                      <span v-if="loadingVersions" class="lp-skeleton lp-skeleton-badge" />
                      <span v-else class="lp-version-chip">{{ clientVersions.desktop.version }}</span>
                    </div>
                    <p class="lp-platform-sub">支持 Windows 10 / 11 (64 位) · NSIS 一键安装</p>
                  </div>
                </div>

                <div v-if="loadingVersions" class="lp-skeleton-lines" aria-hidden="true">
                  <span class="lp-skeleton lp-skeleton-line" />
                  <span class="lp-skeleton lp-skeleton-line lp-skeleton-short" />
                </div>
                <p v-else class="lp-release-notes">
                  {{ clientVersions.desktop.releaseNotes }}
                </p>

                <ul class="lp-mini-list">
                  <li>独立系统托盘常驻与新消息桌面提醒</li>
                  <li>紧凑登录小窗，认证后自动展开宽屏协作主窗</li>
                  <li>内置安全版本检测与原位升级能力</li>
                </ul>

                <div class="lp-download-actions">
                  <a :href="clientVersions.desktop.downloadPath" class="lp-btn lp-btn-primary">
                    <svg
                      viewBox="0 0 24 24"
                      width="17"
                      height="17"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="2"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                      aria-hidden="true"
                    >
                      <path d="M12 3v12m0 0l-4-4m4 4l4-4M4 19h16" />
                    </svg>
                    <span>下载 Windows 安装包 (EXE)</span>
                  </a>
                </div>
              </div>

              <div class="lp-sha-block">
                <button
                  type="button"
                  class="lp-sha-toggle"
                  :aria-expanded="desktopShaOpen ? 'true' : 'false'"
                  @click="desktopShaOpen = !desktopShaOpen"
                >
                  <span>SHA-256 完整性校验值</span>
                  <svg
                    class="lp-chevron"
                    :class="{ 'is-open': desktopShaOpen }"
                    viewBox="0 0 24 24"
                    width="16"
                    height="16"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M6 9l6 6 6-6" />
                  </svg>
                </button>
                <div v-if="desktopShaOpen" class="lp-sha-panel">
                  <template v-if="clientVersions.desktop.sha256">
                    <code class="lp-sha-code">{{ clientVersions.desktop.sha256 }}</code>
                    <button
                      type="button"
                      class="lp-copy-btn"
                      @click="copySha256('desktop', clientVersions.desktop.sha256)"
                    >
                      {{ copiedKey === 'desktop' ? '已复制校验值' : '复制' }}
                    </button>
                  </template>
                  <span v-else class="lp-sha-empty">
                    版本校验值随线上发版清单实时同步，请以当前页面最新拉取结果为准。
                  </span>
                </div>
              </div>
            </article>

            <!-- Web Browser Client Card -->
            <article class="lp-download-card">
              <div class="lp-download-card-top">
                <div class="lp-platform-header">
                  <div class="lp-platform-icon" aria-hidden="true">
                    <svg
                      viewBox="0 0 24 24"
                      width="22"
                      height="22"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.8"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                    >
                      <circle cx="12" cy="12" r="9" />
                      <path d="M3.6 9h16.8M3.6 15h16.8M12 3a13.5 13.5 0 0 1 0 18M12 3a13.5 13.5 0 0 0 0 18" />
                    </svg>
                  </div>
                  <div>
                    <div class="lp-platform-title-row">
                      <h3 class="lp-platform-title">Web 网页端</h3>
                      <span class="lp-version-chip lp-version-chip-neutral">免安装</span>
                    </div>
                    <p class="lp-platform-sub">支持 Chrome、Edge、Safari 与 Firefox</p>
                  </div>
                </div>

                <p class="lp-release-notes">
                  打开浏览器即刻投入项目沟通，始终保持最新版本。单项目成员自动进入沉浸式宽屏视图，macOS 与 Linux 用户同样顺畅使用。
                </p>

                <div class="lp-download-actions">
                  <a href="/app" class="lp-btn lp-btn-secondary" @click.prevent="openWebApp">
                    立即打开网页版
                  </a>
                </div>
              </div>
            </article>

            <!-- iPhone / iPad Home Screen Card -->
            <article class="lp-download-card">
              <div class="lp-download-card-top">
                <div class="lp-platform-header">
                  <div class="lp-platform-icon" aria-hidden="true">
                    <svg
                      viewBox="0 0 24 24"
                      width="22"
                      height="22"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.8"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                    >
                      <rect x="6.5" y="2.5" width="11" height="19" rx="2.5" />
                      <path d="M10.5 5.5h3M11.5 18.5h1" />
                    </svg>
                  </div>
                  <div>
                    <div class="lp-platform-title-row">
                      <h3 class="lp-platform-title">iPhone / iPad 主屏幕版</h3>
                      <span class="lp-version-chip lp-version-chip-neutral">Safari 全屏</span>
                    </div>
                    <p class="lp-platform-sub">无需商店等待 · 独立桌面图标启动</p>
                  </div>
                </div>

                <p class="lp-release-notes">
                  使用系统自带 Safari 打开网页版并添加至主屏幕，即可以全屏独立窗口运行，适配刘海安全区与滑动手势返回。
                </p>

                <div class="lp-download-actions">
                  <button
                    type="button"
                    class="lp-btn lp-btn-secondary"
                    @click="jumpToIphoneGuide"
                  >
                    查看添加步骤
                  </button>
                </div>
              </div>
            </article>
          </div>
        </div>
      </section>

      <!-- Section 5: 3-Step Quickstart Guides -->
      <section
        id="guide"
        class="lp-section lp-reveal"
        :class="{ 'is-revealed': revealedSections.guide }"
        data-reveal-section="guide"
      >
        <div class="lp-container">
          <div class="lp-section-head">
            <span class="lp-section-kicker">上手指南</span>
            <h2 class="lp-section-title">三步完成部署与高频设置</h2>
            <p class="lp-section-desc">
              按您的使用设备切换下方标签，快速了解首次登录、后台保活与日常协作技巧。
            </p>
          </div>

          <div class="lp-tabs-bar" role="tablist" aria-label="上手指南分类">
            <button
              v-for="tab in GUIDE_TABS"
              :key="tab.id"
              :id="`guide-tab-${tab.id}`"
              type="button"
              role="tab"
              class="lp-tab-btn"
              :class="{ 'is-active': activeGuideId === tab.id }"
              :aria-selected="activeGuideId === tab.id ? 'true' : 'false'"
              :aria-controls="`guide-panel-${tab.id}`"
              @click="activeGuideId = tab.id"
            >
              {{ tab.label }}
            </button>
          </div>

          <div
            :id="`guide-panel-${activeGuideTab.id}`"
            class="lp-guide-panel"
            role="tabpanel"
            :aria-labelledby="`guide-tab-${activeGuideTab.id}`"
          >
            <p class="lp-guide-summary">{{ activeGuideTab.summary }}</p>

            <div class="lp-steps-grid">
              <article v-for="step in activeGuideTab.steps" :key="step.step" class="lp-step-card">
                <span class="lp-step-num">{{ step.step }}</span>
                <h3 class="lp-step-title">{{ step.title }}</h3>
                <p class="lp-step-detail">{{ step.detail }}</p>
              </article>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 6: Accordion FAQ -->
      <section
        id="faq"
        class="lp-section lp-reveal"
        :class="{ 'is-revealed': revealedSections.faq }"
        data-reveal-section="faq"
      >
        <div class="lp-container lp-faq-container">
          <div class="lp-section-head">
            <span class="lp-section-kicker">常见问题</span>
            <h2 class="lp-section-title">开始前您可能关心的解答</h2>
            <p class="lp-section-desc">
              涵盖项目准入、安卓安装校验、手机后台保活与数据隔离等高频实操问题。
            </p>
          </div>

          <div class="lp-faq-list">
            <div
              v-for="item in FAQ_ITEMS"
              :key="item.id"
              class="lp-faq-item"
              :class="{ 'is-open': openFaqIds.includes(item.id) }"
            >
              <button
                type="button"
                class="lp-faq-trigger"
                :aria-expanded="openFaqIds.includes(item.id) ? 'true' : 'false'"
                :aria-controls="`faq-body-${item.id}`"
                @click="toggleFaq(item.id)"
              >
                <span class="lp-faq-question">{{ item.question }}</span>
                <svg
                  class="lp-chevron"
                  :class="{ 'is-open': openFaqIds.includes(item.id) }"
                  viewBox="0 0 24 24"
                  width="18"
                  height="18"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M6 9l6 6 6-6" />
                </svg>
              </button>
              <div
                v-if="openFaqIds.includes(item.id)"
                :id="`faq-body-${item.id}`"
                class="lp-faq-answer"
              >
                <p>{{ item.answer }}</p>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- Section 7: Closing CTA -->
      <section
        class="lp-section lp-closing-section lp-reveal"
        :class="{ 'is-revealed': revealedSections.closing }"
        data-reveal-section="closing"
      >
        <div class="lp-container">
          <div class="lp-closing-card">
            <h2 class="lp-closing-title">准备好开启清晰有序的项目协作了吗</h2>
            <p class="lp-closing-desc">
              直接使用浏览器打开网页版，或按设备下载原生客户端，几秒内即可接入您的专属项目空间。
            </p>
            <div class="lp-hero-cta-group">
              <a href="/app" class="lp-btn lp-btn-primary lp-btn-hero" @click.prevent="openWebApp">
                立即打开网页版
              </a>
              <a
                href="#download"
                class="lp-btn lp-btn-secondary lp-btn-hero"
                @click.prevent="scrollToSection('download')"
              >
                下载客户端
              </a>
            </div>
          </div>
        </div>
      </section>
    </main>

    <!-- Clean Footer -->
    <footer class="lp-footer">
      <div class="lp-container lp-footer-inner">
        <div class="lp-footer-brand">
          <div class="lp-brand">
            <span class="lp-brand-mark" aria-hidden="true">
              <svg viewBox="0 0 24 24" width="16" height="16" fill="none">
                <path
                  d="M4.5 14.5C4.5 9.8 7.9 6 12 6s7.5 3.8 7.5 8.5"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                />
                <path
                  d="M3 16.5h18"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                />
                <circle cx="12" cy="11.5" r="2" fill="currentColor" />
              </svg>
            </span>
            <span class="lp-brand-name">舰桥</span>
          </div>
          <p class="lp-footer-note">
            面向项目协作与定制交付的多端实时工作台 · 全站 HTTPS 加密传输与独立房间鉴权隔离
          </p>
        </div>

        <nav class="lp-footer-links" aria-label="页脚快捷导航">
          <a href="#features" @click.prevent="scrollToSection('features')">核心特性</a>
          <a href="#download" @click.prevent="scrollToSection('download')">下载客户端</a>
          <a href="#guide" @click.prevent="scrollToSection('guide')">上手指南</a>
          <a href="#faq" @click.prevent="scrollToSection('faq')">常见问题</a>
          <a href="/app" @click.prevent="openWebApp">网页版入口</a>
        </nav>
      </div>
    </footer>
  </div>
</template>
