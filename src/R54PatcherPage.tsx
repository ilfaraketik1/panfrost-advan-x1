import { useEffect, useMemo, useRef, useState } from "react";
import {
  AlertTriangle,
  Check,
  ChevronDown,
  ChevronRight,
  Download,
  Minus,
  RefreshCw,
  Search,
} from "lucide-react";
import {
  EROFS_COMPRESSORS,
  type ErofsCompressor,
  type HeaderDetection,
  detectImageHeader,
  formatBytes,
  suggestOutputName,
} from "./shared.ts";

interface R54File {
  relPath: string;
  vendorPath: string;
  sha256: string;
  change: "added" | "modified" | "unchanged";
  present: boolean;
  size: number;
}

interface R54PayloadStatus {
  sourceRepo: string;
  releaseTag: string;
  selinuxContext: string;
  packagingMode?: string;
  manifestFile?: string;
  excludedUnchangedCount?: number;
  metadata: {
    device?: string;
    soc?: string;
    gpu?: string;
    kernel?: string;
    kbase_ddk?: string;
    target_revision?: string;
    driver_string?: string;
    donor_device?: string;
    baseline_revision?: string;
    device_props?: {
      android_release?: string;
      sdk?: string;
      build_id?: string;
      security_patch?: string;
    };
    file_counts?: {
      regular_files?: number;
      elf64_binaries?: number;
      config_files?: number;
      symlinks?: number;
      total_entries?: number;
    };
    manifest_delta?: {
      added?: number;
      modified?: number;
      removed?: number;
      unchanged?: number;
    };
    system_prop?: {
      mali_platform_props?: number;
      yuv_buckets_merged?: number;
      yuv_props_merged?: number;
      gpu_profiler_props?: number;
      file?: string;
    };
    selinux?: {
      plat_sepolicy_vers?: string;
      genfs_labels_version?: string;
      hal_context?: string;
      exec_context?: string;
      config_context?: string;
      rules_file?: string;
    };
  } | null;
  sha256: string | null;
  files: R54File[];
  presentCount: number;
  totalCount: number;
  addedCount: number;
  modifiedCount: number;
  fileContextsRules: string[];
  yuvProps: Array<{ key: string; value: string }>;
  yuvPropsCount: number;
  tools: Array<{ name: string; present: boolean }>;
}

interface R54PatchDoneResult {
  inputName: string;
  outputName: string;
  inputFormat: "erofs" | "ext4";
  inputWasSparse: boolean;
  inputSize: number;
  outputSize: number;
  targetRevision: string;
  gpuSpoof?: GpuSpoofOption;
  overlaidCount: number;
  missingCount: number;
  verifiedCount: number;
  seLinuxRulesAdded: number;
  propsMerged: number;
}

type FileFilter = "all" | "added" | "modified";
type GpuSpoofOption = "default" | "g720" | "g925";

const GPU_SPOOF_OPTIONS: Array<{ id: GpuSpoofOption; label: string; desc: string }> = [
  {
    id: "default",
    label: "Mali-G57 MC2 (Default)",
    desc: "Nama GPU bawaan libGLES_mali.so r56p0-19eac0.",
  },
  {
    id: "g720",
    label: "Mali-G720 MC8",
    desc: "Patch biner r56p0 (libGLES_mali_r56_g720) → Mali-G720 MC8.",
  },
  {
    id: "g925",
    label: "Mali-G925-Immortalis MC12",
    desc: "Patch biner r56p0 (libGLES_mali_r56_g925) → Mali-G925-Immortalis MC12.",
  },
];

export default function R54PatcherPage() {
  const [inputFile, setInputFile] = useState<File | null>(null);
  const [headerInfo, setHeaderInfo] = useState<HeaderDetection | null>(null);
  const [outputName, setOutputName] = useState("");

  const [applySelinuxRules, setApplySelinuxRules] = useState(true);
  const [applyEglYuvProps, setApplyEglYuvProps] = useState(true);
  const [enforceStockMaliProps, setEnforceStockMaliProps] = useState(false);
  const [verifyChecksums, setVerifyChecksums] = useState(true);
  const [gpuSpoof, setGpuSpoof] = useState<GpuSpoofOption>("default");

  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [payloadOpen, setPayloadOpen] = useState(true);

  const [compression, setCompression] = useState<ErofsCompressor>("lz4");
  const [level, setLevel] = useState(0);
  const [legacyCompress, setLegacyCompress] = useState(true);
  const [utcTimestamp, setUtcTimestamp] = useState("");

  const [fileFilter, setFileFilter] = useState<FileFilter>("all");
  const [searchQuery, setSearchQuery] = useState("");

  const [busy, setBusy] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const [syncMsg, setSyncMsg] = useState<string | null>(null);
  const [progress, setProgress] = useState(0);
  const [stageLabel, setStageLabel] = useState("");
  const [logLines, setLogLines] = useState<string[]>([]);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [doneState, setDoneState] = useState<{
    jobId: string;
    result: R54PatchDoneResult;
  } | null>(null);

  const [status, setStatus] = useState<R54PayloadStatus | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const logEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    fetch("/api/r54/status")
      .then((res) => (res.ok ? res.json() : null))
      .then((data: R54PayloadStatus | null) => {
        if (data) setStatus(data);
      })
      .catch(() => {
        // leave null
      });
  }, []);

  useEffect(() => {
    logEndRef.current?.scrollIntoView({ behavior: "instant" });
  }, [logLines]);

  const filteredFiles = useMemo(() => {
    if (!status) return [];
    const q = searchQuery.trim().toLowerCase();
    return status.files.filter((f) => {
      if (fileFilter !== "all" && f.change !== fileFilter) return false;
      if (q && !f.relPath.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [status, fileFilter, searchQuery]);

  const handleSelectFile = async (file: File | undefined) => {
    if (!file) return;
    setInputFile(file);
    setDoneState(null);
    setErrorMsg(null);
    setOutputName(suggestOutputName(file.name, "advan_x1_r56p0"));
    try {
      const info = await detectImageHeader(file);
      setHeaderInfo(info);
    } catch {
      setHeaderInfo(null);
    }
  };

  const handleSyncPayload = async () => {
    if (syncing || busy) return;
    setSyncing(true);
    setSyncMsg(null);
    setErrorMsg(null);
    try {
      const res = await fetch("/api/r54/payload/sync", { method: "POST" });
      const data = await res.json();
      if (!res.ok) {
        throw new Error(data?.error || `HTTP ${res.status}`);
      }
      setStatus(data as R54PayloadStatus);
      setSyncMsg(
        `Payload r56p0 berhasil disinkronkan (${(data as R54PayloadStatus).presentCount}/${(data as R54PayloadStatus).totalCount} file & SHA-256 terverifikasi).`,
      );
    } catch (err) {
      setErrorMsg(`Gagal sinkronisasi payload r56p0: ${(err as Error).message}`);
    } finally {
      setSyncing(false);
    }
  };

  const appendLog = (line: string) => {
    setLogLines((prev) => [...prev, line]);
  };

  const runPatch = async () => {
    if (busy) return;
    if (!inputFile) {
      setErrorMsg("Pilih file vendor.img stok Advan X1 terlebih dahulu.");
      return;
    }
    const cleanOut = outputName.trim() || suggestOutputName(inputFile.name, "advan_x1_r56p0");
    if (cleanOut === inputFile.name) {
      setErrorMsg("Nama file input dan output harus berbeda.");
      return;
    }
    const utcTrim = utcTimestamp.trim();
    if (utcTrim && !/^\d+$/.test(utcTrim)) {
      setErrorMsg("UTC timestamp harus berupa bilangan bulat Unix (atau kosong).");
      return;
    }

    setBusy(true);
    setErrorMsg(null);
    setSyncMsg(null);
    setDoneState(null);
    setProgress(4);
    setStageLabel("Mengunggah vendor.img...");
    setLogLines([`Mengunggah ${inputFile.name} (${formatBytes(inputFile.size)})...`]);

    const form = new FormData();
    form.append("image", inputFile);
    form.append("outputName", cleanOut);
    form.append("compression", compression);
    form.append("level", String(compression === "none" || compression === "lz4" ? 0 : level));
    form.append("legacyCompress", String(legacyCompress));
    form.append("applySelinuxRules", String(applySelinuxRules));
    form.append("applyEglYuvProps", String(applyEglYuvProps));
    form.append("enforceStockMaliProps", String(enforceStockMaliProps));
    form.append("verifyChecksums", String(verifyChecksums));
    form.append("gpuSpoof", gpuSpoof);
    if (utcTrim) {
      form.append("timestamp", utcTrim);
    }

    try {
      const response = await fetch("/api/r54/patch", {
        method: "POST",
        body: form,
      });

      if (!response.ok) {
        let message = `Server error (${response.status})`;
        try {
          const errJson = (await response.json()) as { error?: string };
          if (errJson.error) message = errJson.error;
        } catch {
          // keep default message
        }
        throw new Error(message);
      }

      if (!response.body) {
        throw new Error("Streaming response tidak tersedia.");
      }

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = "";

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split("\n");
        buffer = lines.pop() ?? "";

        for (const raw of lines) {
          const trimmed = raw.trim();
          if (!trimmed) continue;
          let evt: Record<string, unknown>;
          try {
            evt = JSON.parse(trimmed) as Record<string, unknown>;
          } catch {
            continue;
          }
          if (evt.type === "log" && typeof evt.line === "string") {
            appendLog(evt.line);
          } else if (evt.type === "progress") {
            if (typeof evt.percent === "number") setProgress(evt.percent);
            if (typeof evt.stage === "string") setStageLabel(evt.stage);
          } else if (evt.type === "error") {
            const msg = typeof evt.message === "string" ? evt.message : "Patch r56p0 gagal.";
            setErrorMsg(msg);
            appendLog("");
            appendLog(`FAILED: ${msg}`);
          } else if (evt.type === "done") {
            const jobId = String(evt.jobId);
            const result = evt.result as R54PatchDoneResult;
            setDoneState({ jobId, result });
            setProgress(100);
            setStageLabel("Selesai");
            appendLog("");
            appendLog(
              `SELESAI — ${result.outputSize.toLocaleString()} byte ditulis ke ${result.outputName}.`,
            );
            appendLog(
              `Flash via fastboot: fastboot flash vendor ${result.outputName}`,
            );
            appendLog(
              `Via recovery: pilih vendor hasil patch (${result.outputName}) lalu centang bagian vendor img.`,
            );
            appendLog(
              "Catatan: pastikan bootloader terbuka, vbmeta verity nonaktif, dan nonaktifkan modul GPU bentrok (seperti mali_panfrost_vk13). Simpan backup vendor.img stok!",
            );
          }
        }
      }
    } catch (err) {
      const msg = (err as Error).message || "Permintaan patch r56p0 gagal.";
      setErrorMsg(msg);
      appendLog("");
      appendLog(`FAILED: ${msg}`);
      setProgress(0);
      setStageLabel("");
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <p className="text-sm text-muted leading-relaxed -mt-1.5">
        Upgrade stack grafis Mali-G57 <strong className="text-fg font-medium">r38p1 → r56p0</strong>{" "}
        (<code className="text-fg/90 font-mono text-[12px]">r56p0-19eac0</code> vc31) pada{" "}
        <code className="text-fg/90 font-mono text-[13px]">vendor.img</code> Advan X1
        (MT6789H / Mali-G57 MC2 r0p1 <code className="text-fg/90 font-mono text-[12px]">0x9093</code>,{" "}
        <code className="text-fg/90 font-mono text-[12px]">arm64-v8a</code>) dengan paket{" "}
        {status?.totalCount || 28} file (16 <code className="font-mono text-[12px]">lib64</code> + 4{" "}
        <code className="font-mono text-[12px]">bin/hw</code> + 8{" "}
        <code className="font-mono text-[12px]">etc</code> +{" "}
        {status?.metadata?.file_counts?.symlinks ?? 5} symlink) dari{" "}
        <a
          href="https://github.com/ilfaraketik1/r56p0-payload"
          target="_blank"
          rel="noreferrer"
          className="text-fg underline underline-offset-2 hover:opacity-80"
        >
          ilfaraketik1/r56p0-payload
        </a>
        , 2 Mali platform + 12 YUV bucket + 8 GPU profiler prop (<code className="text-fg/90 font-mono text-[12px]">egl-yuv-buckets.prop</code>),
        dan aturan SELinux lengkap (HAL, allocator exec, dan vendor config).
      </p>

      {/* File pickers + R54 options */}
      <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3.5">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-sm font-semibold">Input vendor.img (stok Advan X1 r38p1)</label>
            {inputFile && headerInfo && (
              <span className="text-xs font-mono text-muted">
                {formatBytes(inputFile.size)} ·{" "}
                {headerInfo.isSparse
                  ? "sparse"
                  : headerInfo.fs === "unknown"
                    ? "raw / fs tidak dikenali"
                    : `raw ${headerInfo.fs}`}
              </span>
            )}
          </div>
          <div className="flex gap-2">
            <input
              type="text"
              readOnly
              value={inputFile ? inputFile.name : ""}
              placeholder="Belum dipilih (EROFS / ext4, sparse / raw)"
              onClick={() => !busy && fileInputRef.current?.click()}
              className="flex-1 bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent cursor-pointer"
            />
            <input
              ref={fileInputRef}
              type="file"
              accept=".img,*/*"
              className="hidden"
              onChange={(e) => void handleSelectFile(e.target.files?.[0])}
            />
            <button
              type="button"
              disabled={busy}
              onClick={() => fileInputRef.current?.click()}
              className="bg-entry-bg hover:bg-border/60 disabled:opacity-50 text-fg border border-border rounded-md px-4 py-2 text-sm transition-colors cursor-pointer shrink-0"
            >
              Browse
            </button>
          </div>
        </div>

        <div className="flex flex-col gap-1.5">
          <label htmlFor="r54-output-name" className="text-sm font-semibold">
            Output vendor.img
          </label>
          <input
            id="r54-output-name"
            type="text"
            disabled={busy}
            value={outputName}
            onChange={(e) => setOutputName(e.target.value)}
            placeholder="vendor_advan_x1_r56p0.img"
            className="w-full bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent disabled:opacity-50"
          />
        </div>

        <div className="flex flex-col gap-2 pt-2 border-t border-border">
          <span className="text-sm font-semibold">Opsi patch r56p0</span>
          <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
            <input
              type="checkbox"
              disabled={busy}
              checked={applyEglYuvProps}
              onChange={(e) => setApplyEglYuvProps(e.target.checked)}
              className="mt-0.5 accent-fg cursor-pointer"
            />
            <span>
              <span className="text-fg font-medium">
                Tambahkan Mali platform, 12 YUV bucket &amp; GPU profiler ke <code className="font-mono">vendor/build.prop</code>
              </span>
              <span className="block text-muted">
                Sisipkan {status?.yuvPropsCount || 34} properti (2 <code className="font-mono">vendor.mali.*</code> + 24{" "}
                <code className="font-mono">ro.vendor.arm.egl.configs.*</code> + 8{" "}
                <code className="font-mono">graphics.gpu.profiler.*</code>) untuk pipeline kamera,
                recording &amp; profiler pada r56p0 vc31.
              </span>
            </span>
          </label>

          <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
            <input
              type="checkbox"
              disabled={busy}
              checked={applySelinuxRules}
              onChange={(e) => setApplySelinuxRules(e.target.checked)}
              className="mt-0.5 accent-fg cursor-pointer"
            />
            <span>
              <span className="text-fg font-medium">
                Tambahkan aturan <code className="font-mono">file_contexts.add</code> &amp; label exact-path
              </span>
              <span className="block text-muted">
                Sisipkan {status?.fileContextsRules.length || 24} aturan SELinux untuk{" "}
                <code className="font-mono">same_process_hal_file</code> (<code className="font-mono">lib64/</code>),{" "}
                <code className="font-mono">hal_graphics_allocator_default_exec</code> (<code className="font-mono">bin/hw/</code>), dan{" "}
                <code className="font-mono">vendor_configs_file</code> (<code className="font-mono">etc/</code>).
              </span>
            </span>
          </label>

          <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
            <input
              type="checkbox"
              disabled={busy}
              checked={verifyChecksums}
              onChange={(e) => setVerifyChecksums(e.target.checked)}
              className="mt-0.5 accent-fg cursor-pointer"
            />
            <span>
              <span className="text-fg font-medium">Verifikasi SHA-256 seluruh file payload</span>
              <span className="block text-muted">
                Pastikan seluruh {status?.totalCount || 28} file cocok dengan{" "}
                <code className="font-mono">
                  {status?.manifestFile ?? "advan-x1-manifest-r56p0.txt"}
                </code>{" "}
                sebelum disalin.
              </span>
            </span>
          </label>

          <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
            <input
              type="checkbox"
              disabled={busy}
              checked={enforceStockMaliProps}
              onChange={(e) => setEnforceStockMaliProps(e.target.checked)}
              className="mt-0.5 accent-fg cursor-pointer"
            />
            <span>
              <span className="text-fg font-medium">
                Pastikan properti loader stok Mali di <code className="font-mono">build.prop</code>
              </span>
              <span className="block text-muted">
                Set <code className="font-mono">ro.hardware.egl=meow</code>,{" "}
                <code className="font-mono">ro.hardware.vulkan=mali</code>, dan{" "}
                <code className="font-mono">ro.hardware.gralloc=common</code> (opsional).
              </span>
            </span>
          </label>

          <div className="flex flex-col gap-2 pt-2 border-t border-border/70">
            <span className="text-xs font-semibold text-fg">
              Mode Spoof GPU (<code className="font-mono">libGLES_mali.so</code> r56p0)
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
              {GPU_SPOOF_OPTIONS.map((opt) => (
                <button
                  key={opt.id}
                  type="button"
                  disabled={busy}
                  onClick={() => setGpuSpoof(opt.id)}
                  className={`px-3 py-2 rounded-md text-xs text-left border transition-colors cursor-pointer disabled:opacity-50 ${
                    gpuSpoof === opt.id
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
            <span className="text-xs text-muted">
              {GPU_SPOOF_OPTIONS.find((opt) => opt.id === gpuSpoof)?.desc} Hanya mengubah string
              nama GPU &amp; header ELF terkait pada <code className="font-mono">r56p0-19eac0</code>{" "}
              (performa hardware tetap Mali-G57 MC2).
            </span>
          </div>
        </div>
      </section>

      {/* Toggles row */}
      <div className="flex items-center gap-4 flex-wrap -my-1">
        <button
          type="button"
          disabled={busy}
          onClick={() => setAdvancedOpen((v) => !v)}
          className="flex items-center gap-1 text-sm text-fg hover:text-muted disabled:opacity-50 py-1 cursor-pointer"
        >
          {advancedOpen ? (
            <ChevronDown className="w-4 h-4" />
          ) : (
            <ChevronRight className="w-4 h-4" />
          )}
          Opsi repack lanjutan
        </button>

        {status && (
          <button
            type="button"
            onClick={() => setPayloadOpen((v) => !v)}
            className="flex items-center gap-1 text-sm text-muted hover:text-fg py-1 cursor-pointer"
          >
            {payloadOpen ? (
              <ChevronDown className="w-4 h-4" />
            ) : (
              <ChevronRight className="w-4 h-4" />
            )}
            Payload r56p0 &amp; toolchain ({status.presentCount}/{status.totalCount} file)
          </button>
        )}
      </div>

      {/* Advanced pack options */}
      {advancedOpen && (
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3">
          <div className="grid grid-cols-1 sm:grid-cols-[auto_auto_auto_auto_1fr] items-center gap-2.5 text-sm">
            <label htmlFor="r54-compress-algo" className="font-semibold">
              Kompresi EROFS
            </label>
            <select
              id="r54-compress-algo"
              disabled={busy}
              value={compression}
              onChange={(e) => {
                const next = e.target.value as ErofsCompressor;
                setCompression(next);
                if (next === "none" || next === "lz4") {
                  setLevel(0);
                } else if (next === "lz4hc" && level === 0) {
                  setLevel(9);
                }
              }}
              className="bg-entry-bg text-entry-fg border border-border rounded-md px-2.5 py-1.5 text-sm font-mono focus:outline-none focus:border-accent"
            >
              {EROFS_COMPRESSORS.map((algo) => (
                <option key={algo} value={algo}>
                  {algo === "none" ? "none (tanpa kompresi)" : algo}
                </option>
              ))}
            </select>

            <label htmlFor="r54-compress-level" className="font-semibold sm:ml-4">
              Level
            </label>
            <input
              id="r54-compress-level"
              type="number"
              min={0}
              max={9}
              disabled={busy || compression === "none" || compression === "lz4"}
              value={level}
              onChange={(e) => {
                const n = Math.max(0, Math.min(9, Number(e.target.value) || 0));
                setLevel(n);
              }}
              className="w-16 bg-entry-bg text-entry-fg border border-border rounded-md px-2.5 py-1.5 text-sm font-mono text-center focus:outline-none focus:border-accent disabled:opacity-50"
            />
            <span className="text-xs text-muted">
              {compression === "none"
                ? "(tanpa kompresi — ukuran image lebih besar)"
                : compression === "lz4"
                  ? "(lz4 tidak memakai level; aman untuk kernel 5.10)"
                  : "(0 = default mkfs.erofs, 9 = maks)"}
            </span>
          </div>

          <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
            <input
              type="checkbox"
              disabled={busy || compression === "none"}
              checked={compression !== "none" && legacyCompress}
              onChange={(e) => setLegacyCompress(e.target.checked)}
              className="mt-0.5 accent-fg cursor-pointer disabled:opacity-50"
            />
            <span>
              <span className="text-fg font-medium">
                Mode kompatibel kernel 5.10 (<code className="font-mono">-Elegacy-compress</code>)
              </span>
              <span className="block text-muted">
                Repack otomatis menyamakan <code className="font-mono">block_size</code>,{" "}
                <code className="font-mono">UUID</code>, tanpa{" "}
                <code className="font-mono">BIG_PCLUSTER</code>/fitur ekstra di luar stok, dan
                menampilkan perbandingan superblock di log. Jika kernel 5.10.276 masih mencatat{" "}
                <code className="font-mono">z_erofs_lz4_decompress: failed to decompress -3</code>{" "}
                (karena <code className="font-mono">mkfs.erofs 1.8.10</code> memaksa{" "}
                <code className="font-mono">ZERO_PADDING</code>), pilih{" "}
                <code className="font-mono">none (tanpa kompresi)</code>.
              </span>
            </span>
          </label>

          <div className="flex flex-wrap items-center gap-2.5 text-sm">
            <label htmlFor="r54-utc-ts" className="font-semibold">
              Fixed UTC timestamp
            </label>
            <input
              id="r54-utc-ts"
              type="text"
              inputMode="numeric"
              disabled={busy}
              value={utcTimestamp}
              onChange={(e) => setUtcTimestamp(e.target.value.replace(/\D/g, ""))}
              className="w-36 bg-entry-bg text-entry-fg border border-border rounded-md px-2.5 py-1.5 text-sm font-mono focus:outline-none focus:border-accent"
            />
            <button
              type="button"
              disabled={busy}
              onClick={() => setUtcTimestamp(String(Math.floor(Date.now() / 1000)))}
              className="bg-entry-bg hover:bg-border/60 text-fg border border-border rounded-md px-3 py-1.5 text-xs transition-colors cursor-pointer"
            >
              Now
            </button>
            <span className="text-xs text-muted">(kosong = ikuti timestamp asli image)</span>
          </div>
        </section>
      )}

      {/* R54 payload inspector */}
      {payloadOpen && status && (
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-col gap-0.5">
              <div>
                <span className="font-semibold text-fg">
                  Advan X1 Mali-G57 Payload {status.metadata?.driver_string ?? status.metadata?.target_revision ?? "r56p0-19eac0"}
                </span>{" "}
                <span className="text-muted font-mono">({status.releaseTag})</span>
              </div>
              <div className="text-muted font-mono">
                {status.metadata?.soc ?? "MediaTek MT6789H"}
                {status.metadata?.donor_device ? ` · donor ${status.metadata.donor_device}` : ""}
                {status.metadata?.device_props?.android_release
                  ? ` · Android ${status.metadata.device_props.android_release} (SDK ${status.metadata.device_props.sdk ?? "36.1"})`
                  : ""}{" "}
                · kernel {status.metadata?.kernel ?? "5.10.276"} · sepolicy{" "}
                {status.metadata?.selinux?.plat_sepolicy_vers ?? "202504"}
              </div>
            </div>
            <button
              type="button"
              disabled={syncing || busy}
              onClick={() => void handleSyncPayload()}
              className="inline-flex items-center gap-1.5 bg-entry-bg hover:bg-border/60 disabled:opacity-50 text-fg border border-border rounded-md px-3 py-1.5 text-xs transition-colors cursor-pointer shrink-0"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${syncing ? "animate-spin" : ""}`} />
              {syncing ? "Mengunduh…" : "Sync dari GitHub"}
            </button>
          </div>

          <div className="flex flex-wrap gap-2 font-mono text-[11px]">
            <span className="px-2 py-0.5 rounded bg-entry-bg border border-border text-fg">
              +{status.addedCount} baru
            </span>
            <span className="px-2 py-0.5 rounded bg-entry-bg border border-border text-fg">
              ~{status.modifiedCount} diubah
            </span>
            <span className="px-2 py-0.5 rounded bg-entry-bg border border-border text-muted">
              {status.metadata?.file_counts?.symlinks ?? 5} symlink
            </span>
            <span className="px-2 py-0.5 rounded bg-entry-bg border border-border text-fg">
              {status.metadata?.system_prop?.mali_platform_props ?? 2} platform +{" "}
              {status.metadata?.system_prop?.yuv_buckets_merged ?? 12} YUV +{" "}
              {status.metadata?.system_prop?.gpu_profiler_props ?? 8} profiler (
              {status.yuvPropsCount} prop)
            </span>
          </div>

          {syncMsg && (
            <div className="text-fg bg-entry-bg border border-border rounded-md px-2.5 py-1.5">
              {syncMsg}
            </div>
          )}

          {/* Filter & search */}
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-1.5">
              {(
                [
                  ["all", `Semua (${status.totalCount})`],
                  ["added", `Baru (${status.addedCount})`],
                  ["modified", `Diubah (${status.modifiedCount})`],
                ] as Array<[FileFilter, string]>
              ).map(([id, label]) => (
                <button
                  key={id}
                  type="button"
                  onClick={() => setFileFilter(id)}
                  className={`px-2.5 py-1 rounded-md border transition-colors cursor-pointer ${
                    fileFilter === id
                      ? "bg-accent text-accent-fg border-accent font-medium"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
            <div className="relative flex-1 min-w-[160px] max-w-[240px]">
              <Search className="w-3.5 h-3.5 text-muted absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Cari library..."
                className="w-full bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md pl-7 pr-2.5 py-1 text-xs font-mono focus:outline-none focus:border-accent"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-1.5 font-mono max-h-[210px] overflow-y-auto pr-0.5">
            {filteredFiles.map((f) => (
              <div
                key={f.relPath}
                title={`${f.vendorPath}\nSHA256: ${f.sha256}`}
                className="flex items-center justify-between gap-2 px-2 py-1 rounded bg-entry-bg border border-border/70"
              >
                <span className="flex items-center gap-1.5 truncate">
                  {f.present ? (
                    <Check className="w-3 h-3 text-fg shrink-0" />
                  ) : (
                    <Minus className="w-3 h-3 text-muted shrink-0" />
                  )}
                  <span className={f.present ? "text-fg truncate" : "text-muted truncate"}>
                    {f.relPath.replace(/^lib64\//, "")}
                  </span>
                </span>
                <span className="flex items-center gap-1.5 shrink-0">
                  {f.change !== "unchanged" && (
                    <span className="text-[10px] px-1 rounded border border-border text-fg">
                      {f.change === "added" ? "NEW" : "MOD"}
                    </span>
                  )}
                  <span className="text-muted">
                    {f.present ? formatBytes(f.size) : "missing"}
                  </span>
                </span>
              </div>
            ))}
            {filteredFiles.length === 0 && (
              <div className="col-span-full text-muted text-center py-3">
                {status.totalCount === 0
                  ? "Belum ada manifest r56p0. Klik Sync dari GitHub."
                  : "Tidak ada file yang cocok dengan filter."}
              </div>
            )}
          </div>

          {status.fileContextsRules.length > 0 && (
            <div className="flex flex-col gap-1 pt-1.5 border-t border-border">
              <span className="text-muted">
                Aturan SELinux ({status.fileContextsRules.length} entri dari file_contexts.add):
              </span>
              <div className="bg-log-bg border border-border rounded-md p-2 font-mono text-[11px] text-log-fg overflow-x-auto leading-relaxed">
                {status.fileContextsRules.map((rule) => (
                  <div key={rule}>{rule}</div>
                ))}
              </div>
            </div>
          )}

          {status.yuvProps.length > 0 && (
            <div className="flex flex-col gap-1 pt-1.5 border-t border-border">
              <span className="text-muted">
                Properti EGL YUV ({status.yuvPropsCount} entri dari system.prop /
                egl-yuv-buckets.prop):
              </span>
              <div className="bg-log-bg border border-border rounded-md p-2 font-mono text-[11px] text-log-fg max-h-[120px] overflow-y-auto leading-relaxed">
                {status.yuvProps.map((prop) => (
                  <div key={prop.key}>
                    {prop.key}={prop.value}
                  </div>
                ))}
              </div>
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-2 pt-1.5 border-t border-border">
            <div className="flex flex-wrap gap-1.5">
              <span className="text-muted mr-1 self-center">Toolchain:</span>
              {status.tools.map((tool) => (
                <span
                  key={tool.name}
                  className={`font-mono px-2 py-0.5 rounded border ${
                    tool.present
                      ? "bg-entry-bg border-border text-fg"
                      : "bg-entry-bg border-border/50 text-muted line-through"
                  }`}
                >
                  {tool.name}
                </span>
              ))}
            </div>
            {status.sha256 && (
              <span className="font-mono text-muted" title={status.sha256}>
                SHA256: {status.sha256.slice(0, 12)}…
              </span>
            )}
          </div>
        </section>
      )}

      {/* Primary Patch action */}
      <button
        type="button"
        disabled={busy || !inputFile || (status !== null && status.presentCount === 0)}
        onClick={() => void runPatch()}
        className="w-full bg-accent text-accent-fg hover:opacity-90 disabled:bg-panel disabled:text-muted disabled:border disabled:border-border font-semibold text-sm rounded-md py-3 transition-opacity cursor-pointer disabled:cursor-not-allowed"
      >
        {busy
          ? stageLabel
            ? `Memproses — ${stageLabel}`
            : "Memproses…"
          : "Patch vendor.img (r56p0)"}
      </button>

      {/* Progress bar */}
      <div className="w-full h-1.5 bg-trough rounded-sm overflow-hidden">
        <div
          className="h-full bg-accent transition-[width] duration-200"
          style={{ width: `${progress}%` }}
        />
      </div>

      {/* Inline error notice */}
      {errorMsg && (
        <div className="bg-panel border border-border rounded-md px-3.5 py-2.5 text-sm flex items-start gap-2">
          <AlertTriangle className="w-4 h-4 mt-0.5 shrink-0" />
          <span>{errorMsg}</span>
        </div>
      )}

      {/* Success / download banner */}
      {doneState && (
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="text-sm">
              <div className="font-semibold">Image vendor Advan X1 r56p0 siap diunduh</div>
              <div className="text-xs text-muted font-mono mt-0.5">
                {doneState.result.outputName} · {formatBytes(doneState.result.outputSize)} ·{" "}
                {doneState.result.inputFormat.toUpperCase()}
                {doneState.result.inputWasSparse ? " (sparse)" : " (raw)"} ·{" "}
                {doneState.result.overlaidCount} file · {doneState.result.seLinuxRulesAdded}{" "}
                SELinux · {doneState.result.propsMerged} prop · Spoof{" "}
                {doneState.result.gpuSpoof ?? "default"}
              </div>
            </div>
            <a
              href={`/api/download/${doneState.jobId}`}
              download={doneState.result.outputName}
              className="inline-flex items-center gap-2 bg-accent text-accent-fg hover:opacity-90 font-semibold text-sm px-4 py-2 rounded-md transition-opacity"
            >
              <Download className="w-4 h-4" />
              Unduh {doneState.result.outputName}
            </a>
          </div>
          <div className="bg-log-bg border border-border rounded-md p-2.5 font-mono text-xs text-log-fg overflow-x-auto space-y-1">
            <div className="text-muted"># Flash via fastboot:</div>
            <div>fastboot flash vbmeta --disable-verity --disable-verification vbmeta.img</div>
            <div>fastboot flash vendor {doneState.result.outputName}</div>
            <div>fastboot reboot</div>
            <div className="text-muted pt-1.5">
              # Via recovery: pilih vendor hasil patch ({doneState.result.outputName}) lalu centang
              bagian vendor img.
            </div>
            <div className="text-muted">
              # Nonaktifkan modul GPU bentrok (mis. mali_panfrost_vk13) sebelum boot dengan r56p0.
            </div>
          </div>
        </section>
      )}

      {/* Log console */}
      <section className="flex-1 min-h-[220px] max-h-[380px] bg-md-surface-lowest border border-md-outline-variant rounded-2xl overflow-y-auto p-3 font-mono text-xs leading-5 text-log-fg">
        {logLines.length === 0 ? (
          <span className="text-muted">Log proses patch r56p0 akan muncul di sini.</span>
        ) : (
          <pre className="whitespace-pre-wrap break-all m-0">
            {logLines.join("\n")}
            <div ref={logEndRef} />
          </pre>
        )}
      </section>
    </>
  );
}
