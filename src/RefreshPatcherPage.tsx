import { useEffect, useRef, useState } from "react";
import { AlertTriangle, Download, RotateCcw } from "lucide-react";
import {
  KO_NAME,
  type RefreshPatchResult,
  type VendorBootContext,
  analyzeVendorBoot,
  patchVendorBoot,
} from "./refreshPatcher.ts";
import { formatBytes } from "./shared.ts";

const PRESETS: Array<{ label: string; hz: [number, number, number] }> = [
  { label: "60 / 90 / 120 Hz (Stok)", hz: [60, 90, 120] },
  { label: "60 / 120 / 144 Hz", hz: [60, 120, 144] },
  { label: "90 / 120 / 144 Hz", hz: [90, 120, 144] },
  { label: "60 / 120 / 165 Hz", hz: [60, 120, 165] },
];

export default function RefreshPatcherPage() {
  const [inputFile, setInputFile] = useState<File | null>(null);
  const [ctx, setCtx] = useState<VendorBootContext | null>(null);
  const [slots, setSlots] = useState<[string, string, string]>(["60", "90", "120"]);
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
      setCtx(parsed);
      setSlots([String(parsed.cur[0]), String(parsed.cur[1]), String(parsed.cur[2])]);
      setOutputName(`vendor_boot_${parsed.cur.join("-")}hz.img`);
      setProgress(0);
      setStageLabel("");
      appendLog(`OK: header vendor_boot v4 terdeteksi (${formatBytes(parsed.img.length)})`);
      appendLog(`Modul panel: ${KO_NAME}`);
      appendLog(
        `Mode saat ini: ${parsed.cur.join(" / ")} Hz · Footer AVB: ${parsed.hasAvbFooter ? "ada" : "tidak ada"}`,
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

  const updateSlot = (index: 0 | 1 | 2, rawValue: string) => {
    const clean = rawValue.replace(/\D/g, "").slice(0, 3);
    setSlots((prev) => {
      const next: [string, string, string] = [prev[0], prev[1], prev[2]];
      next[index] = clean;
      if (ctx) {
        const parsed = next.map((v) => (v ? Number(v) : 0));
        if (parsed.every((v) => v >= 1 && v <= 240)) {
          setOutputName(`vendor_boot_${parsed.join("-")}hz.img`);
        }
      }
      return next;
    });
  };

  const applyPreset = (hz: [number, number, number]) => {
    setSlots([String(hz[0]), String(hz[1]), String(hz[2])]);
    setOutputName(`vendor_boot_${hz.join("-")}hz.img`);
    setErrorMsg(null);
  };

  const runPatch = async () => {
    if (busy || !ctx) return;
    const hz = [Number(slots[0]), Number(slots[1]), Number(slots[2])] as [number, number, number];
    if (hz.some((h) => !Number.isInteger(h) || h < 1 || h > 240)) {
      setErrorMsg("Semua slot refresh rate harus berupa bilangan bulat antara 1 sampai 240 Hz.");
      return;
    }
    if (new Set(hz).size !== 3) {
      setErrorMsg("Tiga angka refresh rate harus berbeda satu sama lain.");
      return;
    }

    const fileName = (outputName.trim() || `vendor_boot_${hz.join("-")}hz.img`).replace(
      /[^a-zA-Z0-9._-]/g,
      "_",
    );

    setBusy(true);
    setErrorMsg(null);
    setDoneState(null);
    setProgress(35);
    setStageLabel("Memodifikasi timing & mengemas ulang LZ4...");
    setLogLines([
      `target: Advan X1 panel ICNL9922 (BOE678) di vendor_boot`,
      `mode asli: ${ctx.cur.join(" / ")} Hz -> target: ${hz.join(" / ")} Hz`,
    ]);

    await new Promise((r) => setTimeout(r, 20));
    try {
      const result = patchVendorBoot(ctx, hz, (line) => appendLog(line));
      setProgress(90);
      setStageLabel("Menyiapkan file hasil...");
      const blobCopy = new Uint8Array(result.out);
      const url = URL.createObjectURL(new Blob([blobCopy], { type: "application/octet-stream" }));
      setDoneState({ result, fileName, url });
      setProgress(100);
      setStageLabel("Selesai");

      appendLog("");
      appendLog(`SELESAI — Mode baru: ${hz.join(" / ")} Hz`);
      result.info.forEach((v, i) => {
        appendLog(
          `  Slot ${i + 1}: ${v.hz} Hz | VFP ${v.vfp} | clock mode ${v.clock.toLocaleString()} kHz${
            v.vfp > 4095 ? " (peringatan: VFP > 4095)" : ""
          }`,
        );
      });
      const dr = result.info[0].dr;
      appendLog(
        `  Data rate DSI: ${dr} Mbps (PLL ${Math.round(dr / 2)})${
          result.factor > 1 ? " → dinaikkan di semua slot" : " (bawaan stok)"
        }`,
      );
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

  return (
    <>
      <p className="text-sm text-muted leading-relaxed -mt-1.5">
        Ubah 3 mode refresh rate panel <strong className="text-fg font-medium">ICNL9922 (BOE678)</strong>{" "}
        pada <code className="text-fg/90 font-mono text-[13px]">vendor_boot.img</code> v4 Advan X1
        (rentang <code className="text-fg/90 font-mono text-[12px]">1–240 Hz</code>). Semua proses
        berjalan langsung di browser — file tidak diunggah ke server.
      </p>

      {/* File picker & slot controls */}
      <section className="bg-panel border border-border rounded-lg p-4 flex flex-col gap-3.5">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-sm font-semibold">Input vendor_boot.img (Advan X1 v4)</label>
            {inputFile && (
              <span className="text-xs font-mono text-muted">
                {formatBytes(inputFile.size)}
                {ctx ? ` · ${ctx.cur.join("/")} Hz` : ""}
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
            <div className="flex flex-col gap-2 pt-2 border-t border-border">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <span className="text-sm font-semibold">Target Refresh Rate (Hz)</span>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => applyPreset(ctx.cur)}
                  className="inline-flex items-center gap-1 text-xs text-muted hover:text-fg disabled:opacity-50 cursor-pointer"
                >
                  <RotateCcw className="w-3 h-3" />
                  Reset ({ctx.cur.join("/")})
                </button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                {([0, 1, 2] as const).map((idx) => (
                  <label
                    key={idx}
                    className="bg-entry-bg border border-border rounded-md px-3 py-2.5 flex items-center justify-between gap-2"
                  >
                    <span className="flex flex-col">
                      <span className="text-xs font-semibold text-fg">Slot {idx + 1}</span>
                      <span className="text-[11px] font-mono text-muted">
                        Asli {ctx.cur[idx]} Hz{idx === 0 ? " (boot)" : ""}
                      </span>
                    </span>
                    <span className="flex items-center gap-1.5">
                      <input
                        type="number"
                        inputMode="numeric"
                        min={1}
                        max={240}
                        disabled={busy}
                        value={slots[idx]}
                        onChange={(e) => updateSlot(idx, e.target.value)}
                        className="w-16 bg-panel text-fg border border-border rounded px-2 py-1 text-sm font-mono text-center focus:outline-none focus:border-accent disabled:opacity-50"
                      />
                      <span className="text-xs font-mono text-muted">Hz</span>
                    </span>
                  </label>
                ))}
              </div>

              <div className="flex flex-wrap gap-1.5 pt-0.5">
                {PRESETS.map((preset) => (
                  <button
                    key={preset.label}
                    type="button"
                    disabled={busy}
                    onClick={() => applyPreset(preset.hz)}
                    className="px-2.5 py-1 rounded-md text-xs font-mono border border-border bg-entry-bg text-fg hover:bg-border/40 disabled:opacity-50 transition-colors cursor-pointer"
                  >
                    {preset.label}
                  </button>
                ))}
              </div>

              <p className="text-xs text-muted leading-relaxed">
                Tiga angka harus berbeda (1–240 Hz). Slot 1 adalah mode awal saat boot. Di atas ±120
                Hz, clock, PLL, dan data rate DSI dinaikkan di semua slot (field{" "}
                <code className="font-mono text-fg/80">ext_params</code> masih eksperimental dan
                belum terverifikasi di semua unit).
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
                placeholder="vendor_boot_60-120-144hz.img"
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
          : "Patch vendor_boot.img (OC Layar)"}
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
        <section className="bg-panel border border-border rounded-lg p-4 flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="text-sm">
              <div className="font-semibold">Image vendor_boot OC layar siap diunduh</div>
              <div className="text-xs text-muted font-mono mt-0.5">
                {doneState.fileName} · {formatBytes(doneState.result.out.length)} ·{" "}
                {doneState.result.hz.join("/")} Hz · DSI {doneState.result.info[0].dr} Mbps · AVB{" "}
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
      <section className="flex-1 min-h-[220px] max-h-[380px] bg-log-bg border border-border rounded-md overflow-y-auto p-3 font-mono text-xs leading-5 text-log-fg">
        {logLines.length === 0 ? (
          <span className="text-muted">Log proses OC layar (vendor_boot) akan muncul di sini.</span>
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
