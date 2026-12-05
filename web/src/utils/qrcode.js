/**
 * Pure frontend offline ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level M, Versions 1..10).
 * Generates deterministic, scannable SVG markup with zero external network calls or dependencies.
 */

// GF(256) lookup tables with primitive polynomial 0x11D (x^8 + x^4 + x^3 + x^2 + 1)
const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);

(() => {
  let x = 1;
  for (let i = 0; i < 255; i += 1) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) {
      x ^= 0x11d;
    }
  }
  for (let i = 255; i < 512; i += 1) {
    GF_EXP[i] = GF_EXP[i - 255];
  }
})();

function gfMul(a, b) {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a] + GF_LOG[b]];
}

function rsGeneratorPoly(degree) {
  let poly = [1];
  for (let i = 0; i < degree; i += 1) {
    const next = new Array(poly.length + 1).fill(0);
    const factor = GF_EXP[i];
    for (let j = 0; j < poly.length; j += 1) {
      next[j] ^= poly[j];
      next[j + 1] ^= gfMul(poly[j], factor);
    }
    poly = next;
  }
  return poly;
}

function rsComputeEcc(data, ecCount) {
  const gen = rsGeneratorPoly(ecCount);
  const rem = new Uint8Array(ecCount);
  for (let i = 0; i < data.length; i += 1) {
    const factor = data[i] ^ rem[0];
    for (let j = 0; j < ecCount - 1; j += 1) {
      rem[j] = rem[j + 1];
    }
    rem[ecCount - 1] = 0;
    if (factor !== 0) {
      for (let j = 0; j < ecCount; j += 1) {
        rem[j] ^= gfMul(gen[j + 1], factor);
      }
    }
  }
  return rem;
}

// ISO/IEC 18004 Table 9 — ECC Level M parameters for Versions 1..10
const VERSION_SPECS_M = [
  null,
  { version: 1, totalData: 16, ecPerBlock: 10, groups: [[1, 16]], remainderBits: 0, align: [] },
  { version: 2, totalData: 28, ecPerBlock: 16, groups: [[1, 28]], remainderBits: 7, align: [6, 18] },
  { version: 3, totalData: 44, ecPerBlock: 26, groups: [[1, 44]], remainderBits: 7, align: [6, 22] },
  { version: 4, totalData: 64, ecPerBlock: 18, groups: [[2, 32]], remainderBits: 7, align: [6, 26] },
  { version: 5, totalData: 86, ecPerBlock: 24, groups: [[2, 43]], remainderBits: 7, align: [6, 30] },
  { version: 6, totalData: 108, ecPerBlock: 16, groups: [[4, 27]], remainderBits: 7, align: [6, 34] },
  { version: 7, totalData: 124, ecPerBlock: 18, groups: [[4, 31]], remainderBits: 0, align: [6, 22, 38] },
  { version: 8, totalData: 154, ecPerBlock: 22, groups: [[2, 38], [2, 39]], remainderBits: 0, align: [6, 24, 42] },
  { version: 9, totalData: 182, ecPerBlock: 22, groups: [[3, 36], [2, 37]], remainderBits: 0, align: [6, 26, 46] },
  { version: 10, totalData: 216, ecPerBlock: 26, groups: [[4, 43], [1, 44]], remainderBits: 0, align: [6, 28, 50] }
];

// BCH(15, 5) format bits for ECC Level M (00) + mask 0..7, pre-XORed with 0x5412
function computeFormatBitsM(mask) {
  const data = (0b00 << 3) | (mask & 0b111); // Level M = 00
  let rem = data << 10;
  const poly = 0x537; // x^10 + x^8 + x^5 + x^4 + x^2 + x + 1
  for (let bit = 14; bit >= 10; bit -= 1) {
    if ((rem >> bit) & 1) {
      rem ^= poly << (bit - 10);
    }
  }
  return ((data << 10) | rem) ^ 0x5412;
}

// BCH(18, 6) version info bits for Versions 7..40
function computeVersionBits(version) {
  let rem = version << 12;
  const poly = 0x1f25; // x^12 + x^11 + x^10 + x^9 + x^8 + x^5 + x^2 + 1
  for (let bit = 17; bit >= 12; bit -= 1) {
    if ((rem >> bit) & 1) {
      rem ^= poly << (bit - 12);
    }
  }
  return (version << 12) | rem;
}

function encodeUtf8Bytes(text) {
  if (typeof TextEncoder !== 'undefined') {
    return Array.from(new TextEncoder().encode(text));
  }
  const encoded = unescape(encodeURIComponent(text));
  const bytes = new Array(encoded.length);
  for (let i = 0; i < encoded.length; i += 1) {
    bytes[i] = encoded.charCodeAt(i);
  }
  return bytes;
}

function chooseVersionSpec(byteLength) {
  for (let v = 1; v < VERSION_SPECS_M.length; v += 1) {
    const spec = VERSION_SPECS_M[v];
    const countBits = v <= 9 ? 8 : 16;
    const requiredBits = 4 + countBits + byteLength * 8;
    if (requiredBits <= spec.totalData * 8) {
      return spec;
    }
  }
  throw new Error(`QR payload too long (${byteLength} bytes, max 213 bytes)`);
}

function buildCodewords(bytes, spec) {
  const bits = [];
  const pushBits = (val, len) => {
    for (let i = len - 1; i >= 0; i -= 1) {
      bits.push((val >> i) & 1);
    }
  };

  // Byte mode indicator 0100
  pushBits(0b0100, 4);
  pushBits(bytes.length, spec.version <= 9 ? 8 : 16);
  for (const b of bytes) {
    pushBits(b, 8);
  }

  const maxBits = spec.totalData * 8;
  const terminatorLen = Math.min(4, maxBits - bits.length);
  pushBits(0, terminatorLen);

  while (bits.length % 8 !== 0) {
    bits.push(0);
  }

  const dataBytes = [];
  for (let i = 0; i < bits.length; i += 8) {
    let val = 0;
    for (let j = 0; j < 8; j += 1) {
      val = (val << 1) | bits[i + j];
    }
    dataBytes.push(val);
  }

  const padBytes = [0xec, 0x11];
  let padIdx = 0;
  while (dataBytes.length < spec.totalData) {
    dataBytes.push(padBytes[padIdx % 2]);
    padIdx += 1;
  }

  // Split into RS blocks & interleave
  const dataBlocks = [];
  const ecBlocks = [];
  let offset = 0;
  for (const [count, blockDataLen] of spec.groups) {
    for (let i = 0; i < count; i += 1) {
      const slice = dataBytes.slice(offset, offset + blockDataLen);
      offset += blockDataLen;
      dataBlocks.push(slice);
      ecBlocks.push(rsComputeEcc(slice, spec.ecPerBlock));
    }
  }

  const interleaved = [];
  const maxDataLen = Math.max(...dataBlocks.map((b) => b.length));
  for (let i = 0; i < maxDataLen; i += 1) {
    for (const block of dataBlocks) {
      if (i < block.length) interleaved.push(block[i]);
    }
  }
  for (let i = 0; i < spec.ecPerBlock; i += 1) {
    for (const ec of ecBlocks) {
      interleaved.push(ec[i]);
    }
  }

  const allBits = [];
  for (const byte of interleaved) {
    for (let i = 7; i >= 0; i -= 1) {
      allBits.push((byte >> i) & 1);
    }
  }
  for (let i = 0; i < spec.remainderBits; i += 1) {
    allBits.push(0);
  }
  return allBits;
}

function createEmptyGrid(size) {
  return Array.from({ length: size }, () => new Uint8Array(size));
}

function drawFinder(modules, isFunction, topRow, leftCol) {
  const size = modules.length;
  for (let dr = -1; dr <= 7; dr += 1) {
    for (let dc = -1; dc <= 7; dc += 1) {
      const r = topRow + dr;
      const c = leftCol + dc;
      if (r < 0 || r >= size || c < 0 || c >= size) continue;
      const inOuter = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
      const onBorder = dr === 0 || dr === 6 || dc === 0 || dc === 6;
      const inCenter = dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4;
      modules[r][c] = inOuter && (onBorder || inCenter) ? 1 : 0;
      isFunction[r][c] = 1;
    }
  }
}

function drawAlignment(modules, isFunction, centerRow, centerCol) {
  for (let dr = -2; dr <= 2; dr += 1) {
    for (let dc = -2; dc <= 2; dc += 1) {
      const r = centerRow + dr;
      const c = centerCol + dc;
      const dist = Math.max(Math.abs(dr), Math.abs(dc));
      modules[r][c] = dist === 0 || dist === 2 ? 1 : 0;
      isFunction[r][c] = 1;
    }
  }
}

function drawFormatBits(modules, isFunction, mask) {
  const size = modules.length;
  const bits = computeFormatBitsM(mask);

  // Around top-left finder
  for (let i = 0; i <= 5; i += 1) {
    modules[8][i] = (bits >> (14 - i)) & 1;
    isFunction[8][i] = 1;
  }
  modules[8][7] = (bits >> 8) & 1;
  isFunction[8][7] = 1;
  modules[8][8] = (bits >> 7) & 1;
  isFunction[8][8] = 1;
  modules[7][8] = (bits >> 6) & 1;
  isFunction[7][8] = 1;
  for (let i = 9; i < 15; i += 1) {
    modules[14 - i][8] = (bits >> (14 - i)) & 1;
    isFunction[14 - i][8] = 1;
  }

  // Bottom-left and top-right copies
  for (let i = 0; i < 7; i += 1) {
    modules[size - 1 - i][8] = (bits >> (14 - i)) & 1;
    isFunction[size - 1 - i][8] = 1;
  }
  for (let i = 7; i < 15; i += 1) {
    modules[8][size - 15 + i] = (bits >> (14 - i)) & 1;
    isFunction[8][size - 15 + i] = 1;
  }

  // Always-dark module at (size - 8, 8)
  modules[size - 8][8] = 1;
  isFunction[size - 8][8] = 1;
}

function drawVersionBits(modules, isFunction, version) {
  if (version < 7) return;
  const size = modules.length;
  const bits = computeVersionBits(version);
  for (let i = 0; i < 18; i += 1) {
    const bit = (bits >> i) & 1;
    const r = Math.floor(i / 3);
    const c = size - 11 + (i % 3);
    modules[r][c] = bit;
    isFunction[r][c] = 1;
    modules[c][r] = bit;
    isFunction[c][r] = 1;
  }
}

function setupFunctionPatterns(spec) {
  const size = spec.version * 4 + 17;
  const modules = createEmptyGrid(size);
  const isFunction = createEmptyGrid(size);

  // Timing patterns
  for (let i = 0; i < size; i += 1) {
    const val = i % 2 === 0 ? 1 : 0;
    modules[6][i] = val;
    isFunction[6][i] = 1;
    modules[i][6] = val;
    isFunction[i][6] = 1;
  }

  // Finder patterns
  drawFinder(modules, isFunction, 0, 0);
  drawFinder(modules, isFunction, 0, size - 7);
  drawFinder(modules, isFunction, size - 7, 0);

  // Alignment patterns
  const centers = spec.align;
  for (let i = 0; i < centers.length; i += 1) {
    for (let j = 0; j < centers.length; j += 1) {
      const isCorner =
        (i === 0 && j === 0) ||
        (i === 0 && j === centers.length - 1) ||
        (i === centers.length - 1 && j === 0);
      if (!isCorner) {
        drawAlignment(modules, isFunction, centers[i], centers[j]);
      }
    }
  }

  // Reserve format & version areas before data placement
  drawFormatBits(modules, isFunction, 0);
  drawVersionBits(modules, isFunction, spec.version);

  return { size, modules, isFunction };
}

function placeDataBits(modules, isFunction, dataBits) {
  const size = modules.length;
  let bitIdx = 0;
  let upward = true;

  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let step = 0; step < size; step += 1) {
      const r = upward ? size - 1 - step : step;
      for (let dx = 0; dx < 2; dx += 1) {
        const c = right - dx;
        if (isFunction[r][c]) continue;
        modules[r][c] = bitIdx < dataBits.length ? dataBits[bitIdx] : 0;
        bitIdx += 1;
      }
    }
    upward = !upward;
  }
}

function shouldMask(mask, r, c) {
  switch (mask) {
    case 0:
      return (r + c) % 2 === 0;
    case 1:
      return r % 2 === 0;
    case 2:
      return c % 3 === 0;
    case 3:
      return (r + c) % 3 === 0;
    case 4:
      return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
    case 5:
      return ((r * c) % 2) + ((r * c) % 3) === 0;
    case 6:
      return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
    case 7:
      return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
    default:
      return false;
  }
}

function computePenalty(modules) {
  const size = modules.length;
  let penalty = 0;

  // Rule 1: 5+ consecutive same-color modules in row or column
  for (let r = 0; r < size; r += 1) {
    let runColor = modules[r][0];
    let runLen = 1;
    for (let c = 1; c < size; c += 1) {
      if (modules[r][c] === runColor) {
        runLen += 1;
      } else {
        if (runLen >= 5) penalty += 3 + (runLen - 5);
        runColor = modules[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) penalty += 3 + (runLen - 5);
  }

  for (let c = 0; c < size; c += 1) {
    let runColor = modules[0][c];
    let runLen = 1;
    for (let r = 1; r < size; r += 1) {
      if (modules[r][c] === runColor) {
        runLen += 1;
      } else {
        if (runLen >= 5) penalty += 3 + (runLen - 5);
        runColor = modules[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) penalty += 3 + (runLen - 5);
  }

  // Rule 2: 2x2 blocks of same color
  for (let r = 0; r < size - 1; r += 1) {
    for (let c = 0; c < size - 1; c += 1) {
      const v = modules[r][c];
      if (v === modules[r][c + 1] && v === modules[r + 1][c] && v === modules[r + 1][c + 1]) {
        penalty += 3;
      }
    }
  }

  // Rule 3: finder-like 1:1:3:1:1 patterns
  const matchPattern = (arr, start) => {
    const p1 = [1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0];
    const p2 = [0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1];
    let ok1 = true;
    let ok2 = true;
    for (let k = 0; k < 11; k += 1) {
      if (arr[start + k] !== p1[k]) ok1 = false;
      if (arr[start + k] !== p2[k]) ok2 = false;
    }
    return ok1 || ok2;
  };

  for (let r = 0; r < size; r += 1) {
    for (let c = 0; c <= size - 11; c += 1) {
      if (matchPattern(modules[r], c)) penalty += 40;
    }
  }
  const colBuf = new Uint8Array(size);
  for (let c = 0; c < size; c += 1) {
    for (let r = 0; r < size; r += 1) colBuf[r] = modules[r][c];
    for (let r = 0; r <= size - 11; r += 1) {
      if (matchPattern(colBuf, r)) penalty += 40;
    }
  }

  // Rule 4: dark module balance
  let darkCount = 0;
  for (let r = 0; r < size; r += 1) {
    for (let c = 0; c < size; c += 1) {
      darkCount += modules[r][c];
    }
  }
  const total = size * size;
  const k = Math.floor(Math.abs(darkCount * 20 - total * 10) / total);
  penalty += k * 10;

  return penalty;
}

/**
 * Encodes a UTF-8 string into a QR matrix (`size x size` of 0/1 values).
 * @param {string} text
 * @returns {{ version: number, size: number, mask: number, modules: number[][] }}
 */
export function encodeQrMatrix(text) {
  const normalized = String(text || '').trim();
  if (!normalized) {
    throw new Error('QR text cannot be empty');
  }

  const bytes = encodeUtf8Bytes(normalized);
  const spec = chooseVersionSpec(bytes.length);
  const dataBits = buildCodewords(bytes, spec);
  const { size, modules: baseModules, isFunction } = setupFunctionPatterns(spec);
  placeDataBits(baseModules, isFunction, dataBits);

  let bestMask = 0;
  let bestPenalty = Number.POSITIVE_INFINITY;
  let bestModules = null;

  for (let mask = 0; mask < 8; mask += 1) {
    const candidate = baseModules.map((row) => new Uint8Array(row));
    for (let r = 0; r < size; r += 1) {
      for (let c = 0; c < size; c += 1) {
        if (!isFunction[r][c] && shouldMask(mask, r, c)) {
          candidate[r][c] ^= 1;
        }
      }
    }
    drawFormatBits(candidate, isFunction, mask);
    const penalty = computePenalty(candidate);
    if (penalty < bestPenalty) {
      bestPenalty = penalty;
      bestMask = mask;
      bestModules = candidate;
    }
  }

  return {
    version: spec.version,
    size,
    mask: bestMask,
    modules: bestModules.map((row) => Array.from(row))
  };
}

/**
 * Renders a UTF-8 string into an offline standalone `<svg>` QR code.
 * @param {string} text
 * @param {{ margin?: number, darkColor?: string, lightColor?: string, label?: string }} [options]
 * @returns {string}
 */
export function generateQrSvg(text, options = {}) {
  const {
    margin = 4,
    darkColor = '#111111',
    lightColor = '#FFFFFF',
    label = '扫码下载舰桥安卓客户端'
  } = options;

  const { size, modules } = encodeQrMatrix(text);
  const quiet = Math.max(2, Number(margin) || 4);
  const viewSize = size + quiet * 2;

  const pathParts = [];
  for (let r = 0; r < size; r += 1) {
    let c = 0;
    while (c < size) {
      if (modules[r][c] === 1) {
        let run = 1;
        while (c + run < size && modules[r][c + run] === 1) {
          run += 1;
        }
        pathParts.push(`M${c + quiet},${r + quiet}h${run}v1h-${run}z`);
        c += run;
      } else {
        c += 1;
      }
    }
  }

  const escapedLabel = String(label || '')
    .replace(/&/g, '&amp;')
    .replace(/"/g, '&quot;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');

  return [
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${viewSize} ${viewSize}" shape-rendering="crispEdges" role="img" aria-label="${escapedLabel}">`,
    `<rect width="${viewSize}" height="${viewSize}" fill="${lightColor}"/>`,
    `<path d="${pathParts.join('')}" fill="${darkColor}"/>`,
    '</svg>'
  ].join('');
}
