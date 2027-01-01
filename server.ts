import crypto from "node:crypto";
import fs from "node:fs";
import fsp from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import express from "express";
import multer from "multer";
import {
  EROFS_COMPRESSORS,
  type ErofsCompressor,
  LOADER_MODES,
  type LoaderMode,
  getPayloadStatus,
  patchImage,
  syncAdvanX1Payload,
  type PackOptions,
} from "./server/patcher.ts";
import {
  R54_GPU_SPOOFS,
  type R54GpuSpoof,
  type R54PackOptions,
  getR54PayloadStatus,
  patchR54Image,
  syncR54Payload,
} from "./server/r54Patcher.ts";

const PORT = Number(process.env.PORT || 3000);
const HOST = "0.0.0.0";
const JOBS_ROOT = path.join(os.tmpdir(), "malivk13_jobs");
const JOB_TTL_MS = 30 * 60 * 1000;

await fsp.mkdir(JOBS_ROOT, { recursive: true });

interface StoredJob {
  id: string;
  outputPath: string;
  outputName: string;
  outputSize: number;
  createdAt: number;
}

const completedJobs = new Map<string, StoredJob>();

function sanitizeFilename(raw: string, fallback: string): string {
  const base = path.basename(raw || fallback).replace(/[^a-zA-Z0-9._-]/g, "_");
  return base.length > 0 && base !== "." && base !== ".." ? base : fallback;
}

async function cleanupExpiredJobs() {
  const now = Date.now();
  for (const [id, job] of completedJobs.entries()) {
    if (now - job.createdAt > JOB_TTL_MS) {
      completedJobs.delete(id);
      await fsp.rm(path.dirname(job.outputPath), { recursive: true, force: true });
    }
  }
}

setInterval(() => {
  void cleanupExpiredJobs();
}, 5 * 60 * 1000).unref();

const storage = multer.diskStorage({
  destination: async (_req, _file, cb) => {
    const dir = path.join(JOBS_ROOT, `upload_${crypto.randomUUID()}`);
    try {
      await fsp.mkdir(dir, { recursive: true });
      cb(null, dir);
    } catch (err) {
      cb(err as Error, dir);
    }
  },
  filename: (_req, file, cb) => {
    cb(null, sanitizeFilename(file.originalname, "vendor.img"));
  },
});

const upload = multer({
  storage,
  limits: {
    fileSize: 2 * 1024 * 1024 * 1024, // 2 GiB
  },
});

const app = express();
app.disable("x-powered-by");

app.get("/api/status", async (_req, res) => {
  try {
    const status = await getPayloadStatus();
    res.json(status);
  } catch (err) {
    res.status(500).json({ error: (err as Error).message });
  }
});

app.post("/api/payload/sync", async (_req, res) => {
  try {
    const status = await syncAdvanX1Payload();
    res.json(status);
  } catch (err) {
    res.status(502).json({ error: (err as Error).message });
  }
});

app.get("/api/r54/status", async (_req, res) => {
  try {
    const status = await getR54PayloadStatus();
    res.json(status);
  } catch (err) {
    res.status(500).json({ error: (err as Error).message });
  }
});

app.post("/api/r54/payload/sync", async (_req, res) => {
  try {
    const status = await syncR54Payload();
    res.json(status);
  } catch (err) {
    res.status(502).json({ error: (err as Error).message });
  }
});

app.post("/api/patch", upload.single("image"), async (req, res) => {
  const uploadedFile = req.file;
  if (!uploadedFile) {
    res.status(400).json({ error: "No input vendor.img file uploaded." });
    return;
  }

  const compressionRaw = String(req.body?.compression ?? "lz4").trim();
  if (!EROFS_COMPRESSORS.includes(compressionRaw as ErofsCompressor)) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: `Invalid EROFS compressor: ${compressionRaw}` });
    return;
  }

  const loaderModeRaw = String(req.body?.loaderMode ?? "side_by_side").trim();
  if (!LOADER_MODES.includes(loaderModeRaw as LoaderMode)) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: `Invalid loader mode: ${loaderModeRaw}` });
    return;
  }

  const levelRaw = Number(req.body?.level ?? 0);
  if (!Number.isInteger(levelRaw) || levelRaw < 0 || levelRaw > 9) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: "Compression level must be an integer between 0 and 9." });
    return;
  }

  const legacyRaw = req.body?.legacyCompress;
  const legacyCompress =
    legacyRaw === undefined || legacyRaw === null || legacyRaw === ""
      ? true
      : ["true", "1", "on"].includes(String(legacyRaw).toLowerCase());

  const forceHwuiSkiagl = true;

  const utcRaw = String(req.body?.timestamp ?? "").trim();
  let timestamp: number | null = null;
  if (utcRaw.length > 0) {
    if (!/^\d+$/.test(utcRaw)) {
      await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
      res.status(400).json({ error: "UTC timestamp must be a Unix integer (or blank)." });
      return;
    }
    timestamp = Number(utcRaw);
  }

  const inputName = sanitizeFilename(uploadedFile.originalname, "vendor.img");
  const requestedOut = String(req.body?.outputName ?? "").trim();
  const parsedIn = path.parse(inputName);
  const defaultOut = `${parsedIn.name}_advan_x1_mesa${parsedIn.ext || ".img"}`;
  const outputName = sanitizeFilename(requestedOut || defaultOut, defaultOut);

  const jobId = crypto.randomUUID();
  const jobDir = path.join(JOBS_ROOT, jobId);
  await fsp.mkdir(jobDir, { recursive: true });
  const outputPath = path.join(jobDir, outputName);

  const compression = compressionRaw as ErofsCompressor;
  const erofsLevel =
    compression === "none" || compression === "lz4" || levelRaw === 0 ? null : levelRaw;
  const pack: PackOptions = {
    erofsCompression: compression,
    erofsLevel,
    legacyCompress,
    timestamp,
    loaderMode: loaderModeRaw as LoaderMode,
    forceHwuiSkiagl,
  };

  res.setHeader("Content-Type", "application/x-ndjson; charset=utf-8");
  res.setHeader("Cache-Control", "no-cache, no-transform");
  res.setHeader("X-Accel-Buffering", "no");

  const sendEvent = (payload: Record<string, unknown>) => {
    if (!res.writableEnded) {
      res.write(JSON.stringify(payload) + "\n");
    }
  };

  try {
    const result = await patchImage({
      inputPath: uploadedFile.path,
      inputName,
      outputPath,
      outputName,
      pack,
      log: (line) => sendEvent({ type: "log", line }),
      onProgress: (percent, stage) => sendEvent({ type: "progress", percent, stage }),
    });

    completedJobs.set(jobId, {
      id: jobId,
      outputPath: result.outputPath,
      outputName: result.outputName,
      outputSize: result.outputSize,
      createdAt: Date.now(),
    });

    sendEvent({
      type: "done",
      jobId,
      result: {
        inputName: result.inputName,
        outputName: result.outputName,
        inputFormat: result.inputFormat,
        inputWasSparse: result.inputWasSparse,
        inputSize: result.inputSize,
        outputSize: result.outputSize,
        patchName: result.patchName,
        patchVersion: result.patchVersion,
        loaderMode: result.loaderMode,
        overlaidCount: result.overlaidCount,
        missingCount: result.missingCount,
        propsMerged: result.propsMerged,
        seLinuxEntriesAdded: result.seLinuxEntriesAdded,
      },
    });
  } catch (err) {
    await fsp.rm(jobDir, { recursive: true, force: true });
    sendEvent({
      type: "error",
      message: (err as Error).message || "Patch failed.",
    });
  } finally {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    if (!res.writableEnded) {
      res.end();
    }
  }
});

app.post("/api/r54/patch", upload.single("image"), async (req, res) => {
  const uploadedFile = req.file;
  if (!uploadedFile) {
    res.status(400).json({ error: "No input vendor.img file uploaded." });
    return;
  }

  const compressionRaw = String(req.body?.compression ?? "lz4").trim();
  if (!EROFS_COMPRESSORS.includes(compressionRaw as ErofsCompressor)) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: `Invalid EROFS compressor: ${compressionRaw}` });
    return;
  }

  const levelRaw = Number(req.body?.level ?? 0);
  if (!Number.isInteger(levelRaw) || levelRaw < 0 || levelRaw > 9) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: "Compression level must be an integer between 0 and 9." });
    return;
  }

  const utcRaw = String(req.body?.timestamp ?? "").trim();
  let timestamp: number | null = null;
  if (utcRaw.length > 0) {
    if (!/^\d+$/.test(utcRaw)) {
      await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
      res.status(400).json({ error: "UTC timestamp must be a Unix integer (or blank)." });
      return;
    }
    timestamp = Number(utcRaw);
  }

  const parseBool = (val: unknown, fallback: boolean): boolean => {
    if (val === undefined || val === null || val === "") return fallback;
    const s = String(val).toLowerCase();
    return s === "true" || s === "1" || s === "on";
  };

  const inputName = sanitizeFilename(uploadedFile.originalname, "vendor.img");
  const requestedOut = String(req.body?.outputName ?? "").trim();
  const parsedIn = path.parse(inputName);
  const defaultOut = `${parsedIn.name}_advan_x1_r56p0${parsedIn.ext || ".img"}`;
  const outputName = sanitizeFilename(requestedOut || defaultOut, defaultOut);

  const jobId = crypto.randomUUID();
  const jobDir = path.join(JOBS_ROOT, jobId);
  await fsp.mkdir(jobDir, { recursive: true });
  const outputPath = path.join(jobDir, outputName);

  const gpuSpoofRaw = String(req.body?.gpuSpoof ?? "default").trim();
  if (!R54_GPU_SPOOFS.includes(gpuSpoofRaw as R54GpuSpoof)) {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    res.status(400).json({ error: `Invalid GPU spoof option: ${gpuSpoofRaw}` });
    return;
  }

  const compression = compressionRaw as ErofsCompressor;
  const erofsLevel =
    compression === "none" || compression === "lz4" || levelRaw === 0 ? null : levelRaw;
  const pack: R54PackOptions = {
    erofsCompression: compression,
    erofsLevel,
    legacyCompress: parseBool(req.body?.legacyCompress, true),
    timestamp,
    applySelinuxRules: parseBool(req.body?.applySelinuxRules, true),
    applyEglYuvProps: parseBool(req.body?.applyEglYuvProps, true),
    enforceStockMaliProps: parseBool(req.body?.enforceStockMaliProps, false),
    verifyChecksums: parseBool(req.body?.verifyChecksums, true),
    gpuSpoof: gpuSpoofRaw as R54GpuSpoof,
  };

  res.setHeader("Content-Type", "application/x-ndjson; charset=utf-8");
  res.setHeader("Cache-Control", "no-cache, no-transform");
  res.setHeader("X-Accel-Buffering", "no");

  const sendEvent = (payload: Record<string, unknown>) => {
    if (!res.writableEnded) {
      res.write(JSON.stringify(payload) + "\n");
    }
  };

  try {
    const result = await patchR54Image({
      inputPath: uploadedFile.path,
      inputName,
      outputPath,
      outputName,
      pack,
      log: (line) => sendEvent({ type: "log", line }),
      onProgress: (percent, stage) => sendEvent({ type: "progress", percent, stage }),
    });

    completedJobs.set(jobId, {
      id: jobId,
      outputPath: result.outputPath,
      outputName: result.outputName,
      outputSize: result.outputSize,
      createdAt: Date.now(),
    });

    sendEvent({
      type: "done",
      jobId,
      result: {
        inputName: result.inputName,
        outputName: result.outputName,
        inputFormat: result.inputFormat,
        inputWasSparse: result.inputWasSparse,
        inputSize: result.inputSize,
        outputSize: result.outputSize,
        targetRevision: result.targetRevision,
        gpuSpoof: result.gpuSpoof,
        overlaidCount: result.overlaidCount,
        missingCount: result.missingCount,
        verifiedCount: result.verifiedCount,
        seLinuxRulesAdded: result.seLinuxRulesAdded,
        propsMerged: result.propsMerged,
      },
    });
  } catch (err) {
    await fsp.rm(jobDir, { recursive: true, force: true });
    sendEvent({
      type: "error",
      message: (err as Error).message || "Mali r56p0 patch failed.",
    });
  } finally {
    await fsp.rm(path.dirname(uploadedFile.path), { recursive: true, force: true });
    if (!res.writableEnded) {
      res.end();
    }
  }
});

app.get("/api/download/:jobId", (req, res) => {
  const job = completedJobs.get(req.params.jobId);
  if (!job || !fs.existsSync(job.outputPath)) {
    res.status(404).json({ error: "Patched image not found or expired." });
    return;
  }
  res.download(job.outputPath, job.outputName);
});

const isProd = process.env.NODE_ENV === "production" && fs.existsSync(path.resolve("dist"));
if (isProd) {
  app.use(express.static(path.resolve("dist")));
  app.get("/{*splat}", (_req, res) => {
    res.sendFile(path.resolve("dist", "index.html"));
  });
} else {
  const { createServer: createViteServer } = await import("vite");
  const vite = await createViteServer({
    server: { middlewareMode: true, allowedHosts: true },
    appType: "spa",
  });
  app.use(vite.middlewares);
}

app.listen(PORT, HOST, () => {
  console.log(`AX1 DRIVER listening on http://${HOST}:${PORT}`);
});
