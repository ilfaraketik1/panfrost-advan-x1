import { useEffect, useRef, useState } from "react";
import { AlertTriangle, Download, RotateCcw } from "lucide-react";
import {
  KO_NAME,
  MAX_REFRESH_HZ,
  MAX_REFRESH_HZ_K618,
  MIN_REFRESH_HZ,
  MIN_REFRESH_HZ_K618,
  type RefreshPatchResult,
  type VendorBootContext,
  analyzeVendorBoot,
  getRefreshLimits,
  patchVendorBoot,
} from "./refreshPatcher.ts";
import { formatBytes } from "./shared.ts";

type SlotMode = "3" | "4" | "5";
type SlotTuple = [string, string, string, string, string];

const PRESETS_3: Array<{ label: string; hz: [number, number, number] }> = [
  { label: "60 / 90 / 120 Hz (Stok)", hz: [60, 90, 120] },
  { label: "60 / 120 / 144 Hz", hz: [60, 120, 144] },
  { label: "90 / 120 / 144 Hz", hz: [90, 120, 144] },
  { label: "60 / 120 / 165 Hz", hz: [60, 120, 165] },
];

const PRESETS_4: Array<{ label: string; hz: [number, number, number, number] }> = [
  { label: "30 / 60 / 90 / 120 Hz", hz: [60, 90, 120, 30] },
  { label: "30 / 60 / 120 / 144 Hz", hz: [60, 120, 144, 30] },
  { label: "45 / 60 / 90 / 120 Hz", hz: [60, 90, 120, 45] },
];

const PRESETS_5: Array<{ label: string; hz: [number, number, number, number, number] }> = [
  { label: "30 / 60 / 90 / 120 / 144 Hz", hz: [60, 90, 120, 30, 144] },
  { label: "30 / 60 / 90 / 120 / 165 Hz", hz: [60, 90, 120, 30, 165] },
  { label: "45 / 60 / 90 / 120 / 144 Hz", hz: [60, 90, 120, 45, 144] },
];

function getOrderedCurrentHz(ctx: VendorBootContext): number[] {
  if (ctx.slotMode === 5) return [ctx.curFourHz, ...ctx.cur, ctx.curFiveHz];
  if (ctx.slotMode === 4) return [ctx.curFourHz, ...ctx.cur];
  return [...ctx.cur];
}

export default function RefreshPatcherPage() {
  const [inputFile, setInputFile] = useState<File | null>(null);
  const [ctx, setCtx] = useState<VendorBootContext | null>(null);
  const [slotMode, setSlotMode] = useState<SlotMode>("3");
  // Internal order matches patchVendorBoot: [slot1, slot2, slot3, slot0, slot4]
  const [slots, setSlots] = useState<SlotTuple>(["60", "90", "120", "30", "144"]);
  const [bootMode, setBootMode] = useState<"auto" | 0 | 1 | 2 | 3 | 4>("auto");
  const [outputName, setOutputName] = useState("");
  const [busy, setBusy] = useState(false);
  const [progress, setProgress] = useState(0);
  const [stageLabel, setStageLabel] = useState("");
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [logLines, setLogLines] = useState<string[]>([]);
  const [doneState, setDoneState] = useState<{
    result: RefreshPatchResult;
    fileName: string;
    url: string;
  } | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const logEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    logEndRef.current?.scrollIntoView({ behavior: "instant" });
  }, [logLines]);

  useEffect(() => {
    return () => {
      if (doneState?.url) {
        URL.revokeObjectURL(doneState.url);
      }
    };
  }, [doneState]);

  const appendLog = (line: string) => {
    setLogLines((prev) => [...prev, line]);
  };

  const limits = getRefreshLimits(ctx);

  const buildFilename = (
    mode: SlotMode,
    nextSlots: SlotTuple,
    targetCtx: VendorBootContext | null = ctx,
  ): string => {
    const targetLimits = getRefreshLimits(targetCtx);
    const prefix = targetCtx?.isKernel618 ? "vendor_boot_advanx1_6_18" : "vendor_boot_advanx1";
    const ordered =
      mode === "5"
        ? [nextSlots[3], nextSlots[0], nextSlots[1], nextSlots[2], nextSlots[4]]
        : mode === "4"
          ? [nextSlots[3], nextSlots[0], nextSlots[1], nextSlots[2]]
          : [nextSlots[0], nextSlots[1], nextSlots[2]];
    const nums = ordered.map((v) => Number(v));
    if (nums.every((n) => Number.isInteger(n) && n >= targetLimits.min && n <= targetLimits.max)) {
      return `${prefix}_${nums.join("-")}hz.img`;
    }
    return `${prefix}_oc.img`;
  };

  const handleSelectFile = async (file: File | undefined) => {
    if (!file) return;
    setInputFile(file);
    setCtx(null);
    setDoneState(null);
    setErrorMsg(null);
    setProgress(15);
    setStageLabel("Menganalisis vendor_boot.img...");
    setLogLines([`Membaca ${file.name} (${formatBytes(file.size)}) secara lokal di browser...`]);
    setBusy(true);

    await new Promise((r) => setTimeout(r, 20));
    try {
      const buf = await file.arrayBuffer();
      const parsed = analyzeVendorBoot(buf);
      const detectedMode: SlotMode = String(parsed.slotMode) as SlotMode;
      const nextSlots: SlotTuple = [
        String(parsed.cur[0]),
        String(parsed.cur[1]),
        String(parsed.cur[2]),
        String(parsed.curFourHz),
        String(parsed.curFiveHz),
      ];
      setCtx(parsed);
      setSlotMode(detectedMode);
      setSlots(nextSlots);
      setBootMode("auto");
      setOutputName(buildFilename(detectedMode, nextSlots, parsed));
      setProgress(0);
      setStageLabel("");

      const currentOrder = getOrderedCurrentHz(parsed);
      appendLog(
        `OK: header vendor_boot v4 Advan X1 terdeteksi (${formatBytes(parsed.img.length)})`,
      );
      appendLog(
        `Modul panel: ${KO_NAME} (kernel ${parsed.kernelLabel}, ${parsed.koLen.toLocaleString()} byte, ${detectedMode} slot)`,
      );
      appendLog(
        `Mode saat ini: ${currentOrder.join(" / ")} Hz · Rentang Hz: ${parsed.profile.minHz}–${parsed.profile.maxHz} Hz · Footer AVB: ${parsed.hasAvbFooter ? "ada" : "tidak ada"}`,
      );
    } catch (err) {
      const msg = (err as Error).message || "Gagal membaca vendor_boot.img.";
      setErrorMsg(msg);
      setProgress(0);
      setStageLabel("");
      appendLog(`FAILED: ${msg}`);
    } finally {
      setBusy(false);
    }
  };

  const handleModeChange = (nextMode: SlotMode) => {
    setSlotMode(nextMode);
    const maxLen = Number(nextMode);
    if (bootMode !== "auto" && bootMode >= maxLen) {
      setBootMode("auto");
    }
    setDoneState(null);
    setErrorMsg(null);
    setOutputName(buildFilename(nextMode, slots));
  };

  const updateSlot = (index: 0 | 1 | 2 | 3 | 4, rawValue: string) => {
    let clean = rawValue.replace(/\D/g, "").slice(0, 3);
    if (clean !== "" && Number(clean) > limits.max) {
      clean = String(limits.max);
    }
    setSlots((prev) => {
      const next: SlotTuple = [prev[0], prev[1], prev[2], prev[3], prev[4]];
      next[index] = clean;
      if (ctx) {
        setOutputName(buildFilename(slotMode, next, ctx));
      }
      return next;
    });
  };

  const applyPreset3 = (hz: [number, number, number]) => {
    const next: SlotTuple = [
      String(hz[0]),
      String(hz[1]),
      String(hz[2]),
      slots[3] || "30",
      slots[4] || "144",
    ];
    setSlots(next);
    setOutputName(buildFilename("3", next));
    setErrorMsg(null);
  };

  const applyPreset4 = (hz: [number, number, number, number]) => {
    const next: SlotTuple = [
      String(hz[0]),
      String(hz[1]),
      String(hz[2]),
      String(hz[3]),
      slots[4] || "144",
    ];
    setSlots(next);
    setOutputName(buildFilename("4", next));
    setErrorMsg(null);
  };

  const applyPreset5 = (hz: [number, number, number, number, number]) => {
    const next: SlotTuple = [
      String(hz[0]),
      String(hz[1]),
      String(hz[2]),
      String(hz[3]),
      String(hz[4]),
    ];
    setSlots(next);
    setOutputName(buildFilename("5", next));
    setErrorMsg(null);
  };

  const resetToDetected = () => {
    if (!ctx) return;
    const mode: SlotMode = String(ctx.slotMode) as SlotMode;
    const next: SlotTuple = [
      String(ctx.cur[0]),
      String(ctx.cur[1]),
      String(ctx.cur[2]),
      String(ctx.curFourHz),
      String(ctx.curFiveHz),
    ];
    setSlotMode(mode);
    setSlots(next);
    setBootMode("auto");
    setOutputName(buildFilename(mode, next));
    setErrorMsg(null);
  };

  const runPatch = async () => {
    if (busy || !ctx) return;
    const hz =
      slotMode === "5"
        ? ([
            Number(slots[0]),
            Number(slots[1]),
            Number(slots[2]),
            Number(slots[3]),
            Number(slots[4]),
          ] as [number, number, number, number, number])
        : slotMode === "4"
          ? ([Number(slots[0]), Number(slots[1]), Number(slots[2]), Number(slots[3])] as [
              number,
              number,
              number,
              number,
            ])
          : ([Number(slots[0]), Number(slots[1]), Number(slots[2])] as [number, number, number]);

    if (hz.some((h) => !Number.isInteger(h) || h < limits.min || h > limits.max)) {
      setErrorMsg(
        `Semua slot refresh rate kernel ${ctx.kernelLabel} harus berupa bilangan bulat antara ${limits.min} sampai ${limits.max} Hz.`,
      );
      return;
    }
    if (new Set(hz).size !== hz.length) {
      setErrorMsg("Semua angka refresh rate harus berbeda satu sama lain.");
      return;
    }

    const orderedDisplay =
      slotMode === "5"
        ? [hz[3], hz[0], hz[1], hz[2], hz[4]]
        : slotMode === "4"
          ? [hz[3], hz[0], hz[1], hz[2]]
          : [...hz];
    const defaultName = buildFilename(slotMode, slots, ctx);
    const fileName = (outputName.trim() || defaultName).replace(/[^a-zA-Z0-9._-]/g, "_");

    setBusy(true);
    setErrorMsg(null);
    setDoneState(null);
    setProgress(35);
    setStageLabel("Memodifikasi timing & mengemas ulang LZ4...");

    const prevOrder = getOrderedCurrentHz(ctx);
    setLogLines([
      `target: Advan X1 panel ICNL9922 (BOE678) · kernel ${ctx.kernelLabel} · ${slotMode} slot`,
      `mode asli: ${prevOrder.join(" / ")} Hz (${ctx.slotMode} slot) -> target: ${orderedDisplay.join(" / ")} Hz (${slotMode} slot)`,
    ]);

    await new Promise((r) => setTimeout(r, 20));
    try {
      const result = patchVendorBoot(ctx, hz, (line) => appendLog(line), bootMode);
      setProgress(90);
      setStageLabel("Menyiapkan file hasil...");
      const blobCopy = new Uint8Array(result.out);
      const url = URL.createObjectURL(new Blob([blobCopy], { type: "application/octet-stream" }));
      setDoneState({ result, fileName, url });
      setProgress(100);
      setStageLabel("Selesai");

      appendLog("");
      appendLog(`SELESAI — Mode baru: ${result.orderedHz.join(" / ")} Hz`);
      for (const v of result.info) {
        appendLog(
          `  ${v.slotLabel}: ${v.hz} Hz | VFP ${v.vfp} | clock mode ${v.clock.toLocaleString()} kHz${
            v.vfp > 4095 ? " (peringatan: VFP > 4095)" : ""
          }`,
        );
      }
      const dr = result.info[0].dr;
      appendLog(
        `  Data rate DSI: ${dr} Mbps (PLL ${Math.round(dr / 2)})${
          result.factor > 1 ? " → dinaikkan di semua slot" : " (bawaan stok)"
        }`,
      );
      appendLog(`  Mode boot aktif: ${result.bootHz} Hz (${result.bootSlotLabel} → Slot 1 fisik)`);
      appendLog(`Flash via fastboot: fastboot flash vendor_boot ${fileName}`);
    } catch (err) {
      const msg = (err as Error).message || "Patch vendor_boot gagal.";
      setErrorMsg(msg);
      setProgress(0);
      setStageLabel("");
      appendLog("");
      appendLog(`FAILED: ${msg}`);
    } finally {
      setBusy(false);
    }
  };

  const slotItems: Array<{ idx: 0 | 1 | 2 | 3 | 4; title: string; subtitle: string }> =
    slotMode === "5" && ctx
      ? [
          { idx: 3, title: "Slot 0", subtitle: `Tambahan (awal ${ctx.curFourHz} Hz)` },
          { idx: 0, title: "Slot 1", subtitle: `Asli ${ctx.cur[0]} Hz (boot)` },
          { idx: 1, title: "Slot 2", subtitle: `Asli ${ctx.cur[1]} Hz` },
          { idx: 2, title: "Slot 3", subtitle: `Asli ${ctx.cur[2]} Hz` },
          { idx: 4, title: "Slot 4", subtitle: `Tambahan (awal ${ctx.curFiveHz} Hz)` },
        ]
      : slotMode === "4" && ctx
        ? [
            { idx: 3, title: "Slot 0", subtitle: `Tambahan (awal ${ctx.curFourHz} Hz)` },
            { idx: 0, title: "Slot 1", subtitle: `Asli ${ctx.cur[0]} Hz (boot)` },
            { idx: 1, title: "Slot 2", subtitle: `Asli ${ctx.cur[1]} Hz` },
            { idx: 2, title: "Slot 3", subtitle: `Asli ${ctx.cur[2]} Hz` },
          ]
        : ctx
          ? [
              { idx: 0, title: "Slot 1", subtitle: `Asli ${ctx.cur[0]} Hz (boot)` },
              { idx: 1, title: "Slot 2", subtitle: `Asli ${ctx.cur[1]} Hz` },
              { idx: 2, title: "Slot 3", subtitle: `Asli ${ctx.cur[2]} Hz` },
            ]
          : [];

  return (
    <>
      <p className="text-sm text-muted leading-relaxed -mt-1.5">
        Ubah mode refresh rate panel <strong className="text-fg font-medium">ICNL9922 (BOE678)</strong>{" "}
        pada <code className="text-fg/90 font-mono text-[13px]">vendor_boot.img</code> v4 Advan X1
        (deteksi otomatis <strong className="text-fg font-medium">kernel 5.10 &amp; 6.18</strong>;{" "}
        <code className="text-fg/90 font-mono text-[12px]">3 slot</code>,{" "}
        <code className="text-fg/90 font-mono text-[12px]">4 slot</code>, atau{" "}
        <code className="text-fg/90 font-mono text-[12px]">5 slot</code>; rentang{" "}
        <code className="text-fg/90 font-mono text-[12px]">
          {MIN_REFRESH_HZ}–{MAX_REFRESH_HZ} Hz
        </code>{" "}
        untuk 5.10 atau{" "}
        <code className="text-fg/90 font-mono text-[12px]">
          {MIN_REFRESH_HZ_K618}–{MAX_REFRESH_HZ_K618} Hz
        </code>{" "}
        untuk 6.18). Semua proses berjalan langsung di browser — file tidak diunggah ke server.
      </p>

      {/* File picker & slot controls */}
      <section className="bg-md-surface-low border border-md-outline-variant rounded-2xl p-4 flex flex-col gap-3.5">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-sm font-semibold">Input vendor_boot.img (Advan X1 v4)</label>
            {inputFile && (
              <span className="text-xs font-mono text-muted">
                {formatBytes(inputFile.size)}
                {ctx ? ` · Kernel ${ctx.kernelLabel} · ${getOrderedCurrentHz(ctx).join("/")} Hz` : ""}
              </span>
            )}
          </div>
          <div className="flex gap-2">
            <input
              type="text"
              readOnly
              value={inputFile ? inputFile.name : ""}
              placeholder="Belum dipilih (vendor_boot.img header v4)"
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

        {ctx && (
          <>
            <div className="flex flex-col gap-2.5 pt-2 border-t border-border">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <span className="text-sm font-semibold">Jumlah Slot Mode</span>
                <button
                  type="button"
                  disabled={busy}
                  onClick={resetToDetected}
                  className="inline-flex items-center gap-1 text-xs text-muted hover:text-fg disabled:opacity-50 cursor-pointer"
                >
                  <RotateCcw className="w-3 h-3" />
                  Reset asli ({ctx.slotMode} slot)
                </button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => handleModeChange("3")}
                  className={`px-3 py-2 rounded-md text-xs border transition-colors cursor-pointer disabled:opacity-50 ${
                    slotMode === "3"
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  3 Slot (60/90/120)
                </button>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => handleModeChange("4")}
                  className={`px-3 py-2 rounded-md text-xs border transition-colors cursor-pointer disabled:opacity-50 ${
                    slotMode === "4"
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  4 Slot (30/60/90/120)
                </button>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => handleModeChange("5")}
                  className={`px-3 py-2 rounded-md text-xs border transition-colors cursor-pointer disabled:opacity-50 ${
                    slotMode === "5"
                      ? "bg-accent text-accent-fg border-accent font-semibold"
                      : "bg-entry-bg text-fg border-border hover:bg-border/40"
                  }`}
                >
                  5 Slot (30/60/90/120/144)
                </button>
              </div>

              <div
                className={`grid grid-cols-1 gap-2.5 pt-0.5 ${
                  slotMode === "4" ? "sm:grid-cols-2" : "sm:grid-cols-3"
                }`}
              >
                {slotItems.map((item) => (
                  <label
                    key={item.idx}
                    className="bg-entry-bg border border-border rounded-md px-3 py-2.5 flex items-center justify-between gap-2"
                  >
                    <span className="flex flex-col">
                      <span className="text-xs font-semibold text-fg">{item.title}</span>
                      <span className="text-[11px] font-mono text-muted">{item.subtitle}</span>
                    </span>
                    <span className="flex items-center gap-1.5">
                      <input
                        type="number"
                        inputMode="numeric"
                        min={limits.min}
                        max={limits.max}
                        disabled={busy}
                        value={slots[item.idx]}
                        onChange={(e) => updateSlot(item.idx, e.target.value)}
                        className="w-16 bg-panel text-fg border border-border rounded px-2 py-1 text-sm font-mono text-center focus:outline-none focus:border-accent disabled:opacity-50"
                      />
                      <span className="text-xs font-mono text-muted">Hz</span>
                    </span>
                  </label>
                ))}
              </div>

              <div className="flex flex-wrap gap-1.5 pt-0.5">
                {slotMode === "3"
                  ? PRESETS_3.map((preset) => (
                      <button
                        key={preset.label}
                        type="button"
                        disabled={busy}
                        onClick={() => applyPreset3(preset.hz)}
                        className="px-2.5 py-1 rounded-md text-xs font-mono border border-border bg-entry-bg text-fg hover:bg-border/40 disabled:opacity-50 transition-colors cursor-pointer"
                      >
                        {preset.label}
                      </button>
                    ))
                  : slotMode === "4"
                    ? PRESETS_4.map((preset) => (
                        <button
                          key={preset.label}
                          type="button"
                          disabled={busy}
                          onClick={() => applyPreset4(preset.hz)}
                          className="px-2.5 py-1 rounded-md text-xs font-mono border border-border bg-entry-bg text-fg hover:bg-border/40 disabled:opacity-50 transition-colors cursor-pointer"
                        >
                          {preset.label}
                        </button>
                      ))
                    : PRESETS_5.map((preset) => (
                        <button
                          key={preset.label}
                          type="button"
                          disabled={busy}
                          onClick={() => applyPreset5(preset.hz)}
                          className="px-2.5 py-1 rounded-md text-xs font-mono border border-border bg-entry-bg text-fg hover:bg-border/40 disabled:opacity-50 transition-colors cursor-pointer"
                        >
                          {preset.label}
                        </button>
                      ))}
              </div>

              <label
                htmlFor="refresh-boot-mode"
                className="flex flex-wrap items-center justify-between gap-2 pt-1.5 border-t border-border/70"
              >
                <span className="flex flex-col">
                  <span className="text-xs font-semibold text-fg">Mode boot (animasi boot)</span>
                  <span className="text-[11px] text-muted">
                    Dipasang ke Slot 1 fisik panel saat HP menyala
                  </span>
                </span>
                <select
                  id="refresh-boot-mode"
                  disabled={busy}
                  value={String(bootMode)}
                  onChange={(e) => {
                    const v = e.target.value;
                    setBootMode(v === "auto" ? "auto" : (Number(v) as 0 | 1 | 2 | 3 | 4));
                  }}
                  className="bg-entry-bg text-fg border border-border rounded-md px-2.5 py-1.5 text-xs font-mono focus:outline-none focus:border-accent disabled:opacity-50"
                >
                  <option value="auto">Otomatis (≥30 Hz, paling dekat 60)</option>
                  {slotItems.map((item) => (
                    <option key={item.idx} value={String(item.idx)}>
                      {item.title} ({slots[item.idx] || "—"} Hz)
                    </option>
                  ))}
                </select>
              </label>

              <p className="text-xs text-muted leading-relaxed">
                Semua angka harus berbeda ({limits.min}–{limits.max} Hz · kernel {ctx.kernelLabel}).
                Mode boot dipilih terpisah di atas, jadi Slot 1 boleh diset ke Hz rendah tanpa membuat
                animasi boot patah-patah.{" "}
                {ctx.isKernel618 && slotMode === "5" && (
                  <>
                    Untuk kernel 6.18 mode 5 slot: Slot 3 fisik harus lebih tinggi dari Slot 1 &amp;
                    Slot 2 fisik, dan Slot 4 tambahan (tertinggi) harus di atas Slot 3 fisik.{" "}
                  </>
                )}
                Di atas ±120 Hz, clock, PLL, dan data rate DSI dinaikkan di semua slot (overclock).
                Simpan <code className="font-mono text-fg/80">vendor_boot.img</code> asli untuk
                cadangan.
              </p>
            </div>

            <div className="flex flex-col gap-1.5 pt-2 border-t border-border">
              <label htmlFor="refresh-output-name" className="text-sm font-semibold">
                Output vendor_boot.img
              </label>
              <input
                id="refresh-output-name"
                type="text"
                disabled={busy}
                value={outputName}
                onChange={(e) => setOutputName(e.target.value)}
                placeholder="vendor_boot_advanx1_60-120-144hz.img"
                className="w-full bg-entry-bg text-entry-fg placeholder:text-muted border border-border rounded-md px-3 py-2 text-sm font-mono focus:outline-none focus:border-accent disabled:opacity-50"
              />
            </div>
          </>
        )}
      </section>

      {/* Primary Patch action */}
      <button
        type="button"
        disabled={busy || !ctx}
        onClick={() => void runPatch()}
        className="w-full bg-accent text-accent-fg hover:opacity-90 disabled:bg-panel disabled:text-muted disabled:border disabled:border-border font-semibold text-sm rounded-md py-3 transition-opacity cursor-pointer disabled:cursor-not-allowed"
      >
        {busy
          ? stageLabel
            ? `Memproses — ${stageLabel}`
            : "Memproses…"
          : "Patch vendor_boot.img (OC Panel)"}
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
              <div className="font-semibold">Image vendor_boot OC panel siap diunduh</div>
              <div className="text-xs text-muted font-mono mt-0.5">
                {doneState.fileName} · {formatBytes(doneState.result.out.length)} · Kernel{" "}
                {doneState.result.kernelLabel} · {doneState.result.slotMode} slot ·{" "}
                {doneState.result.orderedHz.join("/")} Hz · Boot {doneState.result.bootHz} Hz · DSI{" "}
                {doneState.result.info[0].dr} Mbps · AVB{" "}
                {doneState.result.hasAvbFooter ? "dipertahankan" : "tanpa footer"}
              </div>
            </div>
            <a
              href={doneState.url}
              download={doneState.fileName}
              className="inline-flex items-center gap-2 bg-accent text-accent-fg hover:opacity-90 font-semibold text-sm px-4 py-2 rounded-md transition-opacity"
            >
              <Download className="w-4 h-4" />
              Unduh {doneState.fileName}
            </a>
          </div>
          <div className="bg-log-bg border border-border rounded-md p-2.5 font-mono text-xs text-log-fg overflow-x-auto space-y-1">
            <div className="text-muted"># Flash via fastboot (simpan backup vendor_boot stok!):</div>
            <div>fastboot flash vendor_boot {doneState.fileName}</div>
            <div>fastboot reboot</div>
          </div>
        </section>
      )}

      {/* Log console */}
      <section className="flex-1 min-h-[220px] max-h-[380px] bg-md-surface-lowest border border-md-outline-variant rounded-2xl overflow-y-auto p-3 font-mono text-xs leading-5 text-log-fg">
        {logLines.length === 0 ? (
          <span className="text-muted">Log proses OC panel (vendor_boot) akan muncul di sini.</span>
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
