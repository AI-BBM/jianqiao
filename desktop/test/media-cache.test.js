'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const mediaCacheMod = require('../src/media-cache');

function makeTmpDir() {
  return fs.mkdtempSync(path.join(os.tmpdir(), 'jq-media-cache-test-'));
}

test('parseCacheImageUrl and validators accept valid keys and strictly block path traversal', () => {
  assert.deepEqual(
    mediaCacheMod.parseCacheImageUrl('jianqiao-cache://image/room_abc-123/att_9981'),
    { roomToken: 'room_abc-123', attachmentId: 'att_9981' }
  );

  // Reject wrong scheme, wrong host (files must NEVER be served via image protocol), traversal, extra segments
  assert.equal(mediaCacheMod.parseCacheImageUrl('https://chat.aibbm.cn/api/rooms/r1/attachments/a1'), null);
  assert.equal(mediaCacheMod.parseCacheImageUrl('jianqiao-cache://file/room_abc/att_1'), null);
  assert.equal(mediaCacheMod.parseCacheImageUrl('jianqiao-cache://image/../etc/passwd'), null);
  assert.equal(mediaCacheMod.parseCacheImageUrl('jianqiao-cache://image/room_abc/..%2Fsecret'), null);
  assert.equal(mediaCacheMod.parseCacheImageUrl('jianqiao-cache://image/room_abc/att_1/extra'), null);
  assert.equal(mediaCacheMod.parseCacheImageUrl('jianqiao-cache://image/room_abc/'), null);
  assert.equal(mediaCacheMod.isValidCacheId('..'), false);
  assert.equal(mediaCacheMod.isValidCacheId('a/b'), false);
  assert.equal(mediaCacheMod.isValidCacheId('a\\b'), false);
  assert.equal(mediaCacheMod.isValidCacheId('room_01'), true);

  assert.equal(mediaCacheMod.isImageContentType('image/png'), true);
  assert.equal(mediaCacheMod.isImageContentType('image/jpeg; charset=binary'), true);
  assert.equal(mediaCacheMod.isImageContentType('text/html; charset=utf-8'), false);
  assert.equal(mediaCacheMod.isImageContentType('application/pdf'), false);
  assert.equal(mediaCacheMod.isImageContentType(''), false);

  assert.equal(mediaCacheMod.sanitizeFileName('../../evil/report?.pdf'), 'report_.pdf');
  assert.equal(mediaCacheMod.sanitizeFileName('CON.txt'), '_CON.txt');
});

test('image auto-cache fetches once on miss, hits disk with zero network on repeat, and rejects non-image responses', async () => {
  const tmpDir = makeTmpDir();
  try {
    const cache = mediaCacheMod.createMediaCache({ cacheRoot: path.join(tmpDir, 'media-cache') });
    const pngBytes = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4]);
    let fetchCount = 0;

    // 1. Miss -> fetches and persists in images/
    const first = await cache.getOrFetchImage({
      roomToken: 'room_1',
      attachmentId: 'img_101',
      fetcher: async () => {
        fetchCount += 1;
        return { status: 200, contentType: 'image/png', buffer: pngBytes };
      }
    });
    assert.equal(first.hit, false);
    assert.equal(first.cached, true);
    assert.equal(first.status, 200);
    assert.equal(Buffer.compare(first.buffer, pngBytes), 0);
    assert.equal(fetchCount, 1);

    // 2. Repeat -> hits disk cache with zero network requests
    const second = await cache.getOrFetchImage({
      roomToken: 'room_1',
      attachmentId: 'img_101',
      fetcher: async () => {
        fetchCount += 1;
        throw new Error('Should not hit network on cached image');
      }
    });
    assert.equal(second.hit, true);
    assert.equal(second.contentType, 'image/png');
    assert.equal(Buffer.compare(second.buffer, pngBytes), 0);
    assert.equal(fetchCount, 1);

    // 3. Rejects caching HTML error page or non-image file in images/
    const htmlRes = await cache.getOrFetchImage({
      roomToken: 'room_1',
      attachmentId: 'not_an_image',
      fetcher: async () => ({
        status: 200,
        contentType: 'text/html; charset=utf-8',
        buffer: Buffer.from('<html>login required</html>')
      })
    });
    assert.equal(htmlRes.cached, false);
    assert.equal(await cache.getImage('room_1', 'not_an_image'), null);

    const pdfRes = await cache.getOrFetchImage({
      roomToken: 'room_1',
      attachmentId: 'pdf_in_img_slot',
      fetcher: async () => ({
        status: 200,
        contentType: 'application/pdf',
        buffer: Buffer.from('%PDF-1.4')
      })
    });
    assert.equal(pdfRes.cached, false);
    assert.equal(await cache.getImage('room_1', 'pdf_in_img_slot'), null);

    const errRes = await cache.getOrFetchImage({
      roomToken: 'room_1',
      attachmentId: 'img_404',
      fetcher: async () => ({
        status: 404,
        contentType: 'image/png',
        buffer: pngBytes
      })
    });
    assert.equal(errRes.cached, false);
    assert.equal(await cache.getImage('room_1', 'img_404'), null);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('files are strictly on-demand: never cached before download, cached after explicit download, zero repeat fetch', async () => {
  const tmpDir = makeTmpDir();
  try {
    const cacheRoot = path.join(tmpDir, 'media-cache');
    const cache = mediaCacheMod.createMediaCache({ cacheRoot });

    // 1. Before user clicks download/preview: pure local status check returns cached=false, zero disk writes
    assert.equal(await cache.hasCachedFile('room_1', 'doc_202'), false);
    const statusBefore = await cache.getCachedFileStatus('room_1', 'doc_202');
    assert.deepEqual(statusBefore, { cached: false });
    const filesDir = path.join(cacheRoot, 'files');
    assert.equal(fs.existsSync(filesDir) ? fs.readdirSync(filesDir).length : 0, 0);

    // 2. Explicit download -> fetches once, writes atomically to files/ preserving .pdf extension
    const pdfBytes = Buffer.from('%PDF-1.7 test-content-payload');
    let fetchCount = 0;
    const first = await cache.getOrFetchFile({
      roomToken: 'room_1',
      attachmentId: 'doc_202',
      fileName: '需求规格说明书.pdf',
      fetcher: async () => {
        fetchCount += 1;
        return { status: 200, contentType: 'application/pdf', buffer: pdfBytes };
      }
    });
    assert.equal(first.hit, false);
    assert.equal(first.cached, true);
    assert.equal(fetchCount, 1);
    assert.equal(path.extname(first.filePath).toLowerCase(), '.pdf');
    assert.equal(Buffer.compare(fs.readFileSync(first.filePath), pdfBytes), 0);

    const statusAfter = await cache.getCachedFileStatus('room_1', 'doc_202');
    assert.equal(statusAfter.cached, true);
    assert.equal(statusAfter.fileName, '需求规格说明书.pdf');
    assert.equal(statusAfter.size, pdfBytes.length);

    // 3. Second preview/download -> zero network requests, reuses local disk file
    const second = await cache.getOrFetchFile({
      roomToken: 'room_1',
      attachmentId: 'doc_202',
      fileName: '需求规格说明书.pdf',
      fetcher: async () => {
        fetchCount += 1;
        throw new Error('Should reuse cached file without fetching');
      }
    });
    assert.equal(second.hit, true);
    assert.equal(second.filePath, first.filePath);
    assert.equal(fetchCount, 1);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('LRU eviction deletes least-recently-accessed entries when exceeding category quota', async () => {
  const tmpDir = makeTmpDir();
  try {
    let clock = 1000;
    const cache = mediaCacheMod.createMediaCache({
      cacheRoot: path.join(tmpDir, 'media-cache'),
      maxImageBytes: 250,
      maxFileBytes: 250,
      now: () => clock
    });

    const b100 = Buffer.alloc(100, 1);
    const b120 = Buffer.alloc(120, 2);

    // Put img_1 (100B at t=1000) and img_2 (100B at t=2000)
    await cache.putImage('r', 'img_1', { buffer: b100, contentType: 'image/png' });
    clock = 2000;
    await cache.putImage('r', 'img_2', { buffer: b100, contentType: 'image/png' });

    // Touch img_1 at t=3000 so img_2 becomes the least-recently-accessed entry
    clock = 3000;
    const touched = await cache.getImage('r', 'img_1');
    assert.ok(touched);

    // Put img_3 (120B at t=4000) -> total 320B > 250B; LRU prune must evict img_2 and keep img_1 & img_3 (220B)
    clock = 4000;
    await cache.putImage('r', 'img_3', { buffer: b120, contentType: 'image/png' });
    const pruned = await cache.prune('image');

    assert.equal(pruned.evictedCount, 1);
    assert.equal(pruned.remainingBytes, 220);
    assert.equal(await cache.getImage('r', 'img_2'), null);
    assert.ok(await cache.getImage('r', 'img_1'));
    assert.ok(await cache.getImage('r', 'img_3'));
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('corrupt .meta.json or missing data file self-heals gracefully without throwing', async () => {
  const tmpDir = makeTmpDir();
  try {
    const cacheRoot = path.join(tmpDir, 'media-cache');
    const cache = mediaCacheMod.createMediaCache({ cacheRoot });
    const bytes = Buffer.from('hello-file-data');

    const stored = await cache.putFile('room_x', 'att_corrupt', {
      buffer: bytes,
      contentType: 'text/plain',
      fileName: 'notes.txt'
    });
    const metaPath = stored.metaPath;
    fs.writeFileSync(metaPath, '{ broken json !!!', 'utf8');

    // Reading corrupt entry self-heals to cache miss and removes broken meta
    assert.equal(await cache.hasCachedFile('room_x', 'att_corrupt'), false);
    assert.equal(fs.existsSync(metaPath), false);

    // Missing data file also self-heals
    const stored2 = await cache.putFile('room_x', 'att_missing_data', {
      buffer: bytes,
      contentType: 'text/plain',
      fileName: 'notes2.txt'
    });
    fs.unlinkSync(stored2.filePath);
    assert.equal(await cache.hasCachedFile('room_x', 'att_missing_data'), false);
    assert.equal(fs.existsSync(stored2.metaPath), false);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('main.js and preload.js wire privileged protocol before whenReady, trusted IPC, and v2.5.13', () => {
  const mainSrc = fs.readFileSync(path.resolve(__dirname, '../src/main.js'), 'utf8');
  const preloadSrc = fs.readFileSync(path.resolve(__dirname, '../src/preload.js'), 'utf8');

  const regIdx = mainSrc.indexOf('registerSchemesAsPrivileged');
  const readyIdx = mainSrc.indexOf('app.whenReady()');
  assert.ok(regIdx > 0, 'main.js must call protocol.registerSchemesAsPrivileged');
  assert.ok(readyIdx > regIdx, 'registerSchemesAsPrivileged MUST be called before app.whenReady()');

  assert.match(mainSrc, /protocol\.handle\(/);
  assert.match(mainSrc, /jianqiao:get-cached-file-status/);
  assert.match(mainSrc, /jianqiao:open-or-download-attachment/);
  assert.match(mainSrc, /2\.5\.13/);

  assert.match(preloadSrc, /mediaCacheEnabled:\s*true/);
  assert.match(preloadSrc, /getCachedImageUrl/);
  assert.match(preloadSrc, /getCachedFileStatus/);
  assert.match(preloadSrc, /openOrDownloadAttachment/);
  assert.match(preloadSrc, /2\.5\.13/);
});
