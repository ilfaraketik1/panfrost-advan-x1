package com.driver.ax1.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Pipeline patch vendor.img khusus Advan X1 (MT6789H / Mali-G57 MC2 r0p1, arm64-v8a):
 *   salin input SAF -> deteksi magic header (raw EROFS / ext4)
 *   -> extract via libextract_erofs.so (EROFS) atau Ext4Support (ext4)
 *   -> overlay 5 library Mesa Panfrost & PanVK (lib64/) -> tambah fs_config & SELinux file_contexts
 *   -> terapkan mode loader ke vendor/build.prop
 *   -> repack via libmkfs_erofs.so (EROFS) atau libmke2fs.so + libe2fsdroid.so (ext4)
 *   -> tulis ke output SAF.
 */
class Patcher(private val context: Context) {

    enum class LoaderMode(val id: String, val label: String, val desc: String) {
        SIDE_BY_SIDE(
            "side_by_side",
            "Side-by-side (Aman)",
            "Salin 5 library Mesa arm64-v8a + label SELinux saja. ro.hardware.egl=meow dan ro.hardware.vulkan=mali stok tetap dipertahankan.",
        ),
        PANVK(
            "panvk",
            "PanVK (Vulkan)",
            "Set ro.hardware.vulkan=panvk di vendor/build.prop. GLES stok tetap meow, dan HWUI otomatis memakai SkiaGL agar tidak crash.",
        ),
        FULL_MESA(
            "full_mesa",
            "Panfrost + PanVK",
            "Set ro.hardware.egl=mesa, ro.hardware.vulkan=panvk, dan ro.opengles.version=196610 di vendor/build.prop.",
        ),
    }

    data class PackOptions(
        val erofsCompression: String = "lz4",
        val erofsLevel: Int? = null,
        val legacyCompress: Boolean = true,
        val timestamp: Long? = null,
        val loaderMode: LoaderMode = LoaderMode.SIDE_BY_SIDE,
        val forceHwuiSkiagl: Boolean = true,
        val ext4Mode: Ext4CompressionMode = Ext4CompressionMode.COMPACT,
    ) {
        fun erofsCompressArg(): String? {
            if (erofsCompression == "none") return null
            if (erofsCompression == "lz4" || erofsLevel == null) return erofsCompression
            return "$erofsCompression,$erofsLevel"
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val payloadCacheDir = File(context.cacheDir, "payload_advan_x1_mesa_v1")
    private val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)

    suspend fun preparePayloadAsync() = withContext(Dispatchers.IO) {
        ensurePayloadExtracted { }
    }

    suspend fun run(
        inputUri: Uri,
        outputUri: Uri,
        pack: PackOptions,
        onLog: suspend (String) -> Unit,
    ): PatchResult = withContext(Dispatchers.IO) {
        val log: suspend (String) -> Unit = { line ->
            withContext(Dispatchers.Main) { onLog(line) }
        }

        ensurePayloadExtracted(log)
        val manifestFile = File(payloadCacheDir, "payload_manifest.json")
        if (!manifestFile.exists()) {
            throw PatchException("payload_manifest.json tidak ditemukan di aset APK.")
        }
        val manifest = json.decodeFromString<PatcherManifest>(manifestFile.readText())
        val selinuxContext = manifest.selinux_context ?: DEFAULT_SELINUX_CONTEXT

        val workdir = File(context.cacheDir, "work_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val inputFile = File(workdir, "vendor.img")
            log("Menyalin input vendor.img ke cache kerja...")
            copyUriToFile(inputUri, inputFile)
            val info = detect(inputFile)

            log("target: Advan X1 (MT6789H / Mali-G57 MC2 r0p1 0x9093)")
            log("payload: ${manifest.name} (${manifest.source_module})")
            log("mode loader: ${pack.loaderMode.id}")
            log("ukuran input: ${info.size} byte")
            log("sparse: ${info.isSparse} | fs: ${info.fs}")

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

            log("[2/5] Menyalin library Mesa Panfrost & PanVK (arm64-v8a)")
            val payloadVendor = File(payloadCacheDir, "vendor")
            val copied = mutableListOf<String>()
            var missingCount = 0
            for (rel in manifest.vendor_relative_files) {
                val src = File(payloadVendor, rel)
                val dst = File(layout.vendorRoot, rel)
                if (!src.exists()) {
                    log("  WARNING: file payload tidak ditemukan, dilewati: $rel")
                    missingCount++
                    continue
                }
                Ext4Support.safeCopyOverlay(src, dst)
                log("  overlay: $rel (${src.length()} byte)")
                copied.add(rel)
            }

            if (layout.fsConfig != null && copied.isNotEmpty()) {
                ensureFsConfigEntries(layout.fsConfig, copied, log)
            }
            var seLinuxAdded = 0
            if (layout.fileContexts != null && copied.isNotEmpty()) {
                seLinuxAdded = Ext4Support.ensureExactFileContexts(layout.fileContexts, copied, selinuxContext, log)
            }

            log("[3/5] Mengatur vendor/build.prop (mode: ${pack.loaderMode.id}, forceHwuiSkiagl: ${pack.forceHwuiSkiagl})")
            val buildProp = File(layout.vendorRoot, manifest.build_prop_path)
            val systemPropFile = File(payloadCacheDir, "system.prop")
            val propMap = linkedMapOf<String, String>()
            if (systemPropFile.exists()) {
                for ((k, v) in parseProps(systemPropFile.readText())) {
                    propMap[k] = v
                }
            }
            for ((k, v) in loaderModeProps(pack.loaderMode, pack.forceHwuiSkiagl)) {
                propMap[k] = v
            }
            mergeBuildProp(buildProp, propMap.entries.map { it.key to it.value }, log)
            if (pack.forceHwuiSkiagl) {
                log("  note: ro.hwui.use_vulkan=false & debug.hwui.renderer=skiagl ditulis ke vendor/build.prop (jika system/product mengunci ro.hwui.use_vulkan=true, gunakan resetprop di Magisk/KernelSU).")
            }

            val outRaw = File(workdir, "vendor.patched.img")
            val outputFormat: String
            if (info.fs == "erofs" || pack.ext4Mode == Ext4CompressionMode.TO_EROFS) {
                val zArg = pack.erofsCompressArg()
                val modeDesc = when {
                    zArg == null -> "none (uncompressed)"
                    pack.legacyCompress -> "$zArg, -Elegacy-compress"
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
                    compression = pack.erofsCompression,
                    zArg = zArg,
                    legacyCompress = pack.legacyCompress,
                    timestamp = pack.timestamp,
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
                log("[4/5] Melakukan repack ext4 (${pack.ext4Mode.label})")
                outputFormat = Ext4Support.repack(
                    stock = stockExt4,
                    vendorRoot = layout.vendorRoot,
                    fsConfig = layout.fsConfig,
                    fileContexts = layout.fileContexts,
                    workdir = workdir,
                    outRaw = outRaw,
                    timestamp = pack.timestamp,
                    fallbackUuid = UUID.randomUUID().toString(),
                    nativeLibDir = nativeLibDir,
                    mode = pack.ext4Mode,
                    runTool = { bin, args, env, allowed, l -> runTool(bin, args, l, env, allowed) },
                    log = log,
                )
                if (pack.ext4Mode != Ext4CompressionMode.SPARSE) {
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
                patchName = manifest.name,
                patchVersion = manifest.version,
                loaderMode = pack.loaderMode.id,
                overlaidCount = copied.size,
                missingCount = missingCount,
                seLinuxEntriesAdded = seLinuxAdded,
                propsMerged = propMap.size,
            )
        } finally {
            workdir.deleteRecursively()
        }
    }

    private fun ensurePayloadExtracted(log: suspend (String) -> Unit) {
        val marker = File(payloadCacheDir, ".extracted_ok")
        if (marker.exists()) return

        payloadCacheDir.deleteRecursively()
        payloadCacheDir.mkdirs()

        val assetManager = context.assets
        copyAssetFile("payload_manifest.json", File(payloadCacheDir, "payload_manifest.json"))
        runCatching { copyAssetFile("system.prop", File(payloadCacheDir, "system.prop")) }
        runCatching { copyAssetFile("SHA256SUMS.txt", File(payloadCacheDir, "SHA256SUMS.txt")) }
        runCatching { copyAssetFile("payload-metadata.json", File(payloadCacheDir, "payload-metadata.json")) }

        val manifest = json.decodeFromString<PatcherManifest>(
            File(payloadCacheDir, "payload_manifest.json").readText()
        )
        for (rel in manifest.vendor_relative_files) {
            val dst = File(payloadCacheDir, "vendor/$rel")
            dst.parentFile?.mkdirs()
            runCatching {
                copyAssetFile("vendor/$rel", dst)
            }
        }
        // Pastikan assetManager dipakai agar tidak ada warning unused
        assetManager.list("vendor")
        marker.writeText("ok")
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

    private fun detect(image: File): ImageInfo {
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
        return ImageInfo(isSparse, fs, size)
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

    private fun escapeRegex(rawPath: String): String {
        val special = ".+*?^\${}()|[]\\"
        return buildString {
            for (ch in rawPath) {
                if (ch in special) append('\\')
                append(ch)
            }
        }
    }

    private suspend fun ensureFileContextsEntries(
        fileContextsFile: File,
        overlaidRelpaths: List<String>,
        selinuxContext: String,
        log: suspend (String) -> Unit,
    ): Int {
        val lines = if (fileContextsFile.exists()) fileContextsFile.readLines() else emptyList()
        val existingPatterns = lines.mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) null else t.split(Regex("\\s+"), limit = 2)[0]
        }.toSet()

        val additions = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (rel in overlaidRelpaths) {
            val parts = rel.split("/")
            for (i in 1 until parts.size) {
                val dirAbs = "/vendor/" + parts.subList(0, i).joinToString("/")
                val escapedDir = escapeRegex(dirAbs)
                if (seen.add(escapedDir) && dirAbs !in existingPatterns && escapedDir !in existingPatterns) {
                    additions.add("$escapedDir u:object_r:vendor_file:s0")
                }
            }
            val fileAbs = "/vendor/$rel"
            val escapedFile = escapeRegex(fileAbs)
            if (seen.add(escapedFile) && fileAbs !in existingPatterns && escapedFile !in existingPatterns) {
                additions.add("$escapedFile $selinuxContext")
            }
        }

        if (additions.isNotEmpty()) {
            val kept = lines.filter { it.isNotBlank() }
            fileContextsFile.writeText((kept + additions).joinToString("\n") + "\n")
            log("  added ${additions.size} SELinux file_contexts entries ($selinuxContext)")
        }
        return additions.size
    }

    private fun loaderModeProps(mode: LoaderMode, forceHwuiSkiagl: Boolean): List<Pair<String, String>> {
        val props = mutableListOf<Pair<String, String>>()
        when (mode) {
            LoaderMode.SIDE_BY_SIDE -> Unit
            LoaderMode.PANVK -> {
                props.add("ro.hardware.vulkan" to "panvk")
                if (!forceHwuiSkiagl) {
                    props.add("ro.hwui.use_vulkan" to "true")
                }
            }
            LoaderMode.FULL_MESA -> {
                props.add("ro.hardware.egl" to "mesa")
                props.add("ro.hardware.vulkan" to "panvk")
                props.add("ro.opengles.version" to "196610")
            }
        }
        if (forceHwuiSkiagl) {
            props.add("ro.hwui.use_vulkan" to "false")
            props.add("debug.hwui.renderer" to "skiagl")
        }
        return props
    }

    private fun parseProps(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (raw in text.lineSequence()) {
            val s = raw.trim()
            if (s.isEmpty() || s.startsWith("#") || !s.contains("=")) continue
            val idx = s.indexOf('=')
            val k = s.substring(0, idx).trim()
            val v = s.substring(idx + 1).trim()
            if (k.isNotEmpty()) out.add(k to v)
        }
        return out
    }

    private suspend fun mergeBuildProp(
        buildProp: File,
        props: List<Pair<String, String>>,
        log: suspend (String) -> Unit,
    ) {
        if (props.isEmpty()) {
            log("  tidak mengubah vendor/build.prop (mode side-by-side)")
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
            newLines.add("# Advan X1 Mesa Panfrost/PanVK loader config")
            for ((k, v) in appended) newLines.add("$k=$v")
        }
        buildProp.writeText(newLines.joinToString("\n") + "\n")
        log("  merged ${props.size} prop(s); replaced ${written.size}, appended ${appended.size}")
    }

    companion object {
        private const val DEFAULT_SELINUX_CONTEXT = "u:object_r:same_process_hal_file:s0"
    }
}

class PatchException(msg: String) : RuntimeException(msg)

private data class ImageInfo(val isSparse: Boolean, val fs: String, val size: Long)

data class PatchResult(
    val inputFs: String,
    val outputFormat: String = inputFs,
    val inputWasSparse: Boolean,
    val inputSize: Long,
    val outputSize: Long,
    val patchName: String,
    val patchVersion: String,
    val loaderMode: String,
    val overlaidCount: Int,
    val missingCount: Int,
    val seLinuxEntriesAdded: Int,
    val propsMerged: Int,
)

@Serializable
private data class PatcherManifest(
    val name: String,
    val version: String,
    val source_module: String,
    val selinux_context: String? = null,
    val overlay_root: String,
    val vendor_relative_files: List<String>,
    val build_prop_path: String,
    val system_prop_source: String,
    val build_prop_merge_strategy: String,
)

internal data class ErofsSuperblockInfo(
    val magic: Int,
    val featureCompat: Int,
    val blkszbits: Int,
    val blockSize: Int,
    val sbExtslots: Int,
    val buildTime: Long,
    val blocks: Long,
    val uuid: String,
    val volumeName: String,
    val featureIncompat: Int,
    val lz4MaxDistance: Int?,
    val availableComprAlgs: Int,
    val maxPclusterBlks: Int,
    val clusterSize: Int,
    val hasCompression: Boolean,
)

internal object ErofsInspector {
    private const val SB_OFFSET = 1024L
    private const val EROFS_MAGIC = 0xe0f5e1e2.toInt()
    private const val COMPAT_MTIME = 0x0002
    private const val INCOMPAT_ZERO_PADDING = 0x0001
    private const val INCOMPAT_COMPR_CFGS = 0x0002

    private val COMPAT_FLAGS = listOf(
        0x0001 to "SB_CHKSUM",
        0x0002 to "MTIME",
        0x0004 to "XATTR_FILTER",
    )

    private val INCOMPAT_FLAGS = listOf(
        0x0001 to "ZERO_PADDING",
        0x0002 to "COMPR_CFGS/BIG_PCLUSTER",
        0x0004 to "CHUNKED_FILE",
        0x0008 to "DEVICE_TABLE",
        0x0010 to "ZTAILPACKING",
        0x0020 to "FRAGMENTS",
        0x0040 to "DEDUPE",
        0x0080 to "XATTR_PREFIXES",
        0x0100 to "48BIT",
    )

    private val ALGS = listOf(
        0x0001 to "lz4",
        0x0002 to "lzma",
        0x0004 to "deflate",
        0x0008 to "zstd",
    )

    private fun decodeFlags(mask: Int, table: List<Pair<Int, String>>): List<String> {
        val out = mutableListOf<String>()
        var known = 0
        for ((bit, name) in table) {
            known = known or bit
            if ((mask and bit) != 0) out.add(name)
        }
        val unknown = mask and known.inv()
        if (unknown != 0) out.add("UNKNOWN(0x${unknown.toString(16)})")
        return out
    }

    private fun formatUuid(bytes: ByteArray, offset: Int): String {
        val hex = (offset until offset + 16).joinToString("") { "%02x".format(bytes[it]) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
            "${hex.substring(16, 20)}-${hex.substring(20, 32)}"
    }

    fun read(image: File): ErofsSuperblockInfo? {
        return runCatching {
            RandomAccessFile(image, "r").use { raf ->
                if (raf.length() < SB_OFFSET + 86) return@use null
                val sb = ByteArray(128)
                raf.seek(SB_OFFSET)
                val read = raf.read(sb)
                if (read < 86) return@use null

                val buf = ByteBuffer.wrap(sb).order(ByteOrder.LITTLE_ENDIAN)
                val magic = buf.getInt(0)
                if (magic != EROFS_MAGIC) return@use null

                val featureCompat = buf.getInt(8)
                val blkszbits = sb[12].toInt() and 0xff
                val blockSize = 1 shl blkszbits
                val sbExtslots = sb[13].toInt() and 0xff
                val buildTime = buf.getLong(24)
                val blocks = buf.getInt(36).toLong() and 0xffffffffL
                val uuid = formatUuid(sb, 48)
                val volEnd = (64 until 80).firstOrNull { sb[it] == 0.toByte() } ?: 80
                val volumeName = String(sb, 64, volEnd - 64, Charsets.UTF_8)
                val featureIncompat = buf.getInt(80)
                val u1 = buf.getShort(84).toInt() and 0xffff

                var lz4MaxDistance: Int? = null
                var availableComprAlgs = 0
                var maxPclusterBlks = 1
                var hasCompression = false

                if ((featureIncompat and INCOMPAT_COMPR_CFGS) != 0) {
                    availableComprAlgs = u1
                    hasCompression = u1 != 0
                    if ((u1 and 0x0001) != 0) {
                        val cfgOffset = SB_OFFSET + 128 + sbExtslots * 16
                        if (raf.length() >= cfgOffset + 6) {
                            val cfg = ByteArray(16)
                            raf.seek(cfgOffset)
                            val cfgRead = raf.read(cfg)
                            if (cfgRead >= 6) {
                                val cfgBuf = ByteBuffer.wrap(cfg).order(ByteOrder.LITTLE_ENDIAN)
                                val cfgSize = cfgBuf.getShort(0).toInt() and 0xffff
                                if (cfgSize >= 4) {
                                    lz4MaxDistance = cfgBuf.getShort(2).toInt() and 0xffff
                                    val pBlks = cfgBuf.getShort(4).toInt() and 0xffff
                                    if (pBlks > 0) maxPclusterBlks = pBlks
                                }
                            }
                        }
                    }
                } else {
                    lz4MaxDistance = u1
                    hasCompression = u1 > 0
                }

                ErofsSuperblockInfo(
                    magic = magic,
                    featureCompat = featureCompat,
                    blkszbits = blkszbits,
                    blockSize = blockSize,
                    sbExtslots = sbExtslots,
                    buildTime = buildTime,
                    blocks = blocks,
                    uuid = uuid,
                    volumeName = volumeName,
                    featureIncompat = featureIncompat,
                    lz4MaxDistance = lz4MaxDistance,
                    availableComprAlgs = availableComprAlgs,
                    maxPclusterBlks = maxPclusterBlks,
                    clusterSize = maxPclusterBlks * blockSize,
                    hasCompression = hasCompression,
                )
            }
        }.getOrNull()
    }

    fun format(label: String, sb: ErofsSuperblockInfo): List<String> {
        val compat = decodeFlags(sb.featureCompat, COMPAT_FLAGS).ifEmpty { listOf("none") }.joinToString(", ")
        val incompat = decodeFlags(sb.featureIncompat, INCOMPAT_FLAGS).ifEmpty { listOf("none") }.joinToString(", ")
        val comp = when {
            !sb.hasCompression -> "none (uncompressed)"
            (sb.featureIncompat and INCOMPAT_COMPR_CFGS) != 0 ->
                decodeFlags(sb.availableComprAlgs, ALGS).joinToString(", ")
            else -> "lz4/lz4hc (legacy header)"
        }
        val dist = sb.lz4MaxDistance?.toString() ?: "n/a"
        return listOf(
            "  [EROFS $label] block_size=${sb.blockSize} (blkszbits=${sb.blkszbits}), cluster_size=${sb.clusterSize} (${sb.maxPclusterBlks} blk)",
            "    compressor=$comp, lz4_max_distance=$dist",
            "    feature_compat=0x${sb.featureCompat.toString(16)} ($compat)",
            "    feature_incompat=0x${sb.featureIncompat.toString(16)} ($incompat)",
            "    uuid=${sb.uuid}, label=${sb.volumeName.ifEmpty { "(empty)" }}, build_time=${sb.buildTime}, blocks=${sb.blocks}",
        )
    }

    suspend fun logExtractFsOptions(unpackDir: File, log: suspend (String) -> Unit) {
        val cfgDir = File(unpackDir, "config")
        if (!cfgDir.isDirectory) return
        for (f in cfgDir.listFiles().orEmpty()) {
            if (!f.name.endsWith("_fs_options")) continue
            val lines = f.readLines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                log("  [stock ${f.name}]")
                for (ln in lines) log("    $ln")
            }
        }
    }

    suspend fun buildStockSafeArgs(
        stock: ErofsSuperblockInfo?,
        compression: String,
        zArg: String?,
        legacyCompress: Boolean,
        timestamp: Long?,
        fallbackUuid: String,
        fsConfig: File?,
        fileContexts: File?,
        outRaw: File,
        vendorRoot: File,
        log: suspend (String) -> Unit,
    ): List<String> {
        val blockSize = if (stock != null && stock.blockSize in 512..65536) stock.blockSize else 4096
        var effectiveZ = zArg
        if (stock != null && !stock.hasCompression && effectiveZ != null) {
            log("  stock EROFS tanpa kompresi (lz4_max_distance=0); override '$effectiveZ' -> 'none'")
            effectiveZ = null
        }

        val args = mutableListOf<String>()
        if (effectiveZ != null) {
            if (compression in setOf("lzma", "deflate", "zstd") &&
                (stock == null || (stock.featureIncompat and INCOMPAT_COMPR_CFGS) == 0)
            ) {
                log("  WARNING: '$compression' mengaktifkan COMPR_CFGS (0x2) yang tidak ada di stok")
            }
            args.add("-z$effectiveZ")
            args.add("-b$blockSize")
            args.add("-C$blockSize")
            if (stock != null && (stock.featureIncompat and INCOMPAT_COMPR_CFGS) != 0) {
                log("  note: stok memakai COMPR_CFGS/BIG_PCLUSTER (0x2); dipaksa -C$blockSize (tanpa big pcluster)")
            }
            if (legacyCompress) {
                args.add("-Elegacy-compress")
            }
        } else {
            args.add("-b$blockSize")
        }

        val uuid = if (stock != null && stock.uuid != "00000000-0000-0000-0000-000000000000") {
            stock.uuid
        } else {
            fallbackUuid
        }
        args.add("--mount-point=/vendor")
        args.add("-U$uuid")

        if (stock != null && stock.volumeName.isNotEmpty() &&
            stock.volumeName.length <= 15 &&
            stock.volumeName.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' || it == ' ' }
        ) {
            args.add("-L${stock.volumeName}")
        }

        when {
            timestamp != null -> args.add("-T$timestamp")
            stock != null && (stock.featureCompat and COMPAT_MTIME) != 0 && stock.buildTime > 0L ->
                args.add("-T${stock.buildTime}")
        }

        if (fsConfig != null && fsConfig.exists()) {
            args.add("--fs-config-file=${fsConfig.absolutePath}")
        }
        if (fileContexts != null && fileContexts.exists()) {
            args.add("--file-contexts=${fileContexts.absolutePath}")
        }
        args.add(outRaw.absolutePath)
        args.add(vendorRoot.absolutePath)
        return args
    }

    suspend fun compare(
        stock: ErofsSuperblockInfo,
        repacked: ErofsSuperblockInfo,
        log: suspend (String) -> Unit,
    ) {
        log("  [EROFS compare] stock vs repacked:")
        for (line in format("stock", stock)) log(line)
        for (line in format("repacked", repacked)) log(line)

        if (stock.blockSize != repacked.blockSize) {
            log("  WARNING: block_size berbeda (stock=${stock.blockSize}, repacked=${repacked.blockSize})")
        }
        if (repacked.clusterSize > repacked.blockSize) {
            log("  WARNING: repacked memakai BIG_PCLUSTER (cluster_size=${repacked.clusterSize} > block_size=${repacked.blockSize})")
        }

        val extraIncompat = repacked.featureIncompat and stock.featureIncompat.inv()
        if (extraIncompat != 0) {
            val names = decodeFlags(extraIncompat, INCOMPAT_FLAGS).joinToString(", ")
            log("  WARNING: feature_incompat tambahan di hasil repack: 0x${extraIncompat.toString(16)} ($names)")
            if ((extraIncompat and INCOMPAT_ZERO_PADDING) != 0) {
                log("  NOTE: mkfs.erofs 1.8.10 selalu menyalakan ZERO_PADDING (0x1). Jika kernel 5.10 masih error z_erofs_lz4_decompress -3, pilih kompresi 'none'.")
            }
        } else {
            log("  OK: tidak ada feature_incompat tambahan di luar stok")
        }

        val missingIncompat = stock.featureIncompat and repacked.featureIncompat.inv()
        if (missingIncompat != 0) {
            val names = decodeFlags(missingIncompat, INCOMPAT_FLAGS).joinToString(", ")
            log("  INFO: fitur stok dilepas: 0x${missingIncompat.toString(16)} ($names)")
        }

        if (repacked.hasCompression && (repacked.featureIncompat and INCOMPAT_ZERO_PADDING) != 0) {
            log("  INFO: jika kernel 5.10.276 masih memicu 'z_erofs_lz4_decompress: failed to decompress -3', ulangi repack dengan kompresi 'none'.")
        }
    }
}
