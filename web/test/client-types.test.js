import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  CLIENT_TYPE_HEADER,
  CLIENT_TYPE_LABELS,
  CLIENT_TYPE_ORDER,
  appendClientTypeQuery,
  detectClientType,
  getMemberClientTypeBadges,
  normalizeClientType,
  normalizeClientTypes,
  normalizeRoomMembersPayload
} from '../src/utils/members.js';
import { fetchRoomMembers, uploadAttachmentMessage } from '../src/api/client.js';
import { createSseManager } from '../src/api/sse.js';

describe('client type detection, normalization and admin-only badge rules', () => {
  it('exposes frozen client type constants and labels', () => {
    expect(CLIENT_TYPE_HEADER).toBe('X-Jianqiao-Client');
    expect(CLIENT_TYPE_ORDER).toEqual(['desktop', 'android', 'web_pc', 'web_mobile']);
    expect(CLIENT_TYPE_LABELS).toEqual({
      desktop: 'PC EXE',
      android: '安卓端',
      web_pc: 'PC 网页',
      web_mobile: '手机网页'
    });
  });

  it('detects desktop, web_mobile, and web_pc accurately', () => {
    expect(
      detectClientType({
        hasDesktopBridge: true,
        userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/126.0.0.0'
      })
    ).toBe('desktop');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) JianqiaoDesktop/2.5.14 Chrome/126.0'
      })
    ).toBe('desktop');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (Windows NT 10.0) Electron/31.2.0 Chrome/126.0'
      })
    ).toBe('desktop');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Mobile Safari/537.36'
      })
    ).toBe('web_mobile');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) Mobile/15E148 MicroMessenger/8.0.49'
      })
    ).toBe('web_mobile');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (HarmonyOS; OpenHarmony 4.0) AppleWebKit/537.36'
      })
    ).toBe('web_mobile');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/128.0.0.0 Safari/537.36'
      })
    ).toBe('web_pc');

    expect(
      detectClientType({
        hasDesktopBridge: false,
        userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) AppleWebKit/605.1.15 Safari/605.1.15'
      })
    ).toBe('web_pc');
  });

  it('normalizes, filters, deduplicates and orders client types by priority', () => {
    expect(normalizeClientType(' DESKTOP ')).toBe('desktop');
    expect(normalizeClientType('Android')).toBe('android');
    expect(normalizeClientType('web_pc')).toBe('web_pc');
    expect(normalizeClientType('web_mobile')).toBe('web_mobile');
    expect(normalizeClientType('ios')).toBe('');
    expect(normalizeClientType('')).toBe('');
    expect(normalizeClientType(null)).toBe('');

    expect(
      normalizeClientTypes([
        'web_mobile',
        'unknown',
        'web_pc',
        'android',
        'desktop',
        'ANDROID',
        '',
        null
      ])
    ).toEqual(['desktop', 'android', 'web_pc', 'web_mobile']);
  });

  it('parses online_client_types and last_client_type from room members payload', () => {
    const normalized = normalizeRoomMembersPayload({
      ok: true,
      room_token: 'tok_ct',
      total_count: 3,
      online_count: 2,
      offline_count: 1,
      members: [
        {
          member_id: 'staff:小旭',
          name: '小旭',
          role: 'staff',
          online: true,
          online_client_types: ['web_pc', 'desktop', 'android', 'desktop', 'invalid'],
          last_client_type: 'desktop'
        },
        {
          member_id: 'u_online_single',
          name: '客户甲',
          role: 'customer',
          online: true,
          online_client_types: ['web_mobile'],
          last_client_type: 'web_mobile'
        },
        {
          member_id: 'u_offline',
          name: '客户乙',
          role: 'customer',
          online: false,
          online_client_types: [],
          last_client_type: 'android'
        }
      ]
    });

    expect(normalized.members[0].onlineClientTypes).toEqual(['desktop', 'android', 'web_pc']);
    expect(normalized.members[0].lastClientType).toBe('desktop');
    expect(normalized.members[1].onlineClientTypes).toEqual(['web_mobile']);
    expect(normalized.members[1].lastClientType).toBe('web_mobile');
    expect(normalized.members[2].onlineClientTypes).toEqual([]);
    expect(normalized.members[2].lastClientType).toBe('android');
  });

  it('enforces admin-only visibility and online/offline badge derivation rules', () => {
    const multiOnline = {
      memberId: 'u_1',
      name: '客户A',
      role: 'customer',
      online: true,
      onlineClientTypes: ['web_mobile', 'desktop', 'android', 'desktop'],
      lastClientType: 'web_pc'
    };
    const fallbackOnline = {
      memberId: 'u_2',
      name: '客户B',
      role: 'customer',
      online: true,
      onlineClientTypes: [],
      lastClientType: 'android'
    };
    const offlineWithLast = {
      memberId: 'u_3',
      name: '客户C',
      role: 'customer',
      online: false,
      onlineClientTypes: ['desktop'],
      lastClientType: 'web_mobile'
    };
    const offlineEmpty = {
      memberId: 'u_4',
      name: '客户D',
      role: 'customer',
      online: false,
      onlineClientTypes: [],
      lastClientType: ''
    };
    const aiAssistant = {
      memberId: 'ai:assistant',
      name: '项目助手',
      role: 'ai',
      online: true,
      onlineClientTypes: ['desktop'],
      lastClientType: 'desktop'
    };

    // Regular customer (non-admin) MUST NEVER see any device badge even if payload contains fields
    expect(getMemberClientTypeBadges(multiOnline, { isAdmin: false })).toEqual([]);
    expect(getMemberClientTypeBadges(offlineWithLast, { isAdmin: false })).toEqual([]);
    expect(getMemberClientTypeBadges(multiOnline)).toEqual([]);

    // Admin view: online multi-device ordered deduped
    expect(getMemberClientTypeBadges(multiOnline, { isAdmin: true })).toEqual([
      { type: 'desktop', label: 'PC EXE' },
      { type: 'android', label: '安卓端' },
      { type: 'web_mobile', label: '手机网页' }
    ]);

    // Admin view: online fallback to lastClientType when onlineClientTypes is empty
    expect(getMemberClientTypeBadges(fallbackOnline, { isAdmin: true })).toEqual([
      { type: 'android', label: '安卓端' }
    ]);

    // Admin view: offline shows only lastClientType (ignores onlineClientTypes)
    expect(getMemberClientTypeBadges(offlineWithLast, { isAdmin: true })).toEqual([
      { type: 'web_mobile', label: '手机网页' }
    ]);
    expect(getMemberClientTypeBadges(offlineEmpty, { isAdmin: true })).toEqual([]);

    // AI assistant never displays client badges
    expect(getMemberClientTypeBadges(aiAssistant, { isAdmin: true })).toEqual([]);
  });

  it('appends client query param cleanly for SSE URLs', () => {
    expect(appendClientTypeQuery('/api/admin/events', 'desktop')).toBe('/api/admin/events?client=desktop');
    expect(appendClientTypeQuery('/api/rooms/r1/events?after_id=42', 'web_pc')).toBe(
      '/api/rooms/r1/events?after_id=42&client=web_pc'
    );
    expect(appendClientTypeQuery('/api/admin/events?client=old', 'web_mobile')).toBe(
      '/api/admin/events?client=web_mobile'
    );
    expect(appendClientTypeQuery('/api/admin/events', 'invalid')).toBe('/api/admin/events');
  });
});

describe('active client type reporting on HTTP, SSE, and OSS isolation', () => {
  const originalFetch = globalThis.fetch;
  const originalXhr = globalThis.XMLHttpRequest;
  const originalEventSource = globalThis.EventSource;
  const originalWindow = globalThis.window;

  afterEach(() => {
    globalThis.fetch = originalFetch;
    globalThis.XMLHttpRequest = originalXhr;
    globalThis.EventSource = originalEventSource;
    if (originalWindow === undefined) {
      delete globalThis.window;
    } else {
      globalThis.window = originalWindow;
    }
    vi.restoreAllMocks();
  });

  it('attaches X-Jianqiao-Client to same-origin fetch requests', async () => {
    globalThis.window = {
      jianqiaoDesktop: { platform: 'win32' },
      navigator: { userAgent: 'Mozilla/5.0 (Windows NT 10.0)' }
    };

    const calls = [];
    globalThis.fetch = vi.fn(async (url, init) => {
      calls.push({ url, headers: init?.headers || {} });
      return {
        status: 200,
        ok: true,
        json: async () => ({ ok: true, room_token: 'r1', members: [] })
      };
    });

    await fetchRoomMembers('r1');
    expect(calls).toHaveLength(1);
    expect(calls[0].headers['X-Jianqiao-Client']).toBe('desktop');
  });

  it('attaches X-Jianqiao-Client on multipart XHR but NEVER on cross-origin OSS presigned PUT', async () => {
    globalThis.window = {
      jianqiaoDesktop: { platform: 'win32' },
      navigator: { userAgent: 'Mozilla/5.0 (Windows NT 10.0)' }
    };

    const fetchCalls = [];
    globalThis.fetch = vi.fn(async (url, init) => {
      fetchCalls.push({ url, headers: init?.headers || {} });
      if (String(url).endsWith('/uploads/presign')) {
        return {
          status: 200,
          ok: true,
          json: async () => ({
            upload_id: 'up_123',
            upload_url: 'https://oss-cn-hangzhou.aliyuncs.com/bucket/demo.pdf?Signature=abc',
            method: 'PUT',
            headers: { 'Content-Type': 'application/pdf' }
          })
        };
      }
      return {
        status: 200,
        ok: true,
        json: async () => ({ ok: true, message: { id: 99, content: 'demo.pdf' } })
      };
    });

    const xhrRecords = [];
    class FakeXHR {
      constructor() {
        this.headers = {};
        this.upload = {};
        this.withCredentials = false;
        this.status = 200;
        this.responseText = JSON.stringify({ message: { id: 88 } });
      }
      open(method, url) {
        this.method = method;
        this.url = url;
      }
      setRequestHeader(k, v) {
        this.headers[k] = v;
      }
      send() {
        xhrRecords.push({
          method: this.method,
          url: this.url,
          withCredentials: this.withCredentials,
          headers: { ...this.headers }
        });
        queueMicrotask(() => this.onload?.());
      }
    }
    globalThis.XMLHttpRequest = FakeXHR;

    const fakeFile = new File(['demo-content'], 'demo.pdf', { type: 'application/pdf' });

    // 1) Direct OSS PUT path: same-origin fetch has X-Jianqiao-Client; cross-origin OSS PUT MUST NOT!
    await uploadAttachmentMessage('room1', fakeFile, { directUpload: true });
    expect(fetchCalls).toHaveLength(2);
    expect(fetchCalls[0].headers['X-Jianqiao-Client']).toBe('desktop');
    expect(fetchCalls[1].headers['X-Jianqiao-Client']).toBe('desktop');

    expect(xhrRecords).toHaveLength(1);
    expect(xhrRecords[0].method).toBe('PUT');
    expect(xhrRecords[0].withCredentials).toBe(false);
    expect(xhrRecords[0].headers['Content-Type']).toBe('application/pdf');
    expect(xhrRecords[0].headers['X-Jianqiao-Client']).toBeUndefined();
    expect(
      Object.keys(xhrRecords[0].headers).some((k) => k.toLowerCase() === 'x-jianqiao-client')
    ).toBe(false);

    // 2) Legacy same-origin multipart XHR path: MUST include X-Jianqiao-Client
    await uploadAttachmentMessage('room1', fakeFile, { directUpload: false });
    expect(xhrRecords).toHaveLength(2);
    expect(xhrRecords[1].method).toBe('POST');
    expect(xhrRecords[1].url).toBe('/api/rooms/room1/messages');
    expect(xhrRecords[1].withCredentials).toBe(true);
    expect(xhrRecords[1].headers['X-Jianqiao-Client']).toBe('desktop');
  });

  it('appends ?client=<type> on global and room fallback SSE streams', () => {
    globalThis.window = {
      navigator: { userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) Mobile/15E148' }
    };

    const openedUrls = [];
    class FakeEventSource {
      constructor(url) {
        openedUrls.push(url);
      }
      addEventListener() {}
      close() {}
    }
    globalThis.EventSource = FakeEventSource;

    const sse = createSseManager({});
    sse.startGlobal(true);
    sse.startGlobal(false);
    sse.startRoomFallback('tok_abc', 0);
    sse.startRoomFallback('tok_abc', 123);
    sse.stop();

    expect(openedUrls).toEqual([
      '/api/admin/events?client=web_mobile',
      '/api/users/events?client=web_mobile',
      '/api/rooms/tok_abc/events?client=web_mobile',
      '/api/rooms/tok_abc/events?after_id=123&client=web_mobile'
    ]);
  });

  it('keeps RoomMembersDrawer client type pills strictly gated on isAdmin', () => {
    const src = readFileSync(resolve(process.cwd(), 'src/components/RoomMembersDrawer.vue'), 'utf8');
    expect(src).toContain('getMemberClientTypeBadges');
    expect(src).toContain('isAdmin: props.isAdmin');
    expect(src).toContain('rmd-client-pill');
  });
});
