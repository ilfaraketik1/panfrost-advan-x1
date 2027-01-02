import { spawn } from "node:child_process";
import crypto from "node:crypto";
import fs from "node:fs";
import fsp from "node:fs/promises";
import os from "node:os";
import path from "node:path";

export type LogFn = (line: string) => void;

export const EROFS_COMPRESSORS = ["none", "lz4", "lz4hc", "lzma", "deflate", "zstd"] as const;
export type ErofsCompressor = (typeof EROFS_COMPRESSORS)[number];

export const LOADER_MODES = ["side_by_side", "panvk", "full_mesa"] as const;
export type LoaderMode = (typeof LOADER_MODES)[number];

const SPARSE_MAGIC = Buffer.from([0x3a, 0xff, 0x26, 0xed]);
const EROFS_MAGIC = Buffer.from([0xe2, 0xe1, 0xf5, 0xe0]);
const EROFS_MAGIC_OFFSET = 1024;
const EXT4_MAGIC = Buffer.from([0x53, 0xef]);
const EXT4_MAGIC_OFFSET = 1080;

const DEFAULT_SELINUX_CONTEXT = "u:object_r:same_process_hal_file:s0";
const MESA_RELEASE_BASE =
  "https://github.com/ilfaraketik1/mesa-advan-x1/releases/download/advan-x1-latest";

export const REPO_ROOT = path.resolve(process.cwd());

export class PatchError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "PatchError";
  }
}

export interface Manifest {
  name: string;
  version: string;
  source_module: string;
  source_repo?: string;
  release_tag?: string;
  selinux_context?: string;
  overlay_root: string;
  vendor_relative_files: string[];
  build_prop_path: string;
  system_prop_source: string;
  build_prop_merge_strategy: string;
  compatible: Record<string, unknown>;
}

export interface ImageInfo {
  isSparse: boolean;
  fs: "erofs" | "ext4" | "unknown";
  size: number;
}

export interface PackOptions {
  erofsCompression: ErofsCompressor;
  erofsLevel: number | null;
  legacyCompress: boolean;
  timestamp: number | null;
  loaderMode: LoaderMode;
  forceHwuiSkiagl: boolean;
}

export interface PatchResult {
  inputName: string;
  outputName: string;
  outputPath: string;
  inputFormat: "erofs" | "ext4";
  inputWasSparse: boolean;
  inputSize: number;
  outputSize: number;
  patchName: string;
  patchVersion: string;
  loaderMode: LoaderMode;
  overlaidCount: number;
  missingCount: number;
  propsMerged: number;
  seLinuxEntriesAdded: number;
}

export const HWUI_SKIAGL_PROPS: Array<[string, string]> = [
  ["ro.hwui.use_vulkan", "false"],
  ["debug.hwui.renderer", "skiagl"],
];

export function getLoaderModeProps(
  mode: LoaderMode,
  forceHwuiSkiagl: boolean = true,
): Array<[string, string]> {
  const props: Array<[string, string]> = [];
  if (mode === "panvk") {
    props.push(["ro.hardware.vulkan", "panvk"]);
    if (!forceHwuiSkiagl) {
      props.push(["ro.hwui.use_vulkan", "true"]);
    }
  } else if (mode === "full_mesa") {
    props.push(
      ["ro.hardware.egl", "mesa"],
      ["ro.hardware.vulkan", "panvk"],
      ["ro.opengles.version", "196610"],
    );
  }
  if (forceHwuiSkiagl) {
    props.push(...HWUI_SKIAGL_PROPS);
  }
  return props;
}

export const EROFS_COMPAT_FLAGS: Array<[number, string]> = [
  [0x0001, "SB_CHKSUM"],
  [0x0002, "MTIME"],
  [0x0004, "XATTR_FILTER"],
];

// Official Linux/erofs-utils on-disk feature_incompat bits (0x0002 is shared by COMPR_CFGS and BIG_PCLUSTER).
export const EROFS_INCOMPAT_ZERO_PADDING = 0x0001;
export const EROFS_INCOMPAT_COMPR_CFGS = 0x0002;
export const EROFS_INCOMPAT_CHUNKED_FILE = 0x0004;
export const EROFS_INCOMPAT_DEVICE_TABLE = 0x0008;
export const EROFS_INCOMPAT_ZTAILPACKING = 0x0010;
export const EROFS_INCOMPAT_FRAGMENTS = 0x0020;
export const EROFS_INCOMPAT_DEDUPE = 0x0040;
export const EROFS_INCOMPAT_XATTR_PREFIXES = 0x0080;
export const EROFS_INCOMPAT_48BIT = 0x0100;

export const EROFS_INCOMPAT_FLAGS: Array<[number, string]> = [
  [EROFS_INCOMPAT_ZERO_PADDING, "ZERO_PADDING"],
  [EROFS_INCOMPAT_COMPR_CFGS, "COMPR_CFGS/BIG_PCLUSTER"],
  [EROFS_INCOMPAT_CHUNKED_FILE, "CHUNKED_FILE"],
  [EROFS_INCOMPAT_DEVICE_TABLE, "DEVICE_TABLE"],
  [EROFS_INCOMPAT_ZTAILPACKING, "ZTAILPACKING"],
  [EROFS_INCOMPAT_FRAGMENTS, "FRAGMENTS"],
  [EROFS_INCOMPAT_DEDUPE, "DEDUPE"],
  [EROFS_INCOMPAT_XATTR_PREFIXES, "XATTR_PREFIXES"],
  [EROFS_INCOMPAT_48BIT, "48BIT"],
];

const EROFS_ALGS: Array<[number, string]> = [
  [0x0001, "lz4"],
  [0x0002, "lzma"],
  [0x0004, "deflate"],
  [0x0008, "zstd"],
];

export interface ErofsSuperblock {
  magic: number;
  checksum: number;
  featureCompat: number;
  featureCompatNames: string[];
  blkszbits: number;
  blockSize: number;
  sbExtslots: number;
  rootNid: number;
  inos: number;
  buildTime: number;
  blocks: number;
  uuid: string;
  volumeName: string;
  featureIncompat: number;
  featureIncompatNames: string[];
  lz4MaxDistance: number | null;
  availableComprAlgs: number;
  comprAlgNames: string[];
  maxPclusterBlks: number;
  clusterSize: number;
  hasCompression: boolean;
}

function decodeFlags(mask: number, table: Array<[number, string]>): string[] {
  const names: string[] = [];
  let known = 0;
  for (const [bit, name] of table) {
    known |= bit;
    if ((mask & bit) !== 0) names.push(name);
  }
  const unknown = mask & ~known;
  if (unknown !== 0) {
    names.push(`UNKNOWN(0x${unknown.toString(16)})`);
  }
  return names;
}

function formatUuidBytes(bytes: Buffer): string {
  const hex = bytes.toString("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20, 32)}`;
}

export async function readErofsSuperblock(imagePath: string): Promise<ErofsSuperblock | null> {
  const fh = await fsp.open(imagePath, "r");
  try {
    const sb = Buffer.alloc(128);
    const { bytesRead } = await fh.read(sb, 0, 128, EROFS_MAGIC_OFFSET);
    if (bytesRead < 86) return null;

    const magic = sb.readUInt32LE(0);
    if (magic !== 0xe0f5e1e2) return null;

    const checksum = sb.readUInt32LE(4);
    const featureCompat = sb.readUInt32LE(8);
    const blkszbits = sb.readUInt8(12);
    const blockSize = 1 << blkszbits;
    const sbExtslots = sb.readUInt8(13);
    const rootNid = sb.readUInt16LE(14);
    const inos = Number(sb.readBigUInt64LE(16));
    const buildTime = Number(sb.readBigUInt64LE(24));
    const blocks = sb.readUInt32LE(36);
    const uuid = formatUuidBytes(sb.subarray(48, 64));
    const volRaw = sb.subarray(64, 80);
    const nulIdx = volRaw.indexOf(0);
    const volumeName = (nulIdx === -1 ? volRaw : volRaw.subarray(0, nulIdx)).toString("utf-8");
    const featureIncompat = sb.readUInt32LE(80);
    const u1 = sb.readUInt16LE(84);

    let lz4MaxDistance: number | null = null;
    let availableComprAlgs = 0;
    let comprAlgNames: string[] = [];
    let maxPclusterBlks = 1;
    let hasCompression = false;

    if ((featureIncompat & EROFS_INCOMPAT_COMPR_CFGS) !== 0) {
      availableComprAlgs = u1;
      comprAlgNames = decodeFlags(u1, EROFS_ALGS);
      hasCompression = u1 !== 0;
      if ((u1 & 0x0001) !== 0) {
        const cfg = Buffer.alloc(16);
        const cfgRead = await fh.read(cfg, 0, 16, EROFS_MAGIC_OFFSET + 128 + sbExtslots * 16);
        if (cfgRead.bytesRead >= 6) {
          const cfgSize = cfg.readUInt16LE(0);
          if (cfgSize >= 4) {
            lz4MaxDistance = cfg.readUInt16LE(2);
            const pclusterBlks = cfg.readUInt16LE(4);
            if (pclusterBlks > 0) {
              maxPclusterBlks = pclusterBlks;
            }
          }
        }
      }
    } else {
      lz4MaxDistance = u1;
      hasCompression = u1 > 0;
      if (hasCompression) {
        comprAlgNames = ["lz4/lz4hc (legacy header)"];
      }
    }

    return {
      magic,
      checksum,
      featureCompat,
      featureCompatNames: decodeFlags(featureCompat, EROFS_COMPAT_FLAGS),
      blkszbits,
      blockSize,
      sbExtslots,
      rootNid,
      inos,
      buildTime,
      blocks,
      uuid,
      volumeName,
      featureIncompat,
      featureIncompatNames: decodeFlags(featureIncompat, EROFS_INCOMPAT_FLAGS),
      lz4MaxDistance,
      availableComprAlgs,
      comprAlgNames,
      maxPclusterBlks,
      clusterSize: maxPclusterBlks * blockSize,
      hasCompression,
    };
  } finally {
    await fh.close();
  }
}

export function formatErofsSuperblock(label: string, sb: ErofsSuperblock): string[] {
  const compatStr = sb.featureCompatNames.length > 0 ? sb.featureCompatNames.join(", ") : "none";
  const incompatStr =
    sb.featureIncompatNames.length > 0 ? sb.featureIncompatNames.join(", ") : "none";
  const compStr = sb.hasCompression ? sb.comprAlgNames.join(", ") : "none (uncompressed)";
  const distStr = sb.lz4MaxDistance !== null ? String(sb.lz4MaxDistance) : "n/a";
  return [
    `  [EROFS ${label}] block_size=${sb.blockSize} (blkszbits=${sb.blkszbits}), cluster_size=${sb.clusterSize} (${sb.maxPclusterBlks} blk)`,
    `    compressor=${compStr}, lz4_max_distance=${distStr}`,
    `    feature_compat=0x${sb.featureCompat.toString(16)} (${compatStr})`,
    `    feature_incompat=0x${sb.featureIncompat.toString(16)} (${incompatStr})`,
    `    uuid=${sb.uuid}, label=${sb.volumeName || "(empty)"}, build_time=${sb.buildTime}, blocks=${sb.blocks}`,
  ];
}

export function compareErofsSuperblocks(
  stock: ErofsSuperblock,
  repacked: ErofsSuperblock,
  log: LogFn,
): void {
  log("  [EROFS compare] stock vs repacked:");
  for (const line of formatErofsSuperblock("stock", stock)) log(line);
  for (const line of formatErofsSuperblock("repacked", repacked)) log(line);

  if (stock.blockSize !== repacked.blockSize) {
    log(
      `  WARNING: block_size mismatch (stock=${stock.blockSize}, repacked=${repacked.blockSize})`,
    );
  }
  if (repacked.clusterSize > repacked.blockSize) {
    log(
      `  WARNING: repacked uses BIG_PCLUSTER (cluster_size=${repacked.clusterSize} > block_size=${repacked.blockSize})`,
    );
  }

  const extraIncompat = repacked.featureIncompat & ~stock.featureIncompat;
  if (extraIncompat !== 0) {
    const names = decodeFlags(extraIncompat, EROFS_INCOMPAT_FLAGS).join(", ");
    log(
      `  WARNING: repacked has extra feature_incompat not in stock: 0x${extraIncompat.toString(16)} (${names})`,
    );
    if ((extraIncompat & EROFS_INCOMPAT_ZERO_PADDING) !== 0) {
      log(
        "  NOTE: mkfs.erofs 1.8.10 always sets ZERO_PADDING (0x1) and has no flag to disable it. If kernel 5.10 still reports z_erofs_lz4_decompress -3, use compression 'none'.",
      );
    }
  } else {
    log("  OK: no extra feature_incompat flags added beyond stock");
  }

  const missingIncompat = stock.featureIncompat & ~repacked.featureIncompat;
  if (missingIncompat !== 0) {
    const names = decodeFlags(missingIncompat, EROFS_INCOMPAT_FLAGS).join(", ");
    log(
      `  INFO: omitted stock feature_incompat flag(s): 0x${missingIncompat.toString(16)} (${names})`,
    );
  }

  const extraCompat = repacked.featureCompat & ~stock.featureCompat;
  if (extraCompat !== 0) {
    const names = decodeFlags(extraCompat, EROFS_COMPAT_FLAGS).join(", ");
    log(`  INFO: extra feature_compat flag(s): 0x${extraCompat.toString(16)} (${names})`);
  }

  if (repacked.hasCompression && (repacked.featureIncompat & EROFS_INCOMPAT_ZERO_PADDING) !== 0) {
    log(
      "  INFO: if kernel 5.10.276 still logs 'z_erofs_lz4_decompress: failed to decompress -3', retry repack with compression='none'.",
    );
  }
}

export async function logExtractFsOptions(unpackDir: string, log: LogFn): Promise<void> {
  const cfgDir = path.join(unpackDir, "config");
  if (!fs.existsSync(cfgDir)) return;
  for (const name of await fsp.readdir(cfgDir)) {
    if (!name.endsWith("_fs_options")) continue;
    const text = await fsp.readFile(path.join(cfgDir, name), "utf-8");
    const lines = text
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter((l) => l.length > 0);
    if (lines.length > 0) {
      log(`  [stock ${name}]`);
      for (const l of lines) log(`    ${l}`);
    }
  }
}

export function buildStockSafeErofsArgs(params: {
  stock: ErofsSuperblock | null;
  pack: Pick<PackOptions, "erofsCompression" | "erofsLevel" | "legacyCompress" | "timestamp">;
  fallbackUuid: string;
  fsConfig: string | null;
  fileContexts: string | null;
  outRaw: string;
  vendorRoot: string;
  log: LogFn;
}): string[] {
  const { stock, pack, fallbackUuid, fsConfig, fileContexts, outRaw, vendorRoot, log } = params;
  const blockSize =
    stock && stock.blockSize >= 512 && stock.blockSize <= 65536 ? stock.blockSize : 4096;

  let zArg = erofsCompressArg(pack);
  if (stock && !stock.hasCompression && zArg !== null) {
    log(
      `  stock EROFS is uncompressed (lz4_max_distance=0); overriding '${zArg}' -> 'none' to match stock`,
    );
    zArg = null;
  }

  const args: string[] = [];
  if (zArg !== null) {
    if (
      (pack.erofsCompression === "lzma" ||
        pack.erofsCompression === "deflate" ||
        pack.erofsCompression === "zstd") &&
      (!stock || (stock.featureIncompat & EROFS_INCOMPAT_COMPR_CFGS) === 0)
    ) {
      log(
        `  WARNING: '${pack.erofsCompression}' enables COMPR_CFGS (0x2) which is not in stock superblock`,
      );
    }
    args.push(`-z${zArg}`);
    args.push(`-b${blockSize}`, `-C${blockSize}`);
    if (stock && (stock.featureIncompat & EROFS_INCOMPAT_COMPR_CFGS) !== 0) {
      log(
        `  note: stock has COMPR_CFGS/BIG_PCLUSTER (0x2); forcing -C${blockSize} (no big pcluster)`,
      );
    }
    if (pack.legacyCompress) {
      args.push("-Elegacy-compress");
    }
  } else {
    args.push(`-b${blockSize}`);
  }

  const uuid =
    stock && stock.uuid && stock.uuid !== "00000000-0000-0000-0000-000000000000"
      ? stock.uuid
      : fallbackUuid;
  args.push("--mount-point=/vendor", `-U${uuid}`);

  if (stock && stock.volumeName && /^[\w.\- ]{1,15}$/.test(stock.volumeName)) {
    args.push(`-L${stock.volumeName}`);
  }

  if (pack.timestamp !== null) {
    args.push(`-T${Math.floor(pack.timestamp)}`);
  } else if (stock && (stock.featureCompat & 0x0002) !== 0 && stock.buildTime > 0) {
    args.push(`-T${stock.buildTime}`);
  }

  if (fsConfig && fs.existsSync(fsConfig)) {
    args.push(`--fs-config-file=${fsConfig}`);
  }
  if (fileContexts && fs.existsSync(fileContexts)) {
    args.push(`--file-contexts=${fileContexts}`);
  }
  args.push(outRaw, vendorRoot);
  return args;
}

export function erofsCompressArg(
  pack: Pick<PackOptions, "erofsCompression" | "erofsLevel">,
): string | null {
  if (pack.erofsCompression === "none") {
    return null;
  }
  if (pack.erofsCompression === "lz4" || pack.erofsLevel === null) {
    return pack.erofsCompression;
  }
  return `${pack.erofsCompression},${pack.erofsLevel}`;
}

export async function loadManifest(repoRoot: string = REPO_ROOT): Promise<Manifest> {
  const manifestPath = path.join(repoRoot, "payload", "payload_manifest.json");
  const raw = await fsp.readFile(manifestPath, "utf-8");
  return JSON.parse(raw) as Manifest;
}

export function getLinuxBinDir(repoRoot: string = REPO_ROOT): string {
  return path.join(repoRoot, "bin", "Linux", "x86_64");
}

export async function resolveBin(name: string, repoRoot: string = REPO_ROOT): Promise<string> {
  const candidate = path.join(getLinuxBinDir(repoRoot), name);
  if (!fs.existsSync(candidate)) {
    throw new PatchError(`Required tool not found: ${candidate}`);
  }
  try {
    await fsp.access(candidate, fs.constants.X_OK);
  } catch {
    await fsp.chmod(candidate, 0o755);
  }
  return candidate;
}

export function findDebugfs(): string | null {
  const searchPaths = [
    ...(process.env.PATH ? process.env.PATH.split(path.delimiter) : []),
    "/usr/sbin",
    "/sbin",
    "/usr/bin",
    "/bin",
  ];
  for (const dir of searchPaths) {
    const candidate = path.join(dir, "debugfs");
    try {
      fs.accessSync(candidate, fs.constants.X_OK);
      return candidate;
    } catch {
      // continue searching
    }
  }
  return null;
}

export function runCmd(cmd: string, args: string[], log: LogFn, cwd?: string): Promise<void> {
  log(`$ ${cmd} ${args.join(" ")}`);
  return new Promise((resolve, reject) => {
    const proc = spawn(cmd, args, {
      cwd,
      shell: false,
      stdio: ["ignore", "pipe", "pipe"],
    });

    const streamLines = (chunk: Buffer, prefix = "  ") => {
      const text = chunk.toString("utf-8");
      for (const line of text.split(/\r?\n/)) {
        if (line.length > 0) {
          log(`${prefix}${line}`);
        }
      }
    };

    proc.stdout.on("data", (d: Buffer) => streamLines(d));
    proc.stderr.on("data", (d: Buffer) => streamLines(d));

    proc.on("error", (err) => {
      reject(new PatchError(`Failed to run ${cmd}: ${err.message}`));
    });

    proc.on("close", (code) => {
      if (code !== 0) {
        reject(new PatchError(`Command ${path.basename(cmd)} exited with status ${code}`));
      } else {
        resolve();
      }
    });
  });
}

export async function detectImage(imagePath: string): Promise<ImageInfo> {
  let stat: fs.Stats;
  try {
    stat = await fsp.stat(imagePath);
  } catch {
    throw new PatchError(`Input image does not exist: ${imagePath}`);
  }
  if (stat.size < 4096) {
    throw new PatchError(`Input image is suspiciously small (${stat.size} bytes)`);
  }

  const head = Buffer.alloc(4096);
  const fh = await fsp.open(imagePath, "r");
  try {
    await fh.read(head, 0, 4096, 0);
  } finally {
    await fh.close();
  }

  const isSparse = head.subarray(0, 4).equals(SPARSE_MAGIC);
  let fsType: "erofs" | "ext4" | "unknown" = "unknown";
  if (!isSparse) {
    if (head.subarray(EROFS_MAGIC_OFFSET, EROFS_MAGIC_OFFSET + 4).equals(EROFS_MAGIC)) {
      fsType = "erofs";
    } else if (head.subarray(EXT4_MAGIC_OFFSET, EXT4_MAGIC_OFFSET + 2).equals(EXT4_MAGIC)) {
      fsType = "ext4";
    }
  }
  return { isSparse, fs: fsType, size: stat.size };
}

export function parseProp(text: string): Array<[string, string]> {
  const out: Array<[string, string]> = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const s = rawLine.trim();
    if (!s || s.startsWith("#")) continue;
    const eqIdx = s.indexOf("=");
    if (eqIdx === -1) continue;
    const key = s.slice(0, eqIdx).trim();
    const val = s.slice(eqIdx + 1).trim();
    if (key) out.push([key, val]);
  }
  return out;
}

export async function mergeBuildProp(
  buildPropPath: string,
  propsToSet: Array<[string, string]>,
  log: LogFn,
): Promise<void> {
  if (propsToSet.length === 0) {
    log("  no build.prop overrides requested (keeping stock loader props)");
    return;
  }

  let existing: string[] = [];
  if (fs.existsSync(buildPropPath)) {
    const raw = await fsp.readFile(buildPropPath, "utf-8");
    existing = raw.split(/\r?\n/);
    if (existing.length > 0 && existing[existing.length - 1] === "") {
      existing.pop();
    }
  }

  const seen = new Map<string, string>();
  for (const [k, v] of propsToSet) {
    seen.set(k, v);
  }
  const written = new Set<string>();
  const newLines: string[] = [];

  for (const line of existing) {
    const s = line.trim();
    if (!s || s.startsWith("#") || !s.includes("=")) {
      newLines.push(line);
      continue;
    }
    const k = s.slice(0, s.indexOf("=")).trim();
    if (seen.has(k)) {
      newLines.push(`${k}=${seen.get(k)}`);
      written.add(k);
    } else {
      newLines.push(line);
    }
  }

  const appended: string[] = [];
  for (const [k, v] of propsToSet) {
    if (!written.has(k)) {
      appended.push(`${k}=${v}`);
    }
  }

  if (appended.length > 0) {
    if (newLines.length > 0 && newLines[newLines.length - 1].trim() !== "") {
      newLines.push("");
    }
    newLines.push("# Advan X1 Mesa Panfrost/PanVK loader config");
    newLines.push(...appended);
  }

  await fsp.writeFile(buildPropPath, newLines.join("\n") + "\n", "utf-8");
  log(
    `  merged ${propsToSet.length} prop key(s); replaced ${written.size}, appended ${appended.length}`,
  );
}

async function overlayFiles(
  payloadRoot: string,
  destVendorDir: string,
  files: string[],
  log: LogFn,
): Promise<{ copied: string[]; missing: string[] }> {
  const copied: string[] = [];
  const missing: string[] = [];
  for (const rel of files) {
    const src = path.join(payloadRoot, rel);
    const dst = path.join(destVendorDir, rel);
    if (!fs.existsSync(src)) {
      log(`  WARNING: payload file missing, skipping: ${rel}`);
      missing.push(rel);
      continue;
    }
    await fsp.mkdir(path.dirname(dst), { recursive: true });
    await fsp.copyFile(src, dst);
    const stat = await fsp.stat(src);
    log(`  overlay: ${rel}  (${stat.size.toLocaleString()} bytes)`);
    copied.push(rel);
  }
  return { copied, missing };
}

export async function normalizeVendorLayout(
  unpackDir: string,
  sourceBasename: string,
  log: LogFn,
): Promise<{ vendorRoot: string; fsConfig: string | null; fileContexts: string | null }> {
  const srcRoot = path.join(unpackDir, sourceBasename);
  const canonicalRoot = path.join(unpackDir, "vendor");

  if (fs.existsSync(srcRoot) && srcRoot !== canonicalRoot) {
    if (fs.existsSync(canonicalRoot)) {
      await fsp.rm(canonicalRoot, { recursive: true, force: true });
    }
    await fsp.rename(srcRoot, canonicalRoot);
    log(`  normalized vendor root: ${sourceBasename} -> vendor`);
  }

  const configDir = path.join(unpackDir, "config");
  let fsConfig: string | null = null;
  let fileContexts: string | null = null;

  if (fs.existsSync(configDir)) {
    const entries = await fsp.readdir(configDir);
    for (const name of entries) {
      const full = path.join(configDir, name);
      if (name.endsWith("_fs_config")) {
        fsConfig = full;
      } else if (name.endsWith("_file_contexts")) {
        fileContexts = full;
      }
    }
  }

  if (fsConfig) {
    const text = await fsp.readFile(fsConfig, "utf-8");
    const oldPrefix = `${sourceBasename}/`;
    const oldDirEntry = `${sourceBasename} `;
    const rewritten = text.split(/\r?\n/).map((line) => {
      if (line.startsWith(oldPrefix)) {
        return "vendor/" + line.slice(oldPrefix.length);
      }
      if (line.startsWith(oldDirEntry)) {
        return "vendor " + line.slice(oldDirEntry.length);
      }
      return line;
    });
    const newPath = path.join(configDir, "vendor_fs_config");
    await fsp.writeFile(newPath, rewritten.join("\n") + "\n", "utf-8");
    if (newPath !== fsConfig) {
      await fsp.rm(fsConfig, { force: true });
    }
    fsConfig = newPath;
    log(`  normalized fs_config -> ${path.basename(fsConfig)}`);
  }

  if (fileContexts) {
    const newPath = path.join(configDir, "vendor_file_contexts");
    if (newPath !== fileContexts) {
      await fsp.copyFile(fileContexts, newPath);
      await fsp.rm(fileContexts, { force: true });
    }
    fileContexts = newPath;
  }

  return { vendorRoot: canonicalRoot, fsConfig, fileContexts };
}

export async function ensureFsConfigEntries(
  fsConfigPath: string,
  overlaidRelpaths: string[],
  log: LogFn,
  fileModeForRel: (rel: string) => string = () => "0644",
): Promise<void> {
  const text = fs.existsSync(fsConfigPath) ? await fsp.readFile(fsConfigPath, "utf-8") : "";
  const lines = text.split(/\r?\n/);
  const existingKeys = new Set<string>();
  const lineByKey = new Map<string, number>();
  const keptLines = lines.filter((ln) => {
    const t = ln.trim();
    return t.length > 0 && !t.startsWith("#");
  });
  keptLines.forEach((line, idx) => {
    const first = line.trim().split(" ", 1)[0].replace(/\/+$/, "");
    existingKeys.add(first);
    lineByKey.set(first, idx);
  });

  const needed: Array<{ key: string; isDir: boolean; mode: string }> = [];
  for (const rel of overlaidRelpaths) {
    const parts = rel.split("/");
    for (let i = 1; i < parts.length; i++) {
      needed.push({ key: "vendor/" + parts.slice(0, i).join("/"), isDir: true, mode: "0755" });
    }
    needed.push({ key: "vendor/" + rel, isDir: false, mode: fileModeForRel(rel) });
  }

  const seen = new Set<string>();
  const additions: string[] = [];
  let updated = 0;
  for (const item of needed) {
    if (seen.has(item.key)) continue;
    seen.add(item.key);
    if (existingKeys.has(item.key)) {
      if (!item.isDir && item.mode !== "0644") {
        const idx = lineByKey.get(item.key);
        const desired = `${item.key} 0 2000 ${item.mode}`;
        if (idx !== undefined && keptLines[idx].trim() !== desired) {
          keptLines[idx] = desired;
          updated++;
        }
      }
      continue;
    }
    additions.push(
      item.isDir
        ? `${item.key} 0 2000 0755`
        : item.mode === "0755"
          ? `${item.key} 0 2000 0755`
          : `${item.key} 0 0 ${item.mode}`,
    );
  }

  if (additions.length > 0 || updated > 0) {
    keptLines.push(...additions);
    await fsp.writeFile(fsConfigPath, keptLines.join("\n") + "\n", "utf-8");
    log(`  fs_config: added ${additions.length}, updated ${updated} executable mode(s)`);
  }
}

function escapeFileContextRegex(rawPath: string): string {
  return rawPath.replace(/[.+*?^${}()|[\]\\]/g, "\\$&");
}

export async function ensureFileContextsEntries(
  fileContextsPath: string,
  overlaidRelpaths: string[],
  selinuxContext: string,
  log: LogFn,
): Promise<number> {
  const text = fs.existsSync(fileContextsPath)
    ? await fsp.readFile(fileContextsPath, "utf-8")
    : "";
  const lines = text.split(/\r?\n/);
  const targetMap = new Map<string, string>();
  const unescapedToKey = new Map<string, string>();
  for (const rel of overlaidRelpaths) {
    const parts = rel.split("/");
    for (let i = 1; i < parts.length; i++) {
      const dirAbs = "/vendor/" + parts.slice(0, i).join("/");
      const escapedDir = escapeFileContextRegex(dirAbs);
      if (!targetMap.has(escapedDir)) {
        targetMap.set(escapedDir, "u:object_r:vendor_file:s0");
      }
      unescapedToKey.set(dirAbs, escapedDir);
    }

    const fileAbs = "/vendor/" + rel;
    const escapedFile = escapeFileContextRegex(fileAbs);
    targetMap.set(escapedFile, selinuxContext);
    unescapedToKey.set(fileAbs, escapedFile);
  }

  const kept: string[] = [];
  const satisfied = new Set<string>();
  let updated = 0;

  for (const rawLine of lines) {
    const s = rawLine.trim();
    if (!s) continue;
    if (s.startsWith("#")) {
      kept.push(s);
      continue;
    }
    const parts = s.split(/\s+/);
    const pattern = parts[0];
    const currentCtx = parts[parts.length - 1];
    const key = targetMap.has(pattern) ? pattern : unescapedToKey.get(pattern);
    if (key) {
      const desiredCtx = targetMap.get(key)!;
      if (currentCtx === desiredCtx) {
        kept.push(s);
      } else {
        kept.push(`${key} ${desiredCtx}`);
        updated++;
      }
      satisfied.add(key);
    } else {
      kept.push(s);
    }
  }

  const additions: string[] = [];
  for (const [key, desiredCtx] of targetMap.entries()) {
    if (!satisfied.has(key)) {
      additions.push(`${key} ${desiredCtx}`);
    }
  }

  if (additions.length > 0 || updated > 0) {
    kept.push(...additions);
    await fsp.writeFile(fileContextsPath, kept.join("\n") + "\n", "utf-8");
    log(
      `  updated SELinux file_contexts: +${additions.length} added, ${updated} relabeled (${selinuxContext})`,
    );
  }
  return additions.length + updated;
}

export async function getDirSize(dir: string): Promise<number> {
  let total = 0;
  const entries = await fsp.readdir(dir, { withFileTypes: true });
  for (const entry of entries) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      total += await getDirSize(full);
    } else if (entry.isFile()) {
      const st = await fsp.stat(full);
      total += st.size;
    }
  }
  return total;
}

export async function getPayloadStatus(repoRoot: string = REPO_ROOT) {
  const manifest = await loadManifest(repoRoot);
  const payloadRoot = path.join(repoRoot, manifest.overlay_root);
  const sysPropPath = path.join(repoRoot, manifest.system_prop_source);
  const metadataPath = path.join(repoRoot, "payload", "payload-metadata.json");
  const shaPath = path.join(repoRoot, "payload", "SHA256SUMS.txt");

  const files = await Promise.all(
    manifest.vendor_relative_files.map(async (rel) => {
      const full = path.join(payloadRoot, rel);
      try {
        const st = await fsp.stat(full);
        return { path: rel, present: true, size: st.size };
      } catch {
        return { path: rel, present: false, size: 0 };
      }
    }),
  );

  let props: Array<{ key: string; value: string }> = [];
  if (fs.existsSync(sysPropPath)) {
    const raw = await fsp.readFile(sysPropPath, "utf-8");
    props = parseProp(raw).map(([key, value]) => ({ key, value }));
  }

  let metadata: Record<string, unknown> | null = null;
  if (fs.existsSync(metadataPath)) {
    try {
      metadata = JSON.parse(await fsp.readFile(metadataPath, "utf-8")) as Record<string, unknown>;
    } catch {
      metadata = null;
    }
  }

  let sha256: string | null = null;
  if (fs.existsSync(shaPath)) {
    const rawSha = (await fsp.readFile(shaPath, "utf-8")).trim();
    const first = rawSha.split(/\s+/)[0];
    if (/^[a-f0-9]{64}$/i.test(first)) {
      sha256 = first;
    }
  }

  const binDir = getLinuxBinDir(repoRoot);
  const toolNames = ["extract.erofs", "mkfs.erofs", "simg2img", "img2simg", "mke2fs", "e2fsdroid"];
  const tools = toolNames.map((name) => ({
    name,
    present: fs.existsSync(path.join(binDir, name)),
  }));
  tools.push({ name: "debugfs", present: findDebugfs() !== null });

  return {
    manifest: {
      name: manifest.name,
      version: manifest.version,
      sourceModule: manifest.source_module,
      sourceRepo: manifest.source_repo ?? "https://github.com/ilfaraketik1/mesa-advan-x1",
      releaseTag: manifest.release_tag ?? "advan-x1-latest",
      selinuxContext: manifest.selinux_context ?? DEFAULT_SELINUX_CONTEXT,
      compatible: manifest.compatible,
    },
    metadata,
    sha256,
    files,
    presentCount: files.filter((f) => f.present).length,
    totalCount: files.length,
    props,
    tools,
  };
}

export async function syncAdvanX1Payload(repoRoot: string = REPO_ROOT) {
  const manifest = await loadManifest(repoRoot);
  const tmpDir = await fsp.mkdtemp(path.join(os.tmpdir(), "mesa_sync_"));
  try {
    const [zipRes, shaRes, metaRes] = await Promise.all([
      fetch(`${MESA_RELEASE_BASE}/mesa-advan-x1.zip`, { redirect: "follow" }),
      fetch(`${MESA_RELEASE_BASE}/SHA256SUMS.txt`, { redirect: "follow" }),
      fetch(`${MESA_RELEASE_BASE}/payload-metadata.json`, { redirect: "follow" }),
    ]);

    if (!zipRes.ok) {
      throw new PatchError(`Failed to download mesa-advan-x1.zip (HTTP ${zipRes.status})`);
    }
    if (!shaRes.ok) {
      throw new PatchError(`Failed to download SHA256SUMS.txt (HTTP ${shaRes.status})`);
    }

    const zipBuf = Buffer.from(await zipRes.arrayBuffer());
    const shaText = await shaRes.text();
    const expectedHash = shaText.trim().split(/\s+/)[0]?.toLowerCase() ?? "";
    if (!/^[a-f0-9]{64}$/.test(expectedHash)) {
      throw new PatchError("Invalid SHA256SUMS.txt format from release.");
    }

    const actualHash = crypto.createHash("sha256").update(zipBuf).digest("hex");
    if (actualHash !== expectedHash) {
      throw new PatchError(
        `SHA-256 mismatch! Expected ${expectedHash}, got ${actualHash}.`,
      );
    }

    const zipPath = path.join(tmpDir, "mesa-advan-x1.zip");
    const stageDir = path.join(tmpDir, "vendor");
    await fsp.writeFile(zipPath, zipBuf);
    await fsp.mkdir(stageDir, { recursive: true });

    await runCmd("unzip", ["-o", zipPath, "-d", stageDir], () => {});

    for (const rel of manifest.vendor_relative_files) {
      const normalized = path.normalize(rel);
      if (normalized.startsWith("..") || path.isAbsolute(normalized)) {
        throw new PatchError(`Invalid manifest path: ${rel}`);
      }
      const candidate = path.join(stageDir, normalized);
      if (!fs.existsSync(candidate)) {
        throw new PatchError(`Required library missing from release archive: ${rel}`);
      }
    }

    const payloadVendor = path.join(repoRoot, manifest.overlay_root);
    await fsp.rm(payloadVendor, { recursive: true, force: true });
    await fsp.cp(stageDir, payloadVendor, { recursive: true });
    await fsp.writeFile(path.join(repoRoot, "payload", "SHA256SUMS.txt"), shaText, "utf-8");

    if (metaRes.ok) {
      const metaText = await metaRes.text();
      JSON.parse(metaText); // validate JSON before saving
      await fsp.writeFile(
        path.join(repoRoot, "payload", "payload-metadata.json"),
        metaText,
        "utf-8",
      );
    }

    return await getPayloadStatus(repoRoot);
  } finally {
    await fsp.rm(tmpDir, { recursive: true, force: true });
  }
}

export async function patchImage(params: {
  inputPath: string;
  inputName: string;
  outputPath: string;
  outputName: string;
  pack: PackOptions;
  repoRoot?: string;
  log: LogFn;
  onProgress?: (percent: number, stage: string) => void;
}): Promise<PatchResult> {
  const repoRoot = params.repoRoot ?? REPO_ROOT;
  const { inputPath, inputName, outputPath, outputName, pack, log, onProgress } = params;

  const manifest = await loadManifest(repoRoot);
  const payloadRoot = path.join(repoRoot, manifest.overlay_root);
  const systemPropPath = path.join(repoRoot, manifest.system_prop_source);
  const selinuxContext = manifest.selinux_context ?? DEFAULT_SELINUX_CONTEXT;

  if (!fs.existsSync(payloadRoot)) {
    throw new PatchError(`Payload root missing: ${payloadRoot}`);
  }
  if (!fs.existsSync(systemPropPath)) {
    throw new PatchError(`system.prop source missing: ${systemPropPath}`);
  }

  const info = await detectImage(inputPath);
  log(`target: Advan X1 (MT6789H / Mali-G57 MC2 r0p1 0x9093)`);
  log(`payload: ${manifest.name} (${manifest.source_module})`);
  log(`loader mode: ${pack.loaderMode}`);
  log(`input: ${inputName}`);
  log(`  size: ${info.size.toLocaleString()} bytes`);
  log(`  sparse: ${info.isSparse}`);

  const workdir = await fsp.mkdtemp(path.join(os.tmpdir(), "advanx1_mesa_"));
  log(`workdir: ${workdir}`);

  try {
    let rawImage = inputPath;
    if (info.isSparse) {
      onProgress?.(10, "De-sparsing input image");
      rawImage = path.join(workdir, "vendor.raw.img");
      log("[1/6] de-sparsing input image (simg2img)");
      const simg2imgBin = await resolveBin("simg2img", repoRoot);
      await runCmd(simg2imgBin, [inputPath, rawImage], log);
      const rawInfo = await detectImage(rawImage);
      info.fs = rawInfo.fs;
    } else {
      onProgress?.(15, "Raw image detected");
      log("[1/6] image is already raw, skipping sparse conversion");
    }

    log(`  fs: ${info.fs}`);
    if (info.fs !== "erofs" && info.fs !== "ext4") {
      throw new PatchError(
        "Could not detect vendor filesystem type. Only EROFS and ext4 are supported.",
      );
    }

    const unpackDir = path.join(workdir, "vendor_unpacked");
    await fsp.mkdir(unpackDir, { recursive: true });

    onProgress?.(28, `Unpacking ${info.fs.toUpperCase()} image`);
    log(`[2/6] unpacking ${info.fs} image`);
    let stockErofs: ErofsSuperblock | null = null;
    if (info.fs === "erofs") {
      stockErofs = await readErofsSuperblock(rawImage);
      if (stockErofs) {
        for (const line of formatErofsSuperblock("stock", stockErofs)) log(line);
      }
      const extractBin = await resolveBin("extract.erofs", repoRoot);
      await runCmd(extractBin, ["-i", rawImage, "-x", "-f", "-s", "-o", unpackDir], log);
      await logExtractFsOptions(unpackDir, log);
    } else {
      const debugfsBin = findDebugfs();
      if (!debugfsBin) {
        throw new PatchError(
          "ext4 input requires debugfs (e2fsprogs) on PATH. Convert vendor.img to EROFS first.",
        );
      }
      await runCmd(debugfsBin, ["-R", `rdump / ${unpackDir}`, rawImage], log);
    }

    let sourceBasename = path.basename(rawImage, path.extname(rawImage));
    for (const trim of [".raw", ".patched"]) {
      if (sourceBasename.endsWith(trim)) {
        sourceBasename = sourceBasename.slice(0, -trim.length);
      }
    }

    let vendorRoot: string;
    let fsConfig: string | null = null;
    let fileContexts: string | null = null;

    if (
      fs.existsSync(path.join(unpackDir, sourceBasename)) &&
      (await fsp.stat(path.join(unpackDir, sourceBasename))).isDirectory()
    ) {
      const norm = await normalizeVendorLayout(unpackDir, sourceBasename, log);
      vendorRoot = norm.vendorRoot;
      fsConfig = norm.fsConfig;
      fileContexts = norm.fileContexts;
    } else if (
      fs.existsSync(path.join(unpackDir, "vendor")) &&
      (await fsp.stat(path.join(unpackDir, "vendor"))).isDirectory()
    ) {
      const norm = await normalizeVendorLayout(unpackDir, "vendor", log);
      vendorRoot = norm.vendorRoot;
      fsConfig = norm.fsConfig;
      fileContexts = norm.fileContexts;
    } else if (
      fs.existsSync(path.join(unpackDir, "lib64")) ||
      fs.existsSync(path.join(unpackDir, "lib"))
    ) {
      vendorRoot = unpackDir;
      const cfgDir = path.join(unpackDir, "config");
      if (fs.existsSync(cfgDir)) {
        for (const name of await fsp.readdir(cfgDir)) {
          if (name.endsWith("_fs_config") && !fsConfig) {
            fsConfig = path.join(cfgDir, name);
          } else if (name.endsWith("_file_contexts") && !fileContexts) {
            fileContexts = path.join(cfgDir, name);
          }
        }
      }
    } else {
      const entries = await fsp.readdir(unpackDir, { withFileTypes: true });
      const nonConfigDirs = entries.filter((e) => e.isDirectory() && e.name !== "config");
      if (nonConfigDirs.length === 1) {
        const norm = await normalizeVendorLayout(unpackDir, nonConfigDirs[0].name, log);
        vendorRoot = norm.vendorRoot;
        fsConfig = norm.fsConfig;
        fileContexts = norm.fileContexts;
      } else {
        throw new PatchError(
          `Could not locate vendor root in unpacked tree. Children: ${entries.map((e) => e.name).join(", ")}`,
        );
      }
    }

    log(`  vendor_root: ${path.basename(vendorRoot)}`);
    if (fsConfig) log(`  fs_config: ${path.basename(fsConfig)}`);
    if (fileContexts) log(`  file_contexts: ${path.basename(fileContexts)}`);

    onProgress?.(48, "Overlaying Mesa Panfrost & PanVK (arm64-v8a)");
    log("[3/6] overlaying Mesa Advan X1 arm64-v8a libraries");
    const { copied, missing } = await overlayFiles(
      payloadRoot,
      vendorRoot,
      manifest.vendor_relative_files,
      log,
    );
    if (fsConfig && copied.length > 0) {
      await ensureFsConfigEntries(fsConfig, copied, log);
    }
    let seLinuxEntriesAdded = 0;
    if (fileContexts && copied.length > 0) {
      seLinuxEntriesAdded = await ensureFileContextsEntries(
        fileContexts,
        copied,
        selinuxContext,
        log,
      );
    } else if (!fileContexts && copied.length > 0 && info.fs === "erofs") {
      log("  NOTE: no vendor_file_contexts found in unpacked image");
    }

    onProgress?.(60, "Updating vendor/build.prop");
    log(
      `[4/6] configuring vendor/build.prop (mode: ${pack.loaderMode}, forceHwuiSkiagl: ${pack.forceHwuiSkiagl})`,
    );
    const buildPropPath = path.join(vendorRoot, manifest.build_prop_path);
    const baseProps = parseProp(await fsp.readFile(systemPropPath, "utf-8"));
    const modeProps = getLoaderModeProps(pack.loaderMode, pack.forceHwuiSkiagl);
    const propMap = new Map<string, string>();
    for (const [k, v] of baseProps) propMap.set(k, v);
    for (const [k, v] of modeProps) propMap.set(k, v);
    const mergedProps = Array.from(propMap.entries());
    await mergeBuildProp(buildPropPath, mergedProps, log);
    if (pack.forceHwuiSkiagl) {
      log(
        "  note: ro.hwui.use_vulkan=false & debug.hwui.renderer=skiagl written to vendor/build.prop (jika system/product build.prop sudah mengunci ro.hwui.use_vulkan=true, resetprop via Magisk/KernelSU tetap diperlukan karena aturan ro.* first-write-wins).",
      );
    }

    const outRaw = path.join(workdir, "vendor.patched.raw.img");
    onProgress?.(72, `Repacking ${info.fs.toUpperCase()} image`);
    log(`[5/6] repacking ${info.fs} image`);
    const fsUuid = crypto.randomUUID();

    if (info.fs === "erofs") {
      const mkfsBin = await resolveBin("mkfs.erofs", repoRoot);
      const args = buildStockSafeErofsArgs({
        stock: stockErofs,
        pack,
        fallbackUuid: fsUuid,
        fsConfig,
        fileContexts,
        outRaw,
        vendorRoot,
        log,
      });
      await runCmd(mkfsBin, args, log);
      const repackedErofs = await readErofsSuperblock(outRaw);
      if (stockErofs && repackedErofs) {
        compareErofsSuperblocks(stockErofs, repackedErofs, log);
      } else if (repackedErofs) {
        for (const line of formatErofsSuperblock("repacked", repackedErofs)) log(line);
      }
    } else {
      const srcSize = await getDirSize(vendorRoot);
      const target = Math.max(Math.floor(srcSize * 1.1), 32 * 1024 * 1024);
      const blockSize = 4096;
      const blocks = Math.ceil(target / blockSize);
      const mke2fsBin = await resolveBin("mke2fs", repoRoot);
      const args = [
        "-t",
        "ext4",
        "-L",
        "vendor",
        "-b",
        String(blockSize),
        "-I",
        "256",
        "-M",
        "/vendor",
        "-O",
        "^has_journal",
        "-d",
        vendorRoot,
        "-U",
        fsUuid,
        outRaw,
        String(blocks),
      ];
      await runCmd(mke2fsBin, args, log);

      const e2fsdroidBin = await resolveBin("e2fsdroid", repoRoot);
      const dArgs = ["-e"];
      if (fileContexts && fs.existsSync(fileContexts)) {
        dArgs.push("-S", fileContexts);
      }
      if (fsConfig && fs.existsSync(fsConfig)) {
        dArgs.push("-C", fsConfig);
      }
      dArgs.push(outRaw);
      await runCmd(e2fsdroidBin, dArgs, log);
    }

    onProgress?.(92, "Finalizing output image");
    log(`[6/6] writing final image (${outputName})`);
    await fsp.mkdir(path.dirname(outputPath), { recursive: true });
    if (info.isSparse) {
      const img2simgBin = await resolveBin("img2simg", repoRoot);
      await runCmd(img2simgBin, [outRaw, outputPath], log);
    } else {
      await fsp.copyFile(outRaw, outputPath);
    }

    const outStat = await fsp.stat(outputPath);
    const result: PatchResult = {
      inputName,
      outputName,
      outputPath,
      inputFormat: info.fs,
      inputWasSparse: info.isSparse,
      inputSize: info.size,
      outputSize: outStat.size,
      patchName: manifest.name,
      patchVersion: manifest.version,
      loaderMode: pack.loaderMode,
      overlaidCount: copied.length,
      missingCount: missing.length,
      propsMerged: mergedProps.length,
      seLinuxEntriesAdded,
    };
    onProgress?.(100, "Done");
    log(
      `DONE: ${JSON.stringify({
        device: "Advan X1",
        input: inputName,
        output: outputName,
        input_format: result.inputFormat,
        input_was_sparse: result.inputWasSparse,
        input_size: result.inputSize,
        output_size: result.outputSize,
        loader_mode: result.loaderMode,
        overlaid_files: result.overlaidCount,
        missing_files: result.missingCount,
        selinux_entries_added: result.seLinuxEntriesAdded,
        props_merged: result.propsMerged,
      })}`,
    );
    return result;
  } finally {
    await fsp.rm(workdir, { recursive: true, force: true });
  }
}
