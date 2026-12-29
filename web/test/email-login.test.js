import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  fetchSessionState,
  loginWithEmail,
  loginWithSms,
  sendEmailCode
} from '../src/api/client.js';
import { resolveAccountKey } from '../src/utils/localCache.js';
import {
  loadOfflineAuthSnapshot,
  resolveOfflineBootstrapAction,
  sanitizeOfflineAuthSnapshot,
  saveOfflineAuthSnapshot
} from '../src/utils/offline.js';
import {
  CODE_EMAIL_ACCESS_DENIED,
  CODE_SMS_ACCESS_DENIED,
  MAX_EMAIL_LENGTH,
  SMS_ERROR_INVALID_INVITE,
  SMS_ERROR_NEED_INVITE,
  SMS_ERROR_NORMAL,
  classifyAuthSendError,
  classifySmsSendError,
  formatEmailAuthError,
  isValidEmail,
  normalizeEmailInput
} from '../src/utils/onboarding.js';
import { createOptimisticUploadMessage } from '../src/utils/upload.js';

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
    },
    removeItem(k) {
      map.delete(k);
    }
  };
}

describe('Email Verification Code Login & Overseas Account Support (Issue #266)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('normalizes email inputs and validates standard/international emails while rejecting malformed boundaries', () => {
    expect(CODE_EMAIL_ACCESS_DENIED).toBe('EMAIL_ACCESS_DENIED');
    expect(MAX_EMAIL_LENGTH).toBe(254);

    // Normalization: trim + lowercase + safe empty handling
    expect(normalizeEmailInput('  User.Name+Tag@Example.COM \t\n')).toBe('user.name+tag@example.com');
    expect(normalizeEmailInput('')).toBe('');
    expect(normalizeEmailInput(null)).toBe('');
    expect(normalizeEmailInput(undefined)).toBe('');

    // Valid standard & international emails
    expect(isValidEmail('user@example.com')).toBe(true);
    expect(isValidEmail('  Alice.Smith+overseas@Sub.Company-UK.co.uk  ')).toBe(true);
    expect(isValidEmail('a@b.cn')).toBe(true);
    expect(isValidEmail('dev_01@mail.company.com.au')).toBe(true);
    expect(isValidEmail('test@example.xn--p1ai')).toBe(true);

    // Boundary: exact 254 characters valid, 255 characters invalid
    const local64 = 'u'.repeat(64);
    const cleanDomain189 = `${'a'.repeat(60)}.${'b'.repeat(60)}.${'c'.repeat(63)}.com`; // 60+1+60+1+63+1+3 = 189
    const clean254 = `${local64}@${cleanDomain189}`;
    expect(clean254.length).toBe(254);
    expect(isValidEmail(clean254)).toBe(true);
    expect(isValidEmail(`${clean254}a`)).toBe(false);

    // Invalid formats
    expect(isValidEmail('')).toBe(false);
    expect(isValidEmail('   ')).toBe(false);
    expect(isValidEmail('plainaddress')).toBe(false);
    expect(isValidEmail('@example.com')).toBe(false);
    expect(isValidEmail('user@')).toBe(false);
    expect(isValidEmail('user@localhost')).toBe(false);
    expect(isValidEmail('user@example.c')).toBe(false);
    expect(isValidEmail('user@123.456')).toBe(false);
    expect(isValidEmail('user name@example.com')).toBe(false);
    expect(isValidEmail('a@b@c.com')).toBe(false);
    expect(isValidEmail('.user@example.com')).toBe(false);
    expect(isValidEmail('user.@example.com')).toBe(false);
    expect(isValidEmail('us..er@example.com')).toBe(false);
    expect(isValidEmail('user@exam..ple.com')).toBe(false);
    expect(isValidEmail('user@.example.com')).toBe(false);
    expect(isValidEmail('user@example.com.')).toBe(false);
    expect(isValidEmail('user@-example.com')).toBe(false);
    expect(isValidEmail('user@example-.com')).toBe(false);
    expect(isValidEmail(`${'u'.repeat(65)}@example.com`)).toBe(false);
    expect(isValidEmail('用户@example.com')).toBe(false);
  });

  it('classifies EMAIL_ACCESS_DENIED and SMS_ACCESS_DENIED invite errors and formats friendly email error codes', () => {
    expect(classifyAuthSendError).toBe(classifySmsSendError);

    // Email access denied
    expect(classifySmsSendError(403, CODE_EMAIL_ACCESS_DENIED, 'missing_invite')).toBe(SMS_ERROR_NEED_INVITE);
    expect(classifySmsSendError(403, CODE_EMAIL_ACCESS_DENIED, 'invalid_invite')).toBe(SMS_ERROR_INVALID_INVITE);
    expect(classifySmsSendError(403, CODE_EMAIL_ACCESS_DENIED, '')).toBe(SMS_ERROR_NEED_INVITE);
    expect(classifyAuthSendError(403, 'email_access_denied', 'MISSING_INVITE')).toBe(SMS_ERROR_NEED_INVITE);

    // SMS access denied backward compatibility
    expect(classifySmsSendError(403, CODE_SMS_ACCESS_DENIED, 'missing_invite')).toBe(SMS_ERROR_NEED_INVITE);
    expect(classifySmsSendError(403, CODE_SMS_ACCESS_DENIED, 'invalid_invite')).toBe(SMS_ERROR_INVALID_INVITE);
    expect(classifySmsSendError(403, CODE_SMS_ACCESS_DENIED, '')).toBe(SMS_ERROR_NEED_INVITE);

    // Normal errors
    expect(classifyAuthSendError(429, 'EMAIL_COOLDOWN', '')).toBe(SMS_ERROR_NORMAL);
    expect(classifyAuthSendError(429, 'EMAIL_RATE_LIMITED', '')).toBe(SMS_ERROR_NORMAL);
    expect(classifyAuthSendError(502, 'EMAIL_SEND_FAILED', '')).toBe(SMS_ERROR_NORMAL);
    expect(classifyAuthSendError(503, 'EMAIL_NOT_CONFIGURED', '')).toBe(SMS_ERROR_NORMAL);

    // Friendly error formatting: preserves explicit server messages and maps code-only/generic fallbacks
    expect(
      formatEmailAuthError({
        code: 'EMAIL_CODE_INVALID',
        error: '验证码错误，还可重试 3 次'
      })
    ).toBe('验证码错误，还可重试 3 次');

    expect(
      formatEmailAuthError({
        code: 'INVALID_EMAIL',
        error: '发送验证码失败 (HTTP 400)'
      })
    ).toContain('邮箱');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_COOLDOWN',
        retryAfter: 45,
        error: '发送验证码失败 (HTTP 429)'
      })
    ).toContain('45');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_RATE_LIMITED',
        retryAfter: 120,
        error: ''
      })
    ).toContain('120');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_SEND_FAILED',
        error: '发送验证码失败 (HTTP 502)'
      })
    ).toContain('发送失败');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_NOT_CONFIGURED',
        error: '发送验证码失败 (HTTP 503)'
      })
    ).toContain('未配置');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_CODE_INVALID',
        error: '登录失败 (HTTP 401)'
      })
    ).toContain('验证码');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_VERIFY_LOCKED',
        retryAfter: 300,
        error: '登录失败 (HTTP 429)'
      })
    ).toContain('300');
    expect(
      formatEmailAuthError({
        code: 'EMAIL_CODE_REQUIRED',
        error: ''
      })
    ).toContain('6 位');
    expect(
      formatEmailAuthError({
        code: 'INVALID_CODE_FORMAT',
        error: ''
      })
    ).toContain('6 位');
  });

  it('sendEmailCode posts normalized payload with local_tokens and invite fields and parses 200/403/429/502/503 responses', async () => {
    const calls = [];
    const responses = [
      // 1. 200 OK with full room URL
      {
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          cooldown_seconds: 60,
          expires_in: 300,
          email_masked: 'u***@example.com'
        })
      },
      // 2. 403 missing_invite without invite URL
      {
        status: 403,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_ACCESS_DENIED',
          reason: 'missing_invite',
          error: '请提供专属项目链接'
        })
      },
      // 3. 403 invalid_invite with raw token
      {
        status: 403,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_ACCESS_DENIED',
          reason: 'invalid_invite',
          error: '专属项目链接无效或已归档'
        })
      },
      // 4. 429 cooldown with retry_after
      {
        status: 429,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_COOLDOWN',
          retry_after: 42,
          error: '发送过于频繁，请 42 秒后重试'
        })
      },
      // 5. 503 EMAIL_NOT_CONFIGURED
      {
        status: 503,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_NOT_CONFIGURED',
          error: '邮件服务暂未配置'
        })
      }
    ];

    vi.stubGlobal(
      'fetch',
      vi.fn(async (url, init) => {
        calls.push({
          url,
          method: init?.method,
          credentials: init?.credentials,
          body: JSON.parse(init?.body || '{}')
        });
        return responses.shift();
      })
    );

    // 1. Success with full URL
    const r1 = await sendEmailCode({
      email: '  User@Example.COM  ',
      roomUrlOrToken: 'https://chat.aibbm.cn/r/room_abc123'
    });
    expect(calls[0]).toEqual({
      url: '/api/users/email/send',
      method: 'POST',
      credentials: 'include',
      body: {
        email: 'user@example.com',
        local_tokens: [],
        room_url: 'https://chat.aibbm.cn/r/room_abc123',
        room_token: 'room_abc123',
        current_room_token: 'room_abc123'
      }
    });
    expect(r1).toEqual({
      httpStatus: 200,
      ok: true,
      cooldownSeconds: 60,
      expiresIn: 300,
      retryAfter: 0,
      emailMasked: 'u***@example.com',
      code: '',
      reason: '',
      error: ''
    });

    // 2. 403 missing_invite
    const r2 = await sendEmailCode({ email: 'new@example.com' });
    expect(calls[1].body).toEqual({ email: 'new@example.com', local_tokens: [] });
    expect(r2).toMatchObject({
      httpStatus: 403,
      ok: false,
      code: 'EMAIL_ACCESS_DENIED',
      reason: 'missing_invite',
      error: '请提供专属项目链接'
    });

    // 3. 403 invalid_invite with raw token
    const r3 = await sendEmailCode({ email: 'new@example.com', roomUrlOrToken: 'tok_archived_99' });
    expect(calls[2].body).toEqual({
      email: 'new@example.com',
      local_tokens: [],
      room_token: 'tok_archived_99',
      current_room_token: 'tok_archived_99'
    });
    expect(r3).toMatchObject({
      httpStatus: 403,
      ok: false,
      code: 'EMAIL_ACCESS_DENIED',
      reason: 'invalid_invite'
    });

    // 4. 429 cooldown
    const r4 = await sendEmailCode({ email: 'user@example.com' });
    expect(r4).toMatchObject({
      httpStatus: 429,
      ok: false,
      code: 'EMAIL_COOLDOWN',
      retryAfter: 42
    });

    // 5. 503 not configured
    const r5 = await sendEmailCode({ email: 'user@example.com' });
    expect(r5).toMatchObject({
      httpStatus: 503,
      ok: false,
      code: 'EMAIL_NOT_CONFIGURED'
    });
  });

  it('loginWithEmail, loginWithSms, and fetchSessionState align strictly with webchat email contract', async () => {
    const calls = [];
    const responses = [
      // 1. loginWithEmail success (new account -> need_nickname: true, phone_masked: "")
      {
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          role: 'user',
          created: true,
          session_token: 'sess_tok',
          email_masked: 'u***@example.com',
          user: {
            phone_masked: '',
            email_masked: 'u***@example.com',
            user_id: 'u_email_1',
            nickname: '用户8821',
            nickname_set: false
          },
          rooms: [{ token: 'r_overseas_1', name: '海外定制项目' }],
          need_nickname: true
        })
      },
      // 2. loginWithEmail with optional nickname + 429 EMAIL_VERIFY_LOCKED
      {
        status: 429,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_VERIFY_LOCKED',
          retry_after: 300,
          error: '验证错误次数过多，请 300 秒后重试'
        })
      },
      // 3. loginWithEmail 403 EMAIL_ACCESS_DENIED
      {
        status: 403,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'EMAIL_ACCESS_DENIED',
          reason: 'missing_invite',
          error: '请提供专属项目链接'
        })
      },
      // 4. loginWithSms enriched with emailMasked/code/reason/retryAfter
      {
        status: 403,
        ok: false,
        json: async () => ({
          ok: false,
          code: 'SMS_ACCESS_DENIED',
          reason: 'invalid_invite',
          retry_after: 15,
          error: '无效链接'
        })
      },
      // 5. fetchSessionState -> admin 401 + email user 200
      { status: 401, ok: false, json: async () => ({ authenticated: false }) },
      {
        status: 200,
        ok: true,
        json: async () => ({
          authenticated: true,
          need_nickname: false,
          user: {
            user_id: 'u_email_1',
            phone_masked: '',
            email_masked: 'u***@example.com',
            nickname: 'Alex'
          },
          rooms: [{ token: 'r_overseas_1', name: '海外定制项目' }]
        })
      },
      // 6. fetchSessionState -> admin 200 (emailMasked === '')
      {
        status: 200,
        ok: true,
        json: async () => ({
          authenticated: true,
          staff_name: '小旭'
        })
      },
      { status: 401, ok: false, json: async () => ({ authenticated: false }) },
      // 7. fetchSessionState -> both 401 unauthenticated (emailMasked === '')
      { status: 401, ok: false, json: async () => ({ authenticated: false }) },
      { status: 401, ok: false, json: async () => ({ authenticated: false }) }
    ];

    vi.stubGlobal(
      'fetch',
      vi.fn(async (url, init) => {
        calls.push({
          url,
          method: init?.method || 'GET',
          body: init?.body ? JSON.parse(init.body) : null
        });
        return responses.shift();
      })
    );

    // 1. loginWithEmail success
    const loginOk = await loginWithEmail({
      email: '  USER@Example.com ',
      code: ' 123456 ',
      roomUrlOrToken: 'r_overseas_1'
    });
    expect(calls[0]).toEqual({
      url: '/api/users/email/login',
      method: 'POST',
      body: {
        email: 'user@example.com',
        code: '123456',
        local_tokens: [],
        room_token: 'r_overseas_1',
        current_room_token: 'r_overseas_1'
      }
    });
    expect('nickname' in calls[0].body).toBe(false);
    expect(loginOk).toMatchObject({
      httpStatus: 200,
      ok: true,
      role: 'user',
      isAdmin: false,
      needNickname: true,
      phoneMasked: '',
      emailMasked: 'u***@example.com',
      code: '',
      reason: '',
      retryAfter: 0
    });
    expect(loginOk.rooms).toHaveLength(1);

    // 2. loginWithEmail with nickname + 429 locked
    const loginLocked = await loginWithEmail({
      email: 'user@example.com',
      code: '000000',
      nickname: ' Alex '
    });
    expect(calls[1].body.nickname).toBe('Alex');
    expect(loginLocked).toMatchObject({
      httpStatus: 429,
      ok: false,
      code: 'EMAIL_VERIFY_LOCKED',
      retryAfter: 300
    });

    // 3. loginWithEmail 403 EMAIL_ACCESS_DENIED
    const loginDenied = await loginWithEmail({
      email: 'new@example.com',
      code: '654321'
    });
    expect(loginDenied).toMatchObject({
      httpStatus: 403,
      ok: false,
      code: 'EMAIL_ACCESS_DENIED',
      reason: 'missing_invite'
    });

    // 4. loginWithSms includes emailMasked/code/reason/retryAfter
    const smsDenied = await loginWithSms({
      phone: '13800138000',
      code: '123456'
    });
    expect(smsDenied).toMatchObject({
      httpStatus: 403,
      ok: false,
      emailMasked: '',
      code: 'SMS_ACCESS_DENIED',
      reason: 'invalid_invite',
      retryAfter: 15
    });

    // 5. fetchSessionState for email user
    const emailSession = await fetchSessionState();
    expect(emailSession).toMatchObject({
      authenticated: true,
      isAdmin: false,
      userId: 'u_email_1',
      phoneMasked: '',
      emailMasked: 'u***@example.com',
      nickname: 'Alex'
    });

    // 6. fetchSessionState for admin
    const adminSession = await fetchSessionState();
    expect(adminSession).toMatchObject({
      authenticated: true,
      isAdmin: true,
      phoneMasked: '',
      emailMasked: ''
    });

    // 7. fetchSessionState unauthenticated
    const guestSession = await fetchSessionState();
    expect(guestSession).toMatchObject({
      authenticated: false,
      phoneMasked: '',
      emailMasked: ''
    });
  });

  it('supports email-only accounts across resolveAccountKey, offline auth snapshot, and optimistic upload messages', () => {
    // resolveAccountKey priority: userId > phoneMasked > emailMasked > default
    expect(
      resolveAccountKey({
        isAdmin: false,
        userId: 'u_e1',
        phoneMasked: '',
        emailMasked: 'u***@example.com'
      })
    ).toBe('user:u_e1');
    expect(
      resolveAccountKey({
        isAdmin: false,
        userId: '',
        phoneMasked: '138****0001',
        emailMasked: 'u***@example.com'
      })
    ).toBe('user:138****0001');
    expect(
      resolveAccountKey({
        isAdmin: false,
        userId: '',
        phoneMasked: '',
        emailMasked: 'u***@example.com'
      })
    ).toBe('user:u***@example.com');
    expect(
      resolveAccountKey({
        isAdmin: false,
        userId: '',
        phoneMasked: '',
        emailMasked: ''
      })
    ).toBe('user:default');

    // sanitizeOfflineAuthSnapshot retains emailMasked, accepts email-only user, and strips raw sensitive email/code
    const storage = createMemoryStorage();
    const rawEmailAuth = {
      authenticated: true,
      isAdmin: false,
      userId: '',
      phoneMasked: '',
      emailMasked: 'a***@overseas.io',
      nickname: '',
      email: 'alice@overseas.io',
      code: '123456',
      session_token: 'secret_tok'
    };
    const sanitized = sanitizeOfflineAuthSnapshot(rawEmailAuth, 1_766_000_000_000);
    expect(sanitized).toEqual({
      isAdmin: false,
      staffName: '',
      workerId: '',
      botNickname: '',
      userId: '',
      phoneMasked: '',
      emailMasked: 'a***@overseas.io',
      nickname: '',
      savedAt: 1_766_000_000_000
    });
    expect('email' in sanitized).toBe(false);
    expect('code' in sanitized).toBe(false);
    expect('session_token' in sanitized).toBe(false);

    // Completely empty non-admin snapshot still rejected
    expect(
      sanitizeOfflineAuthSnapshot({
        isAdmin: false,
        userId: '',
        phoneMasked: '',
        emailMasked: '',
        nickname: ''
      })
    ).toBeNull();

    saveOfflineAuthSnapshot(rawEmailAuth, storage, 1_766_000_000_000);
    const loaded = loadOfflineAuthSnapshot(storage);
    expect(loaded).toEqual(sanitized);

    const offlineBoot = resolveOfflineBootstrapAction(
      { authenticated: false, networkError: true },
      loaded
    );
    expect(offlineBoot.mode).toBe('offline');
    expect(offlineBoot.auth.emailMasked).toBe('a***@overseas.io');
    expect(resolveAccountKey(offlineBoot.auth)).toBe('user:a***@overseas.io');

    // Optimistic upload message senderName falls back to emailMasked for email-only user
    const file = new File([new Uint8Array(16)], 'spec.pdf', { type: 'application/pdf' });
    const msgWithEmail = createOptimisticUploadMessage({
      clientTempId: 'tmp_1',
      roomToken: 'r_1',
      file,
      auth: {
        isAdmin: false,
        userId: 'u_e1',
        nickname: '',
        phoneMasked: '',
        emailMasked: 'a***@overseas.io'
      }
    });
    expect(msgWithEmail.sender_name).toBe('a***@overseas.io');

    const msgWithNick = createOptimisticUploadMessage({
      clientTempId: 'tmp_2',
      roomToken: 'r_1',
      file,
      auth: {
        isAdmin: false,
        userId: 'u_e1',
        nickname: 'Alice',
        phoneMasked: '',
        emailMasked: 'a***@overseas.io'
      }
    });
    expect(msgWithNick.sender_name).toBe('Alice');
  });

  it('wires 3-tab LoginScreen (#emailPanel, full/modal support, timer cleanup) and dual-mode InviteUrlModal', () => {
    const login = fs.readFileSync(path.join(webSrc, 'components', 'LoginScreen.vue'), 'utf8');
    const invite = fs.readFileSync(path.join(webSrc, 'components', 'InviteUrlModal.vue'), 'utf8');

    // 3-column entry tabs: phone / email / qr
    expect(login).toContain('grid-template-columns: repeat(3, 1fr)');
    expect(login).toContain('id="tabPhone"');
    expect(login).toContain('id="tabEmail"');
    expect(login).toContain('id="tabQr"');
    expect(login).toContain("switchTab('email')");

    // Full #emailPanel contract & inputs
    expect(login).toContain('id="emailPanel"');
    expect(login).toContain('id="cEmail"');
    expect(login).toContain('type="email"');
    expect(login).toContain('inputmode="email"');
    expect(login).toContain('maxlength="254"');
    expect(login).toContain('autocomplete="email"');
    expect(login).toContain('id="cEmailCode"');
    expect(login).toContain('id="cSendEmailCode"');
    expect(login).toContain('id="cEmailHint"');
    expect(login).toContain('id="cEmailErr"');
    expect(login).toContain('id="cEmailSubmit"');

    // Independent email cooldown timer + cleanup in onBeforeUnmount
    expect(login).toContain('let emailTimer = null');
    expect(login).toContain('startEmailCooldown');
    const unmountBody = login.slice(login.indexOf('onBeforeUnmount('));
    expect(unmountBody).toContain('clearInterval(emailTimer)');
    expect(unmountBody).toContain('clearInterval(smsTimer)');

    // 429 cooldown/rate-limit retryAfter, spam hint, invite modal in both send & login, modal=true compatibility
    expect(login).toContain('EMAIL_COOLDOWN');
    expect(login).toContain('EMAIL_RATE_LIMITED');
    expect(login).toContain('垃圾邮件');
    expect(login).toContain('sendEmailCode');
    expect(login).toContain('loginWithEmail');
    expect(login).toContain('formatEmailAuthError');
    expect(login).toContain(':mode="inviteModalMode"');
    expect(login).toContain(':email="normalizeEmailInput(email)"');
    expect(login).toContain("inviteModalMode.value = 'email'");
    expect(login).toContain("inviteModalMode.value = 'phone'");
    expect(login).toContain('is-modal-overlay');

    // Preserve 100% existing phone & QR panel IDs
    expect(login).toContain('id="phonePanel"');
    expect(login).toContain('id="cPhone"');
    expect(login).toContain('id="cCode"');
    expect(login).toContain('id="cSendCode"');
    expect(login).toContain('id="qrPanel"');
    expect(login).toContain('qrSessionSeq');

    // InviteUrlModal dual-mode contract
    expect(invite).toContain('sendEmailCode');
    expect(invite).toContain('sendSmsCode');
    expect(invite).toContain("default: 'phone'");
    expect(invite).toContain('email:');
    expect(invite).toContain("mode: 'email'");
    expect(invite).toContain("mode === 'email'");
  });

  it('wires emailMasked across ChatShellApp, SettingsView, and RoomSidebar', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    const settings = fs.readFileSync(path.join(webSrc, 'components', 'SettingsView.vue'), 'utf8');
    const sidebar = fs.readFileSync(path.join(webSrc, 'components', 'RoomSidebar.vue'), 'utf8');

    // ChatShellApp initializes & resets emailMasked in initial auth, handleSessionExpired, handleLogout
    const emailMaskedOccurrences = shell.match(/emailMasked:\s*''/g) || [];
    expect(emailMaskedOccurrences.length).toBeGreaterThanOrEqual(3);

    // SettingsView identity fallback, bound email subtitle, and updated logout subtitle
    expect(settings).toContain("props.auth.nickname || props.auth.phoneMasked || props.auth.emailMasked || '客户账号'");
    expect(settings).toContain('已绑定邮箱 ${props.auth.emailMasked}');
    expect(settings).toContain('手机号、邮箱或扫码登录');

    // RoomSidebar footer name fallback
    expect(sidebar).toContain("props.auth.nickname || props.auth.phoneMasked || props.auth.emailMasked || '配置'");
  });
});
