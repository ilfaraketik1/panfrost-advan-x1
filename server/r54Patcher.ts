import crypto from "node:crypto";
import fs from "node:fs";
import fsp from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {
  type ErofsCompressor,
  type ErofsSuperblock,
  type LogFn,
  PatchError,
  REPO_ROOT,
  buildStockSafeErofsArgs,
  compareErofsSuperblocks,
  detectImage,
  ensureFsConfigEntries,
  findDebugfs,
  formatErofsSuperblock,
  getDirSize,
  getLinuxBinDir,
  logExtractFsOptions,
  mergeBuildProp,
  normalizeVendorLayout,
  parseProp,
  readErofsSuperblock,
  resolveBin,
  runCmd,
} from "./patcher.ts";

export const R54_REPO_URL = "https://github.com/ilfaraketik1/advan-x1-payload-r54";
export const R54_RELEASE_TAG = "r54p1-latest";
export const R54_RELEASE_BASE = `${R54_REPO_URL}/releases/download/${R54_RELEASE_TAG}`;
export const R54_RAW_BASE =
  "https://raw.githubusercontent.com/ilfaraketik1/advan-x1-payload-r54/main";
export const R54_SELINUX_CONTEXT = "u:object_r:same_process_hal_file:s0";
export const R54_PAYLOAD_DIR_NAME = "payload_r54";
export const R54_ZIP_NAME = "advan-x1-payload-r54p1-packaged.zip";
export const R54_MANIFEST_NAME = "advan-x1-manifest-r54p1.txt";
export const R54_DELTA_MANIFEST_NAME = "advan-x1-manifest-r54p1-delta.txt";
export const R54_YUV_PROP_FILE = "system.prop";

const R54_ADDED_FILES = new Set([
  "lib64/android.hardware.graphics.common-V6-ndk.so",
  "lib64/libmtk_mali_user.so",
  "lib64/libr54shim.so",
  "lib64/vendor.mediatek.hardware.graphics-V1-ndk.so",
]);

const R54_MODIFIED_FILES = new Set([
  "lib64/egl/mt6789/libGLES_mali.so",
  "lib64/libgpud.so",
]);

export const R54_GPU_SPOOFS = ["default", "g720", "g925"] as const;
export type R54GpuSpoof = (typeof R54_GPU_SPOOFS)[number];

const MALI_DRIVER_REL = "lib64/egl/mt6789/libGLES_mali.so";
const MALI_DRIVER_EXPECTED_SIZE = 51382617;

interface BinaryPatchChunk {
  offset: number;
  oldHex: string;
  newHex: string;
}

const MALI_SPOOF_PATCHES: Record<
  Exclude<R54GpuSpoof, "default">,
  { label: string; sha256: string; chunks: BinaryPatchChunk[] }
> = {
  g720: {
    label: "Mali-G720 MC8",
    sha256: "29b82be9e8ce07abf19df68eda48fdca5bf897f6e78cffae8de9662eedff84e3",
    chunks: [
      { offset: 0x00000098, oldHex: "f449", newHex: "0e4a" },
      { offset: 0x000000a0, oldHex: "f449", newHex: "0e4a" },
      {
        offset: 0x008c4a00,
        oldHex: "00000000000000000000000000",
        newHex: "4d616c692d47373230204d4338",
      },
      { offset: 0x01ee56d8, oldHex: "2212", newHex: "e24e" },
      { offset: 0x01ee56db, oldHex: "b0", newHex: "f0" },
      { offset: 0x01ee56dd, oldHex: "7412", newHex: "0028" },
    ],
  },
  g925: {
    label: "Mali-G925-Immortalis MC12",
    sha256: "2d6c290f4b1dde1a30f44a31b88d91611c8a4840136914f4301c19518875c0c2",
    chunks: [
      { offset: 0x00000098, oldHex: "f449", newHex: "1b4a" },
      { offset: 0x000000a0, oldHex: "f449", newHex: "1b4a" },
      {
        offset: 0x008c4a00,
        oldHex: "0000000000000000000000000000000000000000000000000000",
        newHex: "4d616c692d473932352d496d6d6f7274616c6973204d43313220",
      },
      { offset: 0x01ee56d8, oldHex: "2212", newHex: "e24e" },
      { offset: 0x01ee56db, oldHex: "b0", newHex: "f0" },
      { offset: 0x01ee56dd, oldHex: "7412", newHex: "0028" },
    ],
  },
};

const STOCK_MALI_PROPS: Array<[string, string]> = [
  ["ro.hardware.egl", "meow"],
  ["ro.hardware.vulkan", "mali"],
  ["ro.hardware.gralloc", "common"],
];

export interface R54ManifestEntry {
  relPath: string;
  vendorPath: string;
  sha256: string;
  change: "added" | "modified" | "unchanged";
}

export interface R54FileStatus extends R54ManifestEntry {
  present: boolean;
  size: number;
}

export interface R54PackOptions {
  erofsCompression: ErofsCompressor;
  erofsLevel: number | null;
  legacyCompress: boolean;
  timestamp: number | null;
  applySelinuxRules: boolean;
  applyEglYuvProps: boolean;
  enforceStockMaliProps: boolean;
  verifyChecksums: boolean;
  gpuSpoof?: R54GpuSpoof;
}

export interface R54PatchResult {
  inputName: string;
  outputName: string;
  outputPath: string;
  inputFormat: "erofs" | "ext4";
  inputWasSparse: boolean;
  inputSize: number;
  outputSize: number;
  targetRevision: string;
  gpuSpoof: R54GpuSpoof;
  overlaidCount: number;
  missingCount: number;
  verifiedCount: number;
  seLinuxRulesAdded: number;
  propsMerged: number;
}

function getR54Root(repoRoot: string = REPO_ROOT): string {
  return path.join(repoRoot, R54_PAYLOAD_DIR_NAME);
}

export function parseR54Manifest(text: string): R54ManifestEntry[] {
  const entries: R54ManifestEntry[] = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith("#")) continue;
    const match = /^([a-f0-9]{64})\s+\*?(.+)$/i.exec(line);
    if (!match) continue;
    const sha256 = match[1].toLowerCase();
    const fullPath = match[2].trim();
    const vendorPath = fullPath.startsWith("/") ? fullPath : `/${fullPath}`;
    const relPath = path.posix.normalize(vendorPath.replace(/^\/vendor\/+/, ""));
    if (!relPath || relPath.startsWith("..") || path.isAbsolute(relPath)) {
      throw new PatchError(`Invalid manifest entry path: ${fullPath}`);
    }
    const change: R54ManifestEntry["change"] = R54_ADDED_FILES.has(relPath)
      ? "added"
      : R54_MODIFIED_FILES.has(relPath)
        ? "modified"
        : "unchanged";
    entries.push({ relPath, vendorPath, sha256, change });
  }
  return entries;
}

export function parseFileContextsAdd(text: string): string[] {
  const rules: string[] = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith("#")) continue;
    if (/\s+/.test(line)) {
      rules.push(line);
    }
  }
  return rules;
}

async function sha256File(filePath: string): Promise<string> {
  const buf = await fsp.readFile(filePath);
  return crypto.createHash("sha256").update(buf).digest("hex");
}

async function applyGpuSpoof(
  targetPath: string,
  spoof: R54GpuSpoof,
  log: LogFn,
): Promise<void> {
  if (spoof === "default") return;
  const spec = MALI_SPOOF_PATCHES[spoof];
  const st = await fsp.stat(targetPath);
  if (st.size !== MALI_DRIVER_EXPECTED_SIZE) {
    throw new PatchError(
      `Ukuran libGLES_mali.so tidak sesuai untuk spoof ${spec.label} (dapat ${st.size} byte, diharapkan ${MALI_DRIVER_EXPECTED_SIZE} byte).`,
    );
  }

  const fh = await fsp.open(targetPath, "r+");
  try {
    for (const chunk of spec.chunks) {
      const expectedOld = Buffer.from(chunk.oldHex, "hex");
      const actualOld = Buffer.alloc(expectedOld.length);
      await fh.read(actualOld, 0, expectedOld.length, chunk.offset);
      if (!actualOld.equals(expectedOld)) {
        throw new PatchError(
          `Signature libGLES_mali.so tidak cocok di offset 0x${chunk.offset.toString(16)} untuk spoof ${spec.label}. Pastikan memakai payload r54p1 bawaan.`,
        );
      }
    }
    for (const chunk of spec.chunks) {
      const newBytes = Buffer.from(chunk.newHex, "hex");
      await fh.write(newBytes, 0, newBytes.length, chunk.offset);
    }
  } finally {
    await fh.close();
  }

  const actualSha = await sha256File(targetPath);
  if (actualSha !== spec.sha256) {
    throw new PatchError(
      `Verifikasi SHA-256 pasca-spoof ${spec.label} gagal: diharapkan ${spec.sha256.slice(0, 12)}, got ${actualSha.slice(0, 12)}.`,
    );
  }
  log(`  spoof applied: ${spec.label} (SHA-256 ${actualSha.slice(0, 12)}... OK)`);
}

async function appendFileContextsRules(
  fileContextsPath: string,
  rules: string[],
  log: LogFn,
): Promise<number> {
  if (rules.length === 0) return 0;
  const text = fs.existsSync(fileContextsPath)
    ? await fsp.readFile(fileContextsPath, "utf-8")
    : "";
  const lines = text.split(/\r?\n/);
  const existingPatterns = new Set<string>();
  for (const line of lines) {
    const s = line.trim();
    if (!s || s.startsWith("#")) continue;
    const first = s.split(/\s+/, 1)[0];
    existingPatterns.add(first);
  }

  const additions: string[] = [];
  for (const rule of rules) {
    const normalized = rule.trim().replace(/\s+/g, " ");
    const pattern = normalized.split(" ", 1)[0];
    if (!existingPatterns.has(pattern)) {
      existingPatterns.add(pattern);
      additions.push(normalized);
    }
  }

  if (additions.length > 0) {
    const kept = lines.filter((ln) => ln.trim().length > 0);
    kept.push(...additions);
    await fsp.writeFile(fileContextsPath, kept.join("\n") + "\n", "utf-8");
    log(`  added ${additions.length} SELinux r54p1 rule(s) from file_contexts.add`);
  } else {
    log("  all SELinux r54p1 rules already present in vendor_file_contexts");
  }
  return additions.length;
}

function resolveActiveManifestPath(r54Root: string): string {
  const deltaPath = path.join(r54Root, R54_DELTA_MANIFEST_NAME);
  if (fs.existsSync(deltaPath)) return deltaPath;
  return path.join(r54Root, R54_MANIFEST_NAME);
}

export async function getR54PayloadStatus(repoRoot: string = REPO_ROOT) {
  const r54Root = getR54Root(repoRoot);
  const vendorDir = path.join(r54Root, "vendor");
  const manifestPath = resolveActiveManifestPath(r54Root);
  const metadataPath = path.join(r54Root, "payload-metadata.json");
  const shaPath = path.join(r54Root, "SHA256SUMS.txt");
  const fcAddPath = path.join(r54Root, "file_contexts.add");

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

  let manifestEntries: R54ManifestEntry[] = [];
  if (fs.existsSync(manifestPath)) {
    manifestEntries = parseR54Manifest(await fsp.readFile(manifestPath, "utf-8"));
  }

  const files: R54FileStatus[] = await Promise.all(
    manifestEntries.map(async (entry) => {
      const full = path.join(vendorDir, entry.relPath);
      try {
        const st = await fsp.stat(full);
        return { ...entry, present: true, size: st.size };
      } catch {
        return { ...entry, present: false, size: 0 };
      }
    }),
  );

  let fileContextsRules: string[] = [];
  if (fs.existsSync(fcAddPath)) {
    fileContextsRules = parseFileContextsAdd(await fsp.readFile(fcAddPath, "utf-8"));
  }

  const yuvPropPath = path.join(r54Root, R54_YUV_PROP_FILE);
  let yuvProps: Array<{ key: string; value: string }> = [];
  if (fs.existsSync(yuvPropPath)) {
    yuvProps = parseProp(await fsp.readFile(yuvPropPath, "utf-8")).map(([key, value]) => ({
      key,
      value,
    }));
  }

  const binDir = getLinuxBinDir(repoRoot);
  const toolNames = ["extract.erofs", "mkfs.erofs", "simg2img", "img2simg", "mke2fs", "e2fsdroid"];
  const tools = toolNames.map((name) => ({
    name,
    present: fs.existsSync(path.join(binDir, name)),
  }));
  tools.push({ name: "debugfs", present: findDebugfs() !== null });

  const isDelta = path.basename(manifestPath) === R54_DELTA_MANIFEST_NAME;
  const deltaInfo = (metadata?.delta_payload ?? null) as Record<string, unknown> | null;
  const excludedUnchangedCount =
    typeof deltaInfo?.excluded_unchanged_library_count === "number"
      ? deltaInfo.excluded_unchanged_library_count
      : 0;

  return {
    sourceRepo: R54_REPO_URL,
    releaseTag: R54_RELEASE_TAG,
    selinuxContext: R54_SELINUX_CONTEXT,
    packagingMode:
      typeof metadata?.packaging_mode === "string"
        ? metadata.packaging_mode
        : isDelta
          ? "delta-only (added & modified vs r38p1)"
          : "full",
    manifestFile: path.basename(manifestPath),
    excludedUnchangedCount,
    metadata,
    sha256,
    files,
    presentCount: files.filter((f) => f.present).length,
    totalCount: files.length,
    addedCount: files.filter((f) => f.change === "added").length,
    modifiedCount: files.filter((f) => f.change === "modified").length,
    fileContextsRules,
    yuvProps,
    yuvPropsCount: yuvProps.length,
    tools,
  };
}

export async function syncR54Payload(repoRoot: string = REPO_ROOT) {
  const tmpDir = await fsp.mkdtemp(path.join(os.tmpdir(), "r54_sync_"));
  try {
    const [
      zipRes,
      shaRes,
      manifestRes,
      deltaManifestRes,
      fcRawRes,
      fcReleaseRes,
      metaRawRes,
      metaReleaseRes,
      yuvRes,
    ] = await Promise.all([
      fetch(`${R54_RELEASE_BASE}/${R54_ZIP_NAME}`, { redirect: "follow" }),
      fetch(`${R54_RELEASE_BASE}/${R54_ZIP_NAME}.sha256`, { redirect: "follow" }),
      fetch(`${R54_RELEASE_BASE}/${R54_MANIFEST_NAME}`, { redirect: "follow" }),
      fetch(`${R54_RAW_BASE}/${R54_DELTA_MANIFEST_NAME}`, { redirect: "follow" }),
      fetch(`${R54_RAW_BASE}/payload/file_contexts.add`, { redirect: "follow" }),
      fetch(`${R54_RELEASE_BASE}/file_contexts.add`, { redirect: "follow" }),
      fetch(`${R54_RAW_BASE}/payload/payload-metadata.json`, { redirect: "follow" }),
      fetch(`${R54_RELEASE_BASE}/payload-metadata.json`, { redirect: "follow" }),
      fetch(`${R54_RAW_BASE}/payload/egl-yuv-buckets.prop`, { redirect: "follow" }),
    ]);

    if (!zipRes.ok) {
      throw new PatchError(`Failed to download ${R54_ZIP_NAME} (HTTP ${zipRes.status})`);
    }
    if (!shaRes.ok) {
      throw new PatchError(`Failed to download ${R54_ZIP_NAME}.sha256 (HTTP ${shaRes.status})`);
    }

    const zipBuf = Buffer.from(await zipRes.arrayBuffer());
    const shaText = await shaRes.text();
    const expectedHash = shaText.trim().split(/\s+/)[0]?.toLowerCase() ?? "";
    if (!/^[a-f0-9]{64}$/.test(expectedHash)) {
      throw new PatchError(`Invalid ${R54_ZIP_NAME}.sha256 format from release.`);
    }

    const actualHash = crypto.createHash("sha256").update(zipBuf).digest("hex");
    if (actualHash !== expectedHash) {
      throw new PatchError(
        `SHA-256 mismatch for ${R54_ZIP_NAME}! Expected ${expectedHash}, got ${actualHash}.`,
      );
    }

    const zipPath = path.join(tmpDir, R54_ZIP_NAME);
    const extractDir = path.join(tmpDir, "extracted");
    const stagedVendorDir = path.join(tmpDir, "vendor");
    await fsp.writeFile(zipPath, zipBuf);
    await fsp.mkdir(extractDir, { recursive: true });
    await fsp.mkdir(stagedVendorDir, { recursive: true });

    await runCmd("unzip", ["-o", zipPath, "-d", extractDir], () => {});

    // Prefer the manifest bundled inside the zip (matches delta-only or full packaging),
    // falling back to the raw delta manifest or release full manifest.
    const zipSumsPath = path.join(extractDir, "SHA256SUMS.txt");
    let deltaManifestText = "";
    if (fs.existsSync(zipSumsPath)) {
      deltaManifestText = await fsp.readFile(zipSumsPath, "utf-8");
    } else if (deltaManifestRes.ok) {
      deltaManifestText = await deltaManifestRes.text();
    } else if (manifestRes.ok) {
      deltaManifestText = await manifestRes.text();
    } else {
      throw new PatchError(
        `Could not locate SHA256SUMS.txt inside ${R54_ZIP_NAME} or fetch manifest.`,
      );
    }

    const entries = parseR54Manifest(deltaManifestText);
    if (entries.length === 0) {
      throw new PatchError(`Parsed 0 entries from r54p1 delta manifest.`);
    }

    // Release zip places libraries under system/vendor/lib64/...
    const candidateRoots = [
      path.join(extractDir, "system", "vendor"),
      path.join(extractDir, "vendor"),
      extractDir,
    ];
    let sourceVendorRoot: string | null = null;
    for (const root of candidateRoots) {
      if (fs.existsSync(path.join(root, entries[0].relPath))) {
        sourceVendorRoot = root;
        break;
      }
    }
    if (!sourceVendorRoot) {
      throw new PatchError(
        `Could not locate vendor root inside ${R54_ZIP_NAME} (missing ${entries[0].relPath}).`,
      );
    }

    for (const entry of entries) {
      const normalized = path.posix.normalize(entry.relPath);
      const src = path.join(sourceVendorRoot, normalized);
      const resolvedSrc = path.resolve(src);
      if (!resolvedSrc.startsWith(path.resolve(sourceVendorRoot) + path.sep)) {
        throw new PatchError(`Unsafe path in manifest: ${entry.relPath}`);
      }
      if (!fs.existsSync(resolvedSrc)) {
        throw new PatchError(`Required r54p1 library missing from archive: ${entry.relPath}`);
      }
      const actualFileHash = await sha256File(resolvedSrc);
      if (actualFileHash !== entry.sha256) {
        throw new PatchError(
          `SHA-256 mismatch for ${entry.relPath}! Expected ${entry.sha256}, got ${actualFileHash}.`,
        );
      }
      const dst = path.join(stagedVendorDir, normalized);
      await fsp.mkdir(path.dirname(dst), { recursive: true });
      await fsp.copyFile(resolvedSrc, dst);
    }

    const r54Root = getR54Root(repoRoot);
    const targetVendor = path.join(r54Root, "vendor");
    await fsp.mkdir(r54Root, { recursive: true });
    await fsp.rm(targetVendor, { recursive: true, force: true });
    await fsp.cp(stagedVendorDir, targetVendor, { recursive: true });

    await fsp.writeFile(path.join(r54Root, R54_DELTA_MANIFEST_NAME), deltaManifestText, "utf-8");
    if (manifestRes.ok) {
      await fsp.writeFile(path.join(r54Root, R54_MANIFEST_NAME), await manifestRes.text(), "utf-8");
    }
    await fsp.writeFile(path.join(r54Root, "SHA256SUMS.txt"), shaText, "utf-8");

    // Prefer main branch payload/file_contexts.add (latest SELinux rules), falling back
    // to the release asset or the copy bundled inside the zip archive.
    if (fcRawRes.ok) {
      await fsp.writeFile(path.join(r54Root, "file_contexts.add"), await fcRawRes.text(), "utf-8");
    } else if (fcReleaseRes.ok) {
      await fsp.writeFile(
        path.join(r54Root, "file_contexts.add"),
        await fcReleaseRes.text(),
        "utf-8",
      );
    } else if (fs.existsSync(path.join(extractDir, "file_contexts.add"))) {
      await fsp.copyFile(
        path.join(extractDir, "file_contexts.add"),
        path.join(r54Root, "file_contexts.add"),
      );
    }

    const metaRes = metaRawRes.ok ? metaRawRes : metaReleaseRes;
    if (metaRes.ok) {
      const metaText = await metaRes.text();
      JSON.parse(metaText);
      await fsp.writeFile(path.join(r54Root, "payload-metadata.json"), metaText, "utf-8");
    }

    for (const helper of ["module.prop", "customize.sh", "post-fs-data.sh"]) {
      const helperSrc = path.join(extractDir, helper);
      if (fs.existsSync(helperSrc)) {
        await fsp.copyFile(helperSrc, path.join(r54Root, helper));
      }
    }

    const systemPropSrc = path.join(extractDir, R54_YUV_PROP_FILE);
    if (fs.existsSync(systemPropSrc)) {
      await fsp.copyFile(systemPropSrc, path.join(r54Root, R54_YUV_PROP_FILE));
    } else if (yuvRes.ok) {
      await fsp.writeFile(path.join(r54Root, R54_YUV_PROP_FILE), await yuvRes.text(), "utf-8");
    }

    return await getR54PayloadStatus(repoRoot);
  } finally {
    await fsp.rm(tmpDir, { recursive: true, force: true });
  }
}

export async function patchR54Image(params: {
  inputPath: string;
  inputName: string;
  outputPath: string;
  outputName: string;
  pack: R54PackOptions;
  repoRoot?: string;
  log: LogFn;
  onProgress?: (percent: number, stage: string) => void;
}): Promise<R54PatchResult> {
  const repoRoot = params.repoRoot ?? REPO_ROOT;
  const { inputPath, inputName, outputPath, outputName, pack, log, onProgress } = params;

  const r54Root = getR54Root(repoRoot);
  const payloadVendor = path.join(r54Root, "vendor");
  const manifestPath = resolveActiveManifestPath(r54Root);
  const fcAddPath = path.join(r54Root, "file_contexts.add");

  if (!fs.existsSync(manifestPath) || !fs.existsSync(payloadVendor)) {
    throw new PatchError(
      "Payload r54p1 belum tersedia. Klik 'Sync dari GitHub' di panel payload terlebih dahulu.",
    );
  }

  const entries = parseR54Manifest(await fsp.readFile(manifestPath, "utf-8"));
  if (entries.length === 0) {
    throw new PatchError("Manifest r54p1 kosong.");
  }

  const info = await detectImage(inputPath);
  log("target: Advan X1 (MT6789 / Mali-G57 MC2 r0p1 0x9093)");
  log(`payload: Mali-G57 r54p1 (${R54_REPO_URL} @ ${R54_RELEASE_TAG})`);
  const gpuSpoof: R54GpuSpoof = pack.gpuSpoof ?? "default";
  log(`manifest entries: ${entries.length} library arm64-v8a`);
  log(
    `options: applySelinuxRules=${pack.applySelinuxRules}, applyEglYuvProps=${pack.applyEglYuvProps}, enforceStockMaliProps=${pack.enforceStockMaliProps}, verifyChecksums=${pack.verifyChecksums}, gpuSpoof=${gpuSpoof}`,
  );
  log(`input: ${inputName}`);
  log(`  size: ${info.size.toLocaleString()} bytes`);
  log(`  sparse: ${info.isSparse}`);

  const workdir = await fsp.mkdtemp(path.join(os.tmpdir(), "advanx1_r54_"));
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
      onProgress?.(14, "Raw image detected");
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

    onProgress?.(26, `Unpacking ${info.fs.toUpperCase()} image`);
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
      const entriesDir = await fsp.readdir(unpackDir, { withFileTypes: true });
      const nonConfigDirs = entriesDir.filter((e) => e.isDirectory() && e.name !== "config");
      if (nonConfigDirs.length === 1) {
        const norm = await normalizeVendorLayout(unpackDir, nonConfigDirs[0].name, log);
        vendorRoot = norm.vendorRoot;
        fsConfig = norm.fsConfig;
        fileContexts = norm.fileContexts;
      } else {
        throw new PatchError(
          `Could not locate vendor root in unpacked tree. Children: ${entriesDir.map((e) => e.name).join(", ")}`,
        );
      }
    }

    log(`  vendor_root: ${path.basename(vendorRoot)}`);
    if (fsConfig) log(`  fs_config: ${path.basename(fsConfig)}`);
    if (fileContexts) log(`  file_contexts: ${path.basename(fileContexts)}`);

    onProgress?.(46, `Overlaying Mali r54p1 libraries (${entries.length} lib64)`);
    log("[3/6] overlaying Mali-G57 r54p1 arm64-v8a libraries");

    const copied: string[] = [];
    const missing: string[] = [];
    let verifiedCount = 0;

    for (const entry of entries) {
      const src = path.join(payloadVendor, entry.relPath);
      const dst = path.join(vendorRoot, entry.relPath);
      if (!fs.existsSync(src)) {
        throw new PatchError(
          `Library payload r54p1 tidak ditemukan: ${entry.relPath}. Klik 'Sync dari GitHub' terlebih dahulu.`,
        );
      }
      if (pack.verifyChecksums) {
        const actual = await sha256File(src);
        if (actual !== entry.sha256) {
          throw new PatchError(
            `Checksum mismatch on ${entry.relPath}: expected ${entry.sha256.slice(0, 12)}, got ${actual.slice(0, 12)}`,
          );
        }
        verifiedCount++;
      }
      await fsp.mkdir(path.dirname(dst), { recursive: true });
      await fsp.copyFile(src, dst);
      const st = await fsp.stat(src);
      const tag = entry.change === "added" ? " [NEW]" : entry.change === "modified" ? " [MOD]" : "";
      log(`  overlay${tag}: ${entry.relPath} (${st.size.toLocaleString()} bytes)`);
      if (entry.relPath === MALI_DRIVER_REL && gpuSpoof !== "default") {
        await applyGpuSpoof(dst, gpuSpoof, log);
      }
      copied.push(entry.relPath);
    }

    if (fsConfig && copied.length > 0) {
      await ensureFsConfigEntries(fsConfig, copied, log);
    }

    onProgress?.(60, "Updating SELinux & vendor/build.prop");
    log("[4/6] updating SELinux file_contexts & vendor/build.prop");
    let seLinuxRulesAdded = 0;
    if (pack.applySelinuxRules) {
      if (fileContexts && fs.existsSync(fcAddPath)) {
        const rules = parseFileContextsAdd(await fsp.readFile(fcAddPath, "utf-8"));
        seLinuxRulesAdded = await appendFileContextsRules(fileContexts, rules, log);
      } else if (!fileContexts) {
        log("  NOTE: no vendor_file_contexts found in unpacked image");
      } else {
        log("  NOTE: file_contexts.add not found in payload_r54/");
      }
    } else {
      log(
        "  skipping file_contexts.add (disabled by option; pastikan seluruh .so berlabel same_process_hal_file agar tidak unlabeled:s0)",
      );
    }

    const buildPropPath = path.join(vendorRoot, "build.prop");
    const propMap = new Map<string, string>();
    if (pack.applyEglYuvProps) {
      const yuvPropPath = path.join(r54Root, R54_YUV_PROP_FILE);
      if (fs.existsSync(yuvPropPath)) {
        const yuvProps = parseProp(await fsp.readFile(yuvPropPath, "utf-8"));
        for (const [k, v] of yuvProps) propMap.set(k, v);
        log(`  loaded ${yuvProps.length} EGL YUV bucket prop(s) from ${R54_YUV_PROP_FILE}`);
      } else {
        log(`  NOTE: ${R54_YUV_PROP_FILE} not found in payload_r54/`);
      }
    } else {
      log("  skipping EGL YUV bucket props (disabled by option)");
    }
    if (pack.enforceStockMaliProps) {
      for (const [k, v] of STOCK_MALI_PROPS) propMap.set(k, v);
    }
    const propsToMerge = Array.from(propMap.entries());
    await mergeBuildProp(buildPropPath, propsToMerge, log);

    const outRaw = path.join(workdir, "vendor.r54p1.raw.img");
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
    const result: R54PatchResult = {
      inputName,
      outputName,
      outputPath,
      inputFormat: info.fs,
      inputWasSparse: info.isSparse,
      inputSize: info.size,
      outputSize: outStat.size,
      targetRevision: "r54p1",
      gpuSpoof,
      overlaidCount: copied.length,
      missingCount: missing.length,
      verifiedCount,
      seLinuxRulesAdded,
      propsMerged: propsToMerge.length,
    };

    onProgress?.(100, "Done");
    log(
      `DONE: ${JSON.stringify({
        device: "Advan X1",
        revision: result.targetRevision,
        input: inputName,
        output: outputName,
        input_format: result.inputFormat,
        input_was_sparse: result.inputWasSparse,
        input_size: result.inputSize,
        output_size: result.outputSize,
        overlaid_files: result.overlaidCount,
        missing_files: result.missingCount,
        verified_sha256: result.verifiedCount,
        selinux_rules_added: result.seLinuxRulesAdded,
        props_merged: result.propsMerged,
      })}`,
    );
    return result;
  } finally {
    await fsp.rm(workdir, { recursive: true, force: true });
  }
}
