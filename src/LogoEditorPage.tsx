import { useMemo, useRef, useState } from "react";
import {
  AlertTriangle,
  Check,
  Download,
  ImagePlus,
  RotateCcw,
  Save,
  X,
} from "lucide-react";
import {
  type FitMode,
  type ImageSpec,
  type LogoEntryMeta,
  type MtkLogoContainer,
  type PixelFormat,
  buildMtkLogo,
  decodeRawToCanvasDataUrl,
  deflateZlib,
  encodeImageFileToRaw,
  inflateZlib,
  parseMtkLogo,
  pixelFormatLabel,
  sha256Hex,
  suggestDimensionCandidates,
} from "./logoCodec.ts";
import { formatBytes } from "./shared.ts";

type GalleryFilter = "all" | "modified" | "unresolved";

const FIT_OPTIONS: Array<{ id: FitMode; label: string }> = [
  { id: "fill", label: "Fill (Crop)" },
  { id: "fit", label: "Fit (Contain)" },
  { id: "stretch", label: "Stretch" },
];

const PIXEL_FORMAT_OPTIONS: PixelFormat[] = ["BGRA", "BGR", "RGB565_LE"];

function triggerBlobDownload(bytes: Uint8Array, filename: string, mime = "application/octet-stream") {
  const blob = new Blob([bytes.slice().buffer as ArrayBuffer], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

function triggerDataUrlDownload(dataUrl: string, filename: string) {
  const a = document.createElement("a");
  a.href = dataUrl;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
}

export default function LogoEditorPage() {
  const [container, setContainer] = useState<MtkLogoContainer | null>(null);
  const [thumbs, setThumbs] = useState<Record<number, string>>({});
  const [filter, setFilter] = useState<GalleryFilter>("all");
  const [fitMode, setFitMode] = useState<FitMode>("fill");
  const [trimTo512, setTrimTo512] = useState(true);
  const [busy, setBusy] = useState(false);
  const [busyMsg, setBusyMsg] = useState("");
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [lastSha, setLastSha] = useState<string | null>(null);

  const [inspectedIdx, setInspectedIdx] = useState<number | null>(null);
  const [fullPreviewUrl, setFullPreviewUrl] = useState<string | null>(null);
  const [manualWidth, setManualWidth] = useState("1080");
  const [manualHeight, setManualHeight] = useState("2400");
  const [manualFormat, setManualFormat] = useState<PixelFormat>("BGRA");
  const [applyMatching, setApplyMatching] = useState(true);

  const logoInputRef = useRef<HTMLInputElement>(null);
  const replaceInputRef = useRef<HTMLInputElement>(null);
  const pendingReplaceTargetRef = useRef<{ mode: "single" | "boot"; index: number } | null>(null);

  const inspectedEntry = useMemo(
    () => (container && inspectedIdx !== null ? container.entries.find((e) => e.index === inspectedIdx) ?? null : null),
    [container, inspectedIdx],
  );

  const candidates = useMemo(
    () => (inspectedEntry ? suggestDimensionCandidates(inspectedEntry.rawByteSize) : []),
    [inspectedEntry],
  );

  const modifiedCount = useMemo(
    () => container?.entries.filter((e) => e.isModified).length ?? 0,
    [container],
  );

  const filteredEntries = useMemo(() => {
    if (!container) return [];
    if (filter === "modified") return container.entries.filter((e) => e.isModified);
    if (filter === "unresolved") return container.entries.filter((e) => !e.spec);
    return container.entries;
  }, [container, filter]);

  const currentPayloadEnd = useMemo(() => {
    if (!container) return 0;
    const tableBytes = 8 + container.entries.length * 4;
    const compBytes = container.entries.reduce((acc, e) => acc + e.compressedBytes.byteLength, 0);
    return 512 + tableBytes + compBytes;
  }, [container]);

  const decodeThumbsForEntries = async (entries: LogoEntryMeta[]) => {
    const next: Record<number, string> = {};
    for (const entry of entries) {
      if (!entry.spec) continue;
      try {
        const raw = await inflateZlib(entry.compressedBytes);
        next[entry.index] = decodeRawToCanvasDataUrl(raw, entry.spec, 320);
      } catch {
        // skip thumbnail if inflate fails
      }
    }
    return next;
  };

  const handleOpenLogo = async (file?: File | null) => {
    if (!file) return;
    setErrorMsg(null);
    setStatusMsg(null);
    setLastSha(null);
    setBusy(true);
    setBusyMsg("Membaca & memverifikasi header logo.img…");
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const parsed = await parseMtkLogo(bytes, file.name);
      setContainer(parsed);
      setInspectedIdx(null);
      setFullPreviewUrl(null);
      setFilter("all");
      setBusyMsg(`Mendekode thumbnail (${parsed.entries.length} frame)…`);
      const nextThumbs = await decodeThumbsForEntries(parsed.entries);
      setThumbs(nextThumbs);
      setStatusMsg(
        `Berhasil memuat ${file.name} · ${parsed.entries.length} frame terverifikasi zlib.`,
      );
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
      setBusyMsg("");
      if (logoInputRef.current) logoInputRef.current.value = "";
    }
  };

  const openInspector = async (entry: LogoEntryMeta) => {
    setInspectedIdx(entry.index);
    setFullPreviewUrl(null);
    setErrorMsg(null);
    if (entry.spec) {
      setManualWidth(String(entry.spec.width));
      setManualHeight(String(entry.spec.height));
      setManualFormat(entry.spec.pixelFormat);
      try {
        const raw = await inflateZlib(entry.compressedBytes);
        setFullPreviewUrl(decodeRawToCanvasDataUrl(raw, entry.spec));
      } catch (e) {
        setErrorMsg(e instanceof Error ? e.message : String(e));
      }
    }
  };

  const handleApplyManualSpec = async () => {
    if (!container || !inspectedEntry) return;
    const w = Number.parseInt(manualWidth, 10);
    const h = Number.parseInt(manualHeight, 10);
    if (!Number.isFinite(w) || !Number.isFinite(h) || w <= 0 || h <= 0) {
      setErrorMsg("Resolusi harus berupa angka positif.");
      return;
    }
    const bpp = manualFormat === "BGRA" ? 4 : manualFormat === "BGR" ? 3 : 2;
    const expected = w * h * bpp;
    if (expected !== inspectedEntry.rawByteSize) {
      setErrorMsg(
        `Ukuran tidak cocok: ${w}×${h}×${bpp} = ${expected.toLocaleString()} B (frame ini ${inspectedEntry.rawByteSize.toLocaleString()} B).`,
      );
      return;
    }
    const spec: ImageSpec = { width: w, height: h, pixelFormat: manualFormat, isAutoDetected: false };
    const updatedEntries = container.entries.map((e) => {
      const shouldUpdate =
        e.index === inspectedEntry.index || (applyMatching && e.rawByteSize === inspectedEntry.rawByteSize);
      return shouldUpdate ? { ...e, spec } : e;
    });
    const nextContainer = { ...container, entries: updatedEntries };
    setContainer(nextContainer);
    setErrorMsg(null);
    setBusy(true);
    setBusyMsg("Mendekode ulang frame…");
    try {
      const affected = updatedEntries.filter(
        (e) => e.index === inspectedEntry.index || (applyMatching && e.rawByteSize === inspectedEntry.rawByteSize),
      );
      const addedThumbs = await decodeThumbsForEntries(affected);
      setThumbs((prev) => ({ ...prev, ...addedThumbs }));
      const raw = await inflateZlib(inspectedEntry.compressedBytes);
      setFullPreviewUrl(decodeRawToCanvasDataUrl(raw, spec));
      setStatusMsg(`Resolusi diset ke ${w}×${h} ${manualFormat}.`);
    } finally {
      setBusy(false);
      setBusyMsg("");
    }
  };

  const handleRequestReplace = (mode: "single" | "boot", index: number) => {
    pendingReplaceTargetRef.current = { mode, index };
    replaceInputRef.current?.click();
  };

  const handleReplaceImageFile = async (file?: File | null) => {
    const target = pendingReplaceTargetRef.current;
    pendingReplaceTargetRef.current = null;
    if (!file || !container || !target) return;
    const refEntry = container.entries.find((e) => e.index === target.index);
    if (!refEntry || !refEntry.spec) {
      setErrorMsg("Resolusi frame ini belum terdeteksi. Atur resolusi manual terlebih dahulu.");
      return;
    }

    setBusy(true);
    setErrorMsg(null);
    setStatusMsg(null);
    setLastSha(null);
    setBusyMsg(`Mengonversi & mengompres ${file.name} (${fitMode})…`);
    try {
      const raw = await encodeImageFileToRaw(file, refEntry.spec, fitMode);
      const comp = await deflateZlib(raw);
      const rawHash = await sha256Hex(raw);
      const thumbUrl = decodeRawToCanvasDataUrl(raw, refEntry.spec, 320);
      const fullUrl = decodeRawToCanvasDataUrl(raw, refEntry.spec);

      const indicesToUpdate = new Set(
        target.mode === "boot"
          ? container.entries.filter((e) => e.isBootLogo).map((e) => e.index)
          : [refEntry.index],
      );

      const updatedEntries = container.entries.map((e) =>
        indicesToUpdate.has(e.index)
          ? {
              ...e,
              compressedBytes: comp,
              rawByteSize: raw.byteLength,
              rawSha256: rawHash,
              isModified: true,
            }
          : e,
      );

      setContainer({ ...container, entries: updatedEntries });
      setThumbs((prev) => {
        const next = { ...prev };
        for (const idx of indicesToUpdate) next[idx] = thumbUrl;
        return next;
      });
      if (inspectedIdx !== null && indicesToUpdate.has(inspectedIdx)) {
        setFullPreviewUrl(fullUrl);
      }
      setStatusMsg(
        `Frame ${Array.from(indicesToUpdate)
          .map((i) => `#${i}`)
          .join(", ")} diganti (${formatBytes(comp.byteLength)} zlib).`,
      );
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
      setBusyMsg("");
      if (replaceInputRef.current) replaceInputRef.current.value = "";
    }
  };

  const handleRevertEntry = async (entry: LogoEntryMeta) => {
    if (!container) return;
    const reverted: LogoEntryMeta = {
      ...entry,
      compressedBytes: entry.originalCompressedBytes,
      rawByteSize: entry.originalRawByteSize,
      rawSha256: entry.originalRawSha256,
      isModified: false,
    };
    setContainer({
      ...container,
      entries: container.entries.map((e) => (e.index === entry.index ? reverted : e)),
    });
    if (reverted.spec) {
      const raw = await inflateZlib(reverted.compressedBytes);
      const tUrl = decodeRawToCanvasDataUrl(raw, reverted.spec, 320);
      setThumbs((prev) => ({ ...prev, [entry.index]: tUrl }));
      if (inspectedIdx === entry.index) {
        setFullPreviewUrl(decodeRawToCanvasDataUrl(raw, reverted.spec));
      }
    }
    setStatusMsg(`Frame #${entry.index} dikembalikan ke asli.`);
  };

  const handleExportPng = async (entry: LogoEntryMeta) => {
    if (!entry.spec) return;
    try {
      const raw = await inflateZlib(entry.compressedBytes);
      const url = decodeRawToCanvasDataUrl(raw, entry.spec);
      triggerDataUrlDownload(url, `logo_frame_${entry.index}_${entry.spec.width}x${entry.spec.height}.png`);
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    }
  };

  const handleBuild = async (download: boolean) => {
    if (!container) return;
    setBusy(true);
    setErrorMsg(null);
    setStatusMsg(null);
    setBusyMsg("Membangun & memverifikasi ulang logo.img…");
    try {
      const out = await buildMtkLogo(container, trimTo512, container.originalFileSize);
      setLastSha(out.sha256);
      setStatusMsg(
        `Verifikasi OK · ${out.verifiedImageCount} frame · ${formatBytes(out.bytes.byteLength)} (${out.trimmedTo512 ? "trim 512 B" : "ukuran asli"}).`,
      );
      if (download) {
        const base = container.sourceLabel.replace(/\.img$/i, "");
        triggerBlobDownload(out.bytes, `${base}_mod.img`);
      }
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
      setBusyMsg("");
    }
  };

  return (
    <div className="contents">
      <p className="text-sm text-muted leading-relaxed -mt-1.5">
        Inspect, ganti gambar, ekspor PNG, dan rebuild kontainer boot splash MediaTek (
        <code className="text-fg/90 font-mono text-[13px]">logo.img</code>) langsung di browser
        dengan verifikasi zlib &amp; SHA-256. Diadaptasi dari{" "}
        <a
          href="https://github.com/Anomali1304/The_Logo"
          target="_blank"
          rel="noreferrer"
          className="text-fg underline underline-offset-2 hover:opacity-80"
        >
          Anomali1304/The_Logo
        </a>{" "}
        — kredit <span className="font-mono text-fg/90">@Anomali1304</span> (Iya, ada apa?).
      </p>

      <input
        ref={logoInputRef}
        type="file"
        accept=".img,.bin,*/*"
        className="hidden"
        onChange={(e) => void handleOpenLogo(e.target.files?.[0])}
      />
      <input
        ref={replaceInputRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={(e) => void handleReplaceImageFile(e.target.files?.[0])}
      />

      {/* File picker & controls */}
      <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3.5">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-sm font-semibold">Input logo.img (MediaTek MTK)</label>
            {container && (
              <span className="text-xs font-mono text-muted">
                {container.entries.length} frame · {formatBytes(container.originalFileSize)}
              </span>
            )}
          </div>
          <div className="flex gap-2">
            <input
              type="text"
              readOnly
              value={container ? container.sourceLabel : ""}
              placeholder="Belum dipilih (magic 0x58881688)"
              onClick={() => !busy && logoInputRef.current?.click()}
              className="flex-1 bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent cursor-pointer"
            />
            <button
              type="button"
              disabled={busy}
              onClick={() => logoInputRef.current?.click()}
              className="bg-entry-bg hover:bg-border/60 disabled:opacity-50 text-fg border border-border rounded-md px-4 py-2 text-sm transition-colors cursor-pointer shrink-0"
            >
              Browse
            </button>
          </div>
        </div>

        {container && (
          <>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 pt-2 border-t border-border text-xs">
              <div className="bg-entry-bg border border-border rounded-md px-2.5 py-2">
                <div className="text-muted">Ukuran Asli</div>
                <div className="font-mono font-semibold text-fg">
                  {formatBytes(container.originalFileSize)}
                </div>
              </div>
              <div className="bg-entry-bg border border-border rounded-md px-2.5 py-2">
                <div className="text-muted">Payload Baru</div>
                <div
                  className={`font-mono font-semibold ${
                    currentPayloadEnd > container.originalFileSize ? "text-err" : "text-fg"
                  }`}
                >
                  {formatBytes(currentPayloadEnd)}
                </div>
              </div>
              <div className="bg-entry-bg border border-border rounded-md px-2.5 py-2">
                <div className="text-muted">Frame Diubah</div>
                <div className="font-mono font-semibold text-fg">{modifiedCount}</div>
              </div>
              <div className="bg-entry-bg border border-border rounded-md px-2.5 py-2">
                <div className="text-muted">Status Trim</div>
                <div className="font-mono font-semibold text-fg">
                  {trimTo512 ? "Trim 512 B" : "Ukuran Asli"}
                </div>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-border">
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="text-xs text-muted mr-1">Fit Mode:</span>
                {FIT_OPTIONS.map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    disabled={busy}
                    onClick={() => setFitMode(opt.id)}
                    className={`px-2.5 py-1 rounded-md text-xs border transition-colors cursor-pointer disabled:opacity-50 ${
                      fitMode === opt.id
                        ? "bg-accent text-accent-fg border-accent font-semibold"
                        : "bg-entry-bg text-fg border-border hover:bg-border/40"
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
              <label className="flex items-center gap-2 text-xs text-fg cursor-pointer">
                <input
                  type="checkbox"
                  checked={trimTo512}
                  onChange={(e) => setTrimTo512(e.target.checked)}
                  className="accent-[var(--accent)]"
                />
                Trim padding ke 512 B
              </label>
            </div>

            <div className="flex flex-wrap gap-2 pt-2 border-t border-border">
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleBuild(false)}
                className="px-3.5 py-2 rounded-md text-xs sm:text-sm border border-border bg-entry-bg hover:bg-border/50 text-fg transition-colors cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
              >
                <Check className="w-3.5 h-3.5" />
                Verifikasi Build
              </button>
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleBuild(true)}
                className="px-4 py-2 rounded-md text-xs sm:text-sm bg-accent text-accent-fg font-semibold hover:opacity-90 transition-opacity cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
              >
                <Save className="w-3.5 h-3.5" />
                Build &amp; Download logo.img
              </button>
              {container.entries.some((e) => e.isBootLogo && e.spec) && (
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => {
                    const firstBoot = container.entries.find((e) => e.isBootLogo);
                    if (firstBoot) handleRequestReplace("boot", firstBoot.index);
                  }}
                  className="px-3.5 py-2 rounded-md text-xs sm:text-sm border border-border bg-entry-bg hover:bg-border/50 text-fg transition-colors cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
                >
                  <ImagePlus className="w-3.5 h-3.5" />
                  Ganti Semua Boot Logo
                </button>
              )}
            </div>
          </>
        )}
      </section>

      {busy && (
        <div className="bg-panel border border-border rounded-lg px-4 py-3 text-xs font-mono text-muted">
          {busyMsg || "Memproses…"}
        </div>
      )}

      {errorMsg && (
        <div className="bg-panel border border-err/50 rounded-lg px-4 py-3 text-xs text-err flex items-start gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{errorMsg}</span>
        </div>
      )}

      {statusMsg && !errorMsg && (
        <div className="bg-panel border border-border rounded-lg px-4 py-3 flex flex-col gap-1">
          <div className="text-xs text-fg flex items-center gap-1.5">
            <Check className="w-3.5 h-3.5 shrink-0" />
            <span>{statusMsg}</span>
          </div>
          {lastSha && (
            <div className="text-[11px] font-mono text-muted break-all">SHA-256: {lastSha}</div>
          )}
        </div>
      )}

      {/* Frame Grid */}
      {container && (
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-sm font-semibold">Frame Kontainer ({filteredEntries.length})</span>
            <div className="flex gap-1.5">
              {(
                [
                  ["all", "Semua"],
                  ["modified", `Diubah (${modifiedCount})`],
                  ["unresolved", "Tanpa Resolusi"],
                ] as Array<[GalleryFilter, string]>
              ).map(([id, label]) => (
                <button
                  key={id}
                  type="button"
                  onClick={() => setFilter(id)}
                  className={`px-2.5 py-1 rounded-md text-xs border transition-colors cursor-pointer ${
                    filter === id
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-muted hover:text-fg border-border"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
            {filteredEntries.map((entry) => {
              const delta = entry.compressedBytes.byteLength - entry.originalCompressedSize;
              return (
                <button
                  key={entry.index}
                  type="button"
                  onClick={() => void openInspector(entry)}
                  className="text-left bg-entry-bg border border-border hover:border-accent/70 rounded-lg overflow-hidden transition-colors cursor-pointer flex flex-col"
                >
                  <div className="aspect-[9/14] w-full bg-black/70 flex items-center justify-center overflow-hidden relative">
                    {thumbs[entry.index] ? (
                      <img
                        src={thumbs[entry.index]}
                        alt={`Frame ${entry.index}`}
                        className="w-full h-full object-contain"
                      />
                    ) : (
                      <span className="text-[11px] font-mono text-muted px-2 text-center">
                        {entry.spec ? "No preview" : `${formatBytes(entry.rawByteSize)} raw`}
                      </span>
                    )}
                    <div className="absolute top-1.5 left-1.5 flex gap-1">
                      <span className="px-1.5 py-0.5 rounded bg-black/75 text-white text-[10px] font-mono">
                        #{entry.index}
                      </span>
                      {entry.isBootLogo && (
                        <span className="px-1.5 py-0.5 rounded bg-white text-black text-[10px] font-semibold">
                          BOOT
                        </span>
                      )}
                      {entry.isModified && (
                        <span className="px-1.5 py-0.5 rounded bg-black/85 text-white border border-white/40 text-[10px] font-semibold">
                          MOD
                        </span>
                      )}
                    </div>
                  </div>
                  <div className="p-2 flex flex-col gap-0.5 text-[11px]">
                    <div className="font-mono text-fg truncate">
                      {entry.spec
                        ? `${entry.spec.width}×${entry.spec.height} · ${entry.spec.pixelFormat}`
                        : "Resolusi manual"}
                    </div>
                    <div className="text-muted font-mono">
                      {formatBytes(entry.compressedBytes.byteLength)}
                      {entry.isModified && delta !== 0 && (
                        <span className="ml-1 text-fg">
                          ({delta > 0 ? "+" : ""}
                          {delta.toLocaleString()} B)
                        </span>
                      )}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Inspector Modal */}
      {inspectedEntry && (
        <div
          className="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4"
          onClick={() => setInspectedIdx(null)}
        >
          <div
            className="w-full max-w-2xl max-h-[90vh] overflow-y-auto bg-panel border border-border rounded-xl p-5 flex flex-col gap-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-2">
              <div>
                <h3 className="text-base font-semibold">
                  Frame #{inspectedEntry.index}{" "}
                  {inspectedEntry.isBootLogo ? "(Boot Logo)" : ""}
                </h3>
                <p className="text-xs font-mono text-muted">
                  Raw: {inspectedEntry.rawByteSize.toLocaleString()} B · Zlib:{" "}
                  {inspectedEntry.compressedBytes.byteLength.toLocaleString()} B
                  {inspectedEntry.spec
                    ? ` · ${inspectedEntry.spec.width}×${inspectedEntry.spec.height} ${pixelFormatLabel(inspectedEntry.spec.pixelFormat)}`
                    : ""}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setInspectedIdx(null)}
                aria-label="Tutup"
                className="p-1.5 rounded hover:bg-entry-bg cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="bg-black/80 rounded-lg border border-border flex items-center justify-center max-h-[45vh] overflow-hidden p-2">
              {fullPreviewUrl ? (
                <img
                  src={fullPreviewUrl}
                  alt={`Frame ${inspectedEntry.index}`}
                  className="max-h-[42vh] w-auto object-contain"
                />
              ) : (
                <span className="text-xs font-mono text-muted py-12">
                  Resolusi belum terdeteksi — pilih atau masukkan dimensi manual di bawah.
                </span>
              )}
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={busy || !inspectedEntry.spec}
                onClick={() => handleRequestReplace("single", inspectedEntry.index)}
                className="px-3.5 py-2 rounded-md text-xs sm:text-sm bg-accent text-accent-fg font-semibold hover:opacity-90 cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
              >
                <ImagePlus className="w-3.5 h-3.5" />
                Ganti Gambar
              </button>
              <button
                type="button"
                disabled={busy || !inspectedEntry.spec}
                onClick={() => void handleExportPng(inspectedEntry)}
                className="px-3.5 py-2 rounded-md text-xs sm:text-sm border border-border bg-entry-bg hover:bg-border/50 text-fg cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
              >
                <Download className="w-3.5 h-3.5" />
                Simpan PNG
              </button>
              {inspectedEntry.isModified && (
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void handleRevertEntry(inspectedEntry)}
                  className="px-3.5 py-2 rounded-md text-xs sm:text-sm border border-border bg-entry-bg hover:bg-border/50 text-fg cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  Kembalikan Asli
                </button>
              )}
            </div>

            {/* Manual Spec Override */}
            <div className="border-t border-border pt-3 flex flex-col gap-2.5">
              <div className="text-xs font-semibold">Override Resolusi &amp; Format Piksel</div>
              {candidates.length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {candidates.map((c) => (
                    <button
                      key={`${c.width}x${c.height}-${c.pixelFormat}`}
                      type="button"
                      onClick={() => {
                        setManualWidth(String(c.width));
                        setManualHeight(String(c.height));
                        setManualFormat(c.pixelFormat);
                      }}
                      className="px-2 py-1 rounded text-[11px] font-mono bg-entry-bg border border-border hover:border-accent cursor-pointer"
                    >
                      {c.width}×{c.height} {c.pixelFormat}
                    </button>
                  ))}
                </div>
              )}
              <div className="grid grid-cols-3 gap-2">
                <input
                  type="number"
                  value={manualWidth}
                  onChange={(e) => setManualWidth(e.target.value)}
                  placeholder="Lebar"
                  className="bg-entry-bg border border-border rounded-md px-2.5 py-1.5 text-xs font-mono"
                />
                <input
                  type="number"
                  value={manualHeight}
                  onChange={(e) => setManualHeight(e.target.value)}
                  placeholder="Tinggi"
                  className="bg-entry-bg border border-border rounded-md px-2.5 py-1.5 text-xs font-mono"
                />
                <select
                  value={manualFormat}
                  onChange={(e) => setManualFormat(e.target.value as PixelFormat)}
                  className="bg-entry-bg border border-border rounded-md px-2.5 py-1.5 text-xs font-mono"
                >
                  {PIXEL_FORMAT_OPTIONS.map((fmt) => (
                    <option key={fmt} value={fmt}>
                      {fmt}
                    </option>
                  ))}
                </select>
              </div>
              <div className="flex items-center justify-between gap-2">
                <label className="flex items-center gap-2 text-xs text-muted cursor-pointer">
                  <input
                    type="checkbox"
                    checked={applyMatching}
                    onChange={(e) => setApplyMatching(e.target.checked)}
                    className="accent-[var(--accent)]"
                  />
                  Terapkan ke semua frame berukuran sama
                </label>
                <button
                  type="button"
                  onClick={() => void handleApplyManualSpec()}
                  className="px-3 py-1.5 rounded-md text-xs border border-border bg-entry-bg hover:bg-border/50 text-fg cursor-pointer"
                >
                  Terapkan
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
