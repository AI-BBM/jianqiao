import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it, vi } from 'vitest';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../src/router.js';
import {
  ANDROID_DOWNLOAD_PATH,
  buildAndroidDownloadAbsoluteUrl,
  DEFAULT_CLIENT_VERSIONS,
  DESKTOP_DOWNLOAD_PATH,
  FAQ_ITEMS,
  FEATURE_HIGHLIGHTS,
  fetchClientVersion,
  formatVersionTag,
  GUIDE_TABS,
  HERO_PREVIEW_ROOMS,
  LANDING_PAGE_TITLE,
  normalizeClientVersionPayload,
  TAGLINE_SEGMENTS
} from '../src/utils/landing.js';
import { encodeQrMatrix, generateQrSvg } from '../src/utils/qrcode.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const WEB_ROOT = path.resolve(__dirname, '..');

const CONFIDENTIAL_FORBIDDEN_TERMS = [
  'agent-teams',
  'webridge',
  'antigravity',
  'gemini',
  'claude',
  'openai',
  'chatgpt',
  'gpt-4',
  'gpt-5',
  'deepseek',
  'qwen',
  'glm',
  '红中',
  '多智能体',
  '协作总线',
  'mcp_config',
  'agent-teams-key',
  'teams.aibbm.cn',
  'remote.aibbm.cn'
];

describe('Official Landing Routing & Aliases (Issue #87)', () => {
  async function navigate(targetPath) {
    const router = createAppRouter(createMemoryHistory('/'));
    await router.push(targetPath);
    await router.isReady();
    return router.currentRoute.value;
  }

  it('routes /, /home, and /download-page to home while keeping /app and /r/:token intact', async () => {
    for (const landingPath of ['/', '/home', '/download-page']) {
      const r = await navigate(landingPath);
      expect(r.name).toBe('home');
      expect(r.path).toBe(landingPath);
    }

    const appRoute = await navigate('/app');
    expect(appRoute.name).toBe('app');
    expect(appRoute.path).toBe('/app');

    const appSlashRoute = await navigate('/app/');
    expect(appSlashRoute.name).toBe('app');
    expect(appSlashRoute.path).toBe('/app/');

    const roomRoute = await navigate('/r/abc123xyz');
    expect(roomRoute.name).toBe('room');
    expect(roomRoute.params.token).toBe('abc123xyz');
  });
});

describe('Client Version API Parser & Fallback (Issue #87)', () => {
  it('parses full /api/client/version payload cleanly and preserves safe direct download paths', () => {
    const shaAndroid = 'baf08950d3c4ee25c63fb1670e59fb61cc2272721e3e91bd3a83edb51cb7ff42';
    const shaDesktop = 'efa18a18f04df1425a0748b2adf5415398ce99c6323f599ad41e33c777c08170';

    const normalized = normalizeClientVersionPayload({
      android: {
        version_code: 16,
        version_name: '2.4.6',
        download_url: 'https://example-bucket.example.com/android.apk',
        sha256: shaAndroid.toUpperCase(),
        release_notes: '高清大图与宽表横滑优化'
      },
      desktop: {
        version: 'v2.4.1',
        download_url: 'https://example-bucket.example.com/desktop.exe',
        sha256: shaDesktop,
        release_notes: '独立桌面客户端'
      }
    });

    expect(normalized.android.version).toBe('v2.4.6');
    expect(normalized.android.versionCode).toBe(16);
    expect(normalized.android.downloadPath).toBe(ANDROID_DOWNLOAD_PATH);
    expect(normalized.android.sha256).toBe(shaAndroid);
    expect(normalized.android.releaseNotes).toContain('高清大图');

    expect(normalized.desktop.version).toBe('v2.4.1');
    expect(normalized.desktop.downloadPath).toBe(DESKTOP_DOWNLOAD_PATH);
    expect(normalized.desktop.sha256).toBe(shaDesktop);
  });

  it('gracefully falls back on partial payload, HTTP error, or network rejection', async () => {
    const partial = normalizeClientVersionPayload({ android: { version_name: '2.5.0' } });
    expect(partial.android.version).toBe('v2.5.0');
    expect(partial.desktop.version).toBe(DEFAULT_CLIENT_VERSIONS.desktop.version);
    expect(partial.desktop.downloadPath).toBe(DESKTOP_DOWNLOAD_PATH);

    const httpErr = await fetchClientVersion({
      fetchImpl: vi.fn().mockResolvedValue({ ok: false, status: 503 })
    });
    expect(httpErr.source).toBe('fallback');
    expect(httpErr.data.android.version).toBe(DEFAULT_CLIENT_VERSIONS.android.version);
    expect(httpErr.data.desktop.version).toBe(DEFAULT_CLIENT_VERSIONS.desktop.version);

    const netErr = await fetchClientVersion({
      fetchImpl: vi.fn().mockRejectedValue(new Error('offline'))
    });
    expect(netErr.source).toBe('fallback');
    expect(netErr.error).toContain('offline');
    expect(netErr.data.android.downloadPath).toBe('/download/android');

    const liveOk = await fetchClientVersion({
      fetchImpl: vi.fn().mockResolvedValue({
        ok: true,
        status: 200,
        json: async () => ({
          android: { version_name: '2.4.7', version_code: 17, sha256: 'a'.repeat(64) },
          desktop: { version: '2.4.2', sha256: 'b'.repeat(64) }
        })
      })
    });
    expect(liveOk.source).toBe('live');
    expect(liveOk.data.android.version).toBe('v2.4.7');
    expect(liveOk.data.desktop.version).toBe('v2.4.2');
  });

  it('normalizes version tags and builds absolute Android download URL for QR', () => {
    expect(formatVersionTag('2.4.6')).toBe('v2.4.6');
    expect(formatVersionTag('V2.4.6')).toBe('v2.4.6');
    expect(formatVersionTag('', 'v1.0.0')).toBe('v1.0.0');

    expect(buildAndroidDownloadAbsoluteUrl('https://chat.aibbm.cn/')).toBe(
      'https://chat.aibbm.cn/download/android'
    );
    expect(buildAndroidDownloadAbsoluteUrl('http://localhost:5173')).toBe(
      'http://localhost:5173/download/android'
    );
    expect(buildAndroidDownloadAbsoluteUrl('')).toBe('https://chat.aibbm.cn/download/android');
  });
});

describe('Pure Frontend Offline SVG QR Generator (Issue #87)', () => {
  it('encodes standard QR matrix with exact finder patterns, timing patterns, and dark module', () => {
    const qr = encodeQrMatrix('https://chat.aibbm.cn/download/android');
    expect(qr.version).toBeGreaterThanOrEqual(2);
    expect(qr.version).toBeLessThanOrEqual(5);
    expect(qr.size).toBe(qr.version * 4 + 17);
    expect(qr.modules.length).toBe(qr.size);

    // Verify 7x7 finder corners at top-left, top-right, bottom-left
    const checkFinder = (top, left) => {
      for (let r = 0; r < 7; r += 1) {
        for (let c = 0; c < 7; c += 1) {
          const onBorder = r === 0 || r === 6 || c === 0 || c === 6;
          const inCenter = r >= 2 && r <= 4 && c >= 2 && c <= 4;
          const expected = onBorder || inCenter ? 1 : 0;
          expect(qr.modules[top + r][left + c]).toBe(expected);
        }
      }
    };
    checkFinder(0, 0);
    checkFinder(0, qr.size - 7);
    checkFinder(qr.size - 7, 0);

    // Always-dark module at (size - 8, 8)
    expect(qr.modules[qr.size - 8][8]).toBe(1);

    // Timing pattern alternating bits between finders
    for (let i = 8; i < qr.size - 8; i += 1) {
      expect(qr.modules[6][i]).toBe(i % 2 === 0 ? 1 : 0);
      expect(qr.modules[i][6]).toBe(i % 2 === 0 ? 1 : 0);
    }
  });

  it('generates crisp standalone SVG with zero external URLs or third-party QR services', () => {
    const svg = generateQrSvg('https://chat.aibbm.cn/download/android', {
      label: '扫码下载舰桥安卓 APK'
    });

    expect(svg.startsWith('<svg ')).toBe(true);
    expect(svg.endsWith('</svg>')).toBe(true);
    expect(svg).toContain('viewBox="0 0 ');
    expect(svg).toContain('<path d="M');
    expect(svg).toContain('aria-label="扫码下载舰桥安卓 APK"');
    // Only the standard W3C SVG namespace URI is allowed; zero external image/API links
    const withoutXmlns = svg.replace('xmlns="http://www.w3.org/2000/svg"', '');
    expect(withoutXmlns).not.toMatch(/https?:\/\//i);
    expect(svg).not.toMatch(/<image\b/i);
  });
});

describe('External Confidentiality & Content Guardrails (Issue #87)', () => {
  it('provides complete structured sections with zero confidential internal leaks', () => {
    expect(LANDING_PAGE_TITLE).toContain('舰桥');
    expect(FEATURE_HIGHLIGHTS.length).toBe(4);
    expect(TAGLINE_SEGMENTS.length).toBeGreaterThanOrEqual(4);
    expect(GUIDE_TABS.map((t) => t.id)).toEqual([
      'first-login',
      'windows',
      'android',
      'iphone',
      'tips'
    ]);
    for (const tab of GUIDE_TABS) {
      expect(tab.steps.length).toBe(3);
    }
    expect(FAQ_ITEMS.length).toBeGreaterThanOrEqual(7);
    expect(HERO_PREVIEW_ROOMS.length).toBeGreaterThanOrEqual(3);

    const filesToAudit = [
      path.join(WEB_ROOT, 'index.html'),
      path.join(WEB_ROOT, 'src', 'utils', 'landing.js'),
      path.join(WEB_ROOT, 'src', 'utils', 'qrcode.js'),
      path.join(WEB_ROOT, 'src', 'components', 'OfficialLandingPage.vue'),
      path.join(WEB_ROOT, 'src', 'styles', 'landing.css')
    ];

    for (const filePath of filesToAudit) {
      expect(fs.existsSync(filePath), `Expected file to exist: ${filePath}`).toBe(true);
      const content = fs.readFileSync(filePath, 'utf8').toLowerCase();
      for (const term of CONFIDENTIAL_FORBIDDEN_TERMS) {
        expect(content, `Confidential term "${term}" leaked in ${path.basename(filePath)}`).not.toContain(
          term.toLowerCase()
        );
      }
    }
  });
});
