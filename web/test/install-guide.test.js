import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  INSTALL_GUIDE_COOLDOWN_MS,
  INSTALL_GUIDE_DISMISS_KEY,
  detectClientInstallGuide,
  dismissInstallGuide,
  isInstallGuideDismissed
} from '../src/utils/installGuide.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem(k) {
      return map.has(k) ? map.get(k) : null;
    },
    setItem(k, v) {
      map.set(k, String(v));
    }
  };
}

describe('Web Client Non-Forced Install Guide & 7-Day Cooldown (Issue #198)', () => {
  const WIN_CHROME_UA =
    'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
  const WIN_EDGE_UA =
    'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0';
  const ANDROID_CHROME_UA =
    'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36';
  const IOS_SAFARI_UA =
    'Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1';
  const MAC_SAFARI_UA =
    'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Safari/605.1.15';
  const LINUX_CHROME_UA =
    'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
  const ELECTRON_WIN_UA =
    'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) jianqiao-desktop/2.5.14 Chrome/134.0.0.0 Electron/35.0.0 Safari/537.36';

  it('detects Windows PC browsers for desktop exe guide and Android browsers for apk guide', () => {
    const winChrome = detectClientInstallGuide({
      userAgent: WIN_CHROME_UA,
      isDesktopClient: false,
      isStandalonePwa: false
    });
    expect(winChrome).toMatchObject({
      kind: 'desktop',
      ctaLabel: '下载桌面版',
      downloadUrl: '/download/desktop'
    });
    expect(winChrome.text).toContain('Windows 桌面版');

    const winEdge = detectClientInstallGuide({
      userAgent: WIN_EDGE_UA,
      isDesktopClient: false,
      isStandalonePwa: false
    });
    expect(winEdge?.kind).toBe('desktop');
    expect(winEdge?.downloadUrl).toBe('/download/desktop');

    const android = detectClientInstallGuide({
      userAgent: ANDROID_CHROME_UA,
      isDesktopClient: false,
      isStandalonePwa: false
    });
    expect(android).toMatchObject({
      kind: 'android',
      ctaLabel: '下载安卓版',
      downloadUrl: '/download/android'
    });
    expect(android.text).toContain('安卓');
  });

  it('strictly suppresses install guide in Electron desktop app, Standalone PWA, iOS, macOS, and Linux', () => {
    expect(
      detectClientInstallGuide({
        userAgent: WIN_CHROME_UA,
        isDesktopClient: true,
        isStandalonePwa: false
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: ELECTRON_WIN_UA,
        isDesktopClient: false,
        isStandalonePwa: false
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: ANDROID_CHROME_UA,
        isDesktopClient: false,
        isStandalonePwa: true
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: IOS_SAFARI_UA,
        isDesktopClient: false,
        isStandalonePwa: false
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: MAC_SAFARI_UA,
        isDesktopClient: false,
        isStandalonePwa: false
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: LINUX_CHROME_UA,
        isDesktopClient: false,
        isStandalonePwa: false
      })
    ).toBeNull();

    expect(
      detectClientInstallGuide({
        userAgent: '',
        isDesktopClient: false,
        isStandalonePwa: false
      })
    ).toBeNull();
  });

  it('persists per-kind 7-day dismissal cooldown and degrades gracefully on storage errors', () => {
    expect(INSTALL_GUIDE_DISMISS_KEY).toBe('jianqiao_install_guide_dismissed_until_v1');
    expect(INSTALL_GUIDE_COOLDOWN_MS).toBe(7 * 24 * 60 * 60 * 1000);

    const storage = createMemoryStorage();
    const t0 = 1_765_000_000_000;

    expect(isInstallGuideDismissed('desktop', storage, t0)).toBe(false);
    expect(isInstallGuideDismissed('android', storage, t0)).toBe(false);

    dismissInstallGuide('desktop', storage, t0);
    // Within 7 days -> desktop dismissed, android unaffected
    expect(isInstallGuideDismissed('desktop', storage, t0 + 1000)).toBe(true);
    expect(isInstallGuideDismissed('desktop', storage, t0 + INSTALL_GUIDE_COOLDOWN_MS - 1)).toBe(true);
    expect(isInstallGuideDismissed('android', storage, t0 + 1000)).toBe(false);

    // At/after 7 days -> re-eligible
    expect(isInstallGuideDismissed('desktop', storage, t0 + INSTALL_GUIDE_COOLDOWN_MS)).toBe(false);
    expect(isInstallGuideDismissed('desktop', storage, t0 + INSTALL_GUIDE_COOLDOWN_MS + 10_000)).toBe(false);

    // Corrupt storage value & throwing storage never throw
    storage.setItem(INSTALL_GUIDE_DISMISS_KEY, '{broken json');
    expect(isInstallGuideDismissed('desktop', storage, t0)).toBe(false);

    const throwingStorage = {
      getItem() {
        throw new Error('SecurityError');
      },
      setItem() {
        throw new Error('QuotaExceededError');
      }
    };
    expect(isInstallGuideDismissed('desktop', throwingStorage, t0)).toBe(false);
    expect(() => dismissInstallGuide('desktop', throwingStorage, t0)).not.toThrow();
    expect(isInstallGuideDismissed('desktop', null, t0)).toBe(false);
  });

  it('wires non-forced install guide banner in ChatShellApp, ChatWorkspace, RoomSidebar, and legacy.css', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('detectClientInstallGuide');
    expect(shell).toContain('isInstallGuideDismissed');
    expect(shell).toContain('dismissInstallGuide');
    expect(shell).toContain('id="clientInstallGuideBanner"');
    expect(shell).toContain('暂不需要');

    const workspace = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(workspace).toContain('<slot name="top-banner" />');

    const sidebar = fs.readFileSync(path.join(webSrc, 'components', 'RoomSidebar.vue'), 'utf8');
    expect(sidebar).toContain('<slot name="mobile-top-banner" />');

    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
    expect(css).toContain('.install-guide-banner');
    expect(css).toContain("[data-theme='dark'] .install-guide-banner");
    const baseIdx = css.indexOf('.install-guide-banner {');
    const mobileBlockMatch = css.slice(baseIdx).match(/@media\s*\(max-width:\s*768px\)[\s\S]*?\.install-guide-banner/);
    expect(baseIdx).toBeGreaterThan(-1);
    expect(mobileBlockMatch).not.toBeNull();
    expect(shell).toContain('rel="noopener noreferrer"');
  });
});
