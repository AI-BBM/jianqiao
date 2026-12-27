import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  createQrLogin,
  deleteRoomMessage,
  fetchRoomDetail,
  fetchRoomMembers,
  fetchRoomMessages,
  requestGuestSession,
  sendTextMessage,
  uploadAttachmentMessage
} from '../src/api/client.js';
import { createSseManager } from '../src/api/sse.js';
import {
  DEFAULT_GUEST_PERMISSIONS,
  GUEST_BANNER_TEXT,
  GUEST_LOGIN_REQUIRED_CODE,
  GUEST_MODE_AUTHENTICATED,
  GUEST_MODE_READONLY,
  ROOM_ARCHIVED_CODE,
  ROOM_NOT_FOUND_CODE,
  createDefaultGuestState,
  getGuestLoginPrompt,
  isGuestLoginRequiredCode,
  isGuestLoginRequiredError,
  isRoomArchivedError,
  normalizeGuestPermissions,
  parseGuestSessionResponse,
  resolveGuestLoadFailureAction,
  shouldEnterGuestPreview
} from '../src/utils/guestMode.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Web Guest Temporary Read-Only Room Preview & Modal Login Upgrade (Issue #264)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('determines guest preview eligibility strictly (web /r/:token unauthenticated online only)', () => {
    // Eligible: unauthenticated web browser visiting /r/:token
    expect(
      shouldEnterGuestPreview({
        authenticated: false,
        offlineMode: false,
        routeRoomToken: 'tok_room_264',
        isDesktopApp: false
      })
    ).toBe(true);

    // Ineligible: /app (no routeRoomToken) or blank token
    expect(
      shouldEnterGuestPreview({
        authenticated: false,
        offlineMode: false,
        routeRoomToken: '',
        isDesktopApp: false
      })
    ).toBe(false);
    expect(
      shouldEnterGuestPreview({
        authenticated: false,
        offlineMode: false,
        routeRoomToken: '   ',
        isDesktopApp: false
      })
    ).toBe(false);

    // Ineligible: desktop client (Electron) always uses full-screen login
    expect(
      shouldEnterGuestPreview({
        authenticated: false,
        offlineMode: false,
        routeRoomToken: 'tok_room_264',
        isDesktopApp: true
      })
    ).toBe(false);

    // Ineligible: already authenticated or offline snapshot mode
    expect(
      shouldEnterGuestPreview({
        authenticated: true,
        offlineMode: false,
        routeRoomToken: 'tok_room_264',
        isDesktopApp: false
      })
    ).toBe(false);
    expect(
      shouldEnterGuestPreview({
        authenticated: false,
        offlineMode: true,
        routeRoomToken: 'tok_room_264',
        isDesktopApp: false
      })
    ).toBe(false);
  });

  it('normalizes guest permissions and parses all guest-session response outcomes accurately', () => {
    expect(DEFAULT_GUEST_PERMISSIONS).toEqual({
      canReadMessages: true,
      canSendMessages: false,
      canDownloadFiles: false,
      canViewMembers: false
    });
    expect(createDefaultGuestState()).toEqual({
      active: false,
      roomToken: '',
      expiresAt: '',
      permissions: DEFAULT_GUEST_PERMISSIONS
    });

    // Backend snake_case permissions
    expect(
      normalizeGuestPermissions({
        can_read_messages: true,
        can_send_messages: false,
        can_download_files: false,
        can_view_members: false
      })
    ).toEqual({
      canReadMessages: true,
      canSendMessages: false,
      canDownloadFiles: false,
      canViewMembers: false
    });

    // 200 guest_readonly
    const guestOk = parseGuestSessionResponse({
      status: 200,
      ok: true,
      data: {
        ok: true,
        mode: GUEST_MODE_READONLY,
        room_token: 'tok_demo',
        expires_at: '2026-12-28T04:00:00Z',
        permissions: {
          can_read_messages: true,
          can_send_messages: false,
          can_download_files: false,
          can_view_members: false
        }
      }
    });
    expect(guestOk).toMatchObject({
      outcome: 'guest_readonly',
      mode: GUEST_MODE_READONLY,
      roomToken: 'tok_demo',
      expiresAt: '2026-12-28T04:00:00Z',
      permissions: DEFAULT_GUEST_PERMISSIONS,
      code: '',
      error: ''
    });

    // 200 authenticated
    const authed = parseGuestSessionResponse({
      status: 200,
      ok: true,
      data: { ok: true, mode: GUEST_MODE_AUTHENTICATED }
    });
    expect(authed).toMatchObject({
      outcome: 'authenticated',
      mode: GUEST_MODE_AUTHENTICATED,
      code: '',
      error: ''
    });

    // 403 ROOM_ARCHIVED -> fallback to full-screen login with clear reason
    const archived = parseGuestSessionResponse({
      status: 403,
      ok: false,
      data: { ok: false, code: ROOM_ARCHIVED_CODE, error: '该房间已归档，无法临时浏览' }
    });
    expect(archived).toMatchObject({
      outcome: 'fallback_login',
      code: ROOM_ARCHIVED_CODE,
      error: '该房间已归档，无法临时浏览',
      httpStatus: 403
    });

    // 404 with JSON message (real non-existent room) -> fallback with message
    const notFoundJson = parseGuestSessionResponse({
      status: 404,
      ok: false,
      data: { ok: false, code: ROOM_NOT_FOUND_CODE, error: '房间不存在' }
    });
    expect(notFoundJson).toMatchObject({
      outcome: 'fallback_login',
      code: ROOM_NOT_FOUND_CODE,
      error: '房间不存在',
      httpStatus: 404,
      notFound: true
    });

    // 404 with null body (backend endpoint not yet deployed) -> silent safe fallback to original LoginScreen
    const undeployed404 = parseGuestSessionResponse({
      status: 404,
      ok: false,
      data: null
    });
    expect(undeployed404).toMatchObject({
      outcome: 'fallback_login',
      httpStatus: 404,
      notFound: true,
      error: ''
    });

    // Network failure -> fallback with network error hint
    const netErr = parseGuestSessionResponse({ networkError: true });
    expect(netErr).toMatchObject({
      outcome: 'fallback_login',
      networkError: true
    });
    expect(netErr.error).toContain('网络');
  });

  it('recognizes GUEST_LOGIN_REQUIRED / ROOM_ARCHIVED errors, login prompt strings, and guest load failure recovery', () => {
    expect(isGuestLoginRequiredCode('GUEST_LOGIN_REQUIRED')).toBe(true);
    expect(isGuestLoginRequiredCode(' guest_login_required ')).toBe(true);
    expect(isGuestLoginRequiredCode('OTHER')).toBe(false);

    expect(isGuestLoginRequiredError({ status: 401, code: GUEST_LOGIN_REQUIRED_CODE })).toBe(true);
    expect(isGuestLoginRequiredError({ status: 401, code: '' })).toBe(false);
    expect(isGuestLoginRequiredError({ status: 403, code: GUEST_LOGIN_REQUIRED_CODE })).toBe(false);

    expect(isRoomArchivedError({ status: 403, code: ROOM_ARCHIVED_CODE })).toBe(true);
    expect(isRoomArchivedError({ status: 403, code: 'SMS_ACCESS_DENIED' })).toBe(false);

    // Contextual modal prompts
    expect(getGuestLoginPrompt('send')).toContain('发送消息');
    expect(getGuestLoginPrompt('attachment')).toContain('文件');
    expect(getGuestLoginPrompt('image')).toContain('图片');
    expect(getGuestLoginPrompt('video')).toContain('视频');
    expect(getGuestLoginPrompt('file_preview')).toContain('预览');
    expect(getGuestLoginPrompt('file_download')).toContain('下载');
    expect(getGuestLoginPrompt('reply')).toContain('引用回复');
    expect(getGuestLoginPrompt('choice')).toContain('选项');
    expect(getGuestLoginPrompt('members')).toContain('成员');
    expect(getGuestLoginPrompt('expired')).toContain('过期');
    expect(getGuestLoginPrompt('manual')).toContain('登录');
    expect(GUEST_BANNER_TEXT).toContain('只读');

    // Guest load failure recovery: first 401 silently retries guest session; second 401 opens login modal (never handleSessionExpired!)
    expect(resolveGuestLoadFailureAction({ status: 401, alreadyRetried: false })).toEqual({
      action: 'retry_guest_session'
    });
    expect(resolveGuestLoadFailureAction({ status: 401, alreadyRetried: true })).toEqual({
      action: 'open_login_modal',
      reason: 'expired'
    });
    expect(
      resolveGuestLoadFailureAction({
        status: 403,
        code: ROOM_ARCHIVED_CODE,
        error: '房间已归档'
      })
    ).toEqual({
      action: 'fallback_fullscreen_login',
      message: '房间已归档'
    });
    expect(
      resolveGuestLoadFailureAction({
        status: 404,
        code: ROOM_NOT_FOUND_CODE,
        error: '房间不存在'
      })
    ).toEqual({
      action: 'fallback_fullscreen_login',
      message: '房间不存在'
    });
    expect(resolveGuestLoadFailureAction({ status: 500, error: '服务异常' })).toEqual({
      action: 'toast',
      message: '服务异常'
    });
  });

  it('requestGuestSession posts to /api/rooms/{token}/guest-session with credentials=include and handles all outcomes', async () => {
    const calls = [];
    const fetchMock = vi.fn(async (url, init) => {
      calls.push({ url, method: init?.method, credentials: init?.credentials });
      if (String(url).includes('tok_ok')) {
        return {
          status: 200,
          ok: true,
          json: async () => ({
            ok: true,
            mode: 'guest_readonly',
            room_token: 'tok_ok',
            expires_at: '2026-12-28T00:00:00Z',
            permissions: {
              can_read_messages: true,
              can_send_messages: false,
              can_download_files: false,
              can_view_members: false
            }
          })
        };
      }
      if (String(url).includes('tok_authed')) {
        return {
          status: 200,
          ok: true,
          json: async () => ({ ok: true, mode: 'authenticated' })
        };
      }
      if (String(url).includes('tok_archived')) {
        return {
          status: 403,
          ok: false,
          json: async () => ({ ok: false, code: 'ROOM_ARCHIVED', error: '该房间已归档' })
        };
      }
      if (String(url).includes('tok_404_plain')) {
        return {
          status: 404,
          ok: false,
          json: async () => {
            throw new SyntaxError('404 page not found');
          }
        };
      }
      throw new TypeError('Failed to fetch');
    });
    vi.stubGlobal('fetch', fetchMock);

    const resOk = await requestGuestSession('tok_ok');
    expect(calls[0]).toEqual({
      url: '/api/rooms/tok_ok/guest-session',
      method: 'POST',
      credentials: 'include'
    });
    expect(resOk.outcome).toBe('guest_readonly');
    expect(resOk.roomToken).toBe('tok_ok');
    expect(resOk.permissions.canSendMessages).toBe(false);

    const resAuthed = await requestGuestSession('tok_authed');
    expect(resAuthed.outcome).toBe('authenticated');

    const resArchived = await requestGuestSession('tok_archived');
    expect(resArchived.outcome).toBe('fallback_login');
    expect(resArchived.code).toBe('ROOM_ARCHIVED');
    expect(resArchived.error).toBe('该房间已归档');

    const resPlain404 = await requestGuestSession('tok_404_plain');
    expect(resPlain404.outcome).toBe('fallback_login');
    expect(resPlain404.notFound).toBe(true);
    expect(resPlain404.error).toBe('');

    const resNetErr = await requestGuestSession('tok_neterr');
    expect(resNetErr.outcome).toBe('fallback_login');
    expect(resNetErr.networkError).toBe(true);
  });

  it('createQrLogin optionally attaches room_token while remaining 100% backward compatible', async () => {
    const bodies = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url, init) => {
        bodies.push(JSON.parse(init?.body || '{}'));
        return {
          status: 200,
          ok: true,
          json: async () => ({ ok: true, qr_id: 'qr_1', poll_secret: 'sec_1', expires_in: 180 })
        };
      })
    );

    await createQrLogin();
    expect(bodies[0]).toEqual({ client_type: 'web', device_name: '舰桥网页端' });
    expect('room_token' in bodies[0]).toBe(false);

    await createQrLogin('web', 'tok_room_qr');
    expect(bodies[1]).toEqual({
      client_type: 'web',
      device_name: '舰桥网页端',
      room_token: 'tok_room_qr'
    });

    await createQrLogin({ clientType: 'web', roomToken: 'tok_obj_qr' });
    expect(bodies[2]).toEqual({
      client_type: 'web',
      device_name: '舰桥网页端',
      room_token: 'tok_obj_qr'
    });
  });

  it('preserves server error code (GUEST_LOGIN_REQUIRED) on 401 across API helpers without breaking normal 401 messages', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url) => {
        if (String(url).includes('guest_blocked')) {
          return {
            status: 401,
            ok: false,
            json: async () => ({
              ok: false,
              code: 'GUEST_LOGIN_REQUIRED',
              error: '请先登录后再操作'
            })
          };
        }
        return {
          status: 401,
          ok: false,
          json: async () => ({ ok: false, error: 'unauthorized' })
        };
      })
    );

    // GUEST_LOGIN_REQUIRED preserves code & message
    await expect(sendTextMessage('guest_blocked', { content: 'hi' })).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED',
      message: '请先登录后再操作'
    });
    await expect(fetchRoomMembers('guest_blocked')).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED'
    });
    await expect(deleteRoomMessage('guest_blocked', 12)).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED'
    });
    await expect(fetchRoomDetail('guest_blocked')).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED'
    });
    await expect(fetchRoomMessages('guest_blocked')).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED'
    });

    // Presigned direct upload 401 with GUEST_LOGIN_REQUIRED
    const fakeFile = new File(['hello'], 'doc.pdf', { type: 'application/pdf' });
    await expect(
      uploadAttachmentMessage('guest_blocked', fakeFile, { directUpload: true })
    ).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED',
      message: '请先登录后再操作'
    });

    // Multipart upload 401 with GUEST_LOGIN_REQUIRED
    class MockGuest401Xhr {
      constructor() {
        this.upload = {};
      }
      open() {}
      setRequestHeader() {}
      send() {
        queueMicrotask(() => {
          this.status = 401;
          this.responseText = JSON.stringify({
            ok: false,
            code: 'GUEST_LOGIN_REQUIRED',
            error: '请先登录后再操作'
          });
          this.onload?.();
        });
      }
    }
    vi.stubGlobal('XMLHttpRequest', MockGuest401Xhr);
    await expect(
      uploadAttachmentMessage('guest_blocked', fakeFile, { directUpload: false })
    ).rejects.toMatchObject({
      status: 401,
      code: 'GUEST_LOGIN_REQUIRED',
      message: '请先登录后再操作'
    });

    // Regular expired session 401 keeps exact legacy message '登录状态已过期'
    await expect(sendTextMessage('regular_expired', { content: 'hi' })).rejects.toMatchObject({
      status: 401,
      message: '登录状态已过期'
    });
  });

  it('connects single-room SSE via startRoomFallback with credentials=include and dispatches message & message_deleted', () => {
    const opened = [];
    const listeners = new Map();
    class FakeEventSource {
      constructor(url, opts) {
        this.url = url;
        this.opts = opts;
        opened.push({ url, opts });
      }
      addEventListener(type, fn) {
        listeners.set(type, fn);
      }
      close() {}
    }
    vi.stubGlobal('EventSource', FakeEventSource);

    const received = [];
    const deleted = [];
    const sse = createSseManager({
      onMessage(p) {
        received.push(p);
      },
      onMessageDeleted(p) {
        deleted.push(p);
      }
    });

    sse.startRoomFallback('tok_guest_1', 42);
    expect(opened).toHaveLength(1);
    expect(opened[0].url).toContain('/api/rooms/tok_guest_1/events?after_id=42');
    expect(opened[0].opts).toEqual({ withCredentials: true });

    listeners.get('message')({
      data: JSON.stringify({ room_token: 'tok_guest_1', message: { id: 43, content: '实时公开消息' } })
    });
    listeners.get('message_deleted')({
      data: JSON.stringify({ room_token: 'tok_guest_1', message_id: 42 })
    });
    expect(received).toHaveLength(1);
    expect(received[0].message.id).toBe(43);
    expect(deleted).toEqual([{ room_token: 'tok_guest_1', message_id: 42 }]);
    sse.stop();
  });

  it('enforces zero /attachments/* requests in guestMode and intercepts every write/media/file/choice/info interaction in ChatWorkspace & ChoiceCard', () => {
    const ws = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    const choiceCard = fs.readFileSync(path.join(webSrc, 'components', 'ChoiceCard.vue'), 'utf8');

    // Prop & emit contract
    expect(ws).toContain('guestMode:');
    expect(ws).toContain("'require-login'");
    expect(ws).toContain('requireGuestLogin');

    // Guest mode MUST NEVER render <img :src=...> or <video :src=...> for attachments; must render locked cards first via v-if="guestMode"
    expect(ws).toMatch(/<button[\s\S]*?v-if="guestMode && isImageAttachment\(msg\)"[\s\S]*?登录后查看图片/);
    expect(ws).toMatch(/<img[\s\S]*?v-else-if="isImageAttachment\(msg\)"/);
    expect(ws).toMatch(/<button[\s\S]*?v-(?:else-)?if="guestMode && isVideoAttachment\(msg\)"[\s\S]*?登录后播放视频/);
    expect(ws).toMatch(/<button[\s\S]*?v-else-if="isVideoAttachment\(msg\)"[\s\S]*?<video/);

    // File card in guest mode uses button actions instead of exposing raw /attachments/* href links
    expect(ws).toMatch(/<template v-if="guestMode">[\s\S]*?requireGuestLogin\('file_preview'\)[\s\S]*?requireGuestLogin\('file_download'\)/);

    // Every interactive entrypoint intercepts guestMode
    expect(ws).toContain("requireGuestLogin('image')");
    expect(ws).toContain("requireGuestLogin('video')");
    expect(ws).toContain("requireGuestLogin('file_preview')");
    expect(ws).toContain("requireGuestLogin('file_download')");
    expect(ws).toContain("requireGuestLogin('reply')");
    expect(ws).toContain("requireGuestLogin('choice')");
    expect(ws).toContain("requireGuestLogin('members')");
    expect(ws).toContain("requireGuestLogin('send')");
    expect(ws).toContain("requireGuestLogin('attachment')");

    // Guest mode hides mobile back button, delete button, stealth controls, read receipts, and never marks messages as "mine"
    expect(ws).toMatch(/if\s*\(props\.guestMode\)\s*return\s+false;/);
    expect(ws).toContain('v-if="!guestMode"');
    expect(ws).toContain('!guestMode && auth.isAdmin');
    expect(ws).toContain(':readonly="guestMode"');

    // Global paste MUST keep isForeignEditableTarget check before guest interception so modal LoginScreen inputs paste cleanly
    const processPasteBody = ws.slice(ws.indexOf('function processPasteEvent'), ws.indexOf('function handlePaste'));
    expect(processPasteBody.indexOf('isForeignEditableTarget')).toBeGreaterThan(-1);
    expect(processPasteBody.indexOf('isForeignEditableTarget')).toBeLessThan(
      processPasteBody.indexOf('props.guestMode')
    );

    // ChoiceCard intercepts guest clicks cleanly
    expect(choiceCard).toContain('guestMode:');
    expect(choiceCard).toContain("'require-login'");
  });

  it('wires ChatShellApp guest bootstrap, single-room SSE, pagination 401 retry, zero cache pollution, and seamless modal login upgrade', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    const login = fs.readFileSync(path.join(webSrc, 'components', 'LoginScreen.vue'), 'utf8');
    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');

    // ChatShellApp guest bootstrap & isolation
    expect(shell).toContain('requestGuestSession');
    expect(shell).toContain('shouldEnterGuestPreview');
    expect(shell).toContain('resolveGuestLoadFailureAction');
    expect(shell).toContain('isGuestLoginRequiredError');
    expect(shell).toContain('sseManager.startRoomFallback');
    expect(shell).toContain('id="guestReadonlyBanner"');
    expect(shell).toContain('id="guestBannerLoginBtn"');
    expect(shell).toContain('GUEST_BANNER_TEXT');
    expect(shell).toContain('立即登录');
    expect(shell).toContain(':guest-mode="guestMode"');
    expect(shell).toContain('@require-login="openGuestLoginModal"');

    // Guest mode hides RoomSidebar, resize handle, SettingsView, and mobileTabbar
    expect(shell).toMatch(/<RoomSidebar[\s\S]*?v-if="!guestMode"/);
    expect(shell).toMatch(/<SettingsView[\s\S]*?v-if="!guestMode"/);
    expect(shell).toMatch(/<nav[\s\S]*?v-if="!guestMode"[\s\S]*?id="mobileTabbar"/);

    // Guest mode renders modal LoginScreen and preserves full-screen LoginScreen fallback
    expect(shell).toMatch(/v-else-if="!auth\.authenticated && !guestMode"/);
    expect(shell).toMatch(/<LoginScreen[\s\S]*?v-if="guestMode && guestLoginModalOpen"[\s\S]*?:modal="true"/);

    // LoginScreen modal support & full-screen compatibility
    expect(login).toContain('modal:');
    expect(login).toContain('promptMessage:');
    expect(login).toContain("'close'");
    expect(login).toContain('id="loginModalCloseBtn"');
    expect(login).toContain('id="loginPromptBanner"');
    expect(login).toContain('is-modal-overlay');
    expect(login).toContain("createQrLogin('web', props.routeRoomToken)");

    // Styles for guest banner & locked cards
    expect(css).toContain('.guest-readonly-banner');
    expect(css).toContain('.msg-guest-locked-card');

    // Guest mode MUST NOT write offline snapshots, touch chatCache, call markRoomRead, or call fetchRoomMembers
    const enterGuestBody = shell.slice(
      shell.indexOf('async function enterGuestRoom'),
      shell.indexOf('async function loadRoomMembers')
    );
    expect(enterGuestBody).not.toContain('saveOfflineAuthSnapshot');
    expect(enterGuestBody).not.toContain('chatCache.');
    expect(enterGuestBody).not.toContain('markRoomRead');
    expect(enterGuestBody).not.toContain('fetchRoomMembers');
    expect(enterGuestBody).not.toContain('fetchRooms');
    expect(enterGuestBody).not.toContain('handleSessionExpired');

    // Guest SSE handler MUST return early without writing chatCache, calling markRoomRead, or refreshing room list
    const sseOnMsgStart = shell.indexOf('onMessage(payload)');
    const sseOnMsgEnd = shell.indexOf('onMessageDeleted(payload)');
    const sseOnMsgBody = shell.slice(sseOnMsgStart, sseOnMsgEnd);
    const guestBranch = sseOnMsgBody.slice(
      sseOnMsgBody.indexOf('if (guestMode.value)'),
      sseOnMsgBody.indexOf('const viewingActive')
    );
    expect(guestBranch).toContain('return;');
    expect(guestBranch).not.toContain('chatCache');
    expect(guestBranch).not.toContain('markRoomRead');
    expect(guestBranch).not.toContain('refreshRoomList');

    // Guest pagination branch MUST NOT touch chatCache or call handleSessionExpired
    const loadMoreBody = shell.slice(
      shell.indexOf('async function handleLoadMore'),
      shell.indexOf('async function handleSendText')
    );
    const guestLoadMoreBranch = loadMoreBody.slice(
      loadMoreBody.indexOf('if (guestMode.value)'),
      loadMoreBody.indexOf('const key = accountKey.value;')
    );
    expect(guestLoadMoreBranch).toContain('resolveGuestLoadFailureAction');
    expect(guestLoadMoreBranch).toContain('renewGuestSession');
    expect(guestLoadMoreBranch).not.toContain('chatCache');
    expect(guestLoadMoreBranch).not.toContain('handleSessionExpired');
  });
});
