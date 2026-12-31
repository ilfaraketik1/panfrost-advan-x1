import { useMemo, useRef, useState } from "react";
import {
  AlertTriangle,
  Check,
  Code,
  Cpu,
  Save,
  Search,
  Sparkles,
  WrapText,
  X,
} from "lucide-react";
import {
  type ClusterConfig,
  type CpuTopologyState,
  type FdtNode,
  type FdtReserveEntry,
  type VendorBootImage,
  alignDtsText,
  applyTopologyToFdtAst,
  autoTuneCapacities,
  buildConfigsFromSizes,
  compileFdtBinary,
  csramSlotFreqLabel,
  extractCpuTopology,
  formatFdtToDts,
  getPresetsForCores,
  parseFdtBinary,
  parseVendorBoot,
  previewTopologyPlan,
  rebuildDtTable,
  repackVendorBoot,
  sha256Hex,
} from "./dtbEngine.ts";
import { formatBytes } from "./shared.ts";

type DtbSubTab = "cpu" | "dts";

function triggerDownload(bytes: Uint8Array, filename: string) {
  const blob = new Blob([bytes.slice().buffer as ArrayBuffer], { type: "application/octet-stream" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

export default function DtbEditorPage() {
  const [vbImage, setVbImage] = useState<VendorBootImage | null>(null);
  const [fileName, setFileName] = useState("");
  const [selectedEntryIdx, setSelectedEntryIdx] = useState<number>(0);
  const [pendingMulti, setPendingMulti] = useState<VendorBootImage | null>(null);

  const [rootNode, setRootNode] = useState<FdtNode | null>(null);
  const [reservations, setReservations] = useState<FdtReserveEntry[]>([]);
  const [topology, setTopology] = useState<CpuTopologyState | null>(null);
  const [draftClusters, setDraftClusters] = useState<ClusterConfig[]>([]);
  const [customCaps, setCustomCaps] = useState<Record<number, number>>({});
  const [activePresetName, setActivePresetName] = useState<string>("custom");

  const [subTab, setSubTab] = useState<DtbSubTab>("cpu");
  const [dtsText, setDtsText] = useState("");
  const [dtsSearch, setDtsSearch] = useState("");
  const [dtsMatchCase, setDtsMatchCase] = useState(false);
  const [dtsWordWrap, setDtsWordWrap] = useState(false);

  const [busy, setBusy] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [lastSha, setLastSha] = useState<string | null>(null);

  const fileRef = useRef<HTMLInputElement>(null);

  const loadFdtEntry = (image: VendorBootImage, entryIdx: number) => {
    const fdtBytes = image.dtTable ? image.dtTable.entries[entryIdx]?.fdtBytes : image.dtbBytes;
    if (!fdtBytes) throw new Error("DTB entry tidak ditemukan.");
    const parsed = parseFdtBinary(fdtBytes);
    const topo = extractCpuTopology(parsed.rootNode);
    const initCaps: Record<number, number> = {};
    for (const c of topo.cores) {
      const isBig =
        c.microarch.toLowerCase().includes("a76") ||
        c.nodeName.includes("600") ||
        c.nodeName.includes("700") ||
        c.regAddress >= 0x600;
      initCaps[c.index] = c.capacity ?? (isBig ? 1024 : 383);
    }

    setVbImage(image);
    setSelectedEntryIdx(entryIdx);
    setRootNode(parsed.rootNode);
    setReservations(parsed.reservations);
    setTopology(topo);
    setDraftClusters(topo.clusters.map((c) => ({ ...c, cpuIndices: [...c.cpuIndices] })));
    setCustomCaps(initCaps);
    setActivePresetName(topo.clusters.map((c) => c.cpuIndices.length).join("+") || "custom");
    setDtsText(formatFdtToDts(parsed.rootNode));
    setPendingMulti(null);
    setStatusMsg(
      `Berhasil memuat ${topo.model} · ${topo.totalCores} core · ${topo.clusters.length} cluster.`,
    );
  };

  const handleOpenFile = async (file?: File | null) => {
    if (!file) return;
    setBusy(true);
    setErrorMsg(null);
    setStatusMsg(null);
    setLastSha(null);
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const img = await parseVendorBoot(bytes);
      setFileName(file.name);
      if (img.dtTable && img.dtTable.entries.length > 1) {
        setPendingMulti(img);
      } else {
        loadFdtEntry(img, 0);
      }
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
      if (fileRef.current) fileRef.current.value = "";
    }
  };

  const preview = useMemo(() => {
    if (!topology) return null;
    return previewTopologyPlan(draftClusters, topology.cores, topology.controllerInfo);
  }, [topology, draftClusters]);

  const dtsMatches = useMemo(() => {
    if (!dtsSearch.trim()) return 0;
    const hay = dtsMatchCase ? dtsText : dtsText.toLowerCase();
    const needle = dtsMatchCase ? dtsSearch : dtsSearch.toLowerCase();
    let count = 0;
    let pos = 0;
    while (true) {
      const found = hay.indexOf(needle, pos);
      if (found < 0) break;
      count++;
      pos = found + needle.length;
    }
    return count;
  }, [dtsText, dtsSearch, dtsMatchCase]);

  const applyPreset = (sizes: number[], presetName: string) => {
    if (!topology) return;
    const next = buildConfigsFromSizes(sizes, topology.totalCores);
    setDraftClusters(next);
    setActivePresetName(presetName);
    setStatusMsg(`Preset ${presetName} diterapkan ke draft (tekan Apply Topology untuk menulis ke DTB).`);
  };

  const handleAutoCalc = () => {
    if (!topology || !preview) return;
    const tuned = autoTuneCapacities(topology.cores, draftClusters, preview.assignedSlots);
    setCustomCaps(tuned);
    setStatusMsg("Kapasitas EAS (capacity-dmips-mhz) dihitung otomatis berdasarkan slot CSRAM.");
  };

  const assignCoreToCluster = (cpuIdx: number, targetClusterIdx: number) => {
    setDraftClusters((prev) => {
      const next = prev.map((c) => ({
        ...c,
        cpuIndices: c.cpuIndices.filter((i) => i !== cpuIdx),
      }));
      const target = next.find((c) => c.clusterIndex === targetClusterIdx);
      if (target) {
        target.cpuIndices.push(cpuIdx);
        target.cpuIndices.sort((a, b) => a - b);
      }
      return next;
    });
    setActivePresetName("custom");
  };

  const addCluster = () => {
    setDraftClusters((prev) => [
      ...prev,
      { clusterIndex: prev.length, cpuIndices: [], selectedDomainSlot: null },
    ]);
    setActivePresetName("custom");
  };

  const removeLastCluster = () => {
    setDraftClusters((prev) => {
      if (prev.length <= 1) return prev;
      const removed = prev[prev.length - 1];
      const next = prev.slice(0, -1).map((c, i) => ({
        ...c,
        clusterIndex: i,
        cpuIndices: [...c.cpuIndices],
      }));
      next[next.length - 1].cpuIndices = [
        ...next[next.length - 1].cpuIndices,
        ...removed.cpuIndices,
      ].sort((a, b) => a - b);
      return next;
    });
    setActivePresetName("custom");
  };

  const setClusterSlot = (clusterIndex: number, slot: number | null) => {
    setDraftClusters((prev) =>
      prev.map((c) => (c.clusterIndex === clusterIndex ? { ...c, selectedDomainSlot: slot } : c)),
    );
  };

  const handleApplyTopology = () => {
    if (!rootNode || !topology || !preview) return;
    if (preview.errors.length > 0) {
      setErrorMsg(`Tidak bisa menerapkan: ${preview.errors.join("; ")}`);
      return;
    }
    setErrorMsg(null);
    try {
      applyTopologyToFdtAst(
        rootNode,
        draftClusters,
        topology.controllerInfo,
        preview.assignedSlots,
        customCaps,
      );
      const refreshedTopo = extractCpuTopology(rootNode);
      setTopology(refreshedTopo);
      setDtsText(formatFdtToDts(rootNode));
      const shape = draftClusters.map((c) => c.cpuIndices.length).join("+");
      setActivePresetName(shape);
      setStatusMsg(`Topologi ${shape} diterapkan ke Device Tree (${preview.summary}).`);
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    }
  };

  const handleAlignDts = () => {
    const res = alignDtsText(dtsText);
    setDtsText(res.text);
    setStatusMsg(res.changed ? "Indentasi DTS dirapikan." : "Indentasi DTS sudah rapi.");
  };

  const handleBuildAndDownload = async () => {
    if (!vbImage || !rootNode) return;
    setBusy(true);
    setErrorMsg(null);
    setStatusMsg(null);
    try {
      const compiledFdt = compileFdtBinary(rootNode, reservations);
      const newDtbPayload = vbImage.dtTable
        ? rebuildDtTable(vbImage.dtTable, selectedEntryIdx, compiledFdt)
        : compiledFdt;
      const outBytes = repackVendorBoot(vbImage, newDtbPayload);
      const sha = await sha256Hex(outBytes);
      setLastSha(sha);
      const shape =
        draftClusters.length > 0 ? draftClusters.map((c) => c.cpuIndices.length).join("+") : activePresetName;
      const suggested = `${shape || "vendor_boot"}.img`;
      triggerDownload(outBytes, suggested);
      setStatusMsg(
        `Repack selesai → ${suggested} (${formatBytes(outBytes.byteLength)}) · FDT ${(compiledFdt.byteLength / 1024).toFixed(1)} KB.`,
      );
    } catch (e) {
      setErrorMsg(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="contents">
      <p className="text-sm text-muted leading-relaxed -mt-1.5">
        Edit topologi cluster CPU, slot CSRAM cpufreq, dan kapasitas EAS pada{" "}
        <code className="text-fg/90 font-mono text-[13px]">vendor_boot.img</code> (v3/v4) MediaTek
        MT6789 langsung di browser. Diadaptasi dari{" "}
        <a
          href="https://github.com/Anomali1304/DTB_Editor"
          target="_blank"
          rel="noreferrer"
          className="text-fg underline underline-offset-2 hover:opacity-80"
        >
          Anomali1304/DTB_Editor
        </a>{" "}
        — kredit <span className="font-mono text-fg/90">@Anomali1304</span> (Iya, ada apa?).
      </p>

      <input
        ref={fileRef}
        type="file"
        accept=".img,.bin,.dtb,*/*"
        className="hidden"
        onChange={(e) => void handleOpenFile(e.target.files?.[0])}
      />

      <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-sm font-semibold">Input vendor_boot.img (MT6789 v3/v4)</label>
            {vbImage && (
              <span className="text-xs font-mono text-muted">
                v{vbImage.header.headerVersion} · {formatBytes(vbImage.originalFileSize)}
              </span>
            )}
          </div>
          <div className="flex gap-2">
            <input
              type="text"
              readOnly
              value={fileName}
              placeholder="Belum dipilih (magic VNDRBOOT)"
              onClick={() => !busy && fileRef.current?.click()}
              className="flex-1 bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent cursor-pointer"
            />
            <button
              type="button"
              disabled={busy}
              onClick={() => fileRef.current?.click()}
              className="bg-entry-bg hover:bg-border/60 disabled:opacity-50 text-fg border border-border rounded-md px-4 py-2 text-sm transition-colors cursor-pointer shrink-0"
            >
              Browse
            </button>
          </div>
        </div>

        {vbImage && topology && (
          <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-border">
            <div className="text-xs font-mono text-muted">
              Model: <strong className="text-fg">{topology.model}</strong> · {topology.totalCores} core ·{" "}
              {topology.controllerInfo
                ? `${topology.controllerInfo.availableSlots.length} slot CSRAM`
                : "cpu-map only"}
            </div>
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleBuildAndDownload()}
              className="px-4 py-2 rounded-md text-xs sm:text-sm bg-accent text-accent-fg font-semibold hover:opacity-90 cursor-pointer disabled:opacity-50 inline-flex items-center gap-1.5"
            >
              <Save className="w-3.5 h-3.5" />
              Repack &amp; Download ({draftClusters.map((c) => c.cpuIndices.length).join("+") || "dtb"}.img)
            </button>
          </div>
        )}

        {vbImage?.hasAvbFooter && (
          <div className="bg-entry-bg border border-err/50 rounded-md px-3 py-2 text-xs text-err flex items-start gap-2">
            <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
            <span>
              AVB footer terdeteksi — akan dilepas saat repack. Pastikan verifikasi AVB/vbmeta
              sudah dinonaktifkan di perangkat.
            </span>
          </div>
        )}
      </section>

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

      {topology && preview && (
        <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-4">
          {/* Sub tabs */}
          <div className="flex items-center justify-between gap-2 border-b border-border pb-3">
            <div className="flex gap-1 bg-entry-bg border border-border rounded-md p-0.5">
              <button
                type="button"
                onClick={() => setSubTab("cpu")}
                className={`px-3 py-1 rounded text-xs font-medium inline-flex items-center gap-1.5 cursor-pointer ${
                  subTab === "cpu"
                    ? "bg-accent text-accent-fg font-semibold"
                    : "text-muted hover:text-fg"
                }`}
              >
                <Cpu className="w-3.5 h-3.5" />
                CPU Topology
              </button>
              <button
                type="button"
                onClick={() => setSubTab("dts")}
                className={`px-3 py-1 rounded text-xs font-medium inline-flex items-center gap-1.5 cursor-pointer ${
                  subTab === "dts"
                    ? "bg-accent text-accent-fg font-semibold"
                    : "text-muted hover:text-fg"
                }`}
              >
                <Code className="w-3.5 h-3.5" />
                DTS View
              </button>
            </div>
            <span className="text-xs font-mono text-muted">{preview.summary}</span>
          </div>

          {subTab === "cpu" ? (
            <div className="flex flex-col gap-4">
              {/* Quick Presets */}
              <div className="flex flex-col gap-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold">Preset Topologi</span>
                  <button
                    type="button"
                    onClick={handleAutoCalc}
                    className="px-2.5 py-1 rounded text-xs border border-border bg-entry-bg hover:bg-border/50 text-fg cursor-pointer inline-flex items-center gap-1"
                  >
                    <Sparkles className="w-3 h-3" />
                    Auto-Calculate EAS
                  </button>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {getPresetsForCores(topology.totalCores).map((preset) => (
                    <button
                      key={preset.presetName}
                      type="button"
                      onClick={() => applyPreset(preset.sizes, preset.presetName)}
                      className={`px-2.5 py-1 rounded-md text-xs font-mono border cursor-pointer ${
                        activePresetName === preset.presetName
                          ? "bg-accent text-accent-fg border-accent font-semibold"
                          : "bg-entry-bg text-fg border-border hover:bg-border/40"
                      }`}
                    >
                      {preset.label}
                    </button>
                  ))}
                </div>
              </div>

              {/* CSRAM slot reference */}
              {topology.controllerInfo && (
                <div className="bg-entry-bg border border-border rounded-md p-3 text-xs flex flex-col gap-1">
                  <div className="font-semibold text-fg">
                    Controller: <span className="font-mono">{topology.controllerInfo.nodeName}</span>
                  </div>
                  <div className="font-mono text-muted flex flex-wrap gap-x-4 gap-y-0.5">
                    {topology.controllerInfo.availableSlots.map((slot) => (
                      <span key={slot}>{csramSlotFreqLabel(slot)}</span>
                    ))}
                  </div>
                </div>
              )}

              {/* Cluster mapping */}
              <div className="flex flex-col gap-2.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold">Cluster &amp; Slot CSRAM</span>
                  <div className="flex gap-1.5">
                    <button
                      type="button"
                      onClick={addCluster}
                      className="px-2.5 py-1 rounded text-xs border border-border bg-entry-bg hover:bg-border/50 cursor-pointer"
                    >
                      + Cluster
                    </button>
                    {draftClusters.length > 1 && (
                      <button
                        type="button"
                        onClick={removeLastCluster}
                        className="px-2.5 py-1 rounded text-xs border border-border bg-entry-bg hover:bg-border/50 cursor-pointer"
                      >
                        − Hapus Terakhir
                      </button>
                    )}
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                  {draftClusters.map((cl) => (
                    <div
                      key={cl.clusterIndex}
                      className="bg-entry-bg border border-border rounded-md p-3 flex flex-col gap-2"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-semibold font-mono">
                          cluster{cl.clusterIndex} ({cl.cpuIndices.length} core)
                        </span>
                        {topology.controllerInfo && (
                          <select
                            value={cl.selectedDomainSlot ?? ""}
                            onChange={(e) =>
                              setClusterSlot(
                                cl.clusterIndex,
                                e.target.value ? Number(e.target.value) : null,
                              )
                            }
                            className="bg-panel border border-border rounded px-2 py-0.5 text-[11px] font-mono"
                          >
                            <option value="">
                              Auto (
                              {preview.assignedSlots[cl.clusterIndex] !== undefined
                                ? `0x${preview.assignedSlots[cl.clusterIndex].toString(16)}`
                                : "-"}
                              )
                            </option>
                            {topology.controllerInfo.availableSlots.map((slot) => (
                              <option key={slot} value={slot}>
                                {csramSlotFreqLabel(slot)}
                              </option>
                            ))}
                          </select>
                        )}
                      </div>
                      <div className="flex flex-wrap gap-1">
                        {cl.cpuIndices.length === 0 ? (
                          <span className="text-[11px] text-muted italic">(kosong)</span>
                        ) : (
                          cl.cpuIndices.map((idx) => (
                            <span
                              key={idx}
                              className="px-1.5 py-0.5 rounded bg-panel border border-border text-[11px] font-mono"
                            >
                              CPU{idx}
                            </span>
                          ))
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {/* Per-core assignment & EAS capacity */}
              <div className="flex flex-col gap-2">
                <span className="text-xs font-semibold">Core Mapping &amp; EAS Capacity</span>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {topology.cores.map((core) => {
                    const currentCluster =
                      draftClusters.find((c) => c.cpuIndices.includes(core.index))?.clusterIndex ?? 0;
                    const cap = customCaps[core.index] ?? core.capacity ?? 383;
                    return (
                      <div
                        key={core.index}
                        className="bg-entry-bg border border-border rounded-md px-3 py-2 flex items-center justify-between gap-2 text-xs"
                      >
                        <div className="min-w-0">
                          <div className="font-mono font-semibold text-fg">
                            CPU{core.index}{" "}
                            <span className="text-muted font-normal">({core.nodeName})</span>
                          </div>
                          <div className="text-[10px] font-mono text-muted truncate">
                            {core.microarch || "unknown"}
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <select
                            value={currentCluster}
                            onChange={(e) => assignCoreToCluster(core.index, Number(e.target.value))}
                            className="bg-panel border border-border rounded px-1.5 py-1 text-[11px] font-mono"
                          >
                            {draftClusters.map((cl) => (
                              <option key={cl.clusterIndex} value={cl.clusterIndex}>
                                C{cl.clusterIndex}
                              </option>
                            ))}
                          </select>
                          <input
                            type="number"
                            min={100}
                            max={1024}
                            value={cap}
                            onChange={(e) =>
                              setCustomCaps((prev) => ({
                                ...prev,
                                [core.index]: Number.parseInt(e.target.value, 10) || 0,
                              }))
                            }
                            aria-label={`EAS capacity CPU${core.index}`}
                            className="w-16 bg-panel border border-border rounded px-1.5 py-1 text-[11px] font-mono text-right"
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Validation messages */}
              {preview.errors.length > 0 && (
                <div className="bg-entry-bg border border-err/50 rounded-md p-3 text-xs text-err flex flex-col gap-1">
                  {preview.errors.map((err, i) => (
                    <div key={i}>• {err}</div>
                  ))}
                </div>
              )}
              {preview.warnings.length > 0 && (
                <div className="bg-entry-bg border border-border rounded-md p-3 text-xs text-muted flex flex-col gap-1">
                  {preview.warnings.map((w, i) => (
                    <div key={i}>⚠ {w}</div>
                  ))}
                </div>
              )}

              <button
                type="button"
                disabled={preview.errors.length > 0 || busy}
                onClick={handleApplyTopology}
                className="w-full py-2.5 rounded-md text-sm bg-accent text-accent-fg font-semibold hover:opacity-90 disabled:opacity-50 cursor-pointer"
              >
                {preview.errors.length > 0 ? "Perbaiki Konflik Terlebih Dahulu" : "Apply Topology ke DTB"}
              </button>
            </div>
          ) : (
            <div className="flex flex-col gap-2.5">
              <div className="flex flex-wrap items-center gap-2">
                <div className="flex-1 min-w-[180px] relative">
                  <Search className="w-3.5 h-3.5 text-muted absolute left-2.5 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    value={dtsSearch}
                    onChange={(e) => setDtsSearch(e.target.value)}
                    placeholder="Cari di DTS…"
                    className="w-full bg-entry-bg border border-border rounded-md pl-8 pr-2.5 py-1.5 text-xs font-mono"
                  />
                </div>
                {dtsSearch && (
                  <span className="text-[11px] font-mono text-muted">{dtsMatches} match</span>
                )}
                <button
                  type="button"
                  onClick={() => setDtsMatchCase((v) => !v)}
                  className={`px-2 py-1.5 rounded text-[11px] font-mono border cursor-pointer ${
                    dtsMatchCase
                      ? "bg-accent text-accent-fg border-accent"
                      : "bg-entry-bg text-muted border-border"
                  }`}
                >
                  Aa
                </button>
                <button
                  type="button"
                  onClick={() => setDtsWordWrap((v) => !v)}
                  className={`px-2 py-1.5 rounded text-[11px] border cursor-pointer inline-flex items-center gap-1 ${
                    dtsWordWrap
                      ? "bg-accent text-accent-fg border-accent"
                      : "bg-entry-bg text-muted border-border"
                  }`}
                >
                  <WrapText className="w-3.5 h-3.5" />
                  Wrap
                </button>
                <button
                  type="button"
                  onClick={handleAlignDts}
                  className="px-2.5 py-1.5 rounded text-[11px] border border-border bg-entry-bg hover:bg-border/50 text-fg cursor-pointer"
                >
                  Align Syntax
                </button>
              </div>
              <textarea
                readOnly
                value={dtsText}
                spellCheck={false}
                className={`w-full h-[460px] bg-entry-bg border border-border rounded-md p-3 text-xs font-mono leading-relaxed text-fg focus:outline-none ${
                  dtsWordWrap ? "whitespace-pre-wrap" : "whitespace-pre overflow-x-auto"
                }`}
              />
              <div className="text-[11px] text-muted font-mono">
                {dtsText.split("\n").length} baris (DTS di-generate langsung dari AST FDT yang akan direpack)
              </div>
            </div>
          )}
        </section>
      )}

      {/* Multi-DTB Entry Picker Modal */}
      {pendingMulti && pendingMulti.dtTable && (
        <div
          className="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4"
          onClick={() => setPendingMulti(null)}
        >
          <div
            className="w-full max-w-md bg-panel border border-border rounded-xl p-5 flex flex-col gap-3"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between">
              <h3 className="text-base font-semibold">Pilih Entry DTB</h3>
              <button
                type="button"
                onClick={() => setPendingMulti(null)}
                className="p-1 rounded hover:bg-entry-bg cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="flex flex-col gap-2 max-h-[60vh] overflow-y-auto">
              {pendingMulti.dtTable.entries.map((entry) => (
                <button
                  key={entry.index}
                  type="button"
                  onClick={() => loadFdtEntry(pendingMulti, entry.index)}
                  className="text-left px-3 py-2.5 rounded-md bg-entry-bg border border-border hover:border-accent text-xs font-mono cursor-pointer"
                >
                  {entry.label}
                </button>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
