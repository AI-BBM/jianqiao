import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchUploadCapabilities, fetchUploadLimitMb, uploadAttachmentMessage } from '../src/api/client.js';
import { shouldShowMessageReadStatus } from '../src/utils/readReceipts.js';
import {
  BYTES_PER_MB,
  DEFAULT_MAX_UPLOAD_BYTES,
  DEFAULT_MAX_UPLOAD_MB,
  buildUploadErrorMessage,
  computeUploadProgress,
  createOptimisticUploadMessage,
  formatFileBytes,
  formatUploadSizeMb,
  formatUploadStatusText,
  isSafePresignedUploadUrl,
  mergeMessagesWithPendingUploads,
  normalizeUploadContentType,
  validateUploadFileSize
} from '../src/utils/upload.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

function createMockXhrFactory(behaviors = []) {
  const queue = [...behaviors];
  const instances = [];

  class MockXMLHttpRequest {
    constructor() {
      this.upload = {};
      this.withCredentials = false;
      this.timeout = 0;
      this.status = 0;
      this.responseText = '';
      this.method = '';
      this.url = '';
      this.body = null;
      this.requestHeaders = {};
      this.aborted = false;
      this._behavior = queue.shift() || {};
      instances.push(this);
    }

    open(method, url) {
      this.method = method;
      this.url = url;
    }

    setRequestHeader(key, value) {
      this.requestHeaders[key] = value;
    }

    abort() {
      this.aborted = true;
      if (typeof this.onabort === 'function') {
        this.onabort();
      }
    }

    send(body) {
      this.body = body;
      const b = this._behavior;
      if (typeof b.onSend === 'function') {
        b.onSend(this);
        return;
      }
      queueMicrotask(() => {
        if (this.aborted) return;
        if (Array.isArray(b.progressEvents)) {
          for (const ev of b.progressEvents) {
            if (this.aborted) return;
            this.upload.onprogress?.(ev);
          }
        }
        if (b.triggerUploadLoad && !this.aborted) {
          this.upload.onload?.();
        }
        if (this.aborted) return;
        if (b.networkError) {
          this.onerror?.();
          return;
        }
        if (b.timeoutError) {
          this.ontimeout?.();
          return;
        }
        this.status = b.status ?? 200;
        this.responseText = typeof b.responseText === 'string' ? b.responseText : JSON.stringify(b.json ?? {});
        this.onload?.();
      });
    }
  }

  return { MockXMLHttpRequest, instances };
}

describe('Large File Upload 200MB Guard, XHR Progress, Optimistic Bubble & Retry (Issues #194 & #206)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('defaults single-file limit to 200 MB and allows 106 MB and exact 200 MB files', () => {
    expect(DEFAULT_MAX_UPLOAD_MB).toBe(200);
    expect(DEFAULT_MAX_UPLOAD_BYTES).toBe(200 * 1024 * 1024);

    // Real customer 106 MB bidding PDF MUST pass without false blocking
    expect(validateUploadFileSize({ name: '工程标书.pdf', size: 106 * BYTES_PER_MB }).ok).toBe(true);

    // Exact 200 MB boundary MUST pass
    expect(validateUploadFileSize({ name: 'exact-200m.zip', size: 200 * BYTES_PER_MB }).ok).toBe(true);

    // 200 MB + 1 B MUST be rejected with clear non-contradictory message
    const over1b = validateUploadFileSize({ name: 'over-1b.bin', size: 200 * BYTES_PER_MB + 1 });
    expect(over1b.ok).toBe(false);
    expect(over1b.maxMb).toBe('200');
    expect(over1b.message).toContain('200 MB');
    expect(over1b.message).toContain('200.1 MB');

    // 256 MB file rejected with exact expected Chinese message
    const over256 = validateUploadFileSize({ name: 'huge.pdf', size: 256 * BYTES_PER_MB });
    expect(over256.ok).toBe(false);
    expect(over256.message).toBe('单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试');

    // Custom dynamic maxBytes overrides default cleanly
    expect(
      validateUploadFileSize({ name: 'doc.pdf', size: 106 * BYTES_PER_MB }, { maxBytes: 50 * BYTES_PER_MB }).ok
    ).toBe(false);
    expect(
      validateUploadFileSize({ name: 'big.zip', size: 350 * BYTES_PER_MB }, { maxBytes: 500 * BYTES_PER_MB }).ok
    ).toBe(true);

    expect(formatUploadSizeMb(106 * BYTES_PER_MB)).toBe('106.0');
    expect(formatUploadSizeMb(50 * 1024)).toBe('0.05');
  });

  it('formats bytes, computes uploading/processing/indeterminate progress, and formats status text accurately', () => {
    expect(formatFileBytes(0)).toBe('0 B');
    expect(formatFileBytes(512)).toBe('512 B');
    expect(formatFileBytes(1536)).toBe('1.5 KB');
    expect(formatFileBytes(51.4 * BYTES_PER_MB)).toBe('51.4 MB');
    expect(formatFileBytes(1.25 * 1024 * BYTES_PER_MB)).toBe('1.25 GB');

    const mid = computeUploadProgress(21.5 * BYTES_PER_MB, 51.4 * BYTES_PER_MB, 'uploading');
    expect(mid.percent).toBe(41);
    expect(mid.phase).toBe('uploading');
    expect(mid.indeterminate).toBe(false);

    // Reaching loaded >= total transitions smoothly to 99% processing phase (never stalls at 100%)
    const fullBody = computeUploadProgress(50 * BYTES_PER_MB, 50 * BYTES_PER_MB, 'uploading');
    expect(fullBody.percent).toBe(99);
    expect(fullBody.phase).toBe('processing');

    const processing = computeUploadProgress(10, 100, 'processing');
    expect(processing.percent).toBe(99);
    expect(processing.phase).toBe('processing');
    expect(processing.indeterminate).toBe(false);

    // Non-computable total (total <= 0) -> indeterminate mode
    const unknown = computeUploadProgress(1024, 0, 'uploading');
    expect(unknown.indeterminate).toBe(true);
    expect(unknown.percent).toBe(0);

    expect(
      formatUploadStatusText({
        uploadStatus: 'uploading',
        uploadPhase: 'uploading',
        uploadPercent: 42,
        uploadLoaded: 21.5 * BYTES_PER_MB,
        uploadTotal: 51.4 * BYTES_PER_MB,
        uploadIndeterminate: false
      })
    ).toBe('上传中 42% · 21.5 MB / 51.4 MB');

    expect(
      formatUploadStatusText({
        uploadStatus: 'uploading',
        uploadPhase: 'processing',
        uploadPercent: 99,
        uploadTotal: 51.4 * BYTES_PER_MB
      })
    ).toBe('上传中 99% · 服务端处理中…');

    expect(
      formatUploadStatusText({
        uploadStatus: 'uploading',
        uploadPhase: 'uploading',
        uploadIndeterminate: true,
        uploadTotal: 0
      })
    ).toBe('上传中…');

    expect(
      formatUploadStatusText({
        uploadStatus: 'failed',
        uploadError: '网络中断'
      })
    ).toBe('上传失败：网络中断');
  });

  it('uploadAttachmentMessage streams XHR progress, processing phase, AbortSignal cancel, 413, 401, and 500/502 errors', async () => {
    const fakeFile = new File([new Uint8Array(1024)], '标书.pdf', { type: 'application/pdf' });
    Object.defineProperty(fakeFile, 'size', { value: 256 * BYTES_PER_MB });

    const { MockXMLHttpRequest, instances } = createMockXhrFactory([
      // 1. Happy path with progress events + upload.onload processing
      {
        progressEvents: [
          { lengthComputable: true, loaded: 64 * BYTES_PER_MB, total: 256 * BYTES_PER_MB },
          { lengthComputable: true, loaded: 192 * BYTES_PER_MB, total: 256 * BYTES_PER_MB }
        ],
        triggerUploadLoad: true,
        status: 200,
        json: { ok: true, message: { id: 9001, attachment_id: 'att_1', attachment_name: '标书.pdf' } }
      },
      // 2. Nginx HTTP 413 returning HTML
      { status: 413, responseText: '<html>413 Request Entity Too Large</html>' },
      // 3. HTTP 413 with custom 150 MB limit
      { status: 413, responseText: '<html>413</html>' },
      // 4. HTTP 401 session expired
      { status: 401, json: { error: 'unauthorized' } },
      // 5. HTTP 500 with server JSON error
      { status: 500, json: { error: '存储写入异常' } },
      // 6. HTTP 502 with HTML fallback
      { status: 502, responseText: '<html>Bad Gateway</html>' },
      // 7. AbortSignal cancellation
      {
        onSend(xhr) {
          // Stay pending until aborted by AbortController
          xhr._pending = true;
        }
      }
    ]);
    vi.stubGlobal('XMLHttpRequest', MockXMLHttpRequest);

    // 1. Progress + processing + success
    const progressLog = [];
    const sent = await uploadAttachmentMessage('room_demo', fakeFile, {
      isAdmin: true,
      replyToId: 77,
      onProgress: (p) => progressLog.push(p)
    });
    expect(sent).toMatchObject({ id: 9001, attachment_id: 'att_1' });
    expect(instances[0].withCredentials).toBe(true);
    expect(instances[0].url).toBe('/api/rooms/room_demo/messages');
    expect(instances[0].timeout).toBeGreaterThanOrEqual(180000);
    expect(progressLog.map((p) => `${p.phase}:${p.percent}`)).toEqual([
      'uploading:25',
      'uploading:75',
      'processing:99'
    ]);

    // 2. Nginx HTML 413 -> default 200 MB clear Chinese error
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 413,
      message: '单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试'
    });

    // 3. Custom dynamic 150 MB limit 413
    await expect(
      uploadAttachmentMessage('room_demo', fakeFile, { maxBytes: 150 * BYTES_PER_MB })
    ).rejects.toMatchObject({
      status: 413,
      message: '单文件最大支持 150 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试'
    });

    // 4. HTTP 401
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 401,
      message: '登录状态已过期'
    });

    // 5. HTTP 500 JSON error
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 500,
      message: '存储写入异常'
    });

    // 6. HTTP 502 HTML fallback
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 502,
      message: '上传附件失败，请检查网络后重试'
    });

    // 7. AbortSignal cancellation
    const controller = new AbortController();
    const cancelPromise = uploadAttachmentMessage('room_demo', fakeFile, { signal: controller.signal });
    controller.abort();
    await expect(cancelPromise).rejects.toMatchObject({ aborted: true });

    expect(buildUploadErrorMessage({ status: 413 })).toBe(
      '单文件最大支持 200 MB，当前文件超出限制，请压缩或拆分后重试'
    );
  });

  it('merges pending optimistic uploads without duplicating server messages and strictly hides read badges on optimistic bubbles', () => {
    const file = new File([new Uint8Array(64)], '截图.png', { type: 'image/png' });
    const optimistic = createOptimisticUploadMessage({
      clientTempId: 'upload_1_1765000',
      roomToken: 'room_a',
      file,
      auth: { isAdmin: true, staffName: '小旭' },
      asStaff: true,
      previewUrl: 'blob:http://localhost/preview-1'
    });

    expect(optimistic.id).toBe(0);
    expect(optimistic.localUpload).toBe(true);
    expect(optimistic.uploadStatus).toBe('uploading');
    expect(optimistic.localPreviewUrl).toBe('blob:http://localhost/preview-1');

    // Optimistic upload bubbles MUST NEVER render admin read-receipt badges
    const customers = [{ memberId: 'u_1', name: '王总', role: 'customer', lastReadMsgId: 9999 }];
    expect(
      shouldShowMessageReadStatus({ isAdmin: true, message: optimistic, members: customers })
    ).toBe(false);

    const serverMsgs = [
      { id: 100, sender_role: 'staff', content: 'hi' },
      { id: 101, sender_role: 'customer', content: 'ok' }
    ];
    const merged = mergeMessagesWithPendingUploads(serverMsgs, [optimistic]);
    expect(merged).toHaveLength(3);
    expect(merged[2].clientTempId).toBe('upload_1_1765000');

    // If a pending upload already has resolvedServerId present in serverMessages, do not duplicate
    const resolvedPending = { ...optimistic, resolvedServerId: 101 };
    const deduped = mergeMessagesWithPendingUploads(serverMsgs, [resolvedPending]);
    expect(deduped).toHaveLength(2);
  });

  it('fetchUploadLimitMb reads dynamic max_upload_mb from GET /health and falls back safely to 200 MB', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({ max_upload_mb: 300, ok: true })
    });
    vi.stubGlobal('fetch', fetchMock);

    expect(await fetchUploadLimitMb()).toBe(300);
    expect(fetchMock.mock.calls[0][0]).toBe('/health');

    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({ ok: true })
    });
    expect(await fetchUploadLimitMb()).toBe(200);

    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({ max_upload_mb: -10, ok: true })
    });
    expect(await fetchUploadLimitMb()).toBe(200);

    fetchMock.mockRejectedValueOnce(new Error('Network down'));
    expect(await fetchUploadLimitMb()).toBe(200);
  });

  it('wires XHR upload, OSS direct upload capability, optimistic bubbles, cancel/retry/remove actions, and wrapping toast CSS', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('fetchUploadCapabilities');
    expect(shell).toContain('directUploadEnabled');
    expect(shell).toContain('validateUploadFileSize');
    expect(shell).toContain('maxUploadBytes');
    expect(shell).toContain('pendingUploadsByRoom');
    expect(shell).toContain('handleCancelUpload');
    expect(shell).toContain('handleRetryUpload');
    expect(shell).toContain('handleRemoveUpload');
    expect(shell).toContain('revokeObjectURL');

    const workspace = fs.readFileSync(path.join(webSrc, 'components', 'ChatWorkspace.vue'), 'utf8');
    expect(workspace).toContain('data-upload-status');
    expect(workspace).toContain('cancel-upload');
    expect(workspace).toContain('retry-upload');
    expect(workspace).toContain('remove-upload');

    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
    const toastBlock = css.match(/\.toast\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(toastBlock).not.toMatch(/white-space:\s*nowrap/);
    expect(toastBlock).toMatch(/word-break:\s*break-word/);
    expect(css).toContain('.msg-upload-progress-box');
    expect(css).toContain('.upload-progress-bar');
  });

  it('normalizes empty MIME to application/octet-stream, validates https presign URL, and parses /health capabilities', async () => {
    expect(normalizeUploadContentType({ name: 'archive.rar', type: '' })).toBe('application/octet-stream');
    expect(normalizeUploadContentType({ name: 'drawing.dwg', type: '   ' })).toBe('application/octet-stream');
    expect(normalizeUploadContentType({ name: 'spec.pdf', type: 'application/pdf' })).toBe('application/pdf');
    expect(normalizeUploadContentType('')).toBe('application/octet-stream');

    expect(isSafePresignedUploadUrl('https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/webchat/a.pdf?sig=1')).toBe(
      true
    );
    expect(isSafePresignedUploadUrl('http://insecure.oss.example.com/a.pdf')).toBe(false);
    expect(isSafePresignedUploadUrl('javascript:alert(1)')).toBe(false);
    expect(isSafePresignedUploadUrl('/relative/path')).toBe(false);
    expect(isSafePresignedUploadUrl('')).toBe(false);

    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({ ok: true, max_upload_mb: 250, direct_upload: true })
      })
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({ ok: true, max_upload_mb: 200, direct_upload: false })
      })
      .mockRejectedValueOnce(new Error('offline'));
    vi.stubGlobal('fetch', fetchMock);

    expect(await fetchUploadCapabilities()).toEqual({ maxUploadMb: 250, directUpload: true });
    expect(await fetchUploadCapabilities()).toEqual({ maxUploadMb: 200, directUpload: false });
    expect(await fetchUploadCapabilities()).toEqual({ maxUploadMb: 200, directUpload: false });
  });

  it('executes 3-step Direct-to-OSS Presigned PUT upload with withCredentials=false, verbatim headers, progress, and commit', async () => {
    const rawFile = new File([new Uint8Array(2048)], '设计图.dwg', { type: '' });
    Object.defineProperty(rawFile, 'size', { value: 120 * BYTES_PER_MB });

    const presignUrl = 'https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/webchat/room_a/up_123?OSSAccessKeyId=abc';
    const fetchMock = vi
      .fn()
      // Step 1: POST /uploads/presign
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          upload_id: 'up_123',
          method: 'PUT',
          upload_url: presignUrl,
          headers: {
            'Content-Type': 'application/octet-stream',
            'x-oss-object-acl': 'private'
          },
          expires_in: 600,
          max_upload_bytes: 209715200
        })
      })
      // Step 3: POST /messages with upload_id
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          message: {
            id: 9527,
            attachment_id: 'att_oss_1',
            attachment_name: '设计图.dwg',
            attachment_size: 120 * BYTES_PER_MB
          }
        })
      });
    vi.stubGlobal('fetch', fetchMock);

    // Step 2: XHR PUT directly to OSS
    const { MockXMLHttpRequest, instances } = createMockXhrFactory([
      {
        progressEvents: [
          { lengthComputable: true, loaded: 30 * BYTES_PER_MB, total: 120 * BYTES_PER_MB },
          { lengthComputable: true, loaded: 90 * BYTES_PER_MB, total: 120 * BYTES_PER_MB }
        ],
        triggerUploadLoad: true,
        status: 200,
        responseText: ''
      }
    ]);
    vi.stubGlobal('XMLHttpRequest', MockXMLHttpRequest);

    const progressEvents = [];
    const sent = await uploadAttachmentMessage('room_a', rawFile, {
      isAdmin: true,
      replyToId: 88,
      directUpload: true,
      onProgress: (p) => progressEvents.push(p)
    });

    expect(sent).toMatchObject({ id: 9527, attachment_id: 'att_oss_1' });

    // Verify Step 1 presign request normalized empty MIME to application/octet-stream
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls[0][0]).toBe('/api/rooms/room_a/uploads/presign');
    const presignBody = JSON.parse(fetchMock.mock.calls[0][1].body);
    expect(presignBody).toEqual({
      file_name: '设计图.dwg',
      content_type: 'application/octet-stream',
      size_bytes: 120 * BYTES_PER_MB
    });

    // Verify Step 2 XHR PUT security & headers
    expect(instances).toHaveLength(1);
    expect(instances[0].method).toBe('PUT');
    expect(instances[0].url).toBe(presignUrl);
    expect(instances[0].withCredentials).toBe(false);
    expect(instances[0].requestHeaders).toEqual({
      'Content-Type': 'application/octet-stream',
      'x-oss-object-acl': 'private'
    });
    expect(instances[0].body).toBe(rawFile);
    expect(instances[0].timeout).toBeGreaterThanOrEqual(180000);
    expect(progressEvents.map((p) => `${p.phase}:${p.percent}`)).toContain('uploading:25');
    expect(progressEvents.map((p) => `${p.phase}:${p.percent}`)).toContain('uploading:75');
    expect(progressEvents[progressEvents.length - 1]).toMatchObject({ phase: 'processing', percent: 99 });

    // Verify Step 3 commit /messages payload
    expect(fetchMock.mock.calls[1][0]).toBe('/api/rooms/room_a/messages');
    const commitBody = JSON.parse(fetchMock.mock.calls[1][1].body);
    expect(commitBody).toEqual({
      content: '',
      as_staff: true,
      upload_id: 'up_123',
      reply_to_id: 88
    });
  });

  it('falls back seamlessly to multipart on presign 501/404, refuses fallback on 401/413/non-https, and supports abort across all 3 steps', async () => {
    const file = new File([new Uint8Array(1024)], '标书.pdf', { type: 'application/pdf' });
    Object.defineProperty(file, 'size', { value: 256 * BYTES_PER_MB });

    // 1. presign 501 -> seamless fallback to multipart XHR POST
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ status: 501, ok: false, json: async () => ({ error: 'direct upload disabled' }) })
      .mockResolvedValueOnce({ status: 404, ok: false, json: async () => ({ error: 'not found' }) })
      .mockResolvedValueOnce({ status: 401, ok: false, json: async () => ({ error: 'unauthorized' }) })
      .mockResolvedValueOnce({ status: 413, ok: false, json: async () => ({ error: 'too large' }) })
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          upload_id: 'up_bad',
          method: 'PUT',
          upload_url: 'http://insecure.oss.example.com/bad',
          headers: {}
        })
      });
    vi.stubGlobal('fetch', fetchMock);

    const { MockXMLHttpRequest, instances } = createMockXhrFactory([
      { status: 200, json: { ok: true, message: { id: 7001, attachment_id: 'att_fb_501' } } },
      { status: 200, json: { ok: true, message: { id: 7002, attachment_id: 'att_fb_404' } } }
    ]);
    vi.stubGlobal('XMLHttpRequest', MockXMLHttpRequest);

    const fb501 = await uploadAttachmentMessage('room_fb', file, { directUpload: true });
    expect(fb501).toMatchObject({ id: 7001, attachment_id: 'att_fb_501' });
    expect(instances[0].method).toBe('POST');
    expect(instances[0].url).toBe('/api/rooms/room_fb/messages');
    expect(instances[0].withCredentials).toBe(true);

    const fb404 = await uploadAttachmentMessage('room_fb', file, { directUpload: true });
    expect(fb404).toMatchObject({ id: 7002, attachment_id: 'att_fb_404' });
    expect(instances[1].method).toBe('POST');

    // 401 & 413 MUST NOT fall back to multipart
    await expect(uploadAttachmentMessage('room_fb', file, { directUpload: true })).rejects.toMatchObject({
      status: 401,
      message: '登录状态已过期'
    });
    await expect(uploadAttachmentMessage('room_fb', file, { directUpload: true })).rejects.toMatchObject({
      status: 413,
      message: '单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试'
    });
    expect(instances).toHaveLength(2);

    // Non-HTTPS presigned upload_url MUST be strictly rejected
    await expect(uploadAttachmentMessage('room_fb', file, { directUpload: true })).rejects.toMatchObject({
      unsafeUploadUrl: true
    });
    expect(instances).toHaveLength(2);

    // Abort in Step 1 (presign)
    const ctrl1 = new AbortController();
    fetchMock.mockImplementationOnce((_url, opts) => {
      return new Promise((_resolve, reject) => {
        opts?.signal?.addEventListener('abort', () => {
          reject(Object.assign(new Error('Aborted'), { name: 'AbortError' }));
        });
      });
    });
    const p1 = uploadAttachmentMessage('room_fb', file, { directUpload: true, signal: ctrl1.signal });
    ctrl1.abort();
    await expect(p1).rejects.toMatchObject({ aborted: true });

    // Abort in Step 2 (XHR PUT)
    const ctrl2 = new AbortController();
    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({
        ok: true,
        upload_id: 'up_step2',
        method: 'PUT',
        upload_url: 'https://oss.example.com/step2',
        headers: { 'Content-Type': 'application/pdf' }
      })
    });
    const step2Xhr = createMockXhrFactory([
      {
        onSend(xhr) {
          xhr._pending = true;
          queueMicrotask(() => ctrl2.abort());
        }
      }
    ]);
    vi.stubGlobal('XMLHttpRequest', step2Xhr.MockXMLHttpRequest);
    const p2 = uploadAttachmentMessage('room_fb', file, { directUpload: true, signal: ctrl2.signal });
    await expect(p2).rejects.toMatchObject({ aborted: true });
    expect(step2Xhr.instances[0].aborted).toBe(true);

    // Abort in Step 3 (POST /messages commit)
    const ctrl3 = new AbortController();
    fetchMock
      .mockResolvedValueOnce({
        status: 200,
        ok: true,
        json: async () => ({
          ok: true,
          upload_id: 'up_step3',
          method: 'PUT',
          upload_url: 'https://oss.example.com/step3',
          headers: { 'Content-Type': 'application/pdf' }
        })
      })
      .mockImplementationOnce((_url, opts) => {
        return new Promise((_resolve, reject) => {
          opts?.signal?.addEventListener('abort', () => {
            reject(Object.assign(new Error('Aborted'), { name: 'AbortError' }));
          });
          queueMicrotask(() => ctrl3.abort());
        });
      });
    const step3Xhr = createMockXhrFactory([{ status: 200, responseText: '' }]);
    vi.stubGlobal('XMLHttpRequest', step3Xhr.MockXMLHttpRequest);
    const p3 = uploadAttachmentMessage('room_fb', file, { directUpload: true, signal: ctrl3.signal });
    await expect(p3).rejects.toMatchObject({ aborted: true });
  });
});
