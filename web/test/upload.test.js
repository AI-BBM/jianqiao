import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchUploadLimitMb, uploadAttachmentMessage } from '../src/api/client.js';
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
  mergeMessagesWithPendingUploads,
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
      this.aborted = false;
      this._behavior = queue.shift() || {};
      instances.push(this);
    }

    open(method, url) {
      this.method = method;
      this.url = url;
    }

    setRequestHeader() {}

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

  it('wires XHR upload, optimistic bubbles, cancel/retry/remove actions, and wrapping toast CSS', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('fetchUploadLimitMb');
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
});
