// Pure TypeScript MT6789 vendor_boot (v3/v4) + Android DT Table + FDT Binary Parser/Compiler + CPU Topology Engine

export interface FdtProperty {
  name: string;
  data: Uint8Array;
}

export interface FdtNode {
  name: string;
  fullPath: string;
  properties: FdtProperty[];
  children: FdtNode[];
}

export interface FdtReserveEntry {
  address: bigint;
  size: bigint;
}

export interface FdtHeader {
  magic: number;
  totalSize: number;
  offDtStruct: number;
  offDtStrings: number;
  offMemRsvmap: number;
  version: number;
  lastCompVersion: number;
  bootCpuidPhys: number;
  sizeDtStrings: number;
  sizeDtStruct: number;
}

export interface DtTableHeader {
  magic: number;
  totalSize: number;
  headerSize: number;
  dtEntrySize: number;
  dtEntryCount: number;
  dtEntriesOffset: number;
  pageSize: number;
  version: number;
}

export interface DtTableEntry {
  index: number;
  dtSize: number;
  dtOffset: number;
  id: number;
  rev: number;
  custom: number[];
  fdtBytes: Uint8Array;
  label: string;
}

export interface DtTableContainer {
  header: DtTableHeader;
  entries: DtTableEntry[];
  rawBytes: Uint8Array;
}

export interface VendorBootHeader {
  headerVersion: number;
  pageSize: number;
  kernelAddr: number;
  ramdiskAddr: number;
  vendorRamdiskSize: number;
  tagsAddr: number;
  headerSize: number;
  dtbSize: number;
  dtbAddr: bigint;
  vendorRamdiskTableSize: number;
  vendorRamdiskTableEntryNum: number;
  vendorRamdiskTableEntrySize: number;
  bootconfigSize: number;
}

export interface VendorBootImage {
  header: VendorBootHeader;
  hasAvbFooter: boolean;
  originalFileSize: number;
  originalBytes: Uint8Array;
  headerRawBytes: Uint8Array;
  ramdiskOffset: number;
  dtbOffset: number;
  ramdiskTableOffset: number;
  bootconfigOffset: number;
  payloadEndOffset: number;
  dtbBytes: Uint8Array;
  ramdiskSha256: string;
  isDtTable: boolean;
  dtTable: DtTableContainer | null;
}

export interface CpuCoreDetail {
  index: number;
  nodeName: string;
  regAddress: number;
  phandle: number | null;
  microarch: string;
  capacity: number | null;
  originalPerfDomainPhandle: number | null;
  originalPerfDomainIndex: number | null;
  originalSlotAddress: number | null;
}

export interface PerformanceControllerInfo {
  phandle: number;
  nodeName: string;
  fullPath: string;
  addressCells: number;
  sizeCells: number;
  existingSlots: Array<[number, number]>;
  stride: number;
  availableSlots: number[];
  maxDomainsAllowed: number;
  cpuhvfsFound: boolean;
}

export interface ClusterConfig {
  clusterIndex: number;
  cpuIndices: number[];
  selectedDomainSlot: number | null;
}

export interface CpuTopologyState {
  model: string;
  totalCores: number;
  hasCpuMap: boolean;
  cores: CpuCoreDetail[];
  clusters: ClusterConfig[];
  controllerInfo: PerformanceControllerInfo | null;
  assignedSlots: Record<number, number>;
  diagnostics: string[];
}

export interface TopologyPreviewResult {
  assignedSlots: Record<number, number>;
  duplicateSlots: number[];
  errors: string[];
  warnings: string[];
  summary: string;
}

const FDT_MAGIC = 0xd00dfeed;
const DT_TABLE_MAGIC = 0xd7b7ab1e;
const FDT_BEGIN_NODE = 1;
const FDT_END_NODE = 2;
const FDT_PROP = 3;
const FDT_NOP = 4;
const FDT_END = 9;
const FDT_HEADER_SIZE = 40;

const asciiDec = new TextDecoder("latin1");
const asciiEnc = new TextEncoder();

function roundUp(size: number, align: number): number {
  const rem = size % align;
  return rem === 0 ? size : size + (align - rem);
}

function readU32BE(bytes: Uint8Array, offset: number): number {
  return (
    (((bytes[offset] & 0xff) << 24) |
      ((bytes[offset + 1] & 0xff) << 16) |
      ((bytes[offset + 2] & 0xff) << 8) |
      (bytes[offset + 3] & 0xff)) >>>
    0
  );
}

function writeU32BE(bytes: Uint8Array, offset: number, val: number): void {
  const v = val >>> 0;
  bytes[offset] = (v >>> 24) & 0xff;
  bytes[offset + 1] = (v >>> 16) & 0xff;
  bytes[offset + 2] = (v >>> 8) & 0xff;
  bytes[offset + 3] = v & 0xff;
}

function readU32LE(bytes: Uint8Array, offset: number): number {
  return (
    ((bytes[offset] & 0xff) |
      ((bytes[offset + 1] & 0xff) << 8) |
      ((bytes[offset + 2] & 0xff) << 16) |
      ((bytes[offset + 3] & 0xff) << 24)) >>>
    0
  );
}

function writeU32LE(bytes: Uint8Array, offset: number, val: number): void {
  const v = val >>> 0;
  bytes[offset] = v & 0xff;
  bytes[offset + 1] = (v >>> 8) & 0xff;
  bytes[offset + 2] = (v >>> 16) & 0xff;
  bytes[offset + 3] = (v >>> 24) & 0xff;
}

function swap32(val: number): number {
  return (
    (((val & 0xff) << 24) |
      ((val & 0xff00) << 8) |
      ((val >>> 8) & 0xff00) |
      ((val >>> 24) & 0xff)) >>>
    0
  );
}

function readU64BE(bytes: Uint8Array, offset: number): bigint {
  const dv = new DataView(bytes.buffer, bytes.byteOffset + offset, 8);
  return dv.getBigUint64(0, false);
}

function readU64LE(bytes: Uint8Array, offset: number): bigint {
  const dv = new DataView(bytes.buffer, bytes.byteOffset + offset, 8);
  return dv.getBigUint64(0, true);
}

export async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const copy = bytes.slice().buffer as ArrayBuffer;
  const d = await crypto.subtle.digest("SHA-256", copy);
  return Array.from(new Uint8Array(d))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export function csramSlotFreqLabel(slotAddr: number): string {
  const hex = `0x${slotAddr.toString(16).toLowerCase()}`;
  if (hex.endsWith("bc10")) return `${hex} (500–2000 MHz)`;
  if (hex.endsWith("bd30")) return `${hex} (725–2200 MHz)`;
  if (hex.endsWith("be50")) return `${hex} (450–1540 MHz)`;
  return hex;
}

function findProp(node: FdtNode, name: string): FdtProperty | undefined {
  return node.properties.find((p) => p.name === name);
}

function findChild(node: FdtNode, name: string): FdtNode | undefined {
  return node.children.find((c) => c.name === name);
}

function propU32(prop?: FdtProperty): number | null {
  if (!prop || prop.data.byteLength < 4) return null;
  return readU32BE(prop.data, 0);
}

function propU32List(prop?: FdtProperty): number[] {
  if (!prop) return [];
  const out: number[] = [];
  for (let i = 0; i + 4 <= prop.data.byteLength; i += 4) {
    out.push(readU32BE(prop.data, i));
  }
  return out;
}

function propStringList(prop?: FdtProperty): string[] {
  if (!prop || prop.data.byteLength === 0) return [];
  const list: string[] = [];
  let start = 0;
  for (let i = 0; i < prop.data.byteLength; i++) {
    if (prop.data[i] === 0) {
      if (i > start) list.push(asciiDec.decode(prop.data.subarray(start, i)));
      start = i + 1;
    }
  }
  if (start < prop.data.byteLength) {
    list.push(asciiDec.decode(prop.data.subarray(start)));
  }
  return list;
}

function getPhandle(node: FdtNode): number | null {
  return propU32(findProp(node, "phandle") ?? findProp(node, "linux,phandle"));
}

function setOrAddProp(node: FdtNode, name: string, data: Uint8Array): void {
  const idx = node.properties.findIndex((p) => p.name === name);
  if (idx >= 0) node.properties[idx] = { name, data };
  else node.properties.push({ name, data });
}

function u32Bytes(val: number): Uint8Array {
  const b = new Uint8Array(4);
  writeU32BE(b, 0, val);
  return b;
}

function parseCells(u32s: number[], start: number, cells: number): number {
  if (cells === 1) return u32s[start] >>> 0;
  if (cells === 2) {
    const hi = BigInt(u32s[start] >>> 0);
    const lo = BigInt(u32s[start + 1] >>> 0);
    return Number((hi << 32n) | lo);
  }
  return u32s[start] >>> 0;
}

function writeCells(arr: number[], value: number, cells: number): void {
  if (cells === 1) {
    arr.push(value >>> 0);
  } else if (cells === 2) {
    const big = BigInt(value);
    arr.push(Number((big >> 32n) & 0xffffffffn) >>> 0);
    arr.push(Number(big & 0xffffffffn) >>> 0);
  } else {
    arr.push(value >>> 0);
  }
}

export async function parseVendorBoot(bytes: Uint8Array): Promise<VendorBootImage> {
  if (bytes.byteLength < 2112) {
    throw new Error("File terlalu kecil untuk header vendor_boot (min 2112 B).");
  }
  const magic = asciiDec.decode(bytes.subarray(0, 8));
  if (magic !== "VNDRBOOT") {
    throw new Error(`Magic bukan VNDRBOOT (ditemukan: "${magic}").`);
  }

  const headerVersion = readU32LE(bytes, 8);
  if (headerVersion !== 3 && headerVersion !== 4) {
    throw new Error(`Versi header vendor_boot tidak didukung: v${headerVersion} (harus v3/v4).`);
  }
  const pageSize = readU32LE(bytes, 12);
  if (pageSize < 4096 || (pageSize & (pageSize - 1)) !== 0) {
    throw new Error(`page_size tidak valid: ${pageSize}`);
  }
  const kernelAddr = readU32LE(bytes, 16);
  const ramdiskAddr = readU32LE(bytes, 20);
  const vendorRamdiskSize = readU32LE(bytes, 24);
  const tagsAddr = readU32LE(bytes, 2076);
  const headerSize = readU32LE(bytes, 2096);
  const dtbSize = readU32LE(bytes, 2100);
  const dtbAddr = readU64LE(bytes, 2104);

  let vendorRamdiskTableSize = 0;
  let vendorRamdiskTableEntryNum = 0;
  let vendorRamdiskTableEntrySize = 0;
  let bootconfigSize = 0;
  if (headerVersion >= 4) {
    vendorRamdiskTableSize = readU32LE(bytes, 2112);
    vendorRamdiskTableEntryNum = readU32LE(bytes, 2116);
    vendorRamdiskTableEntrySize = readU32LE(bytes, 2120);
    bootconfigSize = readU32LE(bytes, 2124);
  }

  const ramdiskOffset = roundUp(headerSize, pageSize);
  const dtbOffset = ramdiskOffset + roundUp(vendorRamdiskSize, pageSize);
  const ramdiskTableOffset = headerVersion >= 4 ? dtbOffset + roundUp(dtbSize, pageSize) : 0;
  const bootconfigOffset =
    headerVersion >= 4 ? ramdiskTableOffset + roundUp(vendorRamdiskTableSize, pageSize) : 0;
  const payloadEndOffset =
    headerVersion >= 4
      ? bootconfigOffset + roundUp(bootconfigSize, pageSize)
      : dtbOffset + roundUp(dtbSize, pageSize);

  if (payloadEndOffset > bytes.byteLength) {
    throw new Error(
      `Payload vendor_boot (${payloadEndOffset} B) melebihi ukuran file (${bytes.byteLength} B).`,
    );
  }

  let hasAvbFooter = false;
  if (bytes.byteLength >= 64) {
    const fStart = bytes.byteLength - 64;
    hasAvbFooter = asciiDec.decode(bytes.subarray(fStart, fStart + 4)) === "AVBf";
  }

  const headerRawBytes = bytes.slice(0, headerSize);
  const dtbBytes = bytes.slice(dtbOffset, Math.min(bytes.byteLength, dtbOffset + dtbSize));
  const ramdiskBytes = bytes.subarray(
    ramdiskOffset,
    Math.min(bytes.byteLength, ramdiskOffset + vendorRamdiskSize),
  );
  const ramdiskSha256 = await sha256Hex(ramdiskBytes);

  const isDtTable = dtbBytes.byteLength >= 32 && readU32BE(dtbBytes, 0) === DT_TABLE_MAGIC;
  const dtTable = isDtTable ? parseDtTable(dtbBytes) : null;

  return {
    header: {
      headerVersion,
      pageSize,
      kernelAddr,
      ramdiskAddr,
      vendorRamdiskSize,
      tagsAddr,
      headerSize,
      dtbSize,
      dtbAddr,
      vendorRamdiskTableSize,
      vendorRamdiskTableEntryNum,
      vendorRamdiskTableEntrySize,
      bootconfigSize,
    },
    hasAvbFooter,
    originalFileSize: bytes.byteLength,
    originalBytes: bytes,
    headerRawBytes,
    ramdiskOffset,
    dtbOffset,
    ramdiskTableOffset,
    bootconfigOffset,
    payloadEndOffset,
    dtbBytes,
    ramdiskSha256,
    isDtTable,
    dtTable,
  };
}

export function parseDtTable(bytes: Uint8Array): DtTableContainer {
  const magic = readU32BE(bytes, 0);
  if (magic !== DT_TABLE_MAGIC) {
    throw new Error(`Magic DT Table tidak valid: 0x${magic.toString(16)}.`);
  }
  let totalSize = readU32BE(bytes, 4);
  const headerSize = readU32BE(bytes, 8);
  const dtEntrySize = readU32BE(bytes, 12);
  const dtEntryCount = readU32BE(bytes, 16);
  let dtEntriesOffset = readU32BE(bytes, 20);
  const pageSize = readU32BE(bytes, 24);
  const version = readU32BE(bytes, 28);

  if (dtEntriesOffset > bytes.byteLength || totalSize > bytes.byteLength * 10) {
    const offLE = swap32(dtEntriesOffset);
    if (offLE >= headerSize && offLE <= bytes.byteLength) {
      totalSize = swap32(totalSize);
      dtEntriesOffset = offLE;
    }
  }

  const entries: DtTableEntry[] = [];
  for (let i = 0; i < dtEntryCount; i++) {
    const off = dtEntriesOffset + i * dtEntrySize;
    if (off + dtEntrySize > bytes.byteLength) break;
    let dtSize = readU32BE(bytes, off);
    let dtOffset = readU32BE(bytes, off + 4);
    const id = readU32BE(bytes, off + 8);
    const rev = readU32BE(bytes, off + 12);
    if (dtOffset >= bytes.byteLength || dtOffset + dtSize > bytes.byteLength + 4096) {
      const szLE = swap32(dtSize);
      const offLE = swap32(dtOffset);
      if (offLE < bytes.byteLength && offLE + szLE <= bytes.byteLength + 4096) {
        dtSize = szLE;
        dtOffset = offLE;
      }
    }
    const custom = [
      readU32BE(bytes, off + 16),
      readU32BE(bytes, off + 20),
      readU32BE(bytes, off + 24),
      readU32BE(bytes, off + 28),
    ];
    const fdtBytes = bytes.slice(dtOffset, Math.min(bytes.byteLength, dtOffset + dtSize));
    if (fdtBytes.byteLength < FDT_HEADER_SIZE || readU32BE(fdtBytes, 0) !== FDT_MAGIC) {
      continue;
    }
    let label = `Entry #${i} (id=0x${id.toString(16)}, ${fdtBytes.byteLength} B)`;
    try {
      const parsed = parseFdtBinary(fdtBytes);
      const model = propStringList(findProp(parsed.rootNode, "model"))[0];
      if (model) label = `#${i} · ${model} (${(fdtBytes.byteLength / 1024).toFixed(1)} KB)`;
    } catch {
      // keep fallback label
    }
    entries.push({ index: i, dtSize, dtOffset, id, rev, custom, fdtBytes, label });
  }

  return {
    header: {
      magic,
      totalSize,
      headerSize,
      dtEntrySize,
      dtEntryCount,
      dtEntriesOffset,
      pageSize,
      version,
    },
    entries,
    rawBytes: bytes,
  };
}

export function rebuildDtTable(
  container: DtTableContainer,
  updatedEntryIndex: number,
  newFdtBytes: Uint8Array,
): Uint8Array {
  const updated = container.entries.map((e) =>
    e.index === updatedEntryIndex ? { ...e, dtSize: newFdtBytes.byteLength, fdtBytes: newFdtBytes } : e,
  );
  const { headerSize, dtEntrySize, dtEntriesOffset, pageSize, version } = container.header;
  let cursor = roundUp(dtEntriesOffset + updated.length * dtEntrySize, 64);
  const finalEntries = updated.map((e) => {
    const off = roundUp(cursor, 64);
    cursor = off + e.fdtBytes.byteLength;
    return { ...e, dtOffset: off, dtSize: e.fdtBytes.byteLength };
  });

  const out = new Uint8Array(cursor);
  writeU32BE(out, 0, DT_TABLE_MAGIC);
  writeU32BE(out, 4, cursor);
  writeU32BE(out, 8, headerSize);
  writeU32BE(out, 12, dtEntrySize);
  writeU32BE(out, 16, finalEntries.length);
  writeU32BE(out, 20, dtEntriesOffset);
  writeU32BE(out, 24, pageSize);
  writeU32BE(out, 28, version);

  finalEntries.forEach((e, i) => {
    const off = dtEntriesOffset + i * dtEntrySize;
    writeU32BE(out, off, e.dtSize);
    writeU32BE(out, off + 4, e.dtOffset);
    writeU32BE(out, off + 8, e.id);
    writeU32BE(out, off + 12, e.rev);
    for (let c = 0; c < 4; c++) {
      writeU32BE(out, off + 16 + c * 4, e.custom[c] ?? 0);
    }
    out.set(e.fdtBytes, e.dtOffset);
  });

  return out;
}

export function repackVendorBoot(
  image: VendorBootImage,
  newDtbBytes: Uint8Array,
): Uint8Array {
  const p = image.header.pageSize;
  const h = image.header;
  const newHeader = image.headerRawBytes.slice();
  writeU32LE(newHeader, 2100, newDtbBytes.byteLength);

  const parts: Uint8Array[] = [];
  const pushPadded = (chunk: Uint8Array) => {
    parts.push(chunk);
    const rem = chunk.byteLength % p;
    if (rem !== 0) parts.push(new Uint8Array(p - rem));
  };

  pushPadded(newHeader);
  if (h.vendorRamdiskSize > 0) {
    pushPadded(
      image.originalBytes.subarray(image.ramdiskOffset, image.ramdiskOffset + h.vendorRamdiskSize),
    );
  }
  pushPadded(newDtbBytes);
  if (h.headerVersion >= 4) {
    if (h.vendorRamdiskTableSize > 0) {
      pushPadded(
        image.originalBytes.subarray(
          image.ramdiskTableOffset,
          image.ramdiskTableOffset + h.vendorRamdiskTableSize,
        ),
      );
    }
    if (h.bootconfigSize > 0) {
      pushPadded(
        image.originalBytes.subarray(
          image.bootconfigOffset,
          image.bootconfigOffset + h.bootconfigSize,
        ),
      );
    }
  }

  let contentSize = 0;
  for (const part of parts) contentSize += part.byteLength;
  const targetSize = Math.max(image.originalFileSize, contentSize);
  const out = new Uint8Array(targetSize);
  let cursor = 0;
  for (const part of parts) {
    out.set(part, cursor);
    cursor += part.byteLength;
  }
  return out;
}

export function parseFdtBinary(bytes: Uint8Array): {
  header: FdtHeader;
  reservations: FdtReserveEntry[];
  rootNode: FdtNode;
} {
  if (bytes.byteLength < FDT_HEADER_SIZE) {
    throw new Error("Ukuran FDT terlalu kecil (< 40 B).");
  }
  const magic = readU32BE(bytes, 0);
  if (magic !== FDT_MAGIC) {
    throw new Error(`Magic FDT tidak valid: 0x${magic.toString(16)} (harus 0xd00dfeed).`);
  }
  const header: FdtHeader = {
    magic,
    totalSize: readU32BE(bytes, 4),
    offDtStruct: readU32BE(bytes, 8),
    offDtStrings: readU32BE(bytes, 12),
    offMemRsvmap: readU32BE(bytes, 16),
    version: readU32BE(bytes, 20),
    lastCompVersion: readU32BE(bytes, 24),
    bootCpuidPhys: readU32BE(bytes, 28),
    sizeDtStrings: readU32BE(bytes, 32),
    sizeDtStruct: readU32BE(bytes, 36),
  };

  const reservations: FdtReserveEntry[] = [];
  let rOff = header.offMemRsvmap;
  while (rOff + 16 <= bytes.byteLength) {
    const addr = readU64BE(bytes, rOff);
    const size = readU64BE(bytes, rOff + 8);
    if (addr === 0n && size === 0n) break;
    reservations.push({ address: addr, size });
    rOff += 16;
  }

  const strEnd = Math.min(bytes.byteLength, header.offDtStrings + header.sizeDtStrings);
  const strings = bytes.subarray(header.offDtStrings, strEnd);
  const getStr = (off: number) => {
    if (off < 0 || off >= strings.byteLength) return `unknown_${off}`;
    let end = off;
    while (end < strings.byteLength && strings[end] !== 0) end++;
    return asciiDec.decode(strings.subarray(off, end));
  };

  let pos = header.offDtStruct;
  const stack: FdtNode[] = [];
  let rootNode: FdtNode | null = null;

  while (pos + 4 <= bytes.byteLength) {
    const token = readU32BE(bytes, pos);
    pos += 4;
    if (token === FDT_BEGIN_NODE) {
      let nullPos = pos;
      while (nullPos < bytes.byteLength && bytes[nullPos] !== 0) nullPos++;
      const rawName = nullPos === pos ? "/" : asciiDec.decode(bytes.subarray(pos, nullPos));
      const aligned = (nullPos - pos + 1 + 3) & ~3;
      pos += aligned;
      const parent = stack[stack.length - 1];
      const fullPath = !parent ? "/" : parent.fullPath === "/" ? `/${rawName}` : `${parent.fullPath}/${rawName}`;
      const node: FdtNode = { name: rawName, fullPath, properties: [], children: [] };
      if (!rootNode) rootNode = node;
      else parent?.children.push(node);
      stack.push(node);
    } else if (token === FDT_PROP) {
      const len = readU32BE(bytes, pos);
      const nameOff = readU32BE(bytes, pos + 4);
      pos += 8;
      const propName = getStr(nameOff);
      const data = len > 0 ? bytes.slice(pos, pos + len) : new Uint8Array(0);
      pos += (len + 3) & ~3;
      const cur = stack[stack.length - 1];
      if (cur) cur.properties.push({ name: propName, data });
    } else if (token === FDT_END_NODE) {
      stack.pop();
    } else if (token === FDT_NOP) {
      continue;
    } else if (token === FDT_END) {
      break;
    } else {
      break;
    }
  }

  return {
    header,
    reservations,
    rootNode: rootNode ?? { name: "/", fullPath: "/", properties: [], children: [] },
  };
}

export function compileFdtBinary(rootNode: FdtNode, reservations: FdtReserveEntry[] = []): Uint8Array {
  const stringOffsets = new Map<string, number>();
  const stringChunks: Uint8Array[] = [];
  let stringCursor = 0;

  const getStrOff = (name: string): number => {
    const existing = stringOffsets.get(name);
    if (existing !== undefined) return existing;
    const off = stringCursor;
    stringOffsets.set(name, off);
    const enc = asciiEnc.encode(name);
    stringChunks.push(enc, new Uint8Array([0]));
    stringCursor += enc.byteLength + 1;
    return off;
  };

  const structChunks: number[] = [];
  const pushU32 = (v: number) => {
    const u = v >>> 0;
    structChunks.push((u >>> 24) & 0xff, (u >>> 16) & 0xff, (u >>> 8) & 0xff, u & 0xff);
  };

  const writeNode = (node: FdtNode) => {
    pushU32(FDT_BEGIN_NODE);
    const nameBytes = node.name === "/" ? new Uint8Array(0) : asciiEnc.encode(node.name);
    for (let i = 0; i < nameBytes.byteLength; i++) structChunks.push(nameBytes[i]);
    structChunks.push(0);
    const nameLen = nameBytes.byteLength + 1;
    const pad = ((nameLen + 3) & ~3) - nameLen;
    for (let i = 0; i < pad; i++) structChunks.push(0);

    for (const p of node.properties) {
      pushU32(FDT_PROP);
      pushU32(p.data.byteLength);
      pushU32(getStrOff(p.name));
      for (let i = 0; i < p.data.byteLength; i++) structChunks.push(p.data[i]);
      const pPad = ((p.data.byteLength + 3) & ~3) - p.data.byteLength;
      for (let i = 0; i < pPad; i++) structChunks.push(0);
    }

    for (const child of node.children) writeNode(child);
    pushU32(FDT_END_NODE);
  };

  writeNode(rootNode);
  pushU32(FDT_END);

  const structBytes = new Uint8Array(structChunks);
  const stringsBytes = new Uint8Array(stringCursor);
  let sPos = 0;
  for (const ch of stringChunks) {
    stringsBytes.set(ch, sPos);
    sPos += ch.byteLength;
  }

  const rsvBytes = new Uint8Array((reservations.length + 1) * 16);
  const rsvView = new DataView(rsvBytes.buffer);
  reservations.forEach((r, i) => {
    rsvView.setBigUint64(i * 16, r.address, false);
    rsvView.setBigUint64(i * 16 + 8, r.size, false);
  });

  const offMemRsvmap = FDT_HEADER_SIZE;
  const offDtStruct = (offMemRsvmap + rsvBytes.byteLength + 7) & ~7;
  const offDtStrings = offDtStruct + structBytes.byteLength;
  const totalSize = offDtStrings + stringsBytes.byteLength;

  const out = new Uint8Array(totalSize);
  writeU32BE(out, 0, FDT_MAGIC);
  writeU32BE(out, 4, totalSize);
  writeU32BE(out, 8, offDtStruct);
  writeU32BE(out, 12, offDtStrings);
  writeU32BE(out, 16, offMemRsvmap);
  writeU32BE(out, 20, 17);
  writeU32BE(out, 24, 16);
  writeU32BE(out, 28, 0);
  writeU32BE(out, 32, stringsBytes.byteLength);
  writeU32BE(out, 36, structBytes.byteLength);

  out.set(rsvBytes, offMemRsvmap);
  out.set(structBytes, offDtStruct);
  out.set(stringsBytes, offDtStrings);
  return out;
}

function isPrintableStrings(data: Uint8Array): boolean {
  if (data.byteLength === 0 || data[data.byteLength - 1] !== 0) return false;
  let hasChar = false;
  for (let i = 0; i < data.byteLength; i++) {
    const b = data[i];
    if (b === 0) continue;
    if (b < 0x20 || b > 0x7e) return false;
    hasChar = true;
  }
  return hasChar;
}

export function formatFdtToDts(rootNode: FdtNode): string {
  const lines: string[] = ["/dts-v1/;", ""];
  const emit = (node: FdtNode, indent: string) => {
    lines.push(`${indent}${node.name === "/" ? "/" : node.name} {`);
    const next = indent + "    ";
    for (const prop of node.properties) {
      if (prop.data.byteLength === 0) {
        lines.push(`${next}${prop.name};`);
      } else if (isPrintableStrings(prop.data)) {
        const strs = propStringList(prop).map((s) => `"${s.replace(/\\/g, "\\\\").replace(/"/g, '\\"')}"`);
        lines.push(`${next}${prop.name} = ${strs.join(", ")};`);
      } else if (prop.data.byteLength % 4 === 0 && prop.data.byteLength <= 256) {
        const cells = propU32List(prop).map((v) => `0x${v.toString(16)}`);
        lines.push(`${next}${prop.name} = <${cells.join(" ")}>;`);
      } else {
        const hex = Array.from(prop.data)
          .slice(0, 64)
          .map((b) => b.toString(16).padStart(2, "0"))
          .join(" ");
        const suffix = prop.data.byteLength > 64 ? " ..." : "";
        lines.push(`${next}${prop.name} = [${hex}${suffix}];`);
      }
    }
    if (node.properties.length > 0 && node.children.length > 0) lines.push("");
    for (let i = 0; i < node.children.length; i++) {
      emit(node.children[i], next);
      if (i < node.children.length - 1) lines.push("");
    }
    lines.push(`${indent}};`);
  };
  emit(rootNode, "");
  return lines.join("\n");
}

function findCpusNode(root: FdtNode): FdtNode | null {
  if (root.name === "cpus" || root.name.startsWith("cpus@")) return root;
  for (const ch of root.children) {
    const f = findCpusNode(ch);
    if (f) return f;
  }
  return null;
}

function findNodeByPhandle(root: FdtNode, phandle: number): FdtNode | null {
  if (getPhandle(root) === phandle) return root;
  for (const ch of root.children) {
    const f = findNodeByPhandle(ch, phandle);
    if (f) return f;
  }
  return null;
}

function findParentNode(root: FdtNode, target: FdtNode): FdtNode | null {
  for (const ch of root.children) {
    if (ch === target) return root;
    const f = findParentNode(ch, target);
    if (f) return f;
  }
  return null;
}

function findNodeByPath(root: FdtNode, fullPath: string): FdtNode | null {
  if (root.fullPath === fullPath) return root;
  for (const ch of root.children) {
    const f = findNodeByPath(ch, fullPath);
    if (f) return f;
  }
  return null;
}

function findCpuhvfsNode(root: FdtNode): FdtNode | null {
  if (
    root.name.startsWith("cpuhvfs") ||
    propStringList(findProp(root, "compatible")).some((s) => s.includes("cpufreq-hybrid"))
  ) {
    return root;
  }
  for (const ch of root.children) {
    const f = findCpuhvfsNode(ch);
    if (f) return f;
  }
  return null;
}

function maxPhandle(root: FdtNode): number {
  let max = getPhandle(root) ?? 0;
  for (const ch of root.children) {
    const m = maxPhandle(ch);
    if (m > max) max = m;
  }
  return max;
}

function parseRegFromName(name: string): number {
  const idx = name.indexOf("@");
  if (idx < 0) return 0;
  return Number.parseInt(name.slice(idx + 1), 16) || 0;
}

export function extractCpuTopology(rootNode: FdtNode): CpuTopologyState {
  const diagnostics: string[] = [];
  const cpusNode = findCpusNode(rootNode);
  const model = propStringList(findProp(rootNode, "model"))[0] ?? "Unknown";
  if (!cpusNode) {
    return {
      model,
      totalCores: 0,
      hasCpuMap: false,
      cores: [],
      clusters: [],
      controllerInfo: null,
      assignedSlots: {},
      diagnostics: ["Node /cpus tidak ditemukan di Device Tree."],
    };
  }

  const cpuNodes = cpusNode.children
    .filter((c) => c.name.startsWith("cpu@") || (c.name.startsWith("cpu") && c.name !== "cpu-map"))
    .sort((a, b) => (propU32(findProp(a, "reg")) ?? parseRegFromName(a.name)) - (propU32(findProp(b, "reg")) ?? parseRegFromName(b.name)));

  const cores: CpuCoreDetail[] = cpuNodes.map((cpu, idx) => {
    const perfU32 = propU32List(findProp(cpu, "performance-domains"));
    return {
      index: idx,
      nodeName: cpu.name,
      regAddress: propU32(findProp(cpu, "reg")) ?? parseRegFromName(cpu.name),
      phandle: getPhandle(cpu),
      microarch: propStringList(findProp(cpu, "compatible")).join(", "),
      capacity: propU32(findProp(cpu, "capacity-dmips-mhz")),
      originalPerfDomainPhandle: perfU32.length >= 2 ? perfU32[0] : null,
      originalPerfDomainIndex: perfU32.length >= 2 ? perfU32[1] : null,
      originalSlotAddress: null,
    };
  });

  // Discover performance controller
  let controllerInfo: PerformanceControllerInfo | null = null;
  const firstPerfPhandle = cores.find((c) => c.originalPerfDomainPhandle !== null)?.originalPerfDomainPhandle ?? null;
  if (firstPerfPhandle !== null) {
    const ctrlNode = findNodeByPhandle(rootNode, firstPerfPhandle);
    if (ctrlNode) {
      const parent = findParentNode(rootNode, ctrlNode);
      const addrCells = propU32(parent ? findProp(parent, "#address-cells") : undefined) ?? 2;
      const sizeCells = propU32(parent ? findProp(parent, "#size-cells") : undefined) ?? 2;
      const u32s = propU32List(findProp(ctrlNode, "reg"));
      const width = addrCells + sizeCells;
      const existingSlots: Array<[number, number]> = [];
      for (let i = 0; i + width <= u32s.length; i += width) {
        existingSlots.push([
          parseCells(u32s, i, addrCells),
          parseCells(u32s, i + addrCells, sizeCells),
        ]);
      }
      if (existingSlots.length > 0) {
        const slotSize = existingSlots[0][1] || 0x120;
        const stride =
          existingSlots.length >= 2 ? Math.abs(existingSlots[1][0] - existingSlots[0][0]) : slotSize;
        const cpuhvfs = findCpuhvfsNode(rootNode);
        let availableSlots = existingSlots.map((s) => s[0]);
        let maxDomainsAllowed = existingSlots.length;
        if (cpuhvfs) {
          const cpParent = findParentNode(rootNode, cpuhvfs);
          const cAC = propU32(cpParent ? findProp(cpParent, "#address-cells") : undefined) ?? 2;
          const cSC = propU32(cpParent ? findProp(cpParent, "#size-cells") : undefined) ?? 2;
          const cU32 = propU32List(findProp(cpuhvfs, "reg"));
          const cW = cAC + cSC;
          const firstSlot = existingSlots[0][0];
          for (let i = 0; i + cW <= cU32.length; i += cW) {
            const base = parseCells(cU32, i, cAC);
            const size = parseCells(cU32, i + cAC, cSC);
            if (firstSlot >= base && firstSlot < base + size) {
              maxDomainsAllowed = Math.max(existingSlots.length, 3);
              const slots = [...availableSlots];
              let next = slots[slots.length - 1] + stride;
              while (slots.length < maxDomainsAllowed && next + slotSize <= base + size) {
                if (!slots.includes(next)) slots.push(next);
                next += stride;
              }
              availableSlots = slots;
              break;
            }
          }
        }
        controllerInfo = {
          phandle: firstPerfPhandle,
          nodeName: ctrlNode.name,
          fullPath: ctrlNode.fullPath,
          addressCells: addrCells,
          sizeCells: sizeCells,
          existingSlots,
          stride,
          availableSlots,
          maxDomainsAllowed,
          cpuhvfsFound: cpuhvfs !== null,
        };
        for (const core of cores) {
          if (core.originalPerfDomainIndex !== null && existingSlots[core.originalPerfDomainIndex]) {
            core.originalSlotAddress = existingSlots[core.originalPerfDomainIndex][0];
          }
        }
        diagnostics.push(
          `Controller ${ctrlNode.name} (phandle 0x${firstPerfPhandle.toString(16)}), ${availableSlots.length} slot CSRAM: ${availableSlots.map((s) => `0x${s.toString(16)}`).join(", ")}`,
        );
      }
    }
  }

  const cpuMap = findChild(cpusNode, "cpu-map");
  const clusters: ClusterConfig[] = [];
  if (cpuMap) {
    const clusterNodes = cpuMap.children.filter((c) => c.name.startsWith("cluster"));
    clusterNodes.forEach((cn, cIdx) => {
      const cpuIndices: number[] = [];
      for (const coreChild of cn.children.filter((c) => c.name.startsWith("core"))) {
        const refPhandle = propU32(findProp(coreChild, "cpu"));
        const match = refPhandle !== null ? cores.find((c) => c.phandle === refPhandle) : undefined;
        if (match) cpuIndices.push(match.index);
      }
      if (cpuIndices.length > 0) {
        clusters.push({ clusterIndex: cIdx, cpuIndices, selectedDomainSlot: null });
      }
    });
  }
  if (clusters.length === 0 && cores.length > 0) {
    clusters.push({ clusterIndex: 0, cpuIndices: cores.map((c) => c.index), selectedDomainSlot: null });
  }

  const preview = previewTopologyPlan(clusters, cores, controllerInfo);
  return {
    model,
    totalCores: cores.length,
    hasCpuMap: cpuMap !== undefined,
    cores,
    clusters,
    controllerInfo,
    assignedSlots: preview.assignedSlots,
    diagnostics: [...diagnostics, ...preview.warnings],
  };
}

export function previewTopologyPlan(
  clusters: ClusterConfig[],
  cores: CpuCoreDetail[],
  controllerInfo: PerformanceControllerInfo | null,
): TopologyPreviewResult {
  const errors: string[] = [];
  const warnings: string[] = [];
  const duplicateSlots: number[] = [];
  const assignedSlots: Record<number, number> = {};

  if (clusters.length === 0) errors.push("Harus memiliki minimal 1 cluster.");

  const assignedSet = new Set<number>();
  clusters.forEach((c, idx) => {
    if (c.cpuIndices.length === 0) errors.push(`Cluster ${idx} kosong.`);
    for (const cpu of c.cpuIndices) {
      if (cpu < 0 || cpu >= cores.length) errors.push(`CPU${cpu} di luar rentang.`);
      if (assignedSet.has(cpu)) errors.push(`CPU${cpu} terdaftar di lebih dari satu cluster.`);
      assignedSet.add(cpu);
    }
  });
  const missing = cores.filter((c) => !assignedSet.has(c.index)).map((c) => `CPU${c.index}`);
  if (missing.length > 0) errors.push(`Core belum masuk cluster: ${missing.join(", ")}`);

  if (controllerInfo) {
    const maxSlots = controllerInfo.availableSlots.length;
    const manual = clusters.map((c) => c.selectedDomainSlot).filter((s): s is number => s !== null);
    const uniqueManual = new Set(manual);
    const isSharedPolicy =
      clusters.length > maxSlots && manual.length === clusters.length && uniqueManual.size <= maxSlots;

    if (!isSharedPolicy) {
      const counts = new Map<number, number>();
      for (const s of manual) counts.set(s, (counts.get(s) ?? 0) + 1);
      for (const [s, cnt] of counts) {
        if (cnt > 1) duplicateSlots.push(s);
      }
      if (duplicateSlots.length > 0) {
        errors.push(`Slot CSRAM bentrok: ${duplicateSlots.map((s) => `0x${s.toString(16)}`).join(", ")}`);
      }
      if (clusters.length > maxSlots) {
        errors.push(`Jumlah cluster (${clusters.length}) melebihi slot CSRAM (${maxSlots}). Pilih slot manual untuk mode shared policy.`);
      }
    } else {
      warnings.push(`Shared Policy Mode: ${clusters.length} cluster berbagi ${uniqueManual.size} domain cpufreq.`);
    }

    if (errors.length === 0) {
      if (isSharedPolicy) {
        clusters.forEach((c) => {
          assignedSlots[c.clusterIndex] = c.selectedDomainSlot!;
        });
      } else {
        const pool = [...controllerInfo.availableSlots];
        const unassigned: ClusterConfig[] = [];
        for (const c of clusters) {
          if (c.selectedDomainSlot !== null && pool.includes(c.selectedDomainSlot)) {
            assignedSlots[c.clusterIndex] = c.selectedDomainSlot;
            pool.splice(pool.indexOf(c.selectedDomainSlot), 1);
          } else {
            unassigned.push(c);
          }
        }
        unassigned.sort((a, b) => {
          const maxA = Math.max(0, ...a.cpuIndices.map((i) => cores[i]?.capacity ?? 0));
          const maxB = Math.max(0, ...b.cpuIndices.map((i) => cores[i]?.capacity ?? 0));
          if (maxB !== maxA) return maxB - maxA;
          return Math.min(...a.cpuIndices) - Math.min(...b.cpuIndices);
        });
        for (const c of unassigned) {
          const topCore = [...c.cpuIndices]
            .map((i) => cores[i])
            .filter(Boolean)
            .sort((a, b) => ((b.capacity ?? 0) * 10000 + b.regAddress) - ((a.capacity ?? 0) * 10000 + a.regAddress))[0];
          const orig = topCore?.originalSlotAddress ?? null;
          if (orig !== null && pool.includes(orig)) {
            assignedSlots[c.clusterIndex] = orig;
            pool.splice(pool.indexOf(orig), 1);
          } else if (pool.length > 0) {
            assignedSlots[c.clusterIndex] = pool.shift()!;
          } else {
            assignedSlots[c.clusterIndex] = orig ?? controllerInfo.availableSlots[controllerInfo.availableSlots.length - 1];
          }
        }
      }
    }
  }

  for (const c of clusters) {
    const micros = new Set(c.cpuIndices.map((i) => cores[i]?.microarch).filter(Boolean));
    if (micros.size > 1) {
      warnings.push(`Cluster ${c.clusterIndex} mencampur mikroarsitektur (${Array.from(micros).join(" / ")}).`);
    }
    const slot = c.selectedDomainSlot ?? assignedSlots[c.clusterIndex];
    if (slot !== undefined && slot.toString(16).toLowerCase().endsWith("bd30")) {
      const hasA55 = c.cpuIndices.some((i) => {
        const core = cores[i];
        return core && (core.microarch.toLowerCase().includes("a55") || core.regAddress < 0x600);
      });
      if (hasA55) {
        warnings.push(`Cluster ${c.clusterIndex} berisi Cortex-A55 pada slot Big (0x11bd30, maks 2200 MHz).`);
      }
    }
  }

  const shape = clusters.map((c) => c.cpuIndices.length).join("+");
  const domainCount = new Set(Object.values(assignedSlots)).size;
  const summary = controllerInfo
    ? `Topology: ${clusters.length} cluster (${shape}) | ${domainCount} domain cpufreq`
    : `Topology: ${clusters.length} cluster (${shape}) | cpu-map only`;

  return { assignedSlots, duplicateSlots, errors, warnings, summary };
}

export function getPresetsForCores(totalCores: number): Array<{ label: string; sizes: number[]; presetName: string }> {
  if (totalCores === 8) {
    return [
      { label: "6+2 (Stock)", presetName: "6+2", sizes: [6, 2] },
      { label: "4+4 (Balanced)", presetName: "4+4", sizes: [4, 4] },
      { label: "4+2+2 (Tri-Cluster)", presetName: "4+2+2", sizes: [4, 2, 2] },
      { label: "3+3+2 (Tri Balanced)", presetName: "3+3+2", sizes: [3, 3, 2] },
      { label: "2+4+2 (Tri Efficiency)", presetName: "2+4+2", sizes: [2, 4, 2] },
      { label: "2+2+2+2 (Quad Shared)", presetName: "2+2+2+2", sizes: [2, 2, 2, 2] },
      { label: "4+2+1+1 (Quad Shared)", presetName: "4+2+1+1", sizes: [4, 2, 1, 1] },
      { label: "8 (Mono-Cluster Big)", presetName: "8", sizes: [8] },
      { label: "2+3+3 (Tri-Cluster)", presetName: "2+3+3", sizes: [2, 3, 3] },
      { label: "1+3+4 (Tri-Cluster)", presetName: "1+3+4", sizes: [1, 3, 4] },
      { label: "1+5+2 (Tri-Cluster)", presetName: "1+5+2", sizes: [1, 5, 2] },
      { label: "1+2+5 (Tri-Cluster)", presetName: "1+2+5", sizes: [1, 2, 5] },
      { label: "2+2+4 (Tri-Cluster)", presetName: "2+2+4", sizes: [2, 2, 4] },
      { label: "4+3+1 (Tri-Cluster)", presetName: "4+3+1", sizes: [4, 3, 1] },
    ];
  }
  if (totalCores === 6) {
    return [
      { label: "4+2", presetName: "4+2", sizes: [4, 2] },
      { label: "2+2+2", presetName: "2+2+2", sizes: [2, 2, 2] },
      { label: "3+3", presetName: "3+3", sizes: [3, 3] },
    ];
  }
  if (totalCores === 4) {
    return [
      { label: "2+2", presetName: "2+2", sizes: [2, 2] },
      { label: "4", presetName: "4", sizes: [4] },
      { label: "1+1+1+1", presetName: "1+1+1+1", sizes: [1, 1, 1, 1] },
    ];
  }
  return [{ label: `${totalCores}`, presetName: `${totalCores}`, sizes: [totalCores] }];
}

export function buildConfigsFromSizes(sizes: number[], totalCores: number): ClusterConfig[] {
  const key = sizes.join("+");
  if (totalCores === 8 && key === "8") {
    return [{ clusterIndex: 0, cpuIndices: [0, 1, 2, 3, 4, 5, 6, 7], selectedDomainSlot: 0x11bd30 }];
  }
  if (totalCores === 8 && key === "2+2+2+2") {
    return [
      { clusterIndex: 0, cpuIndices: [0, 1], selectedDomainSlot: 0x11bc10 },
      { clusterIndex: 1, cpuIndices: [2, 3], selectedDomainSlot: 0x11be50 },
      { clusterIndex: 2, cpuIndices: [4, 5], selectedDomainSlot: 0x11bd30 },
      { clusterIndex: 3, cpuIndices: [6, 7], selectedDomainSlot: 0x11bd30 },
    ];
  }
  if (totalCores === 8 && key === "4+2+1+1") {
    return [
      { clusterIndex: 0, cpuIndices: [0, 1, 2, 3], selectedDomainSlot: 0x11bc10 },
      { clusterIndex: 1, cpuIndices: [4, 5], selectedDomainSlot: 0x11be50 },
      { clusterIndex: 2, cpuIndices: [6], selectedDomainSlot: 0x11bd30 },
      { clusterIndex: 3, cpuIndices: [7], selectedDomainSlot: 0x11bd30 },
    ];
  }
  const out: ClusterConfig[] = [];
  let cursor = 0;
  sizes.forEach((sz, idx) => {
    const cpus: number[] = [];
    for (let i = 0; i < sz && cursor < totalCores; i++, cursor++) cpus.push(cursor);
    out.push({ clusterIndex: idx, cpuIndices: cpus, selectedDomainSlot: null });
  });
  return out;
}

export function autoTuneCapacities(
  cores: CpuCoreDetail[],
  clusters: ClusterConfig[],
  assignedSlots: Record<number, number>,
): Record<number, number> {
  const out: Record<number, number> = {};
  for (const core of cores) {
    const cl = clusters.find((c) => c.cpuIndices.includes(core.index));
    const slot = cl?.selectedDomainSlot ?? (cl ? assignedSlots[cl.clusterIndex] : undefined);
    const hex = slot !== undefined ? `0x${slot.toString(16).toLowerCase()}` : "";
    const isBig =
      core.microarch.toLowerCase().includes("a76") ||
      core.nodeName.includes("600") ||
      core.nodeName.includes("700") ||
      core.regAddress >= 0x600;
    const maxFreq = hex.endsWith("bd30")
      ? 2200
      : hex.endsWith("bc10")
        ? 2000
        : hex.endsWith("be50")
          ? 1540
          : isBig
            ? 2200
            : 2000;
    const dmips = isBig ? 7.37 : 3.36;
    const raw = ((maxFreq * dmips) / (2200 * 7.37)) * 1024;
    out[core.index] =
      !isBig && hex.endsWith("bc10")
        ? 383
        : Math.max(100, Math.min(1024, Math.round(raw)));
  }
  return out;
}

export function applyTopologyToFdtAst(
  rootNode: FdtNode,
  clusters: ClusterConfig[],
  controllerInfo: PerformanceControllerInfo | null,
  assignedSlots: Record<number, number>,
  customCapacities: Record<number, number>,
): void {
  const cpusNode = findCpusNode(rootNode);
  if (!cpusNode) throw new Error("Node /cpus tidak ditemukan.");

  let ph = maxPhandle(rootNode);
  const cpuNodes = cpusNode.children
    .filter((c) => c.name.startsWith("cpu@") || (c.name.startsWith("cpu") && c.name !== "cpu-map"))
    .sort(
      (a, b) =>
        (propU32(findProp(a, "reg")) ?? parseRegFromName(a.name)) -
        (propU32(findProp(b, "reg")) ?? parseRegFromName(b.name)),
    );

  for (const cpu of cpuNodes) {
    if (getPhandle(cpu) === null) {
      ph++;
      setOrAddProp(cpu, "phandle", u32Bytes(ph));
    }
  }

  let cpuMap = findChild(cpusNode, "cpu-map");
  if (!cpuMap) {
    cpuMap = { name: "cpu-map", fullPath: `${cpusNode.fullPath}/cpu-map`, properties: [], children: [] };
    cpusNode.children.push(cpuMap);
  } else {
    cpuMap.children = [];
  }

  for (const cl of clusters) {
    const clNode: FdtNode = {
      name: `cluster${cl.clusterIndex}`,
      fullPath: `${cpuMap.fullPath}/cluster${cl.clusterIndex}`,
      properties: [],
      children: [],
    };
    cl.cpuIndices.forEach((cpuIdx, coreIdx) => {
      const target = cpuNodes[cpuIdx];
      const targetPh = target ? getPhandle(target) ?? 0 : 0;
      clNode.children.push({
        name: `core${coreIdx}`,
        fullPath: `${clNode.fullPath}/core${coreIdx}`,
        properties: [{ name: "cpu", data: u32Bytes(targetPh) }],
        children: [],
      });
    });
    cpuMap.children.push(clNode);
  }

  if (controllerInfo) {
    const slotSize = controllerInfo.existingSlots[0]?.[1] ?? 0x120;
    const avail = controllerInfo.availableSlots;
    const slotToIdx = new Map<number, number>();
    avail.forEach((s, i) => slotToIdx.set(s, i));

    for (const cl of clusters) {
      const slot = assignedSlots[cl.clusterIndex];
      const domainIdx = slot !== undefined ? slotToIdx.get(slot) : undefined;
      if (domainIdx === undefined) continue;
      for (const cpuIdx of cl.cpuIndices) {
        const cpu = cpuNodes[cpuIdx];
        if (!cpu) continue;
        const buf = new Uint8Array(8);
        writeU32BE(buf, 0, controllerInfo.phandle);
        writeU32BE(buf, 4, domainIdx);
        setOrAddProp(cpu, "performance-domains", buf);
      }
    }

    const ctrlNode = findNodeByPath(rootNode, controllerInfo.fullPath);
    if (ctrlNode) {
      const regCells: number[] = [];
      for (const s of avail) {
        writeCells(regCells, s, controllerInfo.addressCells);
        writeCells(regCells, slotSize, controllerInfo.sizeCells);
      }
      const regBytes = new Uint8Array(regCells.length * 4);
      regCells.forEach((v, i) => writeU32BE(regBytes, i * 4, v));
      setOrAddProp(ctrlNode, "reg", regBytes);

      const nameParts = avail.map((_, i) => `performance-domain${i}\0`).join("");
      setOrAddProp(ctrlNode, "reg-names", asciiEnc.encode(nameParts));
    }
  }

  for (const [cpuIdxStr, capVal] of Object.entries(customCapacities)) {
    const cpu = cpuNodes[Number(cpuIdxStr)];
    if (!cpu) continue;
    setOrAddProp(cpu, "capacity-dmips-mhz", u32Bytes(capVal));
  }
}

export function alignDtsText(text: string): { text: string; changed: boolean } {
  const rawLines = text.replace(/\r\n/g, "\n").split("\n");
  let depth = 0;
  const out: string[] = [];
  for (const line of rawLines) {
    const trimmed = line.trim();
    if (!trimmed) {
      out.push("");
      continue;
    }
    const startsClose = trimmed.startsWith("}");
    if (startsClose) depth = Math.max(0, depth - 1);
    out.push("    ".repeat(depth) + trimmed);
    const opens = (trimmed.match(/\{/g) ?? []).length;
    const closes = (trimmed.match(/\}/g) ?? []).length;
    if (startsClose) depth = Math.max(0, depth + opens - (closes - 1));
    else depth = Math.max(0, depth + opens - closes);
  }
  const joined = out.join("\n");
  return { text: joined, changed: joined !== text };
}
