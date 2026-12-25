'use strict';

(function () {
  const api = window.jianqiaoScreenshot;
  const utils = window.JianqiaoScreenshotUtils;
  if (!api || !utils) return;

  const bgCanvas = document.getElementById('bgCanvas');
  const bgCtx = bgCanvas.getContext('2d', { willReadFrequently: true });
  const overlayCanvas = document.getElementById('overlayCanvas');
  const overlayCtx = overlayCanvas.getContext('2d');

  const hintBanner = document.getElementById('hintBanner');
  const sizeBadge = document.getElementById('sizeBadge');
  const magnifierEl = document.getElementById('magnifier');
  const magCanvas = document.getElementById('magCanvas');
  const magCtx = magCanvas.getContext('2d');
  const magCoordEl = document.getElementById('magCoord');
  const magSwatchEl = document.getElementById('magSwatch');
  const magHexEl = document.getElementById('magHex');

  const toolbarWrap = document.getElementById('toolbarWrap');
  const toolbarMain = document.getElementById('toolbarMain');
  const styleBar = document.getElementById('styleBar');
  const styleSep = document.getElementById('styleSep');
  const colorGroup = document.getElementById('colorGroup');
  const undoBtn = document.getElementById('undoBtn');
  const saveBtn = document.getElementById('saveBtn');
  const cancelBtn = document.getElementById('cancelBtn');
  const confirmBtn = document.getElementById('confirmBtn');
  const textEditor = document.getElementById('textEditor');

  const toolButtons = Array.from(document.querySelectorAll('[data-tool]'));
  const sizeButtons = Array.from(document.querySelectorAll('[data-size]'));
  const colorButtons = Array.from(document.querySelectorAll('[data-color]'));

  const STROKE_WIDTHS = [2, 4, 7];
  const FONT_SIZES = [16, 22, 30];
  const MOSAIC_BLOCKS = [8, 13, 20];
  const HANDLE_RADIUS = 4.5;
  const HANDLE_HIT_PAD = 8;

  let viewW = window.innerWidth;
  let viewH = window.innerHeight;
  let displayScaleFactor = window.devicePixelRatio || 1;
  let bgImageData = null;
  let bgObjectUrl = '';
  let isBusyExporting = false;

  // Selection & interaction state
  let selection = null; // { x, y, width, height } in CSS pixels
  let activeTool = null; // null | 'rect' | 'arrow' | 'brush' | 'mosaic' | 'text'
  let activeSizeIndex = 1;
  let activeColor = '#FA5151';

  let pointerMode = 'idle'; // 'idle' | 'selecting' | 'moving' | 'resizing' | 'drawing'
  let dragStartX = 0;
  let dragStartY = 0;
  let dragOriginRect = null;
  let activeHandle = '';
  let cursorX = -1;
  let cursorY = -1;

  // Annotations
  let annotations = [];
  let draftAnnotation = null;
  let editingTextPos = null; // { x, y } in CSS coords

  function getScaleXY() {
    const sx = viewW > 0 && bgCanvas.width > 0 ? bgCanvas.width / viewW : displayScaleFactor;
    const sy = viewH > 0 && bgCanvas.height > 0 ? bgCanvas.height / viewH : displayScaleFactor;
    return { sx, sy };
  }

  function resizeOverlayCanvas() {
    viewW = window.innerWidth;
    viewH = window.innerHeight;
    const dpr = window.devicePixelRatio || 1;
    overlayCanvas.width = Math.max(1, Math.round(viewW * dpr));
    overlayCanvas.height = Math.max(1, Math.round(viewH * dpr));
    overlayCtx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function getHandlePositions(rect) {
    if (!rect) return [];
    const midX = rect.x + rect.width / 2;
    const midY = rect.y + rect.height / 2;
    const right = rect.x + rect.width;
    const bottom = rect.y + rect.height;
    return [
      { id: 'nw', x: rect.x, y: rect.y, cursor: 'nwse-resize' },
      { id: 'n', x: midX, y: rect.y, cursor: 'ns-resize' },
      { id: 'ne', x: right, y: rect.y, cursor: 'nesw-resize' },
      { id: 'e', x: right, y: midY, cursor: 'ew-resize' },
      { id: 'se', x: right, y: bottom, cursor: 'nwse-resize' },
      { id: 's', x: midX, y: bottom, cursor: 'ns-resize' },
      { id: 'sw', x: rect.x, y: bottom, cursor: 'nesw-resize' },
      { id: 'w', x: rect.x, y: midY, cursor: 'ew-resize' }
    ];
  }

  function hitTestHandle(px, py) {
    if (!selection || activeTool) return null;
    const handles = getHandlePositions(selection);
    for (const h of handles) {
      if (Math.abs(px - h.x) <= HANDLE_HIT_PAD && Math.abs(py - h.y) <= HANDLE_HIT_PAD) {
        return h;
      }
    }
    return null;
  }

  function isPointInSelection(px, py) {
    if (!selection) return false;
    return (
      px >= selection.x &&
      px <= selection.x + selection.width &&
      py >= selection.y &&
      py <= selection.y + selection.height
    );
  }

  function clampToSelection(px, py) {
    if (!selection) return { x: px, y: py };
    return {
      x: Math.max(selection.x, Math.min(selection.x + selection.width, px)),
      y: Math.max(selection.y, Math.min(selection.y + selection.height, py))
    };
  }

  function samplePhysicalColorHex(physX, physY) {
    if (!bgImageData) return '#000000';
    const x = Math.max(0, Math.min(bgImageData.width - 1, Math.floor(physX)));
    const y = Math.max(0, Math.min(bgImageData.height - 1, Math.floor(physY)));
    const idx = (y * bgImageData.width + x) * 4;
    const r = bgImageData.data[idx];
    const g = bgImageData.data[idx + 1];
    const b = bgImageData.data[idx + 2];
    const toHex = (n) => n.toString(16).padStart(2, '0').toUpperCase();
    return `#${toHex(r)}${toHex(g)}${toHex(b)}`;
  }

  function sampleBlockAverageColor(physX, physY, blockSize) {
    if (!bgImageData) return 'rgb(128,128,128)';
    const w = bgImageData.width;
    const h = bgImageData.height;
    const startX = Math.max(0, Math.min(w - 1, Math.floor(physX)));
    const startY = Math.max(0, Math.min(h - 1, Math.floor(physY)));
    const endX = Math.min(w, startX + blockSize);
    const endY = Math.min(h, startY + blockSize);
    const step = Math.max(1, Math.floor(blockSize / 4));

    let r = 0;
    let g = 0;
    let b = 0;
    let count = 0;
    const data = bgImageData.data;

    for (let y = startY; y < endY; y += step) {
      for (let x = startX; x < endX; x += step) {
        const idx = (y * w + x) * 4;
        r += data[idx];
        g += data[idx + 1];
        b += data[idx + 2];
        count += 1;
      }
    }
    if (count === 0) return 'rgb(128,128,128)';
    return `rgb(${Math.round(r / count)},${Math.round(g / count)},${Math.round(b / count)})`;
  }

  function drawArrowShape(ctx, x1, y1, x2, y2, color, lineWidth) {
    const dx = x2 - x1;
    const dy = y2 - y1;
    const len = Math.hypot(dx, dy);
    if (len < 2) return;

    const angle = Math.atan2(dy, dx);
    const headLen = Math.min(len * 0.55, Math.max(14, lineWidth * 4.2));
    const headHalfW = Math.max(6, lineWidth * 2.1);
    const tailHalfW = Math.max(1, lineWidth * 0.35);
    const neckHalfW = Math.max(2, lineWidth * 0.85);
    const neckLen = Math.max(0, len - headLen * 0.78);

    ctx.save();
    ctx.translate(x1, y1);
    ctx.rotate(angle);
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.moveTo(0, -tailHalfW);
    ctx.lineTo(neckLen, -neckHalfW);
    ctx.lineTo(len - headLen, -headHalfW);
    ctx.lineTo(len, 0);
    ctx.lineTo(len - headLen, headHalfW);
    ctx.lineTo(neckLen, neckHalfW);
    ctx.lineTo(0, tailHalfW);
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }

  function drawMosaicShape(ctx, ann, sx, sy) {
    if (!ann.points || ann.points.length === 0 || !bgImageData) return;
    const blockCss = ann.blockSize || 13;
    const radiusCss = blockCss * 1.15;
    const cells = new Set();

    for (let i = 0; i < ann.points.length; i += 1) {
      const pt = ann.points[i];
      const prev = i > 0 ? ann.points[i - 1] : pt;
      const dist = Math.hypot(pt.x - prev.x, pt.y - prev.y);
      const steps = Math.max(1, Math.ceil(dist / (blockCss * 0.45)));
      for (let s = 0; s <= steps; s += 1) {
        const t = steps === 0 ? 1 : s / steps;
        const cx = prev.x + (pt.x - prev.x) * t;
        const cy = prev.y + (pt.y - prev.y) * t;
        const minGx = Math.floor((cx - radiusCss) / blockCss);
        const maxGx = Math.floor((cx + radiusCss) / blockCss);
        const minGy = Math.floor((cy - radiusCss) / blockCss);
        const maxGy = Math.floor((cy + radiusCss) / blockCss);
        for (let gy = minGy; gy <= maxGy; gy += 1) {
          for (let gx = minGx; gx <= maxGx; gx += 1) {
            cells.add(`${gx},${gy}`);
          }
        }
      }
    }

    const physBlockW = Math.max(2, Math.round(blockCss * sx));
    for (const key of cells) {
      const parts = key.split(',');
      const gx = Number(parts[0]);
      const gy = Number(parts[1]);
      const cssX = gx * blockCss;
      const cssY = gy * blockCss;
      ctx.fillStyle = sampleBlockAverageColor(cssX * sx, cssY * sy, physBlockW);
      ctx.fillRect(cssX, cssY, blockCss + 0.4, blockCss + 0.4);
    }
  }

  function drawAnnotation(ctx, ann, sx, sy) {
    if (!ann) return;
    if (ann.type === 'rect') {
      const rx = Math.min(ann.x1, ann.x2);
      const ry = Math.min(ann.y1, ann.y2);
      const rw = Math.abs(ann.x2 - ann.x1);
      const rh = Math.abs(ann.y2 - ann.y1);
      if (rw < 1 && rh < 1) return;
      ctx.save();
      ctx.strokeStyle = ann.color;
      ctx.lineWidth = ann.lineWidth;
      ctx.lineJoin = 'miter';
      ctx.strokeRect(rx, ry, rw, rh);
      ctx.restore();
      return;
    }

    if (ann.type === 'arrow') {
      drawArrowShape(ctx, ann.x1, ann.y1, ann.x2, ann.y2, ann.color, ann.lineWidth);
      return;
    }

    if (ann.type === 'brush') {
      if (!ann.points || ann.points.length === 0) return;
      ctx.save();
      ctx.strokeStyle = ann.color;
      ctx.fillStyle = ann.color;
      ctx.lineWidth = ann.lineWidth;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      if (ann.points.length === 1) {
        ctx.beginPath();
        ctx.arc(ann.points[0].x, ann.points[0].y, ann.lineWidth / 2, 0, Math.PI * 2);
        ctx.fill();
      } else {
        ctx.beginPath();
        ctx.moveTo(ann.points[0].x, ann.points[0].y);
        for (let i = 1; i < ann.points.length; i += 1) {
          ctx.lineTo(ann.points[i].x, ann.points[i].y);
        }
        ctx.stroke();
      }
      ctx.restore();
      return;
    }

    if (ann.type === 'mosaic') {
      drawMosaicShape(ctx, ann, sx, sy);
      return;
    }

    if (ann.type === 'text') {
      const lines = String(ann.text || '').split('\n');
      if (lines.length === 0) return;
      const fontSize = ann.fontSize || 22;
      const lineHeight = Math.round(fontSize * 1.3);
      ctx.save();
      ctx.font = `600 ${fontSize}px "Microsoft YaHei UI", "Segoe UI", sans-serif`;
      ctx.fillStyle = ann.color;
      ctx.textBaseline = 'top';
      ctx.shadowColor = 'rgba(0, 0, 0, 0.45)';
      ctx.shadowBlur = 2;
      ctx.shadowOffsetY = 1;
      for (let i = 0; i < lines.length; i += 1) {
        ctx.fillText(lines[i], ann.x, ann.y + i * lineHeight);
      }
      ctx.restore();
    }
  }

  function renderOverlay() {
    overlayCtx.clearRect(0, 0, viewW, viewH);

    // 1. Dark dim mask outside selection
    overlayCtx.save();
    overlayCtx.fillStyle = 'rgba(0, 0, 0, 0.45)';
    if (selection && selection.width > 0 && selection.height > 0) {
      overlayCtx.beginPath();
      overlayCtx.rect(0, 0, viewW, viewH);
      overlayCtx.rect(selection.x, selection.y, selection.width, selection.height);
      overlayCtx.fill('evenodd');
    } else {
      overlayCtx.fillRect(0, 0, viewW, viewH);
    }
    overlayCtx.restore();

    // 2. Render annotations clipped to selection
    if (selection && selection.width > 0 && selection.height > 0) {
      const { sx, sy } = getScaleXY();
      overlayCtx.save();
      overlayCtx.beginPath();
      overlayCtx.rect(selection.x, selection.y, selection.width, selection.height);
      overlayCtx.clip();
      for (const ann of annotations) {
        drawAnnotation(overlayCtx, ann, sx, sy);
      }
      if (draftAnnotation) {
        drawAnnotation(overlayCtx, draftAnnotation, sx, sy);
      }
      overlayCtx.restore();

      // 3. WeChat green border + 8 resize handles
      overlayCtx.save();
      overlayCtx.strokeStyle = '#07C160';
      overlayCtx.lineWidth = 1.5;
      overlayCtx.strokeRect(
        selection.x + 0.5,
        selection.y + 0.5,
        Math.max(0, selection.width - 1),
        Math.max(0, selection.height - 1)
      );

      if (!activeTool) {
        const handles = getHandlePositions(selection);
        for (const h of handles) {
          overlayCtx.beginPath();
          overlayCtx.arc(h.x, h.y, HANDLE_RADIUS, 0, Math.PI * 2);
          overlayCtx.fillStyle = '#FFFFFF';
          overlayCtx.fill();
          overlayCtx.lineWidth = 1.5;
          overlayCtx.strokeStyle = '#07C160';
          overlayCtx.stroke();
        }
      }
      overlayCtx.restore();
    } else if (cursorX >= 0 && cursorY >= 0) {
      // Crosshair guidelines before selection starts
      overlayCtx.save();
      overlayCtx.strokeStyle = 'rgba(7, 193, 96, 0.65)';
      overlayCtx.lineWidth = 1;
      overlayCtx.beginPath();
      overlayCtx.moveTo(0, Math.round(cursorY) + 0.5);
      overlayCtx.lineTo(viewW, Math.round(cursorY) + 0.5);
      overlayCtx.moveTo(Math.round(cursorX) + 0.5, 0);
      overlayCtx.lineTo(Math.round(cursorX) + 0.5, viewH);
      overlayCtx.stroke();
      overlayCtx.restore();
    }

    updateUiChrome();
  }

  function updateMagnifier(px, py) {
    const showMag =
      bgCanvas.width > 0 &&
      px >= 0 &&
      py >= 0 &&
      (!selection || pointerMode === 'selecting' || pointerMode === 'resizing');

    if (!showMag) {
      magnifierEl.style.display = 'none';
      return;
    }

    const { sx, sy } = getScaleXY();
    const physX = Math.max(0, Math.min(bgCanvas.width - 1, Math.round(px * sx)));
    const physY = Math.max(0, Math.min(bgCanvas.height - 1, Math.round(py * sy)));

    const zoom = 4;
    const sampleW = Math.ceil(magCanvas.width / zoom);
    const sampleH = Math.ceil(magCanvas.height / zoom);
    const srcX = physX - Math.floor(sampleW / 2);
    const srcY = physY - Math.floor(sampleH / 2);

    magCtx.clearRect(0, 0, magCanvas.width, magCanvas.height);
    magCtx.fillStyle = '#000000';
    magCtx.fillRect(0, 0, magCanvas.width, magCanvas.height);
    magCtx.imageSmoothingEnabled = false;
    magCtx.drawImage(
      bgCanvas,
      srcX,
      srcY,
      sampleW,
      sampleH,
      0,
      0,
      sampleW * zoom,
      sampleH * zoom
    );

    // Center crosshair lines on magnifier
    const midX = Math.floor(magCanvas.width / 2) + 0.5;
    const midY = Math.floor(magCanvas.height / 2) + 0.5;
    magCtx.strokeStyle = 'rgba(7, 193, 96, 0.85)';
    magCtx.lineWidth = 1;
    magCtx.beginPath();
    magCtx.moveTo(0, midY);
    magCtx.lineTo(magCanvas.width, midY);
    magCtx.moveTo(midX, 0);
    magCtx.lineTo(midX, magCanvas.height);
    magCtx.stroke();

    const hex = samplePhysicalColorHex(physX, physY);
    magCoordEl.textContent = `${physX}, ${physY}`;
    magSwatchEl.style.background = hex;
    magHexEl.textContent = hex;

    const magW = 124;
    const magH = 132;
    const offset = 18;
    let left = px + offset;
    let top = py + offset;
    if (left + magW + 8 > viewW) left = px - magW - offset;
    if (top + magH + 8 > viewH) top = py - magH - offset;
    left = Math.max(8, Math.min(viewW - magW - 8, left));
    top = Math.max(8, Math.min(viewH - magH - 8, top));

    magnifierEl.style.left = `${Math.round(left)}px`;
    magnifierEl.style.top = `${Math.round(top)}px`;
    magnifierEl.style.display = 'block';
  }

  function updateUiChrome() {
    const hasSel = Boolean(selection && selection.width >= 2 && selection.height >= 2);
    hintBanner.style.display = hasSel ? 'none' : 'block';

    if (!hasSel) {
      sizeBadge.style.display = 'none';
      toolbarWrap.style.display = 'none';
      return;
    }

    // Physical pixel dimensions for size badge
    const { sx } = getScaleXY();
    const crop = utils.computeCropPhysicalRect(selection, sx, bgCanvas.width || viewW, bgCanvas.height || viewH);
    sizeBadge.textContent = `${crop.width} × ${crop.height}`;
    sizeBadge.style.display = 'block';
    const badgePos = utils.computeSizeBadgePosition(
      selection,
      { width: sizeBadge.offsetWidth || 84, height: sizeBadge.offsetHeight || 24 },
      { width: viewW, height: viewH }
    );
    sizeBadge.style.left = `${badgePos.left}px`;
    sizeBadge.style.top = `${badgePos.top}px`;

    // Toolbar visibility (hide during active selection/resize/move dragging)
    const showToolbar = pointerMode !== 'selecting' && pointerMode !== 'resizing' && pointerMode !== 'moving';
    if (!showToolbar) {
      toolbarWrap.style.display = 'none';
      return;
    }

    const showStyleBar = Boolean(activeTool);
    styleBar.classList.toggle('visible', showStyleBar);
    const hideColors = activeTool === 'mosaic';
    colorGroup.style.display = hideColors ? 'none' : 'flex';
    styleSep.style.display = hideColors ? 'none' : 'block';
    undoBtn.disabled = annotations.length === 0;

    toolbarWrap.style.display = 'flex';
    const tbW = Math.max(toolbarMain.offsetWidth || 350, showStyleBar ? styleBar.offsetWidth || 0 : 0);
    const tbH = (toolbarMain.offsetHeight || 40) + (showStyleBar ? (styleBar.offsetHeight || 34) + 6 : 0);
    const tbPos = utils.computeToolbarPosition(
      selection,
      { width: tbW, height: tbH },
      { width: viewW, height: viewH }
    );
    toolbarWrap.style.left = `${tbPos.left}px`;
    toolbarWrap.style.top = `${tbPos.top}px`;
    // Put styleBar above main toolbar when toolbar is flipped above selection or inside bottom
    toolbarWrap.style.flexDirection = tbPos.placement === 'bottom' ? 'column' : 'column-reverse';
  }

  function updateCursorStyle(px, py) {
    if (!selection) {
      overlayCanvas.style.cursor = 'crosshair';
      return;
    }
    if (activeTool) {
      overlayCanvas.style.cursor = isPointInSelection(px, py)
        ? (activeTool === 'text' ? 'text' : 'crosshair')
        : 'default';
      return;
    }
    const handle = hitTestHandle(px, py);
    if (handle) {
      overlayCanvas.style.cursor = handle.cursor;
      return;
    }
    if (isPointInSelection(px, py)) {
      overlayCanvas.style.cursor = 'move';
      return;
    }
    overlayCanvas.style.cursor = 'crosshair';
  }

  function commitTextEditor() {
    if (!editingTextPos) return;
    const raw = textEditor.value.replace(/\r/g, '');
    const trimmed = raw.trim();
    if (trimmed.length > 0) {
      annotations.push({
        type: 'text',
        x: editingTextPos.x,
        y: editingTextPos.y,
        text: raw.replace(/\s+$/, ''),
        color: activeColor,
        fontSize: FONT_SIZES[activeSizeIndex] || 22
      });
    }
    editingTextPos = null;
    textEditor.value = '';
    textEditor.style.display = 'none';
    renderOverlay();
  }

  function cancelTextEditor() {
    editingTextPos = null;
    textEditor.value = '';
    textEditor.style.display = 'none';
  }

  function openTextEditorAt(px, py) {
    if (!selection) return;
    commitTextEditor();
    const fontSize = FONT_SIZES[activeSizeIndex] || 22;
    const clampedX = Math.max(selection.x + 4, Math.min(selection.x + selection.width - 96, px));
    const clampedY = Math.max(selection.y + 4, Math.min(selection.y + selection.height - fontSize - 10, py));
    editingTextPos = { x: clampedX, y: clampedY };
    textEditor.style.left = `${Math.round(clampedX)}px`;
    textEditor.style.top = `${Math.round(clampedY)}px`;
    textEditor.style.fontSize = `${fontSize}px`;
    textEditor.style.color = activeColor;
    textEditor.style.maxWidth = `${Math.max(96, Math.round(selection.x + selection.width - clampedX - 4))}px`;
    textEditor.style.maxHeight = `${Math.max(34, Math.round(selection.y + selection.height - clampedY - 4))}px`;
    textEditor.style.width = '110px';
    textEditor.style.height = `${Math.round(fontSize * 1.3 + 10)}px`;
    textEditor.value = '';
    textEditor.style.display = 'block';
    setTimeout(() => {
      textEditor.focus();
    }, 0);
  }

  function autoResizeTextEditor() {
    if (!editingTextPos) return;
    textEditor.style.height = 'auto';
    textEditor.style.width = 'auto';
    const maxW = parseInt(textEditor.style.maxWidth, 10) || 300;
    const maxH = parseInt(textEditor.style.maxHeight, 10) || 200;
    textEditor.style.width = `${Math.min(maxW, Math.max(110, textEditor.scrollWidth + 12))}px`;
    textEditor.style.height = `${Math.min(maxH, Math.max(34, textEditor.scrollHeight + 4))}px`;
  }

  function setActiveTool(nextTool) {
    commitTextEditor();
    activeTool = activeTool === nextTool ? null : nextTool;
    for (const btn of toolButtons) {
      btn.classList.toggle('active', btn.dataset.tool === activeTool);
    }
    renderOverlay();
  }

  function clearSelection() {
    cancelTextEditor();
    selection = null;
    activeTool = null;
    annotations = [];
    draftAnnotation = null;
    pointerMode = 'idle';
    for (const btn of toolButtons) {
      btn.classList.remove('active');
    }
    renderOverlay();
  }

  async function renderCroppedPngPayload() {
    commitTextEditor();
    if (!selection || selection.width < 1 || selection.height < 1 || bgCanvas.width < 1) {
      return null;
    }
    const { sx, sy } = getScaleXY();
    const crop = utils.computeCropPhysicalRect(selection, sx, bgCanvas.width, bgCanvas.height);

    const outCanvas = document.createElement('canvas');
    outCanvas.width = crop.width;
    outCanvas.height = crop.height;
    const outCtx = outCanvas.getContext('2d');

    // Draw 1:1 native physical resolution slice from frozen screen buffer
    outCtx.drawImage(
      bgCanvas,
      crop.x,
      crop.y,
      crop.width,
      crop.height,
      0,
      0,
      crop.width,
      crop.height
    );

    // Draw crisp annotations mapped cleanly into physical coordinates
    if (annotations.length > 0) {
      outCtx.save();
      outCtx.translate(-crop.x, -crop.y);
      outCtx.scale(sx, sy);
      for (const ann of annotations) {
        drawAnnotation(outCtx, ann, sx, sy);
      }
      outCtx.restore();
    }

    // Prefer pure ASCII PNG DataURL over contextBridge to eliminate typed-array serialization hazards
    let dataUrlErr = null;
    try {
      const dataUrl = outCanvas.toDataURL('image/png');
      if (dataUrl && dataUrl.startsWith('data:image/png;base64,') && dataUrl.length > 64) {
        return dataUrl;
      }
    } catch (err) {
      dataUrlErr = err;
    }

    try {
      const blob = await new Promise((resolve, reject) => {
        try {
          outCanvas.toBlob(resolve, 'image/png');
        } catch (err) {
          reject(err);
        }
      });
      if (!blob) return null;
      const arrayBuffer = await blob.arrayBuffer();
      return new Uint8Array(arrayBuffer);
    } catch (err) {
      console.error('[screenshot] failed to export cropped PNG:', err || dataUrlErr);
      return null;
    }
  }

  function showOverlayError(message) {
    hintBanner.textContent = message || '截图复制到剪贴板失败，请重试';
    hintBanner.style.background = 'rgba(217, 48, 37, 0.92)';
    hintBanner.style.display = 'block';
  }

  async function handleConfirm() {
    if (isBusyExporting) return;
    isBusyExporting = true;
    try {
      const pngPayload = await renderCroppedPngPayload();
      if (!pngPayload) {
        showOverlayError('截图生成失败，请重试');
        try {
          await api.confirm('');
        } catch {
          api.cancel();
        }
        return;
      }
      const res = await api.confirm(pngPayload);
      if (res && res.ok === false) {
        console.error('[screenshot] confirm failed:', res.error || 'clipboard-write-failed');
        showOverlayError('截图复制到剪贴板失败，请重试');
      }
    } catch (err) {
      console.error('[screenshot] handleConfirm failed:', err);
      showOverlayError('截图复制到剪贴板失败，请重试');
      try {
        api.cancel();
      } catch {}
    } finally {
      isBusyExporting = false;
    }
  }

  async function handleSave() {
    if (isBusyExporting) return;
    isBusyExporting = true;
    try {
      const pngPayload = await renderCroppedPngPayload();
      if (!pngPayload) {
        api.cancel();
        return;
      }
      await api.save(pngPayload);
    } finally {
      isBusyExporting = false;
    }
  }

  function handleUndo() {
    if (editingTextPos) {
      cancelTextEditor();
      return;
    }
    if (annotations.length === 0) return;
    annotations.pop();
    renderOverlay();
  }

  // Toolbar button events
  for (const btn of toolButtons) {
    btn.addEventListener('click', (ev) => {
      ev.stopPropagation();
      setActiveTool(btn.dataset.tool);
    });
  }

  for (const btn of sizeButtons) {
    btn.addEventListener('click', (ev) => {
      ev.stopPropagation();
      activeSizeIndex = Number(btn.dataset.size) || 0;
      for (const b of sizeButtons) {
        b.classList.toggle('active', b === btn);
      }
      if (editingTextPos) {
        textEditor.style.fontSize = `${FONT_SIZES[activeSizeIndex] || 22}px`;
        autoResizeTextEditor();
      }
    });
  }

  for (const btn of colorButtons) {
    btn.addEventListener('click', (ev) => {
      ev.stopPropagation();
      activeColor = btn.dataset.color || '#FA5151';
      for (const b of colorButtons) {
        b.classList.toggle('active', b === btn);
      }
      if (editingTextPos) {
        textEditor.style.color = activeColor;
      }
    });
  }

  undoBtn.addEventListener('click', (ev) => {
    ev.stopPropagation();
    handleUndo();
  });
  saveBtn.addEventListener('click', (ev) => {
    ev.stopPropagation();
    handleSave();
  });
  cancelBtn.addEventListener('click', (ev) => {
    ev.stopPropagation();
    api.cancel();
  });
  confirmBtn.addEventListener('click', (ev) => {
    ev.stopPropagation();
    handleConfirm();
  });

  textEditor.addEventListener('input', autoResizeTextEditor);
  textEditor.addEventListener('keydown', (ev) => {
    ev.stopPropagation();
    if (ev.key === 'Escape') {
      ev.preventDefault();
      cancelTextEditor();
      return;
    }
    if (ev.key === 'Enter' && !ev.shiftKey) {
      ev.preventDefault();
      commitTextEditor();
    }
  });
  textEditor.addEventListener('blur', () => {
    if (editingTextPos) {
      commitTextEditor();
    }
  });

  // Canvas mouse interactions
  overlayCanvas.addEventListener('mousedown', (ev) => {
    if (ev.button !== 0) return;
    const px = ev.clientX;
    const py = ev.clientY;
    cursorX = px;
    cursorY = py;

    if (editingTextPos) {
      commitTextEditor();
      if (activeTool === 'text' && isPointInSelection(px, py)) {
        openTextEditorAt(px, py);
      }
      return;
    }

    // Active annotation drawing inside selection
    if (selection && activeTool) {
      if (!isPointInSelection(px, py)) return;
      api.notifyActive();
      if (activeTool === 'text') {
        openTextEditorAt(px, py);
        return;
      }
      pointerMode = 'drawing';
      const lineWidth = STROKE_WIDTHS[activeSizeIndex] || 4;
      if (activeTool === 'rect' || activeTool === 'arrow') {
        draftAnnotation = {
          type: activeTool,
          x1: px,
          y1: py,
          x2: px,
          y2: py,
          color: activeColor,
          lineWidth
        };
      } else if (activeTool === 'brush') {
        draftAnnotation = {
          type: 'brush',
          points: [{ x: px, y: py }],
          color: activeColor,
          lineWidth
        };
      } else if (activeTool === 'mosaic') {
        draftAnnotation = {
          type: 'mosaic',
          points: [{ x: px, y: py }],
          blockSize: MOSAIC_BLOCKS[activeSizeIndex] || 13
        };
      }
      renderOverlay();
      return;
    }

    // Resize handle drag
    const handle = hitTestHandle(px, py);
    if (handle) {
      api.notifyActive();
      pointerMode = 'resizing';
      activeHandle = handle.id;
      dragStartX = px;
      dragStartY = py;
      dragOriginRect = { ...selection };
      renderOverlay();
      return;
    }

    // Move existing selection
    if (selection && isPointInSelection(px, py)) {
      api.notifyActive();
      pointerMode = 'moving';
      dragStartX = px;
      dragStartY = py;
      dragOriginRect = { ...selection };
      renderOverlay();
      return;
    }

    // Start fresh selection rectangle
    api.notifyActive();
    clearSelection();
    pointerMode = 'selecting';
    dragStartX = px;
    dragStartY = py;
    selection = { x: px, y: py, width: 0, height: 0 };
    renderOverlay();
    updateMagnifier(px, py);
  });

  window.addEventListener('mousemove', (ev) => {
    const px = ev.clientX;
    const py = ev.clientY;
    cursorX = px;
    cursorY = py;

    if (pointerMode === 'selecting') {
      selection = utils.normalizeSelectionRect(dragStartX, dragStartY, px, py, viewW, viewH);
      renderOverlay();
      updateMagnifier(px, py);
      return;
    }

    if (pointerMode === 'resizing' && dragOriginRect) {
      selection = utils.applyHandleResize(
        dragOriginRect,
        activeHandle,
        px - dragStartX,
        py - dragStartY,
        viewW,
        viewH
      );
      renderOverlay();
      updateMagnifier(px, py);
      return;
    }

    if (pointerMode === 'moving' && dragOriginRect) {
      selection = utils.moveSelectionRect(
        dragOriginRect,
        px - dragStartX,
        py - dragStartY,
        viewW,
        viewH
      );
      renderOverlay();
      return;
    }

    if (pointerMode === 'drawing' && draftAnnotation) {
      const pt = clampToSelection(px, py);
      if (draftAnnotation.type === 'rect' || draftAnnotation.type === 'arrow') {
        draftAnnotation.x2 = pt.x;
        draftAnnotation.y2 = pt.y;
      } else if (draftAnnotation.type === 'brush' || draftAnnotation.type === 'mosaic') {
        draftAnnotation.points.push(pt);
      }
      renderOverlay();
      return;
    }

    updateCursorStyle(px, py);
    if (!selection) {
      renderOverlay();
    }
    updateMagnifier(px, py);
  });

  window.addEventListener('mouseup', () => {
    if (pointerMode === 'selecting') {
      pointerMode = 'idle';
      if (!selection || selection.width < 3 || selection.height < 3) {
        selection = null;
      }
      renderOverlay();
      updateMagnifier(cursorX, cursorY);
      return;
    }

    if (pointerMode === 'resizing' || pointerMode === 'moving') {
      pointerMode = 'idle';
      dragOriginRect = null;
      activeHandle = '';
      renderOverlay();
      updateMagnifier(cursorX, cursorY);
      return;
    }

    if (pointerMode === 'drawing') {
      pointerMode = 'idle';
      if (draftAnnotation) {
        const keep =
          (draftAnnotation.type === 'rect' || draftAnnotation.type === 'arrow')
            ? Math.hypot(draftAnnotation.x2 - draftAnnotation.x1, draftAnnotation.y2 - draftAnnotation.y1) >= 3
            : Boolean(draftAnnotation.points && draftAnnotation.points.length > 0);
        if (keep) {
          annotations.push(draftAnnotation);
        }
        draftAnnotation = null;
      }
      renderOverlay();
    }
  });

  overlayCanvas.addEventListener('dblclick', (ev) => {
    if (!selection || activeTool || editingTextPos) return;
    if (isPointInSelection(ev.clientX, ev.clientY)) {
      handleConfirm();
    }
  });

  window.addEventListener('contextmenu', (ev) => {
    ev.preventDefault();
    if (editingTextPos) {
      cancelTextEditor();
      return;
    }
    if (selection) {
      clearSelection();
      updateMagnifier(cursorX, cursorY);
      return;
    }
    api.cancel();
  });

  window.addEventListener('keydown', (ev) => {
    if (ev.key === 'Escape') {
      ev.preventDefault();
      if (editingTextPos) {
        cancelTextEditor();
      } else {
        api.cancel();
      }
      return;
    }
    if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === 'z') {
      ev.preventDefault();
      handleUndo();
      return;
    }
    if ((ev.ctrlKey || ev.metaKey) && !ev.altKey && ev.key.toLowerCase() === 'c' && selection && !editingTextPos) {
      ev.preventDefault();
      handleConfirm();
      return;
    }
    if (ev.key === 'Enter' && selection && !editingTextPos) {
      ev.preventDefault();
      handleConfirm();
    }
  });

  window.addEventListener('resize', () => {
    resizeOverlayCanvas();
    renderOverlay();
  });

  window.addEventListener('beforeunload', () => {
    if (bgObjectUrl) {
      URL.revokeObjectURL(bgObjectUrl);
      bgObjectUrl = '';
    }
  });

  api.onPeerActive(() => {
    if (selection) {
      clearSelection();
    }
  });

  api.onInit((payload) => {
    if (!payload || !payload.pngBytes) {
      api.notifyReady();
      return;
    }
    displayScaleFactor = Number(payload.scaleFactor) > 0 ? Number(payload.scaleFactor) : (window.devicePixelRatio || 1);
    resizeOverlayCanvas();

    if (bgObjectUrl) {
      URL.revokeObjectURL(bgObjectUrl);
      bgObjectUrl = '';
    }
    const blob = new Blob([payload.pngBytes], { type: 'image/png' });
    bgObjectUrl = URL.createObjectURL(blob);

    const img = new Image();
    img.onload = () => {
      bgCanvas.width = img.naturalWidth || payload.imageWidth || viewW;
      bgCanvas.height = img.naturalHeight || payload.imageHeight || viewH;
      bgCtx.drawImage(img, 0, 0, bgCanvas.width, bgCanvas.height);
      try {
        bgImageData = bgCtx.getImageData(0, 0, bgCanvas.width, bgCanvas.height);
      } catch {
        bgImageData = null;
      }
      URL.revokeObjectURL(bgObjectUrl);
      bgObjectUrl = '';
      renderOverlay();
      api.notifyReady();
    };
    img.onerror = () => {
      URL.revokeObjectURL(bgObjectUrl);
      bgObjectUrl = '';
      api.notifyReady();
    };
    img.src = bgObjectUrl;
  });
})();
