'use strict';

const path = require('node:path');
const { pathToFileURL } = require('node:url');

/**
 * Strict navigation & external link policy for the Jianqiao Electron renderer.
 * - Allows in-app navigation ONLY for the configured Jianqiao server origin (plus about:blank).
 * - Routes third-party http(s) links to the user's system browser via shell.openExternal.
 * - Blocks all non-http(s) / dangerous protocols (file:, javascript:, vbscript:, data:, cmd:, etc.).
 */

function isExactLocalFileUrl(rawUrl, expectedFilePath) {
  const trimmed = String(rawUrl || '').trim();
  if (!trimmed || !expectedFilePath) return false;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'file:') return false;
    const expectedUrl = pathToFileURL(path.resolve(expectedFilePath));
    return parsed.pathname.toLowerCase() === expectedUrl.pathname.toLowerCase();
  } catch {
    return false;
  }
}

function isSafeExternalUrl(raw) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return false;
  try {
    const parsed = new URL(trimmed);
    return (parsed.protocol === 'https:' || parsed.protocol === 'http:') && Boolean(parsed.host);
  } catch {
    return false;
  }
}

function evaluateNavigation(targetUrl, allowedOrigin) {
  const trimmed = String(targetUrl || '').trim();
  if (!trimmed) {
    return { action: 'block', reason: 'empty-url', normalizedUrl: '' };
  }
  if (trimmed === 'about:blank') {
    return { action: 'allow', reason: 'about-blank', normalizedUrl: 'about:blank' };
  }

  let parsedTarget;
  try {
    parsedTarget = new URL(trimmed);
  } catch {
    return { action: 'block', reason: 'invalid-url', normalizedUrl: '' };
  }

  if (parsedTarget.protocol !== 'https:' && parsedTarget.protocol !== 'http:') {
    return { action: 'block', reason: `disallowed-protocol:${parsedTarget.protocol}`, normalizedUrl: '' };
  }
  if (!parsedTarget.host) {
    return { action: 'block', reason: 'missing-host', normalizedUrl: '' };
  }

  let parsedAllowedOrigin = '';
  try {
    parsedAllowedOrigin = new URL(String(allowedOrigin || '')).origin;
  } catch {
    parsedAllowedOrigin = '';
  }

  if (parsedAllowedOrigin && parsedTarget.origin === parsedAllowedOrigin) {
    return { action: 'allow', reason: 'same-origin', normalizedUrl: parsedTarget.toString() };
  }

  return { action: 'external', reason: 'third-party-http', normalizedUrl: parsedTarget.toString() };
}

module.exports = {
  isExactLocalFileUrl,
  isSafeExternalUrl,
  evaluateNavigation
};
