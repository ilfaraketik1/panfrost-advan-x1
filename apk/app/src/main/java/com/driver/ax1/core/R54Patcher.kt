package com.driver.ax1.core

import android.content.Context
import android.net.Uri
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

/**
 * Pipeline patch vendor.img Mali-G57 r38p1 -> r56p0 (r56p0-19eac0 vc31) khusus Advan X1 (MT6789H, arm64-v8a):
 *   salin input SAF -> deteksi magic header (raw EROFS / ext4)
 *   -> extract via libextract_erofs.so (EROFS) atau Ext4Support (ext4)
 *   -> verifikasi SHA-256 & overlay 28 file r56p0 vc31 (lib64/, bin/hw/, etc/) + 5 symlink dari assets/r54/vendor/
 *   -> tambah fs_config (0755 untuk biner bin/hw/) & SELinux file_contexts.add + exact-path labels
 *   -> merge Mali platform, 12 YUV bucket & GPU profiler prop (system.prop) & opsional loader stok Mali
 *   -> repack via libmkfs_erofs.so (EROFS) atau libmke2fs.so + libe2fsdroid.so (ext4) -> simpan ke SAF.
 */
class R54Patcher(private val context: Context) {

    enum class GpuSpoof(val id: String, val label: String, val desc: String) {
        DEFAULT(
            "default",
            "Mali-G57 MC2 (Default)",
            "Memakai nama GPU bawaan Mali-G57 MC2 (libGLES_mali.so r56p0-19eac0).",
        ),
        G720(
            "g720",
            "Mali-G720 MC8",
            "Patch biner r56p0 (libGLES_mali_r56_g720) → Mali-G720 MC8.",
        ),
        G925(
            "g925",
            "Mali-G925-Immortalis MC12",
            "Patch biner r56p0 (libGLES_mali_r56_g925) → Mali-G925-Immortalis MC12.",
        ),
    }

    data class Options(
        val erofsCompression: String = "lz4",
        val erofsLevel: Int? = null,
        val legacyCompress: Boolean = true,
        val timestamp: Long? = null,
        val applySelinuxRules: Boolean = true,
        val applyEglYuvProps: Boolean = true,
        val verifyChecksums: Boolean = true,
        val enforceStockMaliProps: Boolean = false,
        val gpuSpoof: GpuSpoof = GpuSpoof.DEFAULT,
        val ext4Mode: Ext4CompressionMode = Ext4CompressionMode.COMPACT,
    ) {
        fun erofsCompressArg(): String? {
            if (erofsCompression == "none") return null
            if (erofsCompression == "lz4" || erofsLevel == null) return erofsCompression
            return "$erofsCompression,$erofsLevel"
        }
    }

    data class ManifestEntry(
        val relPath: String,
        val sha256: String,
    )

    private val payloadCacheDir = File(context.cacheDir, "payload_advan_x1_r56p0_vc31")
    private val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)

    suspend fun preparePayloadAsync() = withContext(Dispatchers.IO) {
        runCatching { ensurePayloadExtracted() }
    }

    suspend fun run(
        inputUri: Uri,
        outputUri: Uri,
        options: Options,
        onLog: suspend (String) -> Unit,
    ): PatchResult = withContext(Dispatchers.IO) {
        val log: suspend (String) -> Unit = { line ->
            withContext(Dispatchers.Main) { onLog(line) }
        }

        ensurePayloadExtracted()
        val manifestFile = File(payloadCacheDir, MANIFEST_FILE)
        if (!manifestFile.exists()) {
            throw PatchException("$MANIFEST_FILE tidak ditemukan di aset APK (assets/$ASSET_PREFIX/).")
        }
        val entries = parseManifest(manifestFile.readText())
        if (entries.isEmpty()) {
            throw PatchException("Manifest r56p0 kosong.")
        }

        val workdir = File(context.cacheDir, "work_r56_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val inputFile = File(workdir, "vendor.img")
            log("Menyalin input vendor.img ke cache kerja...")
            copyUriToFile(inputUri, inputFile)
            val info = detect(inputFile)

            log("target: Advan X1 (MT6789 / Mali-G57 MC2 r0p1 0x9093)")
            log("payload: Mali-G57 r56p0 vc31 (ilfaraketik1/r56p0-payload)")
            log("manifest entries: ${entries.size} file (lib64 + bin/hw + etc) + ${SYMLINKS.size} symlink")
            log("spoof GPU: ${options.gpuSpoof.id} (${options.gpuSpoof.label})")
            log("ukuran input: ${info.size} byte | sparse: ${info.isSparse} | fs: ${info.fs}")

            if (info.isSparse) {
                throw PatchException(
                    "Format sparse vendor.img belum didukung di APK ini (tidak ada biner arm64 simg2img). " +
                        "Konversi ke raw EROFS/ext4 dengan simg2img di PC terlebih dahulu."
                )
            }
            if (info.fs != "erofs" && info.fs != "ext4") {
                throw PatchException(
                    "Filesystem tidak didukung: ${info.fs}. Di Android APK hanya EROFS raw dan ext4 raw yang didukung."
                )
            }

            val unpackDir = File(workdir, "vendor_unpacked").apply { mkdirs() }
            var stockErofs: ErofsSuperblockInfo? = null
            var stockExt4: Ext4SuperblockInfo? = null
            val layout: VendorLayout

            if (info.fs == "erofs") {
                stockErofs = ErofsInspector.read(inputFile)
                if (stockErofs != null) {
                    for (line in ErofsInspector.format("stock", stockErofs)) log(line)
                }
                log("[1/5] Membongkar EROFS image")
                runTool(
                    "libextract_erofs.so",
                    listOf("-i", inputFile.absolutePath, "-x", "-f", "-s", "-o", unpackDir.absolutePath),
                    log,
                )
                ErofsInspector.logExtractFsOptions(unpackDir, log)
                layout = locateAndNormalizeVendorLayout(unpackDir, "vendor", log)
            } else {
                stockExt4 = Ext4Support.readSuperblock(inputFile)
                if (stockExt4 != null) {
                    for (line in Ext4Support.formatSuperblock("stock", stockExt4)) log(line)
                }
                log("[1/5] Membongkar ext4 image (ekstraktor lokal APK)")
                val extracted = Ext4Support.extract(inputFile, unpackDir, stockExt4, log)
                layout = VendorLayout(extracted.vendorRoot, extracted.fsConfig, extracted.fileContexts)
            }
            log("  vendor_root: ${layout.vendorRoot.name}")
            layout.fsConfig?.let { log("  fs_config: ${it.name}") }
            layout.fileContexts?.let { log("  file_contexts: ${it.name}") }

            log("[2/5] Menyalin ${entries.size} file Mali-G57 r56p0 (arm64-v8a)")
            val payloadVendor = File(payloadCacheDir, "vendor")
            val copied = mutableListOf<String>()
            var missingCount = 0

            for (entry in entries) {
                val src = File(payloadVendor, entry.relPath)
                val dst = File(layout.vendorRoot, entry.relPath)
                if (!src.exists()) {
                    throw PatchException("File payload r56p0 tidak ditemukan di aset APK: ${entry.relPath}")
                }
                if (options.verifyChecksums) {
                    val actual = sha256File(src)
                    if (!actual.equals(entry.sha256, ignoreCase = true)) {
                        throw PatchException(
                            "SHA-256 tidak cocok untuk ${entry.relPath}: " +
                                "diharapkan ${entry.sha256.take(12)}, dapat ${actual.take(12)}"
                        )
                    }
                }
                Ext4Support.safeCopyOverlay(src, dst)
                if (entry.relPath.startsWith("bin/")) {
                    dst.setReadable(true, false)
                    dst.setWritable(true, true)
                    dst.setExecutable(true, false)
                } else {
                    dst.setReadable(true, false)
                    dst.setWritable(true, true)
                    dst.setExecutable(false, false)
                }
                val badge = when {
                    entry.relPath in ADDED_FILES -> " [NEW]"
                    entry.relPath in MODIFIED_FILES -> " [MOD]"
                    else -> ""
                }
                log("  overlay$badge: ${entry.relPath} (${src.length()} byte)")
                if (entry.relPath == MALI_DRIVER_REL && options.gpuSpoof != GpuSpoof.DEFAULT) {
                    applyGpuSpoof(dst, options.gpuSpoof, log)
                }
                copied.add(entry.relPath)
            }

            val symlinkPaths = mutableListOf<String>()
            for ((relPath, target) in SYMLINKS) {
                val linkFile = File(layout.vendorRoot, relPath)
                linkFile.parentFile?.mkdirs()
                runCatching { Os.remove(linkFile.absolutePath) }
                if (linkFile.exists()) linkFile.delete()
                Os.symlink(target, linkFile.absolutePath)
                symlinkPaths.add(relPath)
                log("  symlink: $relPath -> $target")
            }

            val addedInitFiles = patchAllocatorInitRc(layout.vendorRoot, log)
            val fsEntries = copied + symlinkPaths + addedInitFiles
            if (layout.fsConfig != null && fsEntries.isNotEmpty()) {
                ensureFsConfigEntries(layout.fsConfig, fsEntries, log)
            }

            val libcxxFile = File(layout.vendorRoot, "lib64/libc++.so")
            if (libcxxFile.isFile) {
                val requiredSym = "_ZNSt3__113__hash_memoryEPKvm"
                val hasSymbol = runCatching {
                    libcxxFile.readBytes().toString(Charsets.ISO_8859_1).contains(requiredSym)
                }.getOrDefault(false)
                if (hasSymbol) {
                    log("  pre-flight libc++.so: OK ($requiredSym tersedia)")
                } else {
                    log(
                        "  WARN pre-flight libc++.so: simbol $requiredSym tidak ditemukan — " +
                            "berisiko SIGSEGV surfaceflinger dengan r56p0 Android 16; pertimbangkan libc++.so kompatibel.",
                    )
                }
            }
            val dmaBufHeapFile = File(layout.vendorRoot, "lib64/libdmabufheap.so")
            if (dmaBufHeapFile.isFile) {
                val requiredSyms = listOf("_ZN15BufferAllocatorD1Ev", "_ZN15BufferAllocatorD2Ev")
                val missingSyms = runCatching {
                    val content = dmaBufHeapFile.readBytes().toString(Charsets.ISO_8859_1)
                    requiredSyms.filterNot { content.contains(it) }
                }.getOrDefault(requiredSyms)
                if (missingSyms.isEmpty()) {
                    log("  pre-flight libdmabufheap.so: OK (${requiredSyms.joinToString(", ")} tersedia)")
                } else {
                    log(
                        "  WARN pre-flight libdmabufheap.so: simbol hilang (${missingSyms.joinToString(", ")}) — " +
                            "perbarui dari payload r56p0 terbaru.",
                    )
                }
            }

            var seLinuxAdded = 0
            if (options.applySelinuxRules) {
                val fcAddFile = File(payloadCacheDir, "file_contexts.add")
                if (layout.fileContexts != null && fcAddFile.exists()) {
                    val rules = parseFileContextsAdd(fcAddFile.readText())
                    seLinuxAdded += appendFileContextsRules(layout.fileContexts, rules, log)
                } else if (layout.fileContexts == null) {
                    log("  NOTE: vendor_file_contexts tidak ditemukan di image.")
                }
                if (layout.fileContexts != null) {
                    val libPaths = (copied + symlinkPaths).filter { it.startsWith("lib64/") }
                    val binPaths = copied.filter { it.startsWith("bin/") }
                    val etcPaths = (copied + addedInitFiles).filter { it.startsWith("etc/") }
                    if (libPaths.isNotEmpty()) {
                        seLinuxAdded += Ext4Support.ensureExactFileContexts(
                            layout.fileContexts,
                            libPaths,
                            SELINUX_CONTEXT,
                            log,
                        )
                    }
                    if (binPaths.isNotEmpty()) {
                        seLinuxAdded += Ext4Support.ensureExactFileContexts(
                            layout.fileContexts,
                            binPaths,
                            EXEC_SELINUX_CONTEXT,
                            log,
                        )
                    }
                    if (etcPaths.isNotEmpty()) {
                        seLinuxAdded += Ext4Support.ensureExactFileContexts(
                            layout.fileContexts,
                            etcPaths,
                            CONFIG_SELINUX_CONTEXT,
                            log,
                        )
                    }
                }
            }

            log("[3/5] Mengatur vendor/build.prop")
            val buildProp = File(layout.vendorRoot, "build.prop")
            val propMap = linkedMapOf<String, String>()
            if (options.applyEglYuvProps) {
                val yuvPropFile = File(payloadCacheDir, YUV_PROP_FILE)
                if (yuvPropFile.exists()) {
                    val yuvProps = parseProps(yuvPropFile.readText())
                    for ((k, v) in yuvProps) propMap[k] = v
                    log("  memuat ${yuvProps.size} properti Mali platform, EGL YUV & GPU profiler dari $YUV_PROP_FILE")
                } else {
                    log("  NOTE: $YUV_PROP_FILE tidak ditemukan di aset r56p0.")
                }
            }
            if (options.enforceStockMaliProps) {
                for ((k, v) in STOCK_MALI_PROPS) propMap[k] = v
            }
            val propsToSet = propMap.entries.map { it.key to it.value }
            mergeBuildProp(buildProp, propsToSet, log)

            val outRaw = File(workdir, "vendor.r56p0.img")
            val outputFormat: String
            if (info.fs == "erofs" || options.ext4Mode == Ext4CompressionMode.TO_EROFS) {
                val zArg = options.erofsCompressArg()
                val modeDesc = when {
                    zArg == null -> "none (uncompressed)"
                    options.legacyCompress -> "$zArg, -Elegacy-compress"
                    else -> zArg
                }
                if (info.fs == "ext4") {
                    log("[4/5] Mengonversi ext4 -> EROFS ($modeDesc)")
                    log("  WARNING: output berformat EROFS — hanya gunakan pada kernel/fstab yang mendukung EROFS.")
                } else {
                    log("[4/5] Melakukan repack EROFS ($modeDesc)")
                }
                val fallbackUuid = if (stockExt4 != null && stockExt4.uuid != "00000000-0000-0000-0000-000000000000") {
                    stockExt4.uuid
                } else {
                    UUID.randomUUID().toString()
                }
                val mkfsArgs = ErofsInspector.buildStockSafeArgs(
                    stock = stockErofs,
                    compression = options.erofsCompression,
                    zArg = zArg,
                    legacyCompress = options.legacyCompress,
                    timestamp = options.timestamp,
                    fallbackUuid = fallbackUuid,
                    fsConfig = layout.fsConfig,
                    fileContexts = layout.fileContexts,
                    outRaw = outRaw,
                    vendorRoot = layout.vendorRoot,
                    log = log,
                )
                runTool("libmkfs_erofs.so", mkfsArgs, log)
                val repackedErofs = ErofsInspector.read(outRaw)
                if (stockErofs != null && repackedErofs != null) {
                    ErofsInspector.compare(stockErofs, repackedErofs, log)
                } else if (repackedErofs != null) {
                    for (line in ErofsInspector.format("repacked", repackedErofs)) log(line)
                }
                outputFormat = if (info.fs == "ext4") "ext4→erofs" else "erofs"
            } else {
                log("[4/5] Melakukan repack ext4 (${options.ext4Mode.label})")
                outputFormat = Ext4Support.repack(
                    stock = stockExt4,
                    vendorRoot = layout.vendorRoot,
                    fsConfig = layout.fsConfig,
                    fileContexts = layout.fileContexts,
                    workdir = workdir,
                    outRaw = outRaw,
                    timestamp = options.timestamp,
                    fallbackUuid = UUID.randomUUID().toString(),
                    nativeLibDir = nativeLibDir,
                    mode = options.ext4Mode,
                    runTool = { bin, args, env, allowed, l -> runTool(bin, args, l, env, allowed) },
                    log = log,
                )
                if (options.ext4Mode != Ext4CompressionMode.SPARSE) {
                    val repackedExt4 = Ext4Support.readSuperblock(outRaw)
                    if (stockExt4 != null && repackedExt4 != null) {
                        Ext4Support.compare(stockExt4, repackedExt4, log)
                    } else if (repackedExt4 != null) {
                        for (line in Ext4Support.formatSuperblock("repacked", repackedExt4)) log(line)
                    }
                }
            }

            log("[5/5] Menyimpan hasil ke lokasi output")
            copyFileToUri(outRaw, outputUri)

            PatchResult(
                inputFs = info.fs,
                outputFormat = outputFormat,
                inputWasSparse = info.isSparse,
                inputSize = info.size,
                outputSize = outRaw.length(),
                patchName = "Mali-G57 r56p0",
                patchVersion = "r56p0-vc31",
                loaderMode = "r56p0",
                overlaidCount = copied.size,
                missingCount = missingCount,
                seLinuxEntriesAdded = seLinuxAdded,
                propsMerged = propsToSet.size,
            )
        } finally {
            workdir.deleteRecursively()
        }
    }

    private fun computeAssetPayloadFingerprint(): String {
        val md = MessageDigest.getInstance("SHA-256")
        val keyFiles = listOf(MANIFEST_FILE, "file_contexts.add", YUV_PROP_FILE, "SHA256SUMS.txt")
        for (name in keyFiles) {
            md.update(name.toByteArray(Charsets.UTF_8))
            runCatching {
                context.assets.open("$ASSET_PREFIX/$name").use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                    }
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun ensurePayloadExtracted() {
        val expectedFingerprint = computeAssetPayloadFingerprint()
        val marker = File(payloadCacheDir, ".extracted_ok")
        if (marker.exists() && runCatching { marker.readText().trim() }.getOrNull() == expectedFingerprint) {
            return
        }

        payloadCacheDir.deleteRecursively()
        payloadCacheDir.mkdirs()

        copyAssetFile("$ASSET_PREFIX/$MANIFEST_FILE", File(payloadCacheDir, MANIFEST_FILE))
        runCatching { copyAssetFile("$ASSET_PREFIX/file_contexts.add", File(payloadCacheDir, "file_contexts.add")) }
        runCatching { copyAssetFile("$ASSET_PREFIX/sepolicy.rule", File(payloadCacheDir, "sepolicy.rule")) }
        runCatching { copyAssetFile("$ASSET_PREFIX/$YUV_PROP_FILE", File(payloadCacheDir, YUV_PROP_FILE)) }
        runCatching { copyAssetFile("$ASSET_PREFIX/payload-metadata.json", File(payloadCacheDir, "payload-metadata.json")) }
        runCatching { copyAssetFile("$ASSET_PREFIX/SHA256SUMS.txt", File(payloadCacheDir, "SHA256SUMS.txt")) }

        val entries = parseManifest(File(payloadCacheDir, MANIFEST_FILE).readText())
        for (entry in entries) {
            val dst = File(payloadCacheDir, "vendor/${entry.relPath}")
            try {
                copyAssetFile("$ASSET_PREFIX/vendor/${entry.relPath}", dst)
            } catch (t: Throwable) {
                throw PatchException("Gagal mengekstrak aset payload r56p0 (${entry.relPath}): ${t.message}")
            }
        }
        marker.writeText(expectedFingerprint)
    }

    private fun parseManifest(text: String): List<ManifestEntry> {
        val regex = Regex("^([a-fA-F0-9]{64})\\s+\\*?(.+)$")
        val out = mutableListOf<ManifestEntry>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val m = regex.matchEntire(line) ?: continue
            val hash = m.groupValues[1].lowercase()
            val fullPath = m.groupValues[2].trim()
            val rel = fullPath.removePrefix("/").removePrefix("vendor/").trimStart('/')
            if (rel.isEmpty() || rel.contains("..")) continue
            out.add(ManifestEntry(rel, hash))
        }
        return out
    }

    private fun parseFileContextsAdd(text: String): List<String> {
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains(Regex("\\s+")) }
            .toList()
    }

    private fun parseProps(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (raw in text.lineSequence()) {
            val s = raw.trim()
            if (s.isEmpty() || s.startsWith("#")) continue
            val eqIdx = s.indexOf('=')
            if (eqIdx <= 0) continue
            val key = s.substring(0, eqIdx).trim()
            val value = s.substring(eqIdx + 1).trim()
            if (key.isNotEmpty()) out.add(key to value)
        }
        return out
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private suspend fun applyGpuSpoof(
        target: File,
        spoof: GpuSpoof,
        log: suspend (String) -> Unit,
    ) {
        if (spoof == GpuSpoof.DEFAULT) return
        if (target.length() != MALI_R56P0_DRIVER_EXPECTED_SIZE) {
            throw PatchException(
                "Ukuran libGLES_mali.so tidak sesuai untuk spoof r56p0 " +
                    "(${target.length()} vs $MALI_R56P0_DRIVER_EXPECTED_SIZE byte).",
            )
        }
        val patches = R56_GPU_SPOOF_PATCHES[spoof]
            ?: throw PatchException("Mode spoof GPU tidak dikenal: ${spoof.id}")
        RandomAccessFile(target, "rw").use { raf ->
            for (patch in patches) {
                val expected = hexToBytes(patch.expectedHex)
                val actual = ByteArray(expected.size)
                raf.seek(patch.offset)
                raf.readFully(actual)
                if (!actual.contentEquals(expected)) {
                    throw PatchException(
                        "Offset spoof ${spoof.label} (0x${patch.offset.toString(16)}) tidak cocok dengan biner r56p0-19eac0.",
                    )
                }
            }
            for (patch in patches) {
                val repl = hexToBytes(patch.replacementHex)
                raf.seek(patch.offset)
                raf.write(repl)
            }
        }
        val digest = sha256File(target)
        log("  spoof GPU: ${spoof.label} (${patches.size} patch, sha256 ${digest.take(12)}...)")
    }

    private fun collectRcFilesRecursive(dir: File): List<File> {
        val out = mutableListOf<File>()
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                out.addAll(collectRcFilesRecursive(child))
            } else if (child.isFile && child.name.endsWith(".rc")) {
                out.add(child)
            }
        }
        return out
    }

    private suspend fun patchAllocatorInitRc(
        vendorRoot: File,
        log: suspend (String) -> Unit,
    ): List<String> {
        val initDir = File(vendorRoot, "etc/init")
        if (!initDir.exists()) initDir.mkdirs()

        val addedEtcFiles = mutableListOf<String>()
        var rewrittenCount = 0
        var replacedBinCount = 0
        var hasV2Service = false

        for (rcFile in collectRcFilesRecursive(initDir)) {
            val relName = rcFile.relativeTo(initDir).path.replace('\\', '/')
            val content = rcFile.readText()
            if (ALLOC_V2_SERVICE_REGEX.containsMatchIn(content)) {
                hasV2Service = true
            }
            if (ALLOC_WRAPPER_REGEX.containsMatchIn(content)) {
                val updated = ALLOC_WRAPPER_REGEX.replace(content, ALLOC_HIDL_DIRECT)
                rcFile.writeText(updated)
                rewrittenCount++
                log("  init rc: bypass alloc-wrapper -> HIDL direct ($relName)")
            }
        }

        val hidlRealFile = File(vendorRoot, ALLOC_HIDL_DIRECT_REL)
        if (hidlRealFile.isFile) {
            for (wrapperRel in ALLOC_WRAPPER_RELS) {
                val wrapperFile = File(vendorRoot, wrapperRel)
                wrapperFile.parentFile?.mkdirs()
                hidlRealFile.copyTo(wrapperFile, overwrite = true)
                wrapperFile.setReadable(true, false)
                wrapperFile.setWritable(true, true)
                wrapperFile.setExecutable(true, false)
                replacedBinCount++
                log("  bin: replace alloc-wrapper -> HIDL @4.0 direct ($wrapperRel)")
            }
        }

        if (!hasV2Service) {
            val v2RcFile = File(vendorRoot, ALLOC_V2_RC_REL)
            v2RcFile.parentFile?.mkdirs()
            v2RcFile.writeText(ALLOC_V2_RC_CONTENT)
            v2RcFile.setReadable(true, false)
            v2RcFile.setWritable(true, true)
            v2RcFile.setExecutable(false, false)
            addedEtcFiles.add(ALLOC_V2_RC_REL)
            log("  init rc: added $ALLOC_V2_RC_REL (AIDL V2 direct, tanpa execute_no_trans)")
        }

        if (rewrittenCount == 0 && replacedBinCount == 0 && hasV2Service) {
            log("  init rc: HIDL/AIDL allocator direct sudah terkonfigurasi")
        }
        return addedEtcFiles
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyAssetFile(assetPath: String, dest: File) {
        dest.parentFile?.mkdirs()
        context.assets.open(assetPath).use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun copyUriToFile(uri: Uri, dest: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw PatchException("Tidak bisa membaca file input.")
        input.use { src ->
            FileOutputStream(dest).use { dst ->
                src.copyTo(dst, bufferSize = 64 * 1024)
            }
        }
    }

    private fun copyFileToUri(src: File, uri: Uri) {
        val output = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw PatchException("Tidak bisa menulis file output.")
        output.use { dst ->
            FileInputStream(src).use { input ->
                input.copyTo(dst, bufferSize = 64 * 1024)
            }
        }
    }

    private data class R54ImageInfo(val isSparse: Boolean, val fs: String, val size: Long)

    private fun detect(image: File): R54ImageInfo {
        val size = image.length()
        if (size < 4096) {
            throw PatchException("File input terlalu kecil ($size byte).")
        }
        val head = ByteArray(4096)
        FileInputStream(image).use { it.read(head) }

        val isSparse = head[0] == 0x3a.toByte() &&
            head[1] == 0xff.toByte() &&
            head[2] == 0x26.toByte() &&
            head[3] == 0xed.toByte()

        var fs = "unknown"
        if (!isSparse) {
            val isErofs = head[1024] == 0xe2.toByte() &&
                head[1025] == 0xe1.toByte() &&
                head[1026] == 0xf5.toByte() &&
                head[1027] == 0xe0.toByte()
            val isExt4 = head[1080] == 0x53.toByte() && head[1081] == 0xef.toByte()
            fs = when {
                isErofs -> "erofs"
                isExt4 -> "ext4"
                else -> "unknown"
            }
        }
        return R54ImageInfo(isSparse, fs, size)
    }

    private suspend fun runTool(
        binName: String,
        args: List<String>,
        log: suspend (String) -> Unit,
        env: Map<String, String> = emptyMap(),
        allowedExitCodes: Set<Int> = setOf(0),
    ): Int {
        val binFile = if (binName.startsWith("/")) File(binName) else File(nativeLibDir, binName)
        if (!binFile.exists()) {
            throw PatchException("Biner native tidak ditemukan: ${binFile.absolutePath}")
        }
        val cmd = listOf(binFile.absolutePath) + args
        log("$ ${binFile.name} ${args.joinToString(" ")}")

        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        if (env.isNotEmpty()) {
            pb.environment().putAll(env)
        }
        val proc = pb.start()
        proc.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isNotBlank()) {
                    log("  $line")
                }
            }
        }
        val code = proc.waitFor()
        if (code !in allowedExitCodes) {
            throw PatchException("${binFile.name} keluar dengan status $code")
        }
        return code
    }

    private data class VendorLayout(
        val vendorRoot: File,
        val fsConfig: File?,
        val fileContexts: File?,
    )

    private suspend fun locateAndNormalizeVendorLayout(
        unpackDir: File,
        sourceBasename: String,
        log: suspend (String) -> Unit,
    ): VendorLayout {
        val canonicalRoot = File(unpackDir, "vendor")
        val srcRoot = File(unpackDir, sourceBasename)
        var actualBasename = sourceBasename

        val vendorRoot = when {
            srcRoot.isDirectory -> {
                if (srcRoot != canonicalRoot) {
                    canonicalRoot.deleteRecursively()
                    srcRoot.renameTo(canonicalRoot)
                    log("  normalized vendor root: $sourceBasename -> vendor")
                }
                canonicalRoot
            }
            canonicalRoot.isDirectory -> canonicalRoot
            File(unpackDir, "lib64").exists() || File(unpackDir, "lib").exists() -> unpackDir
            else -> {
                val dirs = unpackDir.listFiles()?.filter { it.isDirectory && it.name != "config" }.orEmpty()
                if (dirs.size == 1) {
                    actualBasename = dirs[0].name
                    canonicalRoot.deleteRecursively()
                    dirs[0].renameTo(canonicalRoot)
                    log("  normalized vendor root: $actualBasename -> vendor")
                    canonicalRoot
                } else {
                    throw PatchException("Direktori root vendor tidak ditemukan di hasil ekstrak.")
                }
            }
        }

        val configDir = File(unpackDir, "config")
        var fsConfig: File? = null
        var fileContexts: File? = null
        if (configDir.isDirectory) {
            for (f in configDir.listFiles().orEmpty()) {
                if (f.name.endsWith("_fs_config")) fsConfig = f
                else if (f.name.endsWith("_file_contexts")) fileContexts = f
            }
        }

        if (fsConfig != null) {
            val oldPrefix = "$actualBasename/"
            val oldDirEntry = "$actualBasename "
            val rewritten = fsConfig.readLines().map { line ->
                when {
                    line.startsWith(oldPrefix) -> "vendor/" + line.removePrefix(oldPrefix)
                    line.startsWith(oldDirEntry) -> "vendor " + line.removePrefix(oldDirEntry)
                    else -> line
                }
            }
            val newPath = File(configDir, "vendor_fs_config")
            newPath.writeText(rewritten.joinToString("\n") + "\n")
            if (newPath != fsConfig) fsConfig.delete()
            fsConfig = newPath
            log("  normalized fs_config -> vendor_fs_config")
        }

        if (fileContexts != null) {
            val newPath = File(configDir, "vendor_file_contexts")
            if (newPath != fileContexts) {
                fileContexts.copyTo(newPath, overwrite = true)
                fileContexts.delete()
            }
            fileContexts = newPath
        }

        return VendorLayout(vendorRoot, fsConfig, fileContexts)
    }

    private suspend fun ensureFsConfigEntries(
        fsConfigFile: File,
        overlaidRelpaths: List<String>,
        log: suspend (String) -> Unit,
    ) {
        val kept = (if (fsConfigFile.exists()) fsConfigFile.readLines() else emptyList())
            .filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
            .toMutableList()
        val indexByKey = mutableMapOf<String, Int>()
        kept.forEachIndexed { idx, line ->
            val key = line.trim().substringBefore(' ').trimEnd('/')
            if (key.isNotEmpty()) indexByKey[key] = idx
        }

        val additions = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var updated = 0
        for (rel in overlaidRelpaths) {
            val parts = rel.split("/")
            for (i in 1 until parts.size) {
                val d = "vendor/" + parts.subList(0, i).joinToString("/")
                if (seen.add(d) && d !in indexByKey) {
                    additions.add("$d 0 2000 0755")
                }
            }
            val f = "vendor/$rel"
            val isExec = rel.startsWith("bin/")
            val desiredLine = if (isExec) "$f 0 2000 0755" else "$f 0 0 0644"
            if (seen.add(f)) {
                val existingIdx = indexByKey[f]
                if (existingIdx == null) {
                    additions.add(desiredLine)
                } else if (isExec && kept[existingIdx].trim() != desiredLine) {
                    kept[existingIdx] = desiredLine
                    updated++
                }
            }
        }

        if (additions.isNotEmpty() || updated > 0) {
            fsConfigFile.writeText((kept + additions).joinToString("\n") + "\n")
            log("  fs_config: added ${additions.size}, updated $updated executable mode(s)")
        }
    }

    private suspend fun appendFileContextsRules(
        fileContextsFile: File,
        rules: List<String>,
        log: suspend (String) -> Unit,
    ): Int {
        if (rules.isEmpty()) return 0
        val lines = if (fileContextsFile.exists()) fileContextsFile.readLines() else emptyList()
        val existingPatterns = lines.mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) null else t.split(Regex("\\s+"), limit = 2)[0]
        }.toMutableSet()

        val additions = mutableListOf<String>()
        for (rule in rules) {
            val normalized = rule.trim().replace(Regex("\\s+"), " ")
            val pattern = normalized.substringBefore(' ')
            if (existingPatterns.add(pattern)) {
                additions.add(normalized)
            }
        }

        if (additions.isNotEmpty()) {
            val kept = lines.filter { it.isNotBlank() }
            fileContextsFile.writeText((kept + additions).joinToString("\n") + "\n")
            log("  added ${additions.size} SELinux r56p0 rule(s) from file_contexts.add")
        } else {
            log("  seluruh aturan SELinux r56p0 sudah ada di vendor_file_contexts")
        }
        return additions.size
    }

    private suspend fun mergeBuildProp(
        buildProp: File,
        props: List<Pair<String, String>>,
        log: suspend (String) -> Unit,
    ) {
        if (props.isEmpty()) {
            log("  tidak mengubah vendor/build.prop")
            return
        }
        val existing = if (buildProp.exists()) buildProp.readLines() else emptyList()
        val toSet = props.toMap()
        val written = mutableSetOf<String>()
        val newLines = mutableListOf<String>()

        for (line in existing) {
            val s = line.trim()
            if (s.isEmpty() || s.startsWith("#") || !s.contains("=")) {
                newLines.add(line)
                continue
            }
            val k = s.substringBefore('=').trim()
            if (toSet.containsKey(k)) {
                newLines.add("$k=${toSet[k]}")
                written.add(k)
            } else {
                newLines.add(line)
            }
        }

        val appended = props.filter { (k, _) -> k !in written }
        if (appended.isNotEmpty()) {
            if (newLines.isNotEmpty() && newLines.last().isNotBlank()) newLines.add("")
            newLines.add("# Advan X1 Mali-G57 r56p0 platform & EGL YUV props")
            for ((k, v) in appended) newLines.add("$k=$v")
        }
        buildProp.writeText(newLines.joinToString("\n") + "\n")
        log("  merged ${props.size} prop(s); replaced ${written.size}, appended ${appended.size}")
    }

    companion object {
        private const val ASSET_PREFIX = "r54"
        private const val MANIFEST_FILE = "advan-x1-manifest-r56p0.txt"
        private const val YUV_PROP_FILE = "system.prop"
        private const val SELINUX_CONTEXT = "u:object_r:same_process_hal_file:s0"
        private const val EXEC_SELINUX_CONTEXT = "u:object_r:hal_graphics_allocator_default_exec:s0"
        private const val CONFIG_SELINUX_CONTEXT = "u:object_r:vendor_configs_file:s0"

        private val SYMLINKS = listOf(
            "lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so" to "mt6789/android.hardware.graphics.mapper@4.0-impl-mediatek.so",
            "lib64/hw/mt6789/android.hardware.graphics.allocator-V2-mediatek.so" to "../android.hardware.graphics.allocator-V2-mediatek.so",
            "lib64/hw/mt6789/mapper.mediatek.so" to "../mapper.mediatek.so",
            "lib64/hw/vulkan.mali.so" to "mt6789/vulkan.mali.so",
            "lib64/libmtk_mali_user.so" to "mt6789/libmtk_mali_user.so",
        )

        private val ADDED_FILES = setOf(
            "lib64/hw/mt6789/android.hardware.graphics.mapper@4.0-impl-rom.so",
            "lib64/libr56shim.so",
            "lib64/libged.so",
            "lib64/mt6789/libmtk_mali_user.so",
            "lib64/vendor.mediatek.hardware.graphics-V1-ndk.so",
            "lib64/arm.graphics-V5-ndk.so",
            "lib64/android.hardware.graphics.common-V7-ndk.so",
            "lib64/libc++.so",
            "lib64/libdmabufheap.so",
            "lib64/hw/android.hardware.graphics.allocator-V2-mediatek.so",
            "lib64/hw/mapper.donor.so",
            "lib64/hw/mapper.mediatek.so",
            "bin/hw/android.hardware.graphics.allocator-V2-service-mediatek",
            "bin/hw/android.hardware.graphics.allocator@4.0-service-mediatek",
            "bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.hidl.mt6789",
            "bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.mt6789",
            "etc/mali_platform.config",
            "etc/vintf/manifest/manifest_allocator.xml",
            "etc/vintf/manifest/mapper.mediatek.xml",
            "etc/gralloc/cam.xml",
            "etc/gralloc/dpu.xml",
            "etc/gralloc/dpu_aeu.xml",
            "etc/gralloc/gpu.xml",
            "etc/gralloc/vpu.xml",
        )

        private val MODIFIED_FILES = setOf(
            "lib64/egl/mt6789/libGLES_mali.so",
            "lib64/hw/mt6789/vulkan.mali.so",
            "lib64/libgpud.so",
            "lib64/hw/mt6789/android.hardware.graphics.mapper@4.0-impl-mediatek.so",
        )

        private data class GpuSpoofPatch(
            val offset: Long,
            val expectedHex: String,
            val replacementHex: String,
        )

        private const val MALI_DRIVER_REL = "lib64/egl/mt6789/libGLES_mali.so"
        private const val MALI_R56P0_DRIVER_EXPECTED_SIZE = 52034337L
        private const val ALLOC_HIDL_DIRECT =
            "/vendor/bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.hidl.mt6789"
        private const val ALLOC_HIDL_DIRECT_REL =
            "bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.hidl.mt6789"
        private val ALLOC_WRAPPER_RELS = listOf(
            "bin/hw/android.hardware.graphics.allocator@4.0-service-mediatek",
            "bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.mt6789",
        )
        private const val ALLOC_V2_DIRECT =
            "/vendor/bin/hw/android.hardware.graphics.allocator-V2-service-mediatek"
        private const val ALLOC_V2_RC_REL =
            "etc/init/android.hardware.graphics.allocator-V2-service-mediatek.rc"
        private val ALLOC_V2_SERVICE_REGEX = Regex(
            """^\s*service\s+\S+\s+/vendor/bin/hw/android\.hardware\.graphics\.allocator-V2-service-mediatek(?:\s|$)""",
            RegexOption.MULTILINE,
        )
        private val ALLOC_WRAPPER_REGEX =
            Regex("""/vendor/bin/hw/(?:mt6789/)?android\.hardware\.graphics\.allocator@4\.0-service-mediatek(?:\.mt6789)?(?=\s|"|'|$)""")
        private val ALLOC_V2_RC_CONTENT = listOf(
            "service vendor.gralloc-v2 /vendor/bin/hw/android.hardware.graphics.allocator-V2-service-mediatek",
            "    interface aidl android.hardware.graphics.allocator.IAllocator/default",
            "    class hal animation",
            "    user system",
            "    group graphics drmrpc",
            "    capabilities SYS_NICE",
            "    onrestart restart --only-if-running surfaceflinger",
            "    task_profiles ProcessCapacityHigh HighPerformance",
            "",
        ).joinToString("\n")

        // Verified byte-for-byte against libGLES_mali_r56_g720.zip and libGLES_mali_r56_g925.zip.
        private val R56_GPU_SPOOF_PATCHES: Map<GpuSpoof, List<GpuSpoofPatch>> = mapOf(
            GpuSpoof.G720 to listOf(
                GpuSpoofPatch(0x98L, "9c", "ae"),
                GpuSpoofPatch(0xa0L, "9c", "ae"),
                GpuSpoofPatch(
                    0x8d1da0L,
                    "00000000000000000000000000",
                    "4d616c692d47373230204d4338",
                ),
                GpuSpoofPatch(0x1f42678L, "020f", "624c"),
                GpuSpoofPatch(0x1f4267bL, "b0", "f0"),
                GpuSpoofPatch(0x1f4267dL, "200b", "8036"),
            ),
            GpuSpoof.G925 to listOf(
                GpuSpoofPatch(0x98L, "9c", "bb"),
                GpuSpoofPatch(0xa0L, "9c", "bb"),
                GpuSpoofPatch(
                    0x8d1da0L,
                    "0000000000000000000000000000000000000000000000000000",
                    "4d616c692d473932352d496d6d6f7274616c6973204d43313220",
                ),
                GpuSpoofPatch(0x1f42678L, "020f", "624c"),
                GpuSpoofPatch(0x1f4267bL, "b0", "f0"),
                GpuSpoofPatch(0x1f4267dL, "200b", "8036"),
            ),
        )

        private val STOCK_MALI_PROPS = listOf(
            "ro.hardware.egl" to "meow",
            "ro.hardware.vulkan" to "mali",
            "ro.hardware.gralloc" to "common",
        )
    }
}
