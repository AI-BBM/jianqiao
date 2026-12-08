import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webRoot = path.resolve(thisDir, '..');
const publicDir = path.join(webRoot, 'public');

describe('Web Brand Starship Logo Assets & References', () => {
  it('ships valid logo.png (256x256), apple-touch-icon.png (180x180), and multi-size favicon.ico in public/', () => {
    const logoBuf = fs.readFileSync(path.join(publicDir, 'logo.png'));
    // PNG magic header + IHDR dimensions
    expect(logoBuf.subarray(0, 8).toString('hex')).toBe('89504e470d0a1a0a');
    expect(logoBuf.readUInt32BE(16)).toBe(256);
    expect(logoBuf.readUInt32BE(20)).toBe(256);

    const appleBuf = fs.readFileSync(path.join(publicDir, 'apple-touch-icon.png'));
    expect(appleBuf.subarray(0, 8).toString('hex')).toBe('89504e470d0a1a0a');
    expect(appleBuf.readUInt32BE(16)).toBe(180);
    expect(appleBuf.readUInt32BE(20)).toBe(180);

    const favBuf = fs.readFileSync(path.join(publicDir, 'favicon.ico'));
    expect(favBuf.readUInt16LE(0)).toBe(0);
    expect(favBuf.readUInt16LE(2)).toBe(1);
    const favCount = favBuf.readUInt16LE(4);
    expect(favCount).toBeGreaterThanOrEqual(3);
    const favWidths = [];
    for (let i = 0; i < favCount; i++) {
      const w = favBuf.readUInt8(6 + i * 16);
      favWidths.push(w === 0 ? 256 : w);
    }
    expect(favWidths).toEqual(expect.arrayContaining([16, 32, 48]));

    const iconSvg = fs.readFileSync(path.join(publicDir, 'icon.svg'), 'utf8');
    expect(iconSvg).toContain('/logo.png');
    expect(iconSvg).not.toContain('#07c160');
  });

  it('wires /logo.png, /favicon.ico, and /apple-touch-icon.png across index.html and Vue components with zero legacy /icon.svg refs', () => {
    const indexHtml = fs.readFileSync(path.join(webRoot, 'index.html'), 'utf8');
    expect(indexHtml).toContain('href="/logo.png"');
    expect(indexHtml).toContain('href="/favicon.ico"');
    expect(indexHtml).toContain('href="/apple-touch-icon.png"');
    expect(indexHtml).not.toContain('/icon.svg');

    const loginVue = fs.readFileSync(path.join(webRoot, 'src', 'components', 'LoginScreen.vue'), 'utf8');
    expect(loginVue).toContain('src="/logo.png"');
    expect(loginVue).not.toContain('/icon.svg');

    const landingVue = fs.readFileSync(path.join(webRoot, 'src', 'components', 'OfficialLandingPage.vue'), 'utf8');
    const logoMatches = landingVue.match(/src="\/logo\.png"/g) || [];
    expect(logoMatches.length).toBeGreaterThanOrEqual(2);
    expect(landingVue).not.toContain('lp-brand-mark');

    const shellVue = fs.readFileSync(path.join(webRoot, 'src', 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shellVue).toContain("icon: '/logo.png'");
    expect(shellVue).not.toContain('/icon.svg');
  });
});
