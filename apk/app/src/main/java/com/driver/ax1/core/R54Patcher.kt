package com.driver.ax1.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

/**
 * Pipeline patch vendor.img Mali-G57 r38p1 -> r54p1 khusus Advan X1 (MT6789H, arm64-v8a):
 *   salin input SAF -> deteksi magic header (raw EROFS / ext4)
 *   -> extract via libextract_erofs.so (EROFS) atau Ext4Support (ext4)
 *   -> verifikasi SHA-256 & overlay 6 library delta r54p1 (4 baru + 2 diubah) dari assets/r54/vendor/
 *   -> tambah fs_config & SELinux file_contexts.add + exact-path labels
 *   -> merge 12 YUV bucket (system.prop) & opsional loader stok Mali
 *   -> repack via libmkfs_erofs.so (EROFS) atau libmke2fs.so + libe2fsdroid.so (ext4) -> simpan ke SAF.
 */
class R54Patcher(private val context: Context) {

    enum class GpuSpoof(val id: String, val label: String, val desc: String) {
        DEFAULT(
            "default",
            "Mali-G57 MC2 (Default)",
            "Tanpa spoof — memakai nama GPU bawaan Mali-G57 MC2 (libGLES_mali.so r54p1).",
        ),
        G720(
            "g720",
            "Mali-G720 MC8",
            "Spoof nama renderer di libGLES_mali.so r54p1 menjadi Mali-G720 MC8.",
        ),
        G925(
            "g925",
            "Mali-G925-Immortalis MC12",
            "Spoof nama renderer di libGLES_mali.so r54p1 menjadi Mali-G925-Immortalis MC12.",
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

    private val payloadCacheDir = File(context.cacheDir, "payload_advan_x1_r54p1_v4")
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
            throw PatchException("Manifest r54p1 kosong.")
        }

        val workdir = File(context.cacheDir, "work_r54_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val inputFile = File(workdir, "vendor.img")
            log("Menyalin input vendor.img ke cache kerja...")
            copyUriToFile(inputUri, inputFile)
            val info = detect(inputFile)

            log("target: Advan X1 (MT6789 / Mali-G57 MC2 r0p1 0x9093)")
            log("payload: Mali-G57 r54p1 (ilfaraketik1/advan-x1-payload-r54)")
            log("manifest entries: ${entries.size} library arm64-v8a")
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

            log("[2/5] Menyalin ${entries.size} library Mali-G57 r54p1 (arm64-v8a)")
            val payloadVendor = File(payloadCacheDir, "vendor")
            val copied = mutableListOf<String>()
            var missingCount = 0

            for (entry in entries) {
                val src = File(payloadVendor, entry.relPath)
                val dst = File(layout.vendorRoot, entry.relPath)
                if (!src.exists()) {
                    throw PatchException("Library delta r54p1 tidak ditemukan di aset APK: ${entry.relPath}")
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

            if (layout.fsConfig != null && copied.isNotEmpty()) {
                ensureFsConfigEntries(layout.fsConfig, copied, log)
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
                if (layout.fileContexts != null && copied.isNotEmpty()) {
                    // Pastikan exact-path rule mengalahkan label stok (mis. vendor_file:s0 di ext4).
                    seLinuxAdded += Ext4Support.ensureExactFileContexts(
                        layout.fileContexts,
                        copied,
                        SELINUX_CONTEXT,
                        log,
                    )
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
                    log("  memuat ${yuvProps.size} properti EGL YUV bucket dari $YUV_PROP_FILE")
                } else {
                    log("  NOTE: $YUV_PROP_FILE tidak ditemukan di aset r54.")
                }
            }
            if (options.enforceStockMaliProps) {
                for ((k, v) in STOCK_MALI_PROPS) propMap[k] = v
            }
            val propsToSet = propMap.entries.map { it.key to it.value }
            mergeBuildProp(buildProp, propsToSet, log)

            val outRaw = File(workdir, "vendor.r54p1.img")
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
                patchName = "Mali-G57 r54p1",
                patchVersion = "r54p1-latest",
                loaderMode = "r54p1",
                overlaidCount = copied.size,
                missingCount = missingCount,
                seLinuxEntriesAdded = seLinuxAdded,
                propsMerged = propsToSet.size,
            )
        } finally {
            workdir.deleteRecursively()
        }
    }

    private fun ensurePayloadExtracted() {
        val marker = File(payloadCacheDir, ".extracted_ok")
        if (marker.exists()) return

        payloadCacheDir.deleteRecursively()
        payloadCacheDir.mkdirs()

        copyAssetFile("$ASSET_PREFIX/$MANIFEST_FILE", File(payloadCacheDir, MANIFEST_FILE))
        runCatching { copyAssetFile("$ASSET_PREFIX/file_contexts.add", File(payloadCacheDir, "file_contexts.add")) }
        runCatching { copyAssetFile("$ASSET_PREFIX/$YUV_PROP_FILE", File(payloadCacheDir, YUV_PROP_FILE)) }
        runCatching { copyAssetFile("$ASSET_PREFIX/payload-metadata.json", File(payloadCacheDir, "payload-metadata.json")) }
        runCatching { copyAssetFile("$ASSET_PREFIX/SHA256SUMS.txt", File(payloadCacheDir, "SHA256SUMS.txt")) }

        val entries = parseManifest(File(payloadCacheDir, MANIFEST_FILE).readText())
        for (entry in entries) {
            val dst = File(payloadCacheDir, "vendor/${entry.relPath}")
            runCatching {
                copyAssetFile("$ASSET_PREFIX/vendor/${entry.relPath}", dst)
            }
        }
        marker.writeText("ok")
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

    private data class BinaryPatchChunk(
        val offset: Long,
        val oldHex: String,
        val newHex: String,
    )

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
        val chunks: List<BinaryPatchChunk>
        val expectedSha256: String
        when (spoof) {
            GpuSpoof.DEFAULT -> return
            GpuSpoof.G720 -> {
                chunks = MALI_SPOOF_G720_CHUNKS
                expectedSha256 = MALI_SPOOF_G720_SHA256
            }
            GpuSpoof.G925 -> {
                chunks = MALI_SPOOF_G925_CHUNKS
                expectedSha256 = MALI_SPOOF_G925_SHA256
            }
        }

        if (target.length() != MALI_DRIVER_EXPECTED_SIZE) {
            throw PatchException(
                "Ukuran libGLES_mali.so tidak sesuai untuk spoof ${spoof.label} " +
                    "(dapat ${target.length()} byte, diharapkan $MALI_DRIVER_EXPECTED_SIZE byte).",
            )
        }

        RandomAccessFile(target, "rw").use { raf ->
            // Verifikasi seluruh byte asli terlebih dahulu agar tidak pernah merusak versi driver berbeda.
            for (chunk in chunks) {
                val expectedOld = hexToBytes(chunk.oldHex)
                val actualOld = ByteArray(expectedOld.size)
                raf.seek(chunk.offset)
                raf.readFully(actualOld)
                if (!actualOld.contentEquals(expectedOld)) {
                    throw PatchException(
                        "Signature libGLES_mali.so tidak cocok di offset 0x${chunk.offset.toString(16)} " +
                            "untuk spoof ${spoof.label}. Pastikan memakai payload r54p1 bawaan.",
                    )
                }
            }
            for (chunk in chunks) {
                val newBytes = hexToBytes(chunk.newHex)
                raf.seek(chunk.offset)
                raf.write(newBytes)
            }
        }

        val actualSha = sha256File(target)
        if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
            throw PatchException(
                "Verifikasi SHA-256 pasca-spoof ${spoof.label} gagal: " +
                    "diharapkan ${expectedSha256.take(12)}, dapat ${actualSha.take(12)}",
            )
        }
        log("  spoof applied: ${spoof.label} (SHA-256 ${actualSha.take(12)}... OK)")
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
        val lines = if (fsConfigFile.exists()) fsConfigFile.readLines() else emptyList()
        val existingKeys = lines.mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty()) null else t.substringBefore(' ').trimEnd('/')
        }.toSet()

        val additions = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (rel in overlaidRelpaths) {
            val parts = rel.split("/")
            for (i in 1 until parts.size) {
                val d = "vendor/" + parts.subList(0, i).joinToString("/")
                if (seen.add(d) && d !in existingKeys) {
                    additions.add("$d 0 2000 0755")
                }
            }
            val f = "vendor/$rel"
            if (seen.add(f) && f !in existingKeys) {
                additions.add("$f 0 0 0644")
            }
        }

        if (additions.isNotEmpty()) {
            val kept = lines.filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
            fsConfigFile.writeText((kept + additions).joinToString("\n") + "\n")
            log("  added ${additions.size} fs_config entries")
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
            log("  added ${additions.size} SELinux r54p1 rule(s) from file_contexts.add")
        } else {
            log("  seluruh aturan SELinux r54p1 sudah ada di vendor_file_contexts")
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
            newLines.add("# Advan X1 Mali-G57 r54p1 stock loader props")
            for ((k, v) in appended) newLines.add("$k=$v")
        }
        buildProp.writeText(newLines.joinToString("\n") + "\n")
        log("  merged ${props.size} prop(s); replaced ${written.size}, appended ${appended.size}")
    }

    companion object {
        private const val ASSET_PREFIX = "r54"
        private const val MANIFEST_FILE = "advan-x1-manifest-r54p1-delta.txt"
        private const val YUV_PROP_FILE = "system.prop"
        private const val SELINUX_CONTEXT = "u:object_r:same_process_hal_file:s0"

        private val ADDED_FILES = setOf(
            "lib64/android.hardware.graphics.common-V6-ndk.so",
            "lib64/libmtk_mali_user.so",
            "lib64/libr54shim.so",
            "lib64/vendor.mediatek.hardware.graphics-V1-ndk.so",
        )

        private val MODIFIED_FILES = setOf(
            "lib64/egl/mt6789/libGLES_mali.so",
            "lib64/libgpud.so",
        )

        private const val MALI_DRIVER_REL = "lib64/egl/mt6789/libGLES_mali.so"
        private const val MALI_DRIVER_EXPECTED_SIZE = 51382617L
        private const val MALI_SPOOF_G720_SHA256 =
            "29b82be9e8ce07abf19df68eda48fdca5bf897f6e78cffae8de9662eedff84e3"
        private const val MALI_SPOOF_G925_SHA256 =
            "2d6c290f4b1dde1a30f44a31b88d91611c8a4840136914f4301c19518875c0c2"

        private val MALI_SPOOF_G720_CHUNKS = listOf(
            BinaryPatchChunk(0x00000098L, "f449", "0e4a"),
            BinaryPatchChunk(0x000000a0L, "f449", "0e4a"),
            BinaryPatchChunk(0x008c4a00L, "00000000000000000000000000", "4d616c692d47373230204d4338"),
            BinaryPatchChunk(0x01ee56d8L, "2212", "e24e"),
            BinaryPatchChunk(0x01ee56dbL, "b0", "f0"),
            BinaryPatchChunk(0x01ee56ddL, "7412", "0028"),
        )

        private val MALI_SPOOF_G925_CHUNKS = listOf(
            BinaryPatchChunk(0x00000098L, "f449", "1b4a"),
            BinaryPatchChunk(0x000000a0L, "f449", "1b4a"),
            BinaryPatchChunk(
                0x008c4a00L,
                "0000000000000000000000000000000000000000000000000000",
                "4d616c692d473932352d496d6d6f7274616c6973204d43313220",
            ),
            BinaryPatchChunk(0x01ee56d8L, "2212", "e24e"),
            BinaryPatchChunk(0x01ee56dbL, "b0", "f0"),
            BinaryPatchChunk(0x01ee56ddL, "7412", "0028"),
        )

        private val STOCK_MALI_PROPS = listOf(
            "ro.hardware.egl" to "meow",
            "ro.hardware.vulkan" to "mali",
            "ro.hardware.gralloc" to "common",
        )
    }
}
