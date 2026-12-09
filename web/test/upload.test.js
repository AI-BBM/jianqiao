import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fetchUploadLimitMb, uploadAttachmentMessage } from '../src/api/client.js';
import {
  BYTES_PER_MB,
  DEFAULT_MAX_UPLOAD_BYTES,
  DEFAULT_MAX_UPLOAD_MB,
  buildUploadErrorMessage,
  formatUploadSizeMb,
  validateUploadFileSize
} from '../src/utils/upload.js';

const thisDir = path.dirname(fileURLToPath(import.meta.url));
const webSrc = path.resolve(thisDir, '../src');

describe('Large File Upload 200MB Guard, Dynamic /health Limit & HTTP 413 Messaging (Issue #194)', () => {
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

  it('uploadAttachmentMessage maps Nginx non-JSON HTTP 413 to clear Chinese limit error and preserves 401/500 semantics', async () => {
    const fakeFile = new File([new Uint8Array(1024)], '标书.pdf', { type: 'application/pdf' });
    Object.defineProperty(fakeFile, 'size', { value: 256 * BYTES_PER_MB });

    // 1. Nginx HTTP 413 returning HTML (resp.json() throws)
    const fetchMock = vi.fn().mockResolvedValueOnce({
      status: 413,
      ok: false,
      json: async () => {
        throw new SyntaxError('Unexpected token < in JSON');
      }
    });
    vi.stubGlobal('fetch', fetchMock);

    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 413,
      message: '单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试'
    });

    // 2. HTTP 413 with custom dynamic maxBytes (e.g. 150 MB from /health)
    fetchMock.mockResolvedValueOnce({
      status: 413,
      ok: false,
      json: async () => {
        throw new SyntaxError('HTML 413');
      }
    });
    await expect(
      uploadAttachmentMessage('room_demo', fakeFile, { maxBytes: 150 * BYTES_PER_MB })
    ).rejects.toMatchObject({
      status: 413,
      message: '单文件最大支持 150 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试'
    });

    // 3. HTTP 401 still raises session expired with status=401
    fetchMock.mockResolvedValueOnce({
      status: 401,
      ok: false,
      json: async () => ({ error: 'unauthorized' })
    });
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 401,
      message: '登录状态已过期'
    });

    // 4. HTTP 500 passes through explicit server error, or friendly fallback when non-JSON
    fetchMock.mockResolvedValueOnce({
      status: 500,
      ok: false,
      json: async () => ({ error: '存储写入异常' })
    });
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 500,
      message: '存储写入异常'
    });

    fetchMock.mockResolvedValueOnce({
      status: 502,
      ok: false,
      json: async () => {
        throw new SyntaxError('Bad Gateway HTML');
      }
    });
    await expect(uploadAttachmentMessage('room_demo', fakeFile)).rejects.toMatchObject({
      status: 502,
      message: '上传附件失败，请检查网络后重试'
    });

    expect(buildUploadErrorMessage({ status: 413 })).toBe(
      '单文件最大支持 200 MB，当前文件超出限制，请压缩或拆分后重试'
    );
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

    // Missing field -> fallback 200
    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({ ok: true })
    });
    expect(await fetchUploadLimitMb()).toBe(200);

    // Invalid value -> fallback 200
    fetchMock.mockResolvedValueOnce({
      status: 200,
      ok: true,
      json: async () => ({ max_upload_mb: -10, ok: true })
    });
    expect(await fetchUploadLimitMb()).toBe(200);

    // Network failure -> fallback 200 without throwing
    fetchMock.mockRejectedValueOnce(new Error('Network down'));
    expect(await fetchUploadLimitMb()).toBe(200);
  });

  it('wires dynamic limit fetch, pre-upload validation, extended toast duration, and wrapping toast CSS', () => {
    const shell = fs.readFileSync(path.join(webSrc, 'components', 'ChatShellApp.vue'), 'utf8');
    expect(shell).toContain('fetchUploadLimitMb');
    expect(shell).toContain('validateUploadFileSize');
    expect(shell).toContain('maxUploadBytes');
    expect(shell).toContain('4500');

    const css = fs.readFileSync(path.join(webSrc, 'styles', 'legacy.css'), 'utf8');
    const toastBlock = css.match(/\.toast\s*\{[\s\S]*?\}/)?.[0] || '';
    expect(toastBlock).not.toMatch(/white-space:\s*nowrap/);
    expect(toastBlock).toMatch(/word-break:\s*break-word/);
  });
});
