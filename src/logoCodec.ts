export type PixelFormat = "BGRA" | "BGR" | "RGB565_LE";
export type FitMode = "fill" | "fit" | "stretch";

export interface ImageSpec {
  width: number;
  height: number;
  pixelFormat: PixelFormat;
  isAutoDetected: boolean;
}

export interface LogoEntryMeta {
  index: number;
  compressedBytes: Uint8Array;
  rawByteSize: number;
  rawSha256: string;
  spec: ImageSpec | null;
  isBootLogo: boolean;
  isModified: boolean;
  originalOffsetRel512: number;
  originalCompressedSize: number;
  // Saved for revert
  originalCompressedBytes: Uint8Array;
  originalRawByteSize: number;
  originalRawSha256: string;
}

export interface MtkLogoContainer {
  sourceLabel: string;
  originalFileSize: number;
  header512: Uint8Array;
  originalTot: number;
  hdrDelta: number;
  entries: LogoEntryMeta[];
}

export interface LogoBuildOutput {
  bytes: Uint8Array;
  totNew: number;
  newOffset4: number;
  sha256: string;
  trimmedTo512: boolean;
  verifiedImageCount: number;
}

export const MTK_LOGO_MAGIC = 0x58881688;
export const HEADER_SIZE = 512;
export const MIN_FILE_SIZE = 600;
const OFFSET_IMAGE_COUNT = 512;
const OFFSET_TOTAL_SIZE = 516;
const OFFSET_TABLE_START = 520;
const MAX_IMAGE_COUNT = 4096;
const MAX_INFLATED_BYTES = 64 * 1024 * 1024;

const MIN_SENSIBLE_SHORT_EDGE = 480;
const MIN_SENSIBLE_LONG_EDGE = 800;
const MAX_SENSIBLE_EDGE = 4320;
const MIN_SENSIBLE_ASPECT_RATIO = 1.25;
const MAX_SENSIBLE_ASPECT_RATIO = 2.65;
const MIN_SENSIBLE_RAW_BYTES = MIN_SENSIBLE_SHORT_EDGE * MIN_SENSIBLE_LONG_EDGE * 2;

export function bytesPerPixel(fmt: PixelFormat): number {
  if (fmt === "BGRA") return 4;
  if (fmt === "BGR") return 3;
  return 2;
}

export function pixelFormatLabel(fmt: PixelFormat): string {
  if (fmt === "BGRA") return "BGRA (32-bit)";
  if (fmt === "BGR") return "BGR (24-bit)";
  return "RGB565 LE (16-bit)";
}

const PIXEL_FORMATS: PixelFormat[] = ["BGRA", "BGR", "RGB565_LE"];

const COMMON_RESOLUTIONS: Array<[number, number]> = [
  [1080, 2408],
  [1080, 2400],
  [1080, 1920],
  [1080, 2340],
  [1080, 2460],
  [1080, 2412],
  [1080, 2436],
  [1080, 2280],
  [1080, 2248],
  [1080, 2246],
  [1080, 2220],
  [1080, 2160],
  [1080, 2520],
  [720, 1600],
  [720, 1612],
  [720, 1280],
  [720, 1560],
  [720, 1520],
  [720, 1640],
  [720, 1650],
  [720, 1680],
  [720, 1440],
  [1200, 2670],
  [1220, 2712],
  [1260, 2800],
  [1440, 3200],
  [1440, 3120],
  [1440, 3088],
  [1440, 3040],
  [1440, 2960],
  [1440, 2880],
  [1440, 2560],
  [540, 960],
  [600, 1024],
  [480, 854],
  [480, 800],
  [800, 1280],
  [1200, 2000],
  [1200, 1920],
  [1600, 2560],
];

function readU32LE(bytes: Uint8Array, offset: number): number {
  return (
    ((bytes[offset] & 0xff) |
      ((bytes[offset + 1] & 0xff) << 8) |
      ((bytes[offset + 2] & 0xff) << 16) |
      ((bytes[offset + 3] & 0xff) << 24)) >>>
    0
  );
}

function writeU32LE(bytes: Uint8Array, offset: number, value: number): void {
  const v = value >>> 0;
  bytes[offset] = v & 0xff;
  bytes[offset + 1] = (v >>> 8) & 0xff;
  bytes[offset + 2] = (v >>> 16) & 0xff;
  bytes[offset + 3] = (v >>> 24) & 0xff;
}

export async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const buf = bytes.slice().buffer as ArrayBuffer;
  const digest = await crypto.subtle.digest("SHA-256", buf);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export function isSensibleResolution(width: number, height: number): boolean {
  if (width <= 0 || height <= 0) return false;
  const shortEdge = Math.min(width, height);
  const longEdge = Math.max(width, height);
  if (shortEdge < MIN_SENSIBLE_SHORT_EDGE || longEdge < MIN_SENSIBLE_LONG_EDGE) return false;
  if (longEdge > MAX_SENSIBLE_EDGE) return false;
  const aspect = longEdge / shortEdge;
  return aspect >= MIN_SENSIBLE_ASPECT_RATIO && aspect <= MAX_SENSIBLE_ASPECT_RATIO;
}

export function detectSpec(rawByteSize: number): ImageSpec | null {
  if (rawByteSize <= 0) return null;
  for (const [w, h] of COMMON_RESOLUTIONS) {
    for (const fmt of PIXEL_FORMATS) {
      if (w * h * bytesPerPixel(fmt) === rawByteSize) {
        return { width: w, height: h, pixelFormat: fmt, isAutoDetected: true };
      }
    }
  }
  return null;
}

export function suggestDimensionCandidates(rawByteSize: number): ImageSpec[] {
  if (rawByteSize < MIN_SENSIBLE_RAW_BYTES) return [];
  const commonWidths = [
    1080, 720, 1440, 1200, 1220, 1260, 800, 600, 540, 480, 900, 960, 1116, 1152, 1170, 1280, 1344,
  ];
  const out: ImageSpec[] = [];
  const seen = new Set<string>();
  for (const fmt of PIXEL_FORMATS) {
    const bpp = bytesPerPixel(fmt);
    if (rawByteSize % bpp !== 0) continue;
    const pixelCount = rawByteSize / bpp;
    for (const w of commonWidths) {
      if (pixelCount % w === 0) {
        const h = pixelCount / w;
        if (isSensibleResolution(w, h)) {
          const key = `${w}x${h}:${fmt}`;
          if (!seen.has(key)) {
            seen.add(key);
            out.push({ width: w, height: h, pixelFormat: fmt, isAutoDetected: false });
          }
        }
      }
    }
  }
  return out.slice(0, 12);
}

async function readStreamChunks(
  stream: ReadableStream<Uint8Array>,
  maxBytes?: number,
): Promise<Uint8Array> {
  const reader = stream.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      if (!value) continue;
      total += value.byteLength;
      if (maxBytes !== undefined && total > maxBytes) {
        throw new Error(`Inflated image exceeds ${maxBytes} byte limit.`);
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return merged;
}

export async function inflateZlib(compressed: Uint8Array): Promise<Uint8Array> {
  const ds = new DecompressionStream("deflate");
  const writer = ds.writable.getWriter();
  const copy = compressed.slice();
  const writePromise = writer.write(copy).then(() => writer.close());
  const readPromise = readStreamChunks(ds.readable, MAX_INFLATED_BYTES);
  const [, result] = await Promise.all([writePromise, readPromise]);
  return result;
}

export async function deflateZlib(raw: Uint8Array): Promise<Uint8Array> {
  const cs = new CompressionStream("deflate");
  const writer = cs.writable.getWriter();
  const copy = raw.slice();
  const writePromise = writer.write(copy).then(() => writer.close());
  const readPromise = readStreamChunks(cs.readable);
  const [, result] = await Promise.all([writePromise, readPromise]);
  return result;
}

export async function parseMtkLogo(
  fileBytes: Uint8Array,
  sourceLabel: string,
): Promise<MtkLogoContainer> {
  if (fileBytes.byteLength < MIN_FILE_SIZE) {
    throw new Error(
      `File terlalu kecil (${fileBytes.byteLength} B). Minimal logo.img MTK adalah ${MIN_FILE_SIZE} B.`,
    );
  }
  const magic = readU32LE(fileBytes, 0);
  if (magic !== MTK_LOGO_MAGIC) {
    throw new Error(
      `Magic MTK logo tidak valid: 0x${magic.toString(16).toUpperCase().padStart(8, "0")} (harus 0x58881688).`,
    );
  }

  const header512 = fileBytes.slice(0, HEADER_SIZE);
  const offset4 = readU32LE(fileBytes, 4);
  const imageCount = readU32LE(fileBytes, OFFSET_IMAGE_COUNT);
  if (imageCount <= 0 || imageCount > MAX_IMAGE_COUNT) {
    throw new Error(`Jumlah gambar tidak valid (${imageCount}).`);
  }

  const tableEnd = OFFSET_TABLE_START + imageCount * 4;
  if (tableEnd > fileBytes.byteLength) {
    throw new Error(`Tabel offset (${tableEnd} B) melebihi ukuran file (${fileBytes.byteLength} B).`);
  }

  const tot = readU32LE(fileBytes, OFFSET_TOTAL_SIZE);
  const minTot = 8 + imageCount * 4;
  if (tot < minTot) {
    throw new Error(`Total payload (${tot}) lebih kecil dari header tabel (${minTot}).`);
  }
  const payloadAbsoluteEnd = HEADER_SIZE + tot;
  if (payloadAbsoluteEnd > fileBytes.byteLength) {
    throw new Error(
      `Akhir payload (${payloadAbsoluteEnd} B) melebihi ukuran file (${fileBytes.byteLength} B).`,
    );
  }

  const hdrDelta = offset4 - tot;
  const offsets: number[] = [];
  for (let i = 0; i < imageCount; i++) {
    offsets.push(readU32LE(fileBytes, OFFSET_TABLE_START + i * 4));
  }

  for (let i = 0; i < imageCount; i++) {
    const off = offsets[i];
    if (off < minTot || off > tot) {
      throw new Error(`Offset #${i} (${off}) di luar batas payload [${minTot}, ${tot}].`);
    }
    if (i > 0 && off < offsets[i - 1]) {
      throw new Error(`Offset tidak urut pada index #${i} (${off} < ${offsets[i - 1]}).`);
    }
  }

  const entries: LogoEntryMeta[] = [];
  for (let i = 0; i < imageCount; i++) {
    const startAbs = HEADER_SIZE + offsets[i];
    const endAbs = i < imageCount - 1 ? HEADER_SIZE + offsets[i + 1] : payloadAbsoluteEnd;
    if (endAbs <= startAbs) {
      throw new Error(`Gambar #${i} memiliki rentang terkompresi kosong.`);
    }
    const compBytes = fileBytes.slice(startAbs, endAbs);
    let rawBytes: Uint8Array;
    try {
      rawBytes = await inflateZlib(compBytes);
    } catch (e) {
      throw new Error(
        `Gagal dekompresi gambar #${i}: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
    const rawHash = await sha256Hex(rawBytes);
    entries.push({
      index: i,
      compressedBytes: compBytes,
      rawByteSize: rawBytes.byteLength,
      rawSha256: rawHash,
      spec: detectSpec(rawBytes.byteLength),
      isBootLogo: false,
      isModified: false,
      originalOffsetRel512: offsets[i],
      originalCompressedSize: compBytes.byteLength,
      originalCompressedBytes: compBytes,
      originalRawByteSize: rawBytes.byteLength,
      originalRawSha256: rawHash,
    });
  }

  const ref = entries[0];
  for (const entry of entries) {
    entry.isBootLogo =
      entry.rawByteSize === ref.rawByteSize && entry.rawSha256 === ref.rawSha256;
  }

  return {
    sourceLabel,
    originalFileSize: fileBytes.byteLength,
    header512,
    originalTot: tot,
    hdrDelta,
    entries,
  };
}

export function decodeRawToCanvasDataUrl(
  rawPixels: Uint8Array,
  spec: ImageSpec,
  maxEdgePx?: number,
): string {
  const srcW = spec.width;
  const srcH = spec.height;
  const bpp = bytesPerPixel(spec.pixelFormat);
  if (rawPixels.byteLength !== srcW * srcH * bpp) {
    throw new Error(
      `Ukuran raw (${rawPixels.byteLength} B) tidak cocok dengan ${srcW}x${srcH}x${bpp}.`,
    );
  }

  const scale = maxEdgePx ? Math.min(1, maxEdgePx / Math.max(srcW, srcH)) : 1;
  const dstW = Math.max(1, Math.round(srcW * scale));
  const dstH = Math.max(1, Math.round(srcH * scale));

  const canvas = document.createElement("canvas");
  canvas.width = dstW;
  canvas.height = dstH;
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("Canvas 2D context tidak tersedia.");
  const imageData = ctx.createImageData(dstW, dstH);
  const out = imageData.data;

  const sxTable = new Int32Array(dstW);
  for (let dx = 0; dx < dstW; dx++) {
    sxTable[dx] = Math.min(srcW - 1, Math.floor((dx * srcW) / dstW));
  }

  let outIdx = 0;
  if (spec.pixelFormat === "BGRA") {
    for (let dy = 0; dy < dstH; dy++) {
      const sy = Math.min(srcH - 1, Math.floor((dy * srcH) / dstH));
      const rowOff = sy * srcW;
      for (let dx = 0; dx < dstW; dx++) {
        const off = (rowOff + sxTable[dx]) << 2;
        out[outIdx++] = rawPixels[off + 2]; // R
        out[outIdx++] = rawPixels[off + 1]; // G
        out[outIdx++] = rawPixels[off]; // B
        out[outIdx++] = rawPixels[off + 3]; // A
      }
    }
  } else if (spec.pixelFormat === "BGR") {
    for (let dy = 0; dy < dstH; dy++) {
      const sy = Math.min(srcH - 1, Math.floor((dy * srcH) / dstH));
      const rowOff = sy * srcW;
      for (let dx = 0; dx < dstW; dx++) {
        const off = (rowOff + sxTable[dx]) * 3;
        out[outIdx++] = rawPixels[off + 2]; // R
        out[outIdx++] = rawPixels[off + 1]; // G
        out[outIdx++] = rawPixels[off]; // B
        out[outIdx++] = 255; // A
      }
    }
  } else {
    for (let dy = 0; dy < dstH; dy++) {
      const sy = Math.min(srcH - 1, Math.floor((dy * srcH) / dstH));
      const rowOff = sy * srcW;
      for (let dx = 0; dx < dstW; dx++) {
        const off = (rowOff + sxTable[dx]) << 1;
        const v = (rawPixels[off] & 0xff) | ((rawPixels[off + 1] & 0xff) << 8);
        const r5 = (v >>> 11) & 0x1f;
        const g6 = (v >>> 5) & 0x3f;
        const b5 = v & 0x1f;
        out[outIdx++] = (r5 << 3) | (r5 >>> 2);
        out[outIdx++] = (g6 << 2) | (g6 >>> 4);
        out[outIdx++] = (b5 << 3) | (b5 >>> 2);
        out[outIdx++] = 255;
      }
    }
  }

  ctx.putImageData(imageData, 0, 0);
  return canvas.toDataURL("image/png");
}

export async function encodeImageFileToRaw(
  file: File,
  spec: ImageSpec,
  fitMode: FitMode,
): Promise<Uint8Array> {
  const bitmap = await createImageBitmap(file);
  try {
    const canvas = document.createElement("canvas");
    canvas.width = spec.width;
    canvas.height = spec.height;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Canvas 2D context tidak tersedia.");

    ctx.fillStyle = "#000000";
    ctx.fillRect(0, 0, spec.width, spec.height);

    const srcW = Math.max(1, bitmap.width);
    const srcH = Math.max(1, bitmap.height);
    const dstW = spec.width;
    const dstH = spec.height;

    if (fitMode === "stretch") {
      ctx.drawImage(bitmap, 0, 0, dstW, dstH);
    } else {
      const scale =
        fitMode === "fill"
          ? Math.max(dstW / srcW, dstH / srcH)
          : Math.min(dstW / srcW, dstH / srcH);
      const drawW = srcW * scale;
      const drawH = srcH * scale;
      const dx = (dstW - drawW) * 0.5;
      const dy = (dstH - drawH) * 0.5;
      ctx.drawImage(bitmap, dx, dy, drawW, drawH);
    }

    const rgba = ctx.getImageData(0, 0, dstW, dstH).data;
    const bpp = bytesPerPixel(spec.pixelFormat);
    const out = new Uint8Array(dstW * dstH * bpp);

    if (spec.pixelFormat === "BGRA") {
      for (let s = 0, d = 0; s < rgba.length; s += 4, d += 4) {
        out[d] = rgba[s + 2]; // B
        out[d + 1] = rgba[s + 1]; // G
        out[d + 2] = rgba[s]; // R
        out[d + 3] = rgba[s + 3]; // A
      }
    } else if (spec.pixelFormat === "BGR") {
      for (let s = 0, d = 0; s < rgba.length; s += 4, d += 3) {
        out[d] = rgba[s + 2]; // B
        out[d + 1] = rgba[s + 1]; // G
        out[d + 2] = rgba[s]; // R
      }
    } else {
      for (let s = 0, d = 0; s < rgba.length; s += 4, d += 2) {
        const r5 = (rgba[s] >>> 3) & 0x1f;
        const g6 = (rgba[s + 1] >>> 2) & 0x3f;
        const b5 = (rgba[s + 2] >>> 3) & 0x1f;
        const rgb565 = (r5 << 11) | (g6 << 5) | b5;
        out[d] = rgb565 & 0xff;
        out[d + 1] = (rgb565 >>> 8) & 0xff;
      }
    }
    return out;
  } finally {
    bitmap.close();
  }
}

export async function buildMtkLogo(
  container: MtkLogoContainer,
  trimTo512 = true,
  maxFileSizeBytes: number | null = container.originalFileSize,
): Promise<LogoBuildOutput> {
  const entries = container.entries;
  if (entries.length === 0) throw new Error("Tidak bisa membangun logo.img kosong.");

  const n = entries.length;
  const tableHeaderSize = 8 + n * 4;
  const newOffsets = new Array<number>(n);
  let cursor = tableHeaderSize;
  for (let i = 0; i < n; i++) {
    newOffsets[i] = cursor;
    cursor += entries[i].compressedBytes.byteLength;
  }

  const totNew = cursor;
  const payloadEnd = HEADER_SIZE + totNew;

  if (maxFileSizeBytes !== null && payloadEnd > maxFileSizeBytes) {
    throw new Error(
      `Ukuran hasil (${payloadEnd.toLocaleString()} B) melebihi file asli (${maxFileSizeBytes.toLocaleString()} B) sebesar ${(payloadEnd - maxFileSizeBytes).toLocaleString()} B. Coba mode Fit atau gambar lebih sederhana.`,
    );
  }

  const originalOffset4 = container.originalTot + container.hdrDelta;
  const newOffset4 = originalOffset4 === 0 ? 0 : totNew + container.hdrDelta;
  if (newOffset4 < 0 || newOffset4 > 0xffffffff) {
    throw new Error(`Nilai offset 4 (${newOffset4}) melebihi batas uint32.`);
  }

  const aligned = Math.ceil(payloadEnd / 512) * 512;
  const outputSize = trimTo512
    ? maxFileSizeBytes !== null
      ? Math.min(aligned, maxFileSizeBytes)
      : aligned
    : Math.max(aligned, container.originalFileSize);

  const out = new Uint8Array(outputSize);
  out.fill(0xff);
  out.set(container.header512, 0);

  writeU32LE(out, 4, newOffset4);
  writeU32LE(out, OFFSET_IMAGE_COUNT, n);
  writeU32LE(out, OFFSET_TOTAL_SIZE, totNew);

  for (let i = 0; i < n; i++) {
    writeU32LE(out, OFFSET_TABLE_START + i * 4, newOffsets[i]);
    out.set(entries[i].compressedBytes, HEADER_SIZE + newOffsets[i]);
  }

  // Self-verify rebuilt image by re-inflating every frame
  const vMagic = readU32LE(out, 0);
  const vCount = readU32LE(out, OFFSET_IMAGE_COUNT);
  const vTot = readU32LE(out, OFFSET_TOTAL_SIZE);
  if (vMagic !== MTK_LOGO_MAGIC || vCount !== n || vTot !== totNew) {
    throw new Error("Verifikasi header logo.img gagal setelah rebuild.");
  }
  for (let i = 0; i < n; i++) {
    const start = HEADER_SIZE + readU32LE(out, OFFSET_TABLE_START + i * 4);
    const end =
      i < n - 1
        ? HEADER_SIZE + readU32LE(out, OFFSET_TABLE_START + (i + 1) * 4)
        : HEADER_SIZE + vTot;
    const raw = await inflateZlib(out.slice(start, end));
    if (raw.byteLength === 0) {
      throw new Error(`Verifikasi gagal: frame #${i} kosong.`);
    }
  }

  return {
    bytes: out,
    totNew,
    newOffset4,
    sha256: await sha256Hex(out),
    trimmedTo512: trimTo512,
    verifiedImageCount: n,
  };
}
