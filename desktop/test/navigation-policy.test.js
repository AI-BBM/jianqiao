'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');

const nav = require('../src/navigation-policy');

test('evaluateNavigation allows same-origin Jianqiao URLs and about:blank', () => {
  const origin = 'https://chat.aibbm.cn';
  assert.equal(nav.evaluateNavigation('https://chat.aibbm.cn/app', origin).action, 'allow');
  assert.equal(nav.evaluateNavigation('https://chat.aibbm.cn/r/abc123?tab=1', origin).action, 'allow');
  assert.equal(nav.evaluateNavigation('https://chat.aibbm.cn/admin', origin).action, 'allow');
  assert.equal(nav.evaluateNavigation('about:blank', origin).action, 'allow');
});

test('evaluateNavigation routes third-party http(s) links to external browser', () => {
  const origin = 'https://chat.aibbm.cn';
  const gh = nav.evaluateNavigation('https://github.com/AI-BBM/jianqiao', origin);
  assert.equal(gh.action, 'external');
  assert.equal(gh.normalizedUrl, 'https://github.com/AI-BBM/jianqiao');

  // Different scheme or subdomain is NOT same-origin
  assert.equal(nav.evaluateNavigation('http://chat.aibbm.cn/app', origin).action, 'external');
  assert.equal(nav.evaluateNavigation('https://docs.aibbm.cn/guide', origin).action, 'external');
});

test('evaluateNavigation blocks dangerous non-http(s) protocols and invalid URLs', () => {
  const origin = 'https://chat.aibbm.cn';
  const blocked = [
    'file:///C:/Windows/System32/cmd.exe',
    'javascript:alert(1)',
    'vbscript:msgbox(1)',
    'data:text/html,<script>alert(1)</script>',
    'cmd://whoami',
    'ms-msdt:/id',
    'ftp://example.com/file',
    '',
    'not a valid url'
  ];
  for (const raw of blocked) {
    const res = nav.evaluateNavigation(raw, origin);
    assert.equal(res.action, 'block', `expected block for ${raw}`);
    assert.equal(nav.isSafeExternalUrl(raw), false, `expected unsafe external URL for ${raw}`);
  }
  assert.equal(nav.isSafeExternalUrl('https://example.com/docs'), true);
  assert.equal(nav.isSafeExternalUrl('http://example.com/docs'), true);
});

test('isExactLocalFileUrl matches only the exact offline fallback file (with or without query)', () => {
  const path = require('node:path');
  const { pathToFileURL } = require('node:url');
  const expected = path.resolve(__dirname, '..', 'src', 'offline.html');
  const exactUrl = pathToFileURL(expected).toString();

  assert.equal(nav.isExactLocalFileUrl(exactUrl, expected), true);
  assert.equal(nav.isExactLocalFileUrl(`${exactUrl}?target=https%3A%2F%2Fchat.aibbm.cn%2Fapp&reason=ERR_INTERNET_DISCONNECTED`, expected), true);
  assert.equal(nav.isExactLocalFileUrl('file:///C:/evil/offline.html', expected), false);
  assert.equal(nav.isExactLocalFileUrl('https://chat.aibbm.cn/offline.html', expected), false);
  assert.equal(nav.isExactLocalFileUrl('', expected), false);
});
