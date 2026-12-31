import { useEffect, useRef, useState } from "react";
import {
  ChevronDown,
  ChevronRight,
  Download,
  RefreshCw,
  Settings,
  X,
  AlertTriangle,
  Check,
  Minus,
} from "lucide-react";
import R54PatcherPage from "./R54PatcherPage.tsx";
import RefreshPatcherPage from "./RefreshPatcherPage.tsx";
import LogoEditorPage from "./LogoEditorPage.tsx";
import DtbEditorPage from "./DtbEditorPage.tsx";
import {
  EROFS_COMPRESSORS,
  type ErofsCompressor,
  type HeaderDetection,
  detectImageHeader,
  formatBytes,
  suggestOutputName as buildOutputName,
} from "./shared.ts";
import {
  MATERIAL_PALETTES,
  type MaterialPaletteId,
  type ThemeMode,
  loadMaterialPalette,
  loadThemeMode,
  saveMaterialPalette,
  saveThemeMode,
} from "./theme.ts";

type ActivePage = "mesa" | "r54" | "refresh" | "logo" | "dtb";

type LoaderMode = "side_by_side" | "panvk" | "full_mesa";

const LOADER_MODE_OPTIONS: Array<{
  id: LoaderMode;
  label: string;
  desc: string;
}> = [
  {
    id: "side_by_side",
    label: "Side-by-side (Aman)",
    desc: "Salin 5 library Mesa arm64-v8a + label SELinux saja. ro.hardware.egl=meow dan ro.hardware.vulkan=mali stok tetap dipertahankan.",
  },
  {
    id: "panvk",
    label: "Aktifkan PanVK (Vulkan)",
    desc: "Set ro.hardware.vulkan=panvk di vendor/build.prop. GLES stok tetap meow, dan HWUI otomatis memakai SkiaGL agar tidak crash.",
  },
  {
    id: "full_mesa",
    label: "Panfrost + PanVK (Full Mesa)",
    desc: "Set ro.hardware.egl=mesa, ro.hardware.vulkan=panvk, dan ro.opengles.version=196610 di vendor/build.prop.",
  },
];

interface PayloadFile {
  path: string;
  present: boolean;
  size: number;
}

interface PayloadStatus {
  manifest: {
    name: string;
    version: string;
    sourceModule: string;
    sourceRepo: string;
    releaseTag: string;
    selinuxContext: string;
    compatible: Record<string, unknown>;
  };
  metadata: {
    device?: string;
    soc?: string;
    gpu?: string;
    kbase_ddk?: string;
    android_api?: number;
    vendor_api?: number;
    mapper?: string;
    source_run_id?: string;
    tag?: string;
  } | null;
  sha256: string | null;
  files: PayloadFile[];
  presentCount: number;
  totalCount: number;
  props: Array<{ key: string; value: string }>;
  tools: Array<{ name: string; present: boolean }>;
}

interface PatchDoneResult {
  inputName: string;
  outputName: string;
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

function suggestOutputName(inputName: string): string {
  return buildOutputName(inputName, "advan_x1_mesa");
}

function getInitialPage(): ActivePage {
  if (typeof window !== "undefined") {
    if (window.location.hash === "#r54") return "r54";
    if (window.location.hash === "#refresh") return "refresh";
    if (window.location.hash === "#logo") return "logo";
    if (window.location.hash === "#dtb") return "dtb";
  }
  return "mesa";
}

export default function App() {
  const [activePage, setActivePage] = useState<ActivePage>(getInitialPage);
  const [theme, setTheme] = useState<ThemeMode>(loadThemeMode);
  const [palette, setPalette] = useState<MaterialPaletteId>(loadMaterialPalette);
  const [inputFile, setInputFile] = useState<File | null>(null);
  const [headerInfo, setHeaderInfo] = useState<HeaderDetection | null>(null);
  const [outputName, setOutputName] = useState("");
  const [loaderMode, setLoaderMode] = useState<LoaderMode>("side_by_side");
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [payloadOpen, setPayloadOpen] = useState(true);
  const [settingsOpen, setSettingsOpen] = useState(false);

  const [compression, setCompression] = useState<ErofsCompressor>("lz4");
  const [level, setLevel] = useState(0);
  const [legacyCompress, setLegacyCompress] = useState(true);
  const [utcTimestamp, setUtcTimestamp] = useState("");

  const [busy, setBusy] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const [syncMsg, setSyncMsg] = useState<string | null>(null);
  const [progress, setProgress] = useState(0);
  const [stageLabel, setStageLabel] = useState("");
  const [logLines, setLogLines] = useState<string[]>([]);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [doneState, setDoneState] = useState<{
    jobId: string;
    result: PatchDoneResult;
  } | null>(null);

  const [status, setStatus] = useState<PayloadStatus | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const logEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
    saveThemeMode(theme);
  }, [theme]);

  useEffect(() => {
    document.documentElement.setAttribute("data-palette", palette);
    saveMaterialPalette(palette);
  }, [palette]);

  useEffect(() => {
    const onHashChange = () => {
      if (window.location.hash === "#r54") setActivePage("r54");
      else if (window.location.hash === "#refresh") setActivePage("refresh");
      else if (window.location.hash === "#logo") setActivePage("logo");
      else if (window.location.hash === "#dtb") setActivePage("dtb");
      else setActivePage("mesa");
    };
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  }, []);

  const switchPage = (page: ActivePage) => {
    setActivePage(page);
    const hash =
      page === "r54"
        ? "#r54"
        : page === "refresh"
          ? "#refresh"
          : page === "logo"
            ? "#logo"
            : page === "dtb"
              ? "#dtb"
              : "#mesa";
    window.history.replaceState(null, "", hash);
  };

  useEffect(() => {
    fetch("/api/status")
      .then((res) => (res.ok ? res.json() : null))
      .then((data: PayloadStatus | null) => {
        if (data) setStatus(data);
      })
      .catch(() => {
        // leave null
      });
  }, []);

  useEffect(() => {
    logEndRef.current?.scrollIntoView({ behavior: "instant" });
  }, [logLines]);

  const handleSelectFile = async (file: File | undefined) => {
    if (!file) return;
    setInputFile(file);
    setDoneState(null);
    setErrorMsg(null);
    setOutputName(suggestOutputName(file.name));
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
      const res = await fetch("/api/payload/sync", { method: "POST" });
      const data = await res.json();
      if (!res.ok) {
        throw new Error(data?.error || `HTTP ${res.status}`);
      }
      setStatus(data as PayloadStatus);
      setSyncMsg("Payload berhasil disinkronkan & SHA-256 terverifikasi.");
    } catch (err) {
      setErrorMsg(`Gagal sinkronisasi payload: ${(err as Error).message}`);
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
    const cleanOut = outputName.trim() || suggestOutputName(inputFile.name);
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
    form.append("loaderMode", loaderMode);
    form.append("forceHwuiSkiagl", "true");
    form.append("compression", compression);
    form.append("level", String(compression === "none" || compression === "lz4" ? 0 : level));
    form.append("legacyCompress", String(legacyCompress));
    if (utcTrim) {
      form.append("timestamp", utcTrim);
    }

    try {
      const response = await fetch("/api/patch", {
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
            const msg = typeof evt.message === "string" ? evt.message : "Patch gagal.";
            setErrorMsg(msg);
            appendLog("");
            appendLog(`FAILED: ${msg}`);
          } else if (evt.type === "done") {
            const jobId = String(evt.jobId);
            const result = evt.result as PatchDoneResult;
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
              "Catatan: pastikan bootloader terbuka dan vbmeta verity nonaktif. Simpan backup vendor.img stok!",
            );
          }
        }
      }
    } catch (err) {
      const msg = (err as Error).message || "Permintaan patch gagal.";
      setErrorMsg(msg);
      appendLog("");
      appendLog(`FAILED: ${msg}`);
      setProgress(0);
      setStageLabel("");
    } finally {
      setBusy(false);
    }
  };

  const activeMode = LOADER_MODE_OPTIONS.find((m) => m.id === loaderMode)!;

  return (
    <div className="min-h-screen bg-bg text-fg flex flex-col">
      <div className="mx-auto w-full max-w-[920px] flex-1 flex flex-col px-5 py-5 gap-4">
        {/* Header — Material 3 Top Bar */}
        <header className="flex items-center justify-between gap-4">
          <h1 className="text-[22px] font-bold tracking-tight leading-none whitespace-nowrap shrink-0">
            AX1 DRIVER
          </h1>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => setTheme((t) => (t === "dark" ? "light" : "dark"))}
              className="px-3.5 py-2 text-xs font-medium rounded-full bg-md-surface-container text-md-on-surface hover:bg-md-surface-high transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              {theme === "dark" ? "Light" : "Dark"}
            </button>
            <button
              type="button"
              onClick={() => setSettingsOpen(true)}
              aria-label="Pengaturan"
              className="p-2 rounded-full bg-md-surface-container text-md-on-surface hover:bg-md-surface-high transition-colors shrink-0 cursor-pointer"
            >
              <Settings className="w-4 h-4" />
            </button>
          </div>
        </header>

        {/* Material 3 Segmented Navigation */}
        <nav
          aria-label="Pilih tool"
          className="flex gap-1 bg-md-surface-container rounded-2xl p-1 overflow-x-auto"
        >
          {(
            [
              ["mesa", "Mesa Panfrost"],
              ["r54", "Mali r54p1"],
              ["refresh", "OC Panel (Hz)"],
              ["logo", "Boot Logo"],
              ["dtb", "DTB Editor"],
            ] as Array<[ActivePage, string]>
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => switchPage(id)}
              className={`flex-1 whitespace-nowrap shrink-0 px-3.5 py-2 rounded-xl text-xs sm:text-sm transition-colors cursor-pointer ${
                activePage === id
                  ? "bg-md-primary-container text-md-on-primary-container font-semibold"
                  : "text-md-on-surface-variant hover:text-md-on-surface hover:bg-md-surface-high/60 font-medium"
              }`}
            >
              {label}
            </button>
          ))}
        </nav>

        <div className={activePage === "mesa" ? "contents" : "hidden"}>
        <p className="text-sm text-muted leading-relaxed -mt-1.5">
          Patch <code className="text-fg/90 font-mono text-[13px]">vendor.img</code> stok{" "}
          <strong className="text-fg font-medium">Advan X1</strong> (MT6789H / Mali-G57 MC2 r0p1{" "}
          <code className="text-fg/90 font-mono text-[12px]">0x9093</code>,{" "}
          <code className="text-fg/90 font-mono text-[12px]">arm64-v8a</code>) dengan payload{" "}
          <a
            href="https://github.com/ilfaraketik1/mesa-advan-x1"
            target="_blank"
            rel="noreferrer"
            className="text-fg underline underline-offset-2 hover:opacity-80"
          >
            ilfaraketik1/mesa-advan-x1
          </a>{" "}
          dan konteks SELinux{" "}
          <code className="text-fg/90 font-mono text-[12px]">
            u:object_r:same_process_hal_file:s0
          </code>
          .
        </p>

        {/* File pickers + loader mode panel */}
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3.5">
          <div className="flex flex-col gap-1.5">
            <div className="flex items-center justify-between gap-2">
              <label className="text-sm font-semibold">Input vendor.img (stok Advan X1)</label>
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
            <label htmlFor="output-name" className="text-sm font-semibold">
              Output vendor.img
            </label>
            <input
              id="output-name"
              type="text"
              disabled={busy}
              value={outputName}
              onChange={(e) => setOutputName(e.target.value)}
              placeholder="vendor_advan_x1_mesa.img"
              className="w-full bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent disabled:opacity-50"
            />
          </div>

          <div className="flex flex-col gap-2 pt-1 border-t border-border">
            <span className="text-sm font-semibold">Mode loader grafis (vendor/build.prop)</span>
            <div className="flex flex-wrap gap-2">
              {LOADER_MODE_OPTIONS.map((opt) => (
                <button
                  key={opt.id}
                  type="button"
                  disabled={busy}
                  onClick={() => setLoaderMode(opt.id)}
                  className={`px-3 py-1.5 rounded-md text-xs border transition-colors cursor-pointer disabled:opacity-50 ${
                    loaderMode === opt.id
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
            <p className="text-xs text-muted">{activeMode.desc}</p>
            <p className="text-xs text-muted pt-2 border-t border-border/70">
              HWUI otomatis memakai <strong className="text-fg font-medium">SkiaGL</strong> (
              <code className="font-mono text-fg/80">ro.hwui.use_vulkan=false</code>,{" "}
              <code className="font-mono text-fg/80">debug.hwui.renderer=skiagl</code>) agar tidak
              crash.
            </p>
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
              Payload &amp; toolchain ({status.presentCount}/{status.totalCount} lib64)
            </button>
          )}
        </div>

        {/* Advanced pack options */}
        {advancedOpen && (
          <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3">
            <div className="grid grid-cols-1 sm:grid-cols-[auto_auto_auto_auto_1fr] items-center gap-2.5 text-sm">
              <label htmlFor="compress-algo" className="font-semibold">
                Kompresi EROFS
              </label>
              <select
                id="compress-algo"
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

              <label htmlFor="compress-level" className="font-semibold sm:ml-4">
                Level
              </label>
              <input
                id="compress-level"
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
              <label htmlFor="utc-ts" className="font-semibold">
                Fixed UTC timestamp
              </label>
              <input
                id="utc-ts"
                type="text"
                inputMode="numeric"
                disabled={busy}
                value={utcTimestamp}
                onChange={(e) => setUtcTimestamp(e.target.value.replace(/\D/g, ""))}
                placeholder=""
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

        {/* Payload & toolchain manifest inspector */}
        {payloadOpen && status && (
          <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-col gap-0.5">
                <div>
                  <span className="font-semibold text-fg">{status.manifest.name}</span>{" "}
                  <span className="text-muted font-mono">({status.manifest.releaseTag})</span>
                </div>
                <div className="text-muted font-mono">
                  {status.metadata?.soc ?? "MediaTek MT6789H (Helio G100)"} ·{" "}
                  {status.metadata?.kbase_ddk ?? "r32p1-01eac0"} · Android{" "}
                  {status.metadata?.android_api ?? 36} / Vendor API{" "}
                  {status.metadata?.vendor_api ?? 31}
                  {status.metadata?.source_run_id ? ` · run #${status.metadata.source_run_id}` : ""}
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

            {syncMsg && (
              <div className="text-fg bg-entry-bg border border-border rounded-md px-2.5 py-1.5">
                {syncMsg}
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-1.5 font-mono">
              {status.files.map((f) => (
                <div
                  key={f.path}
                  className="flex items-center justify-between gap-2 px-2 py-1 rounded bg-entry-bg border border-border/70"
                >
                  <span className="flex items-center gap-1.5 truncate">
                    {f.present ? (
                      <Check className="w-3 h-3 text-fg shrink-0" />
                    ) : (
                      <Minus className="w-3 h-3 text-muted shrink-0" />
                    )}
                    <span className={f.present ? "text-fg truncate" : "text-muted truncate"}>
                      {f.path}
                    </span>
                  </span>
                  <span className="text-muted shrink-0">
                    {f.present ? formatBytes(f.size) : "missing"}
                  </span>
                </div>
              ))}
            </div>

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
          disabled={busy || !inputFile}
          onClick={() => void runPatch()}
          className="w-full bg-accent text-accent-fg hover:opacity-90 disabled:bg-panel disabled:text-muted disabled:border disabled:border-border font-semibold text-sm rounded-md py-3 transition-opacity cursor-pointer disabled:cursor-not-allowed"
        >
          {busy ? (stageLabel ? `Memproses — ${stageLabel}` : "Memproses…") : "Patch vendor.img"}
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
                <div className="font-semibold">Image vendor Advan X1 siap diunduh</div>
                <div className="text-xs text-muted font-mono mt-0.5">
                  {doneState.result.outputName} · {formatBytes(doneState.result.outputSize)} ·{" "}
                  {doneState.result.inputFormat.toUpperCase()}
                  {doneState.result.inputWasSparse ? " (sparse)" : " (raw)"} ·{" "}
                  {doneState.result.overlaidCount} lib64 · {doneState.result.seLinuxEntriesAdded}{" "}
                  SELinux · mode {doneState.result.loaderMode}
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
                # Via recovery: pilih vendor hasil patch ({doneState.result.outputName}) lalu
                centang bagian vendor img.
              </div>
            </div>
          </section>
        )}

        {/* Log console */}
        <section className="flex-1 min-h-[220px] max-h-[380px] bg-md-surface-lowest border border-md-outline-variant rounded-2xl overflow-y-auto p-3 font-mono text-xs leading-5 text-log-fg">
          {logLines.length === 0 ? (
            <span className="text-muted">Log proses patch akan muncul di sini.</span>
          ) : (
            <pre className="whitespace-pre-wrap break-all m-0">
              {logLines.join("\n")}
              <div ref={logEndRef} />
            </pre>
          )}
        </section>
        </div>

        <div className={activePage === "r54" ? "contents" : "hidden"}>
          <R54PatcherPage />
        </div>

        <div className={activePage === "refresh" ? "contents" : "hidden"}>
          <RefreshPatcherPage />
        </div>

        <div className={activePage === "logo" ? "contents" : "hidden"}>
          <LogoEditorPage />
        </div>

        <div className={activePage === "dtb" ? "contents" : "hidden"}>
          <DtbEditorPage />
        </div>
      </div>

      {/* Settings Dialog */}
      {settingsOpen && (
        <div
          className="fixed inset-0 z-50 bg-black/60 flex items-center justify-center p-4"
          onClick={() => setSettingsOpen(false)}
        >
          <div
            className="w-full max-w-md max-h-[90vh] overflow-y-auto bg-md-surface-low border border-md-outline-variant rounded-3xl p-6 flex flex-col gap-5"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-semibold text-md-on-surface">Pengaturan</h2>
              <button
                type="button"
                onClick={() => setSettingsOpen(false)}
                aria-label="Tutup pengaturan"
                className="p-1.5 rounded-full hover:bg-md-surface-high text-md-on-surface-variant cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex flex-col gap-2">
              <span className="text-sm font-semibold text-md-on-surface">Mode Tampilan</span>
              <div className="flex gap-2">
                {(["dark", "light"] as ThemeMode[]).map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => setTheme(mode)}
                    className={`px-4 py-2 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                      theme === mode
                        ? "bg-md-primary-container text-md-on-primary-container border-md-primary"
                        : "bg-md-surface-container text-md-on-surface border-md-outline-variant hover:bg-md-surface-high"
                    }`}
                  >
                    {mode === "dark" ? "Dark" : "Light"}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex flex-col gap-2.5">
              <span className="text-sm font-semibold text-md-on-surface">Tema Material 3</span>
              <div className="grid grid-cols-2 gap-2">
                {MATERIAL_PALETTES.map((item) => {
                  const selected = palette === item.id;
                  const swatch = theme === "dark" ? item.swatchDark : item.swatchLight;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => setPalette(item.id)}
                      className={`flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-xs font-medium border transition-colors cursor-pointer ${
                        selected
                          ? "bg-md-primary-container text-md-on-primary-container border-md-primary"
                          : "bg-md-surface-container text-md-on-surface border-md-outline-variant hover:bg-md-surface-high"
                      }`}
                    >
                      <span
                        className="w-4 h-4 rounded-full shrink-0 flex items-center justify-center"
                        style={{ backgroundColor: swatch }}
                      >
                        {selected && (
                          <Check
                            className="w-2.5 h-2.5"
                            style={{ color: theme === "dark" ? "#0E0E10" : "#FFFFFF" }}
                          />
                        )}
                      </span>
                      <span className="truncate">{item.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="bg-entry-bg border border-border rounded-lg p-3 flex flex-col gap-1.5">
              <div className="text-xs font-bold flex items-center gap-1.5">
                <AlertTriangle className="w-3.5 h-3.5" />
                Peringatan Advan X1
              </div>
              <p className="text-xs text-muted leading-relaxed">
                Partisi <code className="font-mono text-fg/80">/vendor</code> Advan X1 bertipe{" "}
                <strong className="text-fg/90">EROFS read-only (0 KB kosong)</strong>. Tool ini
                membongkar, menyisipkan library Mesa arm64-v8a beserta konteks SELinux{" "}
                <code className="font-mono text-fg/80">u:object_r:same_process_hal_file:s0</code>,
                lalu melakukan repack ke image baru. Selalu simpan backup{" "}
                <code className="font-mono text-fg/80">vendor.img</code> dan{" "}
                <code className="font-mono text-fg/80">vbmeta.img</code> stok sebelum flashing.
              </p>
            </div>

            <div className="bg-entry-bg border border-border rounded-lg p-3 flex flex-col gap-2">
              <div className="text-xs font-bold">Tautan &amp; Kredit</div>
              <div className="flex flex-col gap-1.5 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted">Pembuat</span>
                  <a
                    href="https://github.com/ilfaraketik1/panfrost-advan-x1"
                    target="_blank"
                    rel="noreferrer"
                    className="font-mono text-fg hover:underline"
                  >
                    ilfaraketik1
                  </a>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted">Payload Mesa</span>
                  <a
                    href="https://github.com/ilfaraketik1/mesa-advan-x1"
                    target="_blank"
                    rel="noreferrer"
                    className="font-mono text-fg hover:underline"
                  >
                    mesa-advan-x1
                  </a>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted">Payload r54p1</span>
                  <a
                    href="https://github.com/ilfaraketik1/advan-x1-payload-r54"
                    target="_blank"
                    rel="noreferrer"
                    className="font-mono text-fg hover:underline"
                  >
                    advan-x1-payload-r54
                  </a>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted">Boot Logo Editor</span>
                  <a
                    href="https://github.com/Anomali1304/The_Logo"
                    target="_blank"
                    rel="noreferrer"
                    className="font-mono text-fg hover:underline"
                  >
                    Anomali1304/The_Logo
                  </a>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted">DTB Editor</span>
                  <a
                    href="https://github.com/Anomali1304/DTB_Editor"
                    target="_blank"
                    rel="noreferrer"
                    className="font-mono text-fg hover:underline"
                  >
                    Anomali1304/DTB_Editor
                  </a>
                </div>
              </div>
              <div className="border-t border-border/70 pt-2 text-xs text-muted leading-relaxed">
                <span className="text-fg/90 font-semibold">Special thanks:</span>{" "}
                <span className="font-mono text-fg/90">@jesterface12</span> (jester) ·{" "}
                <span className="font-mono text-fg/90">@ImNotFatherDwag</span> (Langit) ·{" "}
                <span className="font-mono text-fg/90">@Anomali1304</span> (Iya, ada apa?) — Tool Boot Logo &amp; DTB Cluster
              </div>
            </div>

            <div className="flex justify-end">
              <button
                type="button"
                onClick={() => setSettingsOpen(false)}
                className="text-sm px-3 py-1.5 rounded-md hover:bg-entry-bg cursor-pointer"
              >
                Tutup
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
