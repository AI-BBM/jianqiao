'use strict';

const navPolicy = require('./navigation-policy');

/**
 * Desktop-native CSS injected strictly on the Jianqiao origin to give the Electron
 * login view a WeChat PC-style compact edge-to-edge appearance with zero mobile clutter.
 */
const LOGIN_DESKTOP_CSS = `
/* Hide mobile-only iOS PWA install guide & other-clients footer inside Electron desktop */
#iosGuideCard,
.ios-guide-card,
#otherClientsRow,
.client-download-row {
  display: none !important;
}

/* Flush edge-to-edge compact login layout without gray mobile gutters */
html, body {
  margin: 0;
  padding: 0;
  overflow-x: hidden;
}

body:has(.app-entry-card) {
  background: var(--surface, #ffffff) !important;
}

.app-entry-wrap {
  min-height: 100vh !important;
  padding: 0 !important;
  gap: 0 !important;
  justify-content: center !important;
  align-items: center !important;
  background: var(--surface, #ffffff) !important;
}

.app-entry-card {
  width: 100% !important;
  max-width: 430px !important;
  margin: 0 auto !important;
  min-height: 100vh !important;
  border: none !important;
  border-radius: 0 !important;
  box-shadow: none !important;
  padding: 20px 24px 18px !important;
  display: flex !important;
  flex-direction: column !important;
  justify-content: center !important;
}

.app-entry-card .app-brand {
  margin-bottom: 14px !important;
}

.app-entry-card .entry-tabs {
  margin-bottom: 14px !important;
}

.app-entry-card .field {
  margin-bottom: 10px !important;
}
`.trim();

function shouldInjectDesktopLoginCss(url, allowedOrigin) {
  const raw = String(url || '').trim();
  if (!raw || raw === 'about:blank') return false;
  const verdict = navPolicy.evaluateNavigation(raw, allowedOrigin);
  return verdict.action === 'allow';
}

module.exports = {
  LOGIN_DESKTOP_CSS,
  shouldInjectDesktopLoginCss
};
