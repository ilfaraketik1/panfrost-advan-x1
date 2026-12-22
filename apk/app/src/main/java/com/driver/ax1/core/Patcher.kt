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
import java.util.UUID

/**
 * Pipeline patch vendor.img khusus Advan X1 (MT6789H / Mali-G57 MC2 r0p1, arm64-v8a):
 *   salin input SAF -> deteksi magic header (raw EROFS) -> extract via libextract_erofs.so
 *   -> overlay 5 library Mesa Panfrost & PanVK (lib64/) -> tambah fs_config & SELinux file_contexts
 *   -> terapkan mode loader ke vendor/build.prop -> repack via libmkfs_erofs.so -> tulis ke output SAF.
 */
class Patcher(private val context: Context) {

    enum class LoaderMode(val id: String, val label: String) {
        SIDE_BY_SIDE("side_by_side", "Side-by-side (Aman)"),
        PANVK("panvk", "PanVK (Vulkan)"),
        FULL_MESA("full_mesa", "Panfrost + PanVK"),
    }

    data class PackOptions(
        val erofsCompression: String = "lz4",
        val erofsLevel: Int? = null,
        val legacyCompress: Boolean = true,
        val timestamp: Long? = null,
        val loaderMode: LoaderMode = LoaderMode.SIDE_BY_SIDE,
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
                        "Konversi ke raw EROFS dengan simg2img di PC terlebih dahulu."
                )
            }
            if (info.fs != "erofs") {
                throw PatchException(
                    "Filesystem tidak didukung: ${info.fs}. Di Android APK hanya EROFS raw yang didukung " +
                        "(sesuai partisi /vendor bawaan Advan X1)."
                )
            }

            val unpackDir = File(workdir, "vendor_unpacked").apply { mkdirs() }
            log("[1/5] Membongkar EROFS image")
            runTool(
                "libextract_erofs.so",
                listOf("-i", inputFile.absolutePath, "-x", "-f", "-s", "-o", unpackDir.absolutePath),
                log,
            )

            val layout = locateAndNormalizeVendorLayout(unpackDir, "vendor", log)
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
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
                log("  overlay: $rel (${src.length()} byte)")
                copied.add(rel)
            }

            if (layout.fsConfig != null && copied.isNotEmpty()) {
                ensureFsConfigEntries(layout.fsConfig, copied, log)
            }
            var seLinuxAdded = 0
            if (layout.fileContexts != null && copied.isNotEmpty()) {
                seLinuxAdded = ensureFileContextsEntries(layout.fileContexts, copied, selinuxContext, log)
            }

            log("[3/5] Mengatur vendor/build.prop (mode: ${pack.loaderMode.id})")
            val buildProp = File(layout.vendorRoot, manifest.build_prop_path)
            val systemPropFile = File(payloadCacheDir, "system.prop")
            val propMap = linkedMapOf<String, String>()
            if (systemPropFile.exists()) {
                for ((k, v) in parseProps(systemPropFile.readText())) {
                    propMap[k] = v
                }
            }
            for ((k, v) in loaderModeProps(pack.loaderMode)) {
                propMap[k] = v
            }
            mergeBuildProp(buildProp, propMap.entries.map { it.key to it.value }, log)

            val outRaw = File(workdir, "vendor.patched.img")
            val zArg = pack.erofsCompressArg()
            val modeDesc = when {
                zArg == null -> "none (uncompressed)"
                pack.legacyCompress -> "$zArg, -Elegacy-compress"
                else -> zArg
            }
            log("[4/5] Melakukan repack EROFS ($modeDesc)")
            val mkfsArgs = mutableListOf<String>()
            if (zArg != null) {
                mkfsArgs.add("-z$zArg")
                if (pack.legacyCompress) {
                    mkfsArgs.add("-Elegacy-compress")
                }
            }
            mkfsArgs.add("--mount-point=/vendor")
            mkfsArgs.add("-U${UUID.randomUUID()}")
            if (pack.timestamp != null) {
                mkfsArgs.add("-T${pack.timestamp}")
            }
            if (layout.fsConfig != null && layout.fsConfig.exists()) {
                mkfsArgs.add("--fs-config-file=${layout.fsConfig.absolutePath}")
            }
            if (layout.fileContexts != null && layout.fileContexts.exists()) {
                mkfsArgs.add("--file-contexts=${layout.fileContexts.absolutePath}")
            }
            mkfsArgs.add(outRaw.absolutePath)
            mkfsArgs.add(layout.vendorRoot.absolutePath)
            runTool("libmkfs_erofs.so", mkfsArgs, log)

            log("[5/5] Menyimpan hasil ke lokasi output")
            copyFileToUri(outRaw, outputUri)

            PatchResult(
                inputFs = info.fs,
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

    private suspend fun runTool(binName: String, args: List<String>, log: suspend (String) -> Unit) {
        val binFile = File(nativeLibDir, binName)
        if (!binFile.exists()) {
            throw PatchException("Biner native tidak ditemukan: ${binFile.absolutePath}")
        }
        val cmd = listOf(binFile.absolutePath) + args
        log("$ $binName ${args.joinToString(" ")}")

        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        val proc = pb.start()
        proc.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isNotBlank()) {
                    log("  $line")
                }
            }
        }
        val code = proc.waitFor()
        if (code != 0) {
            throw PatchException("$binName keluar dengan status $code")
        }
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

    private fun loaderModeProps(mode: LoaderMode): List<Pair<String, String>> = when (mode) {
        LoaderMode.SIDE_BY_SIDE -> emptyList()
        LoaderMode.PANVK -> listOf(
            "ro.hardware.vulkan" to "panvk",
            "ro.hwui.use_vulkan" to "true",
        )
        LoaderMode.FULL_MESA -> listOf(
            "ro.hardware.egl" to "mesa",
            "ro.hardware.vulkan" to "panvk",
            "ro.opengles.version" to "196610",
        )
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
