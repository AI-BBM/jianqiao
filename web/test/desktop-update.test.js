import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  formatUpdateCheckFeedback,
  getDesktopVersionLabel,
  shouldShowUpdateBanner
} from '../src/utils/desktopUpdate.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Desktop Auto-Update Banner & Settings Version Integration (Issue #190)', () => {
  it('getDesktopVersionLabel displays real desktop semver or Web fallback', () => {
    expect(getDesktopVersionLabel({ getVersion: () => '2.5.14' })).toBe('桌面版 v2.5.14');
    expect(getDesktopVersionLabel({ getVersion: () => '  ' })).toBe('桌面版');
    expect(getDesktopVersionLabel({})).toBe('桌面版');
    expect(getDesktopVersionLabel(null)).toBe('Web 端');
    expect(getDesktopVersionLabel(undefined)).toBe('Web 端');
  });

  it('formatUpdateCheckFeedback returns clear Chinese status messages for every update state', () => {
    expect(formatUpdateCheckFeedback({ status: 'checking' })).toContain('正在检查');
    expect(formatUpdateCheckFeedback({ status: 'downloading', version: '2.5.15', percent: 48 })).toContain('2.5.15');
    expect(formatUpdateCheckFeedback({ status: 'downloading', version: '2.5.15', percent: 48 })).toContain('48%');
    expect(formatUpdateCheckFeedback({ status: 'downloaded', version: '2.5.15' })).toContain('已下载就绪');
    expect(formatUpdateCheckFeedback({ status: 'up-to-date', currentVersion: '2.5.14' })).toContain('v2.5.14');
    expect(formatUpdateCheckFeedback({ status: 'error', error: 'HTTP 502' })).toContain('HTTP 502');
  });

  it('shouldShowUpdateBanner shows progress/ready/manual-error banners and respects dismissal for downloaded version', () => {
    expect(shouldShowUpdateBanner(null)).toBe(false);
    expect(shouldShowUpdateBanner({ status: 'idle' })).toBe(false);
    expect(shouldShowUpdateBanner({ status: 'up-to-date' })).toBe(false);
    expect(shouldShowUpdateBanner({ status: 'error', manual: false, error: 'timeout' })).toBe(false);
    expect(shouldShowUpdateBanner({ status: 'error', manual: true, error: 'timeout' })).toBe(true);
    expect(shouldShowUpdateBanner({ status: 'downloading', version: '2.5.15', percent: 35 })).toBe(true);
    expect(shouldShowUpdateBanner({ status: 'downloaded', version: '2.5.15' }, '')).toBe(true);
    expect(shouldShowUpdateBanner({ status: 'downloaded', version: '2.5.15' }, '2.5.15')).toBe(false);
    expect(shouldShowUpdateBanner({ status: 'downloaded', version: '2.5.16' }, '2.5.15')).toBe(true);
  });

  it('wires update banner, IPC subscription, and real desktop version display in Vue components', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('getUpdateState');
    expect(shell).toContain('onUpdateStatus');
    expect(shell).toContain('installDownloadedUpdate');
    expect(shell).toContain('id="desktopUpdateBanner"');
    expect(shell).toContain('立即重启更新');

    const settings = fs.readFileSync(path.join(webSrc, 'components', 'SettingsView.vue'), 'utf8');
    expect(settings).toContain('getDesktopVersionLabel');
    expect(settings).toContain('desktopUpdateState');
  });
});
