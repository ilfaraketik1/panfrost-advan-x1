const PAGE = 4096;
const BLOCK_SIZE = 8 << 20;
const LZ4_LEGACY_MAGIC = [0x02, 0x21, 0x4c, 0x18] as const;

const MODE_OFFSETS = [0x30698, 0x30710, 0x30788] as const;
const EXT_OFFSETS = [0x3570, 0x12408, 0x211c0] as const;
const CMP_OFFSETS = [0x1940, 0x1950, 0x1960] as const;
const STOCK_CLOCK = [336920, 337053, 336122] as const;
const STOCK_RATE = 852;

const KO_NAME = "panel-fhdp-icnl9922-dsi-vdo-boe678-120hz.ko";
const KO_LEN = 237904;

const alignPage = (x: number): number => Math.ceil(x / PAGE) * PAGE;
const readU32 = (b: Uint8Array, o: number): number =>
  (b[o] | (b[o + 1] << 8) | (b[o + 2] << 16) | (b[o + 3] << 24)) >>> 0;
const readU16 = (b: Uint8Array, o: number): number => b[o] | (b[o + 1] << 8);
const writeU32 = (b: Uint8Array, o: number, v: number): void => {
  b[o] = v & 0xff;
  b[o + 1] = (v >>> 8) & 0xff;
  b[o + 2] = (v >>> 16) & 0xff;
  b[o + 3] = (v >>> 24) & 0xff;
};
const writeU16 = (b: Uint8Array, o: number, v: number): void => {
  b[o] = v & 0xff;
  b[o + 1] = (v >>> 8) & 0xff;
};

const isLz4Legacy = (b: Uint8Array, o: number): boolean =>
  LZ4_LEGACY_MAGIC.every((m, i) => b[o + i] === m);

const extBase = (slot: number): number => EXT_OFFSETS[slot] - 0x68;

function lz4Decode(
  src: Uint8Array,
  start: number,
  end: number,
  out: Uint8Array,
  outOffset: number,
): number {
  let i = start;
  let o = outOffset;
  while (i < end) {
    const token = src[i++];
    let litLen = token >> 4;
    if (litLen === 15) {
      let b: number;
      do {
        b = src[i++];
        litLen += b;
      } while (b === 255);
    }
    out.set(src.subarray(i, i + litLen), o);
    i += litLen;
    o += litLen;
    if (i >= end) break;
    const matchOff = src[i] | (src[i + 1] << 8);
    i += 2;
    let matchLen = token & 0x0f;
    if (matchLen === 15) {
      let b: number;
      do {
        b = src[i++];
        matchLen += b;
      } while (b === 255);
    }
    matchLen += 4;
    let p = o - matchOff;
    for (let k = 0; k < matchLen; k++) {
      out[o++] = out[p++];
    }
  }
  return o;
}

function lz4Encode(src: Uint8Array): Uint8Array {
  const n = src.length;
  const out = new Uint8Array(n + ((n / 255) | 0) + 64);
  let op = 0;
  let anchor = 0;
  let i = 0;
  const ht = new Int32Array(1 << 16).fill(-1);

  const emit = (litStart: number, litEnd: number, off: number, matchLen: number) => {
    const ll = litEnd - litStart;
    let token = Math.min(ll, 15) << 4;
    if (matchLen) token |= Math.min(matchLen - 4, 15);
    out[op++] = token;
    if (ll >= 15) {
      let rem = ll - 15;
      while (rem >= 255) {
        out[op++] = 255;
        rem -= 255;
      }
      out[op++] = rem;
    }
    out.set(src.subarray(litStart, litEnd), op);
    op += ll;
    if (matchLen) {
      out[op++] = off & 0xff;
      out[op++] = off >> 8;
      if (matchLen - 4 >= 15) {
        let rem = matchLen - 19;
        while (rem >= 255) {
          out[op++] = 255;
          rem -= 255;
        }
        out[op++] = rem;
      }
    }
  };

  while (i < n - 12) {
    const v = src[i] | (src[i + 1] << 8) | (src[i + 2] << 16) | (src[i + 3] << 24);
    const h = Math.imul(v, 2654435761) >>> 16;
    const r = ht[h];
    ht[h] = i;
    if (
      r >= 0 &&
      i - r <= 65535 &&
      (src[r] | (src[r + 1] << 8) | (src[r + 2] << 16) | (src[r + 3] << 24)) === v
    ) {
      let m = 4;
      const maxLen = n - 5 - i;
      while (m < maxLen && src[r + m] === src[i + m]) m++;
      emit(anchor, i, i - r, m);
      i += m;
      anchor = i;
    } else {
      i++;
    }
  }
  emit(anchor, n, 0, 0);
  return out.slice(0, op);
}

export interface SlotTiming {
  hz: number;
  clock: number;
  ht: number;
  vd: number;
  vss: number;
  vse: number;
  vt: number;
}

export interface PatchedSlotInfo {
  hz: number;
  vfp: number;
  clock: number;
  dr: number;
}

interface RamdiskEntry {
  size: number;
  off: number;
}

export interface VendorBootContext {
  img: Uint8Array;
  rsz: number;
  dtbsz: number;
  tsz: number;
  en: number;
  es: number;
  bsz: number;
  tOff: number;
  ents: RamdiskEntry[];
  ei: number;
  blocks: Array<[number, number]>;
  big: Uint8Array;
  lens: number[];
  koOff: number;
  ko: Uint8Array;
  cur: [number, number, number];
  hasAvbFooter: boolean;
}

export interface RefreshPatchResult {
  out: Uint8Array;
  info: PatchedSlotInfo[];
  factor: number;
  hz: [number, number, number];
  hasAvbFooter: boolean;
}

function readSlot(ko: Uint8Array, s: number): SlotTiming {
  const m = MODE_OFFSETS[s];
  const clock = readU32(ko, m);
  const hd = readU16(ko, m + 4);
  const ht = readU16(ko, m + 10);
  const vd = readU16(ko, m + 14);
  const vss = readU16(ko, m + 16);
  const vse = readU16(ko, m + 18);
  const vt = readU16(ko, m + 20);
  if (hd !== 1080 || ht !== 1108 || vd !== 2460) {
    throw new Error("Modul panel tidak dikenal (timing mode tidak cocok).");
  }
  const w = readU32(ko, CMP_OFFSETS[s]);
  if ((w & ~(0xfff << 10)) >>> 0 !== 0x7100001f) {
    throw new Error("Modul panel tidak dikenal (kode pembanding berbeda).");
  }
  const hz = Math.round((clock * 1000) / (ht * vt));
  if (hz !== ((w >>> 10) & 0xfff)) {
    throw new Error(`Slot ${s + 1} tidak konsisten.`);
  }
  const q = extBase(s);
  const pll = readU32(ko, q + 4);
  const dr = readU32(ko, q + 8);
  const dyn = readU32(ko, q + 92);
  if (readU32(ko, EXT_OFFSETS[s]) !== vss - vd || dr !== dyn || Math.abs(pll * 2 - dr) > 1) {
    throw new Error(`Slot ${s + 1}: ext_params tidak cocok.`);
  }
  return { hz, clock, ht, vd, vss, vse, vt };
}

function setSlot(
  ko: Uint8Array,
  s: number,
  hz: number,
  f: number,
  c: SlotTiming,
): PatchedSlotInfo {
  const vbp = c.vt - c.vse;
  const vsa = c.vse - c.vss;
  const q = extBase(s);
  const vmin = c.vd + vsa + vbp + 32;

  let clock = Math.round(STOCK_CLOCK[s] * f);
  let vt = Math.round((clock * 1000) / (c.ht * hz));
  if (vt < vmin) {
    vt = vmin;
    clock = Math.round((c.ht * vt * hz) / 1000);
  }
  if (vt > 65535) {
    vt = 65535;
    clock = Math.round((c.ht * vt * hz) / 1000);
  }

  const dr = Math.round(STOCK_RATE * f);
  const vse = vt - vbp;
  const vss = vse - vsa;
  const vfp = vss - c.vd;

  if (vt > 65535) {
    throw new Error(
      `Slot ${s + 1}: ${hz} Hz terlalu rendah untuk data rate ini (vtotal ${vt} > 65535).`,
    );
  }

  writeU32(ko, MODE_OFFSETS[s], clock);
  writeU16(ko, MODE_OFFSETS[s] + 16, vss);
  writeU16(ko, MODE_OFFSETS[s] + 18, vse);
  writeU16(ko, MODE_OFFSETS[s] + 20, vt);
  writeU32(ko, EXT_OFFSETS[s], vfp);
  writeU32(ko, q + 4, Math.round(dr / 2));
  writeU32(ko, q + 8, dr);
  writeU32(ko, q + 92, dr);
  writeU32(ko, CMP_OFFSETS[s], (0x7100001f | (hz << 10)) >>> 0);
  return { hz, vfp, clock, dr };
}

export function analyzeVendorBoot(buf: ArrayBuffer): VendorBootContext {
  const img = new Uint8Array(buf);
  if (img.length < PAGE || String.fromCharCode(...img.subarray(0, 8)) !== "VNDRBOOT") {
    throw new Error("Bukan image vendor_boot (magic VNDRBOOT tidak ditemukan).");
  }
  const ver = readU32(img, 8);
  if (ver !== 4) {
    throw new Error(`Hanya header vendor_boot v4 yang didukung (terdeteksi v${ver}).`);
  }

  const rsz = readU32(img, 24);
  const dtbsz = readU32(img, 2100);
  const tsz = readU32(img, 2112);
  const en = readU32(img, 2116);
  const es = readU32(img, 2120);
  const bsz = readU32(img, 2124);
  const tOff = PAGE + alignPage(rsz) + alignPage(dtbsz);

  const ents: RamdiskEntry[] = [];
  for (let i = 0; i < en; i++) {
    const o = tOff + i * es;
    ents.push({ size: readU32(img, o), off: readU32(img, o + 4) });
  }

  const dec = new TextDecoder();
  const hasAvbFooter =
    img.length >= 64 && String.fromCharCode(...img.subarray(img.length - 64, img.length - 60)) === "AVBf";

  for (let ei = 0; ei < en; ei++) {
    const e = ents[ei];
    const fo = PAGE + e.off;
    if (fo + 4 > img.length || !isLz4Legacy(img, fo)) continue;

    const blocks: Array<[number, number]> = [];
    let p = fo + 4;
    while (p + 4 <= fo + e.size) {
      const sz = readU32(img, p);
      blocks.push([p + 4, sz]);
      p += 4 + sz;
    }

    const big = new Uint8Array(blocks.length * BLOCK_SIZE);
    const lens: number[] = [];
    for (let i = 0; i < blocks.length; i++) {
      const [s, sz] = blocks[i];
      lens.push(lz4Decode(img, s, s + sz, big, i * BLOCK_SIZE) - i * BLOCK_SIZE);
    }

    let pos = 0;
    let koOff = -1;
    while (pos + 110 < big.length && dec.decode(big.subarray(pos, pos + 6)) === "070701") {
      const h = (k: number) =>
        parseInt(dec.decode(big.subarray(pos + 6 + 8 * k, pos + 14 + 8 * k)), 16);
      const fsz = h(6);
      const nsz = h(11);
      const name = dec.decode(big.subarray(pos + 110, pos + 109 + nsz));
      const p2 = (pos + 110 + nsz + 3) & ~3;
      if (name.endsWith(KO_NAME)) {
        koOff = p2;
        if (fsz !== KO_LEN) {
          throw new Error(`Ukuran modul ${KO_NAME} berbeda (${fsz} vs ${KO_LEN} byte).`);
        }
        break;
      }
      if (name === "TRAILER!!!") break;
      pos = (p2 + fsz + 3) & ~3;
    }

    if (koOff < 0) continue;
    const ko = big.slice(koOff, koOff + KO_LEN);
    const cur: [number, number, number] = [
      readSlot(ko, 0).hz,
      readSlot(ko, 1).hz,
      readSlot(ko, 2).hz,
    ];
    return {
      img,
      rsz,
      dtbsz,
      tsz,
      en,
      es,
      bsz,
      tOff,
      ents,
      ei,
      blocks,
      big,
      lens,
      koOff,
      ko,
      cur,
      hasAvbFooter,
    };
  }

  throw new Error(`Modul panel ${KO_NAME} tidak ditemukan di vendor_boot ini.`);
}

export function patchVendorBoot(
  ctx: VendorBootContext,
  hz: [number, number, number],
  log: (line: string) => void,
): RefreshPatchResult {
  if (new Set(hz).size !== 3) {
    throw new Error("Tiga nilai refresh rate harus berbeda satu sama lain.");
  }
  if (hz.some((h) => !Number.isInteger(h) || h < 1 || h > 240)) {
    throw new Error("Refresh rate harus bilangan bulat antara 1 sampai 240 Hz.");
  }

  const { img, lens, blocks, ents, ei } = ctx;
  const big = ctx.big.slice();
  const ko = ctx.ko.slice();
  const cs = [0, 1, 2].map((x) => readSlot(ko, x));

  let factor = 1;
  hz.forEach((h, x) => {
    const c = cs[x];
    const need = (c.ht * (c.vd + (c.vt - c.vse) + (c.vse - c.vss) + 32) * h) / (STOCK_CLOCK[x] * 1000);
    if (need > 1.0005 && need > factor) {
      factor = need;
    }
  });

  const info = hz.map((h, x) => setSlot(ko, x, h, factor, cs[x]));
  let firstDiff = -1;
  let lastDiff = -1;
  for (let i = 0; i < KO_LEN; i++) {
    if (ko[i] !== ctx.ko[i]) {
      if (firstDiff < 0) firstDiff = i;
      lastDiff = i;
    }
  }
  if (firstDiff < 0) {
    throw new Error("Tidak ada perubahan pada modul panel (nilai Hz sama dengan input).");
  }

  big.set(ko, ctx.koOff);
  const t0 = Math.floor((ctx.koOff + firstDiff) / BLOCK_SIZE);
  const t1 = Math.floor((ctx.koOff + lastDiff) / BLOCK_SIZE);
  const parts: Uint8Array[] = [];

  blocks.forEach(([s, sz], i) => {
    if (i >= t0 && i <= t1) {
      const raw = big.subarray(i * BLOCK_SIZE, i * BLOCK_SIZE + lens[i]);
      const compressed = lz4Encode(raw);
      const check = new Uint8Array(BLOCK_SIZE);
      const decodedLen = lz4Decode(compressed, 0, compressed.length, check, 0);
      if (decodedLen !== raw.length) {
        throw new Error(`Verifikasi kompresi LZ4 gagal pada blok ${i} (panjang beda).`);
      }
      for (let k = 0; k < raw.length; k++) {
        if (check[k] !== raw[k]) {
          throw new Error(`Verifikasi kompresi LZ4 gagal pada blok ${i} (offset ${k}).`);
        }
      }
      log(`Blok ${i}: ${sz.toLocaleString()} → ${compressed.length.toLocaleString()} byte (LZ4 verified)`);
      parts.push(compressed);
    } else {
      parts.push(img.subarray(s, s + sz));
    }
  });

  const fragLen = 4 + parts.reduce((acc, p) => acc + 4 + p.length, 0);
  const frag = new Uint8Array(fragLen);
  frag.set(LZ4_LEGACY_MAGIC, 0);
  let offset = 4;
  for (const part of parts) {
    writeU32(frag, offset, part.length);
    frag.set(part, offset + 4);
    offset += 4 + part.length;
  }

  const delta = frag.length - ents[ei].size;
  const newRsz = ctx.rsz + delta;
  const pf = PAGE + ents[ei].off;
  const out = new Uint8Array(img.length);

  out.set(img.subarray(0, PAGE));
  writeU32(out, 24, newRsz);
  out.set(img.subarray(PAGE, pf), PAGE);
  out.set(frag, pf);

  const after = ents[ei].off + ents[ei].size;
  out.set(img.subarray(PAGE + after, PAGE + ctx.rsz), PAGE + after + delta);

  const dtbOld = PAGE + alignPage(ctx.rsz);
  const dtbNew = PAGE + alignPage(newRsz);
  out.set(img.subarray(dtbOld, dtbOld + ctx.dtbsz), dtbNew);

  const tableOld = ctx.tOff;
  const tableNew = dtbNew + alignPage(ctx.dtbsz);
  const tab = img.slice(tableOld, tableOld + ctx.tsz);
  for (let i = 0; i < ctx.en; i++) {
    const q = i * ctx.es;
    if (i === ei) {
      writeU32(tab, q, frag.length);
    } else if (ents[i].off >= after) {
      writeU32(tab, q + 4, ents[i].off + delta);
    }
  }
  out.set(tab, tableNew);

  if (ctx.bsz) {
    const bootCfgOld = tableOld + alignPage(ctx.tsz);
    out.set(img.subarray(bootCfgOld, bootCfgOld + ctx.bsz), tableNew + alignPage(ctx.tsz));
  }

  if (ctx.hasAvbFooter) {
    out.set(img.subarray(img.length - PAGE), img.length - PAGE);
  }

  const end = tableNew + alignPage(ctx.tsz) + (ctx.bsz ? alignPage(ctx.bsz) : 0);
  if (end > img.length - (ctx.hasAvbFooter ? PAGE : 0)) {
    throw new Error("Ukuran image hasil melebihi kapasitas partisi vendor_boot.");
  }

  log(
    `Ukuran image tetap ${out.length.toLocaleString()} byte (footer AVB ${ctx.hasAvbFooter ? "dipertahankan" : "tidak ada"})`,
  );

  return { out, info, factor, hz, hasAvbFooter: ctx.hasAvbFooter };
}

export function isVendorBootHeader(buf: Uint8Array): boolean {
  return buf.length >= 8 && String.fromCharCode(...buf.subarray(0, 8)) === "VNDRBOOT";
}

export { KO_NAME };
