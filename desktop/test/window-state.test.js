'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const winState = require('../src/window-state');

const primaryDisplay = { workArea: { x: 0, y: 0, width: 1920, height: 1040 } };
const secondaryDisplay = { workArea: { x: 1920, y: 0, width: 1920, height: 1040 } };

test('sanitizeWindowState preserves valid on-screen bounds and clamps minimum size', () => {
  const valid = winState.sanitizeWindowState(
    { x: 200, y: 120, width: 1200, height: 800, isMaximized: true },
    [primaryDisplay]
  );
  assert.deepEqual(valid, {
    x: 200,
    y: 120,
    width: 1200,
    height: 800,
    isMaximized: true
  });

  // Too small -> clamped to minimum
  const tiny = winState.sanitizeWindowState(
    { x: 100, y: 100, width: 150, height: 200, isMaximized: false },
    [primaryDisplay]
  );
  assert.equal(tiny.width, winState.MIN_WINDOW_WIDTH);
  assert.equal(tiny.height, winState.MIN_WINDOW_HEIGHT);
});

test('sanitizeWindowState falls back to primary monitor when secondary monitor is unplugged', () => {
  // Saved on secondary monitor (x=2100), now only primary monitor (0..1920) is connected
  const recovered = winState.sanitizeWindowState(
    { x: 2100, y: 150, width: 1180, height: 780, isMaximized: false },
    [primaryDisplay]
  );
  assert.ok(recovered.x >= 0 && recovered.x < primaryDisplay.workArea.width);
  assert.ok(recovered.y >= 0 && recovered.y < primaryDisplay.workArea.height);
  assert.equal(recovered.width, 1180);
  assert.equal(recovered.height, 780);

  // When secondary monitor IS still connected, preserve x=2100
  const kept = winState.sanitizeWindowState(
    { x: 2100, y: 150, width: 1180, height: 780, isMaximized: false },
    [primaryDisplay, secondaryDisplay]
  );
  assert.equal(kept.x, 2100);
});

test('loadWindowState and saveWindowState persist cleanly and tolerate corrupt files', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'jq-winstate-test-'));
  const filePath = path.join(tmpDir, 'window-state.json');
  try {
    // Missing file -> defaults centered on primary
    const def = winState.loadWindowState(filePath, [primaryDisplay]);
    assert.equal(def.width, winState.DEFAULT_WINDOW_WIDTH);
    assert.equal(def.height, winState.DEFAULT_WINDOW_HEIGHT);

    // Save & reload
    winState.saveWindowState(filePath, { x: 320, y: 140, width: 1100, height: 720, isMaximized: false });
    const loaded = winState.loadWindowState(filePath, [primaryDisplay]);
    assert.deepEqual(loaded, { x: 320, y: 140, width: 1100, height: 720, isMaximized: false });

    // Corrupt JSON -> safe default fallback
    fs.writeFileSync(filePath, '{corrupt json', 'utf8');
    const fallback = winState.loadWindowState(filePath, [primaryDisplay]);
    assert.equal(fallback.width, winState.DEFAULT_WINDOW_WIDTH);
    assert.equal(fallback.height, winState.DEFAULT_WINDOW_HEIGHT);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
