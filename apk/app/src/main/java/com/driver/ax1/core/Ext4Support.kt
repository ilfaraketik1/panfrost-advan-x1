package com.driver.ax1.core

import android.system.Os
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class Ext4CompressionMode(val id: String, val label: String, val desc: String) {
    RAW(
        "raw",
        "none (raw ext4)",
        "ext4 raw standar tanpa dedup/sparse (paling kompatibel untuk semua kernel & recovery, ukuran lebih besar).",
    ),
    COMPACT(
        "compact",
        "compact (rapat + dedup + shrink)",
        "ext4 raw rapat: hapus resize_inode, dedup blok (shared_blocks), lalu tune2fs -m 0, e2fsck -f, & resize2fs -M ke ukuran minimum.",
    ),
    SPARSE(
        "sparse",
        "sparse (shrink + img2simg)",
        "ext4 dirapatkan (tune2fs -m 0, e2fsck -f, resize2fs -M) lalu blok kosong dibuang ke Android sparse (libimg2simg.so) — khusus fastboot.",
    ),
    TO_EROFS(
        "erofs",
        "convert ke EROFS (kompresi penuh)",
        "Konversi ext4 ke EROFS memakai pilihan Kompresi EROFS di atas (lz4/lz4hc/lzma/deflate/zstd). Butuh kernel/fstab EROFS.",
    ),
}

internal data class Ext4SuperblockInfo(
    val inodesCount: Long,
    val blocksCount: Long,
    val firstDataBlock: Long,
    val blockSize: Int,
    val blocksPerGroup: Long,
    val inodesPerGroup: Long,
    val mtime: Long,
    val wtime: Long,
    val mkfsTime: Long,
    val revLevel: Int,
    val inodeSize: Int,
    val descSize: Int,
    val featureCompat: Int,
    val featureIncompat: Int,
    val featureRoCompat: Int,
    val firstMetaBg: Long,
    val uuid: String,
    val volumeName: String,
    val lastMounted: String,
) {
    val sizeBytes: Long get() = blocksCount * blockSize.toLong()
    val is64Bit: Boolean get() = (featureIncompat and INCOMPAT_64BIT) != 0
    val hasMetaBg: Boolean get() = (featureIncompat and INCOMPAT_META_BG) != 0
    val hasFiletype: Boolean get() = (featureIncompat and INCOMPAT_FILETYPE) != 0

    companion object {
        const val INCOMPAT_FILETYPE = 0x0002
        const val INCOMPAT_META_BG = 0x0010
        const val INCOMPAT_EXTENTS = 0x0040
        const val INCOMPAT_64BIT = 0x0080
        const val INCOMPAT_FLEX_BG = 0x0200
        const val INCOMPAT_EA_INODE = 0x0400
        const val INCOMPAT_INLINE_DATA = 0x4000
    }
}

internal data class Ext4ExtractResult(
    val vendorRoot: File,
    val fsConfig: File,
    val fileContexts: File,
    val entryCount: Int,
    val selinuxCount: Int,
    val skippedSpecial: Int,
)

/**
 * Pembaca, ekstraktor, dan repacker image ext4 murni untuk Android APK (tanpa butuh root atau debugfs).
 * - Ekstraksi membaca struktur on-disk ext4 langsung via RandomAccessFile (streaming 64 KiB).
 * - Mendukung extents (leaf & interior + hole + unwritten), direct/indirect/double/triple block,
 *   inline data, symlink cepat & lambat, direktori linear & HTree, serta xattr security.selinux
 *   (ibody inline, external block, dan ea_inode).
 * - Repack menggunakan biner arm64 bawaan APK: libmke2fs.so (dengan mke2fs.conf kompatibel Android)
 *   dan libe2fsdroid.so (-e -S -C -a /vendor -f).
 */
internal object Ext4Support {
    private const val SB_OFFSET = 1024L
    private const val SB_SIZE = 1024
    private const val EXT4_MAGIC = 0xEF53

    private const val S_IFMT = 0xF000
    private const val S_IFDIR = 0x4000
    private const val S_IFREG = 0x8000
    private const val S_IFLNK = 0xA000

    private const val EXT4_EXTENTS_FL = 0x00080000
    private const val EXT4_INLINE_DATA_FL = 0x10000000
    private const val EXT4_EXT_MAGIC = 0xF30A
    private const val EXT4_XATTR_MAGIC = 0xEA020000.toInt()
    private const val EXT4_XATTR_INDEX_SECURITY = 6
    private const val EXT4_XATTR_INDEX_SYSTEM = 7

    private const val FT_UNKNOWN = 0
    private const val FT_REG_FILE = 1
    private const val FT_DIR = 2
    private const val FT_SYMLINK = 7
    private const val FT_DIR_CSUM = 0xDE

    private const val ROOT_INODE = 2
    private const val DEFAULT_VENDOR_FILE_CONTEXT = "u:object_r:vendor_file:s0"
    private const val COPY_BUF_SIZE = 64 * 1024
    private const val MIN_EXT4_RAW_BYTES = 16L * 1024L * 1024L
    private const val MIN_EXT4_COMPACT_BYTES = 8L * 1024L * 1024L
    private const val EXT4_RAW_HEADROOM_BYTES = 8L * 1024L * 1024L
    private const val EXT4_SAFE_RETRY_HEADROOM_BYTES = 12L * 1024L * 1024L
    private const val MAX_SYMLINK_BYTES = 4096

    private val SYSTEM_BIN_DIRS = listOf(
        "/system/bin",
        "/system/xbin",
        "/vendor/bin",
        "/data/data/com.termux/files/usr/bin",
    )

    private val COMPAT_FLAGS = listOf(
        0x0001 to "DIR_PREALLOC",
        0x0004 to "HAS_JOURNAL",
        0x0008 to "EXT_ATTR",
        0x0010 to "RESIZE_INODE",
        0x0020 to "DIR_INDEX",
        0x0040 to "LAZY_BG",
        0x0200 to "SPARSE_SUPER2",
        0x1000 to "ORPHAN_FILE",
    )

    private val INCOMPAT_FLAGS = listOf(
        0x0001 to "COMPRESSION",
        0x0002 to "FILETYPE",
        0x0004 to "RECOVER",
        0x0008 to "JOURNAL_DEV",
        0x0010 to "META_BG",
        0x0040 to "EXTENTS",
        0x0080 to "64BIT",
        0x0200 to "FLEX_BG",
        0x0400 to "EA_INODE",
        0x2000 to "CSUM_SEED",
        0x4000 to "INLINE_DATA",
        0x10000 to "ENCRYPT",
        0x20000 to "CASEFOLD",
    )

    private val RO_COMPAT_FLAGS = listOf(
        0x0001 to "SPARSE_SUPER",
        0x0002 to "LARGE_FILE",
        0x0008 to "HUGE_FILE",
        0x0010 to "GDT_CSUM",
        0x0020 to "DIR_NLINK",
        0x0040 to "EXTRA_ISIZE",
        0x0400 to "METADATA_CSUM",
        0x2000 to "VERITY",
        0x8000 to "ORPHAN_PRESENT",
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

    private fun readCString(bytes: ByteArray, offset: Int, maxLen: Int): String {
        val endLimit = min(bytes.size, offset + maxLen)
        var end = offset
        while (end < endLimit && bytes[end] != 0.toByte()) end++
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    private fun u16(buf: ByteBuffer, off: Int): Int = buf.getShort(off).toInt() and 0xFFFF
    private fun u32(buf: ByteBuffer, off: Int): Long = buf.getInt(off).toLong() and 0xFFFFFFFFL

    fun readSuperblock(image: File): Ext4SuperblockInfo? {
        return runCatching {
            RandomAccessFile(image, "r").use { raf ->
                if (raf.length() < SB_OFFSET + 256) return@use null
                val rawLen = min(SB_SIZE.toLong(), raf.length() - SB_OFFSET).toInt()
                val sb = ByteArray(SB_SIZE)
                raf.seek(SB_OFFSET)
                val read = raf.read(sb, 0, rawLen)
                if (read < 256) return@use null

                val buf = ByteBuffer.wrap(sb).order(ByteOrder.LITTLE_ENDIAN)
                val magic = u16(buf, 0x38)
                if (magic != EXT4_MAGIC) return@use null

                val inodesCount = u32(buf, 0x00)
                val blocksCountLo = u32(buf, 0x04)
                val firstDataBlock = u32(buf, 0x14)
                val logBlockSize = buf.getInt(0x18)
                if (logBlockSize !in 0..6) return@use null
                val blockSize = 1024 shl logBlockSize
                val blocksPerGroup = u32(buf, 0x20)
                val inodesPerGroup = u32(buf, 0x28)
                val mtime = u32(buf, 0x30)
                val wtime = u32(buf, 0x34)
                val revLevel = buf.getInt(0x4C)
                val inodeSize = if (revLevel >= 1) max(128, u16(buf, 0x58)) else 128
                val featureCompat = buf.getInt(0x5C)
                val featureIncompat = buf.getInt(0x60)
                val featureRoCompat = buf.getInt(0x64)
                val uuid = formatUuid(sb, 0x68)
                val volumeName = readCString(sb, 0x78, 16)
                val lastMounted = readCString(sb, 0x88, 64)
                val is64Bit = (featureIncompat and Ext4SuperblockInfo.INCOMPAT_64BIT) != 0
                val rawDescSize = u16(buf, 0xFE)
                val descSize = if (is64Bit && rawDescSize >= 64) rawDescSize else 32
                val firstMetaBg = u32(buf, 0x104)
                val mkfsTime = if (read >= 0x10C) u32(buf, 0x108) else 0L
                val blocksCountHi = if (is64Bit && read >= 0x154) u32(buf, 0x150) else 0L
                val blocksCount = (blocksCountHi shl 32) or blocksCountLo

                Ext4SuperblockInfo(
                    inodesCount = inodesCount,
                    blocksCount = blocksCount,
                    firstDataBlock = firstDataBlock,
                    blockSize = blockSize,
                    blocksPerGroup = blocksPerGroup,
                    inodesPerGroup = inodesPerGroup,
                    mtime = mtime,
                    wtime = wtime,
                    mkfsTime = mkfsTime,
                    revLevel = revLevel,
                    inodeSize = inodeSize,
                    descSize = descSize,
                    featureCompat = featureCompat,
                    featureIncompat = featureIncompat,
                    featureRoCompat = featureRoCompat,
                    firstMetaBg = firstMetaBg,
                    uuid = uuid,
                    volumeName = volumeName,
                    lastMounted = lastMounted,
                )
            }
        }.getOrNull()
    }

    fun formatSuperblock(label: String, sb: Ext4SuperblockInfo): List<String> {
        val compat = decodeFlags(sb.featureCompat, COMPAT_FLAGS).ifEmpty { listOf("none") }.joinToString(", ")
        val incompat = decodeFlags(sb.featureIncompat, INCOMPAT_FLAGS).ifEmpty { listOf("none") }.joinToString(", ")
        val roCompat = decodeFlags(sb.featureRoCompat, RO_COMPAT_FLAGS).ifEmpty { listOf("none") }.joinToString(", ")
        return listOf(
            "  [ext4 $label] block_size=${sb.blockSize}, inode_size=${sb.inodeSize}, desc_size=${sb.descSize}, blocks=${sb.blocksCount} (${sb.sizeBytes} byte)",
            "    uuid=${sb.uuid}, label=${sb.volumeName.ifEmpty { "(empty)" }}, mount=${sb.lastMounted.ifEmpty { "(empty)" }}",
            "    compat=0x${sb.featureCompat.toString(16)} ($compat)",
            "    incompat=0x${sb.featureIncompat.toString(16)} ($incompat)",
            "    ro_compat=0x${sb.featureRoCompat.toString(16)} ($roCompat)",
        )
    }

    suspend fun compare(
        stock: Ext4SuperblockInfo,
        repacked: Ext4SuperblockInfo,
        log: suspend (String) -> Unit,
    ) {
        log("  [ext4 compare] stock vs repacked:")
        for (line in formatSuperblock("stock", stock)) log(line)
        for (line in formatSuperblock("repacked", repacked)) log(line)
        if (stock.blockSize != repacked.blockSize) {
            log("  WARNING: block_size berbeda (stock=${stock.blockSize}, repacked=${repacked.blockSize})")
        }
        val extraIncompat = repacked.featureIncompat and stock.featureIncompat.inv()
        if (extraIncompat != 0) {
            val names = decodeFlags(extraIncompat, INCOMPAT_FLAGS).joinToString(", ")
            log("  INFO: feature_incompat tambahan di hasil repack: 0x${extraIncompat.toString(16)} ($names)")
        } else {
            log("  OK: tidak ada feature_incompat tambahan di luar stok")
        }
    }

    fun safeCopyOverlay(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        val dstPath = dst.toPath()
        if (Files.isSymbolicLink(dstPath) || dst.exists()) {
            dst.delete()
        }
        src.copyTo(dst, overwrite = true)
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

    /**
     * Memastikan seluruh path hasil overlay memiliki aturan exact-path di vendor_file_contexts
     * dengan label yang diminta. Aturan exact-path diperlukan karena di libselinux/e2fsdroid
     * aturan literal lebih spesifik mengalahkan aturan regex seperti /(vendor|system/vendor)/...
     */
    suspend fun ensureExactFileContexts(
        fileContextsFile: File,
        overlaidRelpaths: List<String>,
        selinuxContext: String,
        log: suspend (String) -> Unit,
    ): Int {
        val lines = if (fileContextsFile.exists()) fileContextsFile.readLines() else emptyList()
        val targetMap = linkedMapOf<String, String>()
        for (rel in overlaidRelpaths) {
            val parts = rel.split("/")
            for (i in 1 until parts.size) {
                val dirAbs = "/vendor/" + parts.subList(0, i).joinToString("/")
                val escapedDir = escapeRegex(dirAbs)
                targetMap.putIfAbsent(escapedDir, "u:object_r:vendor_file:s0")
            }
            val fileAbs = "/vendor/$rel"
            val escapedFile = escapeRegex(fileAbs)
            targetMap[escapedFile] = selinuxContext
        }

        // Buat pemetaan unescaped -> escaped agar aturan exact lama ikut ter-replace bila berbeda.
        val unescapedToKey = mutableMapOf<String, String>()
        for (rel in overlaidRelpaths) {
            val parts = rel.split("/")
            for (i in 1 until parts.size) {
                val dirAbs = "/vendor/" + parts.subList(0, i).joinToString("/")
                unescapedToKey[dirAbs] = escapeRegex(dirAbs)
            }
            val fileAbs = "/vendor/$rel"
            unescapedToKey[fileAbs] = escapeRegex(fileAbs)
        }

        val kept = mutableListOf<String>()
        val satisfied = mutableSetOf<String>()
        var updated = 0

        for (line in lines) {
            val t = line.trim()
            if (t.isEmpty()) continue
            if (t.startsWith("#")) {
                kept.add(t)
                continue
            }
            val parts = t.split(Regex("\\s+"), limit = 2)
            val pattern = parts[0]
            val existingCtx = parts.getOrNull(1)?.trim() ?: ""
            val key = if (targetMap.containsKey(pattern)) pattern else unescapedToKey[pattern]
            if (key != null) {
                val desiredCtx = targetMap[key]!!
                // Untuk direktori parent, pertahankan label stok jika sudah ada.
                val isTargetFile = desiredCtx == selinuxContext
                if (!isTargetFile) {
                    kept.add(t)
                    satisfied.add(key)
                } else if (existingCtx == desiredCtx) {
                    kept.add(t)
                    satisfied.add(key)
                } else {
                    // Ganti label lama dengan label HAL yang dibutuhkan.
                    updated++
                }
            } else {
                kept.add(t)
            }
        }

        val additions = mutableListOf<String>()
        for ((pattern, ctx) in targetMap) {
            if (pattern !in satisfied) {
                additions.add("$pattern $ctx")
            }
        }

        if (additions.isNotEmpty() || updated > 0) {
            fileContextsFile.writeText((kept + additions).joinToString("\n") + "\n")
            log("  updated SELinux file_contexts: +${additions.size} entry (replaced $updated, $selinuxContext)")
        }
        return additions.size
    }

    suspend fun extract(
        image: File,
        unpackDir: File,
        stock: Ext4SuperblockInfo?,
        log: suspend (String) -> Unit,
    ): Ext4ExtractResult {
        val sb = stock ?: readSuperblock(image)
            ?: throw PatchException("Superblock ext4 tidak valid atau rusak.")
        val vendorRoot = File(unpackDir, "vendor").apply {
            deleteRecursively()
            mkdirs()
        }
        val configDir = File(unpackDir, "config").apply { mkdirs() }
        val fsConfigFile = File(configDir, "vendor_fs_config")
        val fileContextsFile = File(configDir, "vendor_file_contexts")

        val fsConfigLines = mutableListOf<String>()
        val fileContextLines = mutableListOf<String>()
        // Rule fallback di baris pertama agar lost+found dan node tanpa xattr selalu terlabeli.
        fileContextLines.add("/vendor(/.*)? $DEFAULT_VENDOR_FILE_CONTEXT")

        val result = RandomAccessFile(image, "r").use { raf ->
            val reader = Ext4Reader(raf, sb)
            val rootInode = reader.readInode(ROOT_INODE)
                ?: throw PatchException("Root inode (2) tidak dapat dibaca dari image ext4.")
            val rootModeOctal = "%04o".format(rootInode.mode and 0x0FFF)
            fsConfigLines.add("/ ${rootInode.uid} ${rootInode.gid} $rootModeOctal")
            fsConfigLines.add("vendor ${rootInode.uid} ${rootInode.gid} $rootModeOctal")

            var entryCount = 0
            var selinuxCount = 0
            var skippedSpecial = 0

            val rootCtx = reader.readSelinuxContext(rootInode)
            if (!rootCtx.isNullOrEmpty()) {
                fileContextLines.add("/vendor $rootCtx")
                selinuxCount++
            }

            val visitedDirs = mutableSetOf<Int>()

            fun extractDir(dirInodeNum: Int, dirInode: Ext4Inode, relDir: String, localDir: File) {
                if (!visitedDirs.add(dirInodeNum)) return
                val entries = reader.readDirEntries(dirInode)
                for (entry in entries) {
                    if (entry.name == "." || entry.name == "..") continue
                    if (relDir.isEmpty() && entry.name == "lost+found") continue
                    if (entry.name.contains('/') || entry.name.contains('\u0000')) continue

                    val childRel = if (relDir.isEmpty()) entry.name else "$relDir/${entry.name}"
                    val childFile = File(localDir, entry.name)
                    val childInode = reader.readInode(entry.inode) ?: continue
                    val modeType = childInode.mode and S_IFMT
                    val fileType = when {
                        entry.fileType == FT_DIR || modeType == S_IFDIR -> FT_DIR
                        entry.fileType == FT_REG_FILE || modeType == S_IFREG -> FT_REG_FILE
                        entry.fileType == FT_SYMLINK || modeType == S_IFLNK -> FT_SYMLINK
                        else -> FT_UNKNOWN
                    }

                    val modeOctal = "%04o".format(childInode.mode and 0x0FFF)
                    when (fileType) {
                        FT_DIR -> {
                            childFile.mkdirs()
                            fsConfigLines.add("vendor/$childRel ${childInode.uid} ${childInode.gid} $modeOctal")
                            val ctx = reader.readSelinuxContext(childInode)
                            if (!ctx.isNullOrEmpty()) {
                                fileContextLines.add("${escapeRegex("/vendor/$childRel")} $ctx")
                                selinuxCount++
                            }
                            entryCount++
                            extractDir(entry.inode, childInode, childRel, childFile)
                        }
                        FT_REG_FILE -> {
                            childFile.parentFile?.mkdirs()
                            val p = childFile.toPath()
                            if (Files.isSymbolicLink(p) || childFile.exists()) childFile.delete()
                            FileOutputStream(childFile).use { out ->
                                reader.streamFileData(childInode, out)
                            }
                            fsConfigLines.add("vendor/$childRel ${childInode.uid} ${childInode.gid} $modeOctal")
                            val ctx = reader.readSelinuxContext(childInode)
                            if (!ctx.isNullOrEmpty()) {
                                fileContextLines.add("${escapeRegex("/vendor/$childRel")} $ctx")
                                selinuxCount++
                            }
                            entryCount++
                        }
                        FT_SYMLINK -> {
                            childFile.parentFile?.mkdirs()
                            val target = reader.readSymlinkTarget(childInode)
                            if (target != null) {
                                val p = childFile.toPath()
                                if (Files.isSymbolicLink(p) || childFile.exists()) childFile.delete()
                                Os.symlink(target, childFile.absolutePath)
                                fsConfigLines.add("vendor/$childRel ${childInode.uid} ${childInode.gid} $modeOctal")
                                val ctx = reader.readSelinuxContext(childInode)
                                if (!ctx.isNullOrEmpty()) {
                                    fileContextLines.add("${escapeRegex("/vendor/$childRel")} $ctx")
                                    selinuxCount++
                                }
                                entryCount++
                            } else {
                                skippedSpecial++
                            }
                        }
                        else -> {
                            skippedSpecial++
                        }
                    }
                }
            }

            extractDir(ROOT_INODE, rootInode, "", vendorRoot)
            Triple(entryCount, selinuxCount, skippedSpecial)
        }

        fsConfigFile.writeText(fsConfigLines.joinToString("\n") + "\n")
        fileContextsFile.writeText(fileContextLines.joinToString("\n") + "\n")

        log("  ext4 extracted: ${result.first} entry, ${result.second} label SELinux" +
            if (result.third > 0) ", ${result.third} node khusus dilewati" else "")

        return Ext4ExtractResult(
            vendorRoot = vendorRoot,
            fsConfig = fsConfigFile,
            fileContexts = fileContextsFile,
            entryCount = result.first,
            selinuxCount = result.second,
            skippedSpecial = result.third,
        )
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(COPY_BUF_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private data class TreeStats(
        val totalBytes: Long,
        val uniqueBytes: Long,
        val entryCount: Long,
        val duplicateFiles: Int,
    )

    private fun countTreeStats(dir: File, blockSize: Int, dedupFiles: Boolean): TreeStats {
        val bs = blockSize.toLong()
        var totalBytes = 0L
        var entryCount = 0L
        val filesBySize = if (dedupFiles) mutableMapOf<Long, MutableList<File>>() else null
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                entryCount++
                val path = child.toPath()
                when {
                    Files.isSymbolicLink(path) -> {
                        val targetLen = runCatching { Files.readSymbolicLink(path).toString().length }.getOrDefault(64)
                        totalBytes += if (targetLen > 60) bs else 0L
                    }
                    child.isDirectory -> {
                        totalBytes += bs
                        stack.addLast(child)
                    }
                    child.isFile -> {
                        val len = child.length()
                        val aligned = ((len + bs - 1L) / bs) * bs
                        totalBytes += aligned
                        if (filesBySize != null && len >= bs) {
                            filesBySize.getOrPut(len) { mutableListOf() }.add(child)
                        }
                    }
                }
            }
        }

        var savedBytes = 0L
        var duplicateFiles = 0
        if (filesBySize != null) {
            for ((len, group) in filesBySize) {
                if (group.size < 2) continue
                val aligned = ((len + bs - 1L) / bs) * bs
                val seenHashes = mutableSetOf<String>()
                for (f in group) {
                    val h = runCatching { sha256File(f) }.getOrNull() ?: continue
                    if (!seenHashes.add(h)) {
                        savedBytes += aligned
                        duplicateFiles++
                    }
                }
            }
        }

        return TreeStats(
            totalBytes = totalBytes,
            uniqueBytes = max(0L, totalBytes - savedBytes),
            entryCount = entryCount,
            duplicateFiles = duplicateFiles,
        )
    }

    private fun ensureRootFsConfigEntries(fsConfig: File, rootMode: String = "0755") {
        val lines = if (fsConfig.exists()) fsConfig.readLines().toMutableList() else mutableListOf()
        val keys = lines.mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) null else t.substringBefore(' ')
        }.toSet()
        val prefix = mutableListOf<String>()
        if ("/" !in keys) prefix.add("/ 0 2000 $rootMode")
        if ("vendor" !in keys) prefix.add("vendor 0 2000 $rootMode")
        if (prefix.isNotEmpty()) {
            fsConfig.writeText((prefix + lines.filter { it.isNotBlank() }).joinToString("\n") + "\n")
        }
    }

    private fun writeMke2fsConfig(workdir: File): File {
        val conf = File(workdir, "mke2fs.conf")
        conf.writeText(
            """
            [defaults]
              base_features = sparse_super,large_file,filetype,resize_inode,dir_index,ext_attr
              default_mntopts = acl,user_xattr
              enable_periodic_fsck = 0
              blocksize = 4096
              inode_size = 256
              inode_ratio = 16384

            [fs_types]
              ext4 = {
                features = has_journal,extent,huge_file,flex_bg,uninit_bg,64bit,dir_nlink,extra_isize
                inode_size = 256
              }
              small = {
                blocksize = 1024
                inode_size = 128
                inode_ratio = 4096
              }
            """.trimIndent() + "\n"
        )
        return conf
    }

    private fun resolveToolBinary(
        nativeLibDir: File,
        bundledName: String,
        fallbackName: String,
    ): String? {
        val bundled = File(nativeLibDir, bundledName)
        if (bundled.exists()) return bundledName
        for (dir in SYSTEM_BIN_DIRS) {
            val candidate = File(dir, fallbackName)
            if (candidate.exists() && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }
        return null
    }

    /**
     * Memperkecil ukuran raw ext4 image ke blok fisik minimum dengan urutan:
     *   1. tune2fs -m 0      (hapus reserved blocks agar ruang bebas bisa dipangkas penuh)
     *   2. e2fsck -f -y      (wajib sebelum resize2fs; exit code 0 dan 1 dianggap sukses)
     *   3. resize2fs -M      (pangkas & truncate file .img ke ukuran minimum)
     */
    suspend fun shrinkImage(
        image: File,
        nativeLibDir: File,
        runTool: suspend (String, List<String>, Map<String, String>, Set<Int>, suspend (String) -> Unit) -> Int,
        log: suspend (String) -> Unit,
    ) {
        val beforeSize = image.length()
        val tune2fsBin = resolveToolBinary(nativeLibDir, "libtune2fs.so", "tune2fs")
        val e2fsckBin = resolveToolBinary(nativeLibDir, "libe2fsck.so", "e2fsck")
        val resize2fsBin = resolveToolBinary(nativeLibDir, "libresize2fs.so", "resize2fs")

        if (tune2fsBin != null) {
            runCatching {
                runTool(tune2fsBin, listOf("-m", "0", image.absolutePath), emptyMap(), setOf(0), log)
            }.onFailure { e ->
                log("  WARNING: tune2fs -m 0 gagal (${e.message}); lanjut ke e2fsck -f.")
            }
        } else {
            log("  WARNING: tune2fs tidak ditemukan (dilewati).")
        }

        if (e2fsckBin == null) {
            log("  WARNING: e2fsck tidak ditemukan; langkah resize2fs -M dilewati.")
            return
        }
        val fsckCode = runTool(
            e2fsckBin,
            listOf("-f", "-y", image.absolutePath),
            emptyMap(),
            setOf(0, 1),
            log,
        )
        if (fsckCode == 1) {
            log("  INFO: e2fsck memperbaiki struktur filesystem (exit 1, aman).")
        }

        if (resize2fsBin == null) {
            log("  WARNING: resize2fs tidak ditemukan (dilewati).")
            return
        }
        runTool(resize2fsBin, listOf("-M", image.absolutePath), emptyMap(), setOf(0), log)

        val afterSize = image.length()
        val saved = beforeSize - afterSize
        if (beforeSize > 0L && saved > 0L) {
            val pct = saved * 100L / beforeSize
            log("  shrink selesai: $beforeSize byte -> $afterSize byte (hemat $pct%)")
        } else {
            log("  shrink selesai: $afterSize byte (ukuran sudah minimum)")
        }
    }

    suspend fun repack(
        stock: Ext4SuperblockInfo?,
        vendorRoot: File,
        fsConfig: File?,
        fileContexts: File?,
        workdir: File,
        outRaw: File,
        timestamp: Long?,
        fallbackUuid: String,
        nativeLibDir: File,
        mode: Ext4CompressionMode = Ext4CompressionMode.COMPACT,
        runTool: suspend (String, List<String>, Map<String, String>, Set<Int>, suspend (String) -> Unit) -> Int,
        log: suspend (String) -> Unit,
    ): String {
        val blockSize = if (stock != null && stock.blockSize in setOf(1024, 2048, 4096)) {
            stock.blockSize
        } else {
            4096
        }
        val inodeSize = if (stock != null && stock.inodeSize >= 256) stock.inodeSize else 256
        val useSharedBlocks = mode == Ext4CompressionMode.COMPACT || mode == Ext4CompressionMode.SPARSE
        val stats = countTreeStats(vendorRoot, blockSize, dedupFiles = useSharedBlocks)
        if (stats.duplicateFiles > 0) {
            log("  deteksi duplikat ext4: ${stats.duplicateFiles} file identik (hemat estimasi ${(stats.totalBytes - stats.uniqueBytes) / 1024} KiB)")
        }

        val uuid = if (stock != null && stock.uuid != "00000000-0000-0000-0000-000000000000") {
            stock.uuid
        } else {
            fallbackUuid
        }
        val label = if (stock != null && stock.volumeName.isNotEmpty() &&
            stock.volumeName.length <= 16 &&
            stock.volumeName.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
        ) {
            stock.volumeName
        } else {
            "vendor"
        }

        val mke2fsConf = writeMke2fsConfig(workdir)
        if (fsConfig != null && fsConfig.exists()) {
            ensureRootFsConfigEntries(fsConfig)
        }

        val effectiveTs = timestamp ?: stock?.let { s ->
            when {
                s.mkfsTime > 0L -> s.mkfsTime
                s.wtime > 0L -> s.wtime
                else -> null
            }
        }

        suspend fun buildExt4Container(targetFile: File, targetBytes: Long, inodeHeadroom: Long, stripResizeInode: Boolean) {
            val blocks = ceil(targetBytes.toDouble() / blockSize.toDouble()).toLong()
            val inodeFloor = if (stripResizeInode) 1024L else 2048L
            val inodes = max(stats.entryCount + inodeHeadroom, inodeFloor)

            val featureOpts = mutableListOf("^has_journal")
            if (stripResizeInode) {
                featureOpts.add("^resize_inode")
            }
            if (stock != null && !stock.is64Bit && blocks <= 0xFFFFFFFFL) {
                featureOpts.add("^64bit")
            }

            if (targetFile.exists()) targetFile.delete()
            val mke2fsArgs = mutableListOf(
                "-t", "ext4",
                "-L", label,
                "-b", blockSize.toString(),
                "-I", inodeSize.toString(),
                "-N", inodes.toString(),
                "-m", "0",
                "-M", "/vendor",
                "-O", featureOpts.joinToString(","),
                "-U", uuid,
                targetFile.absolutePath,
                blocks.toString(),
            )
            runTool("libmke2fs.so", mke2fsArgs, mapOf("MKE2FS_CONFIG" to mke2fsConf.absolutePath), setOf(0), log)

            val e2fsdroidArgs = mutableListOf("-e")
            if (useSharedBlocks) {
                e2fsdroidArgs.add("-s")
            }
            if (effectiveTs != null && effectiveTs > 0L) {
                e2fsdroidArgs.addAll(listOf("-T", effectiveTs.toString()))
            }
            if (fileContexts != null && fileContexts.exists()) {
                e2fsdroidArgs.addAll(listOf("-S", fileContexts.absolutePath))
            }
            if (fsConfig != null && fsConfig.exists()) {
                e2fsdroidArgs.addAll(listOf("-C", fsConfig.absolutePath))
            }
            e2fsdroidArgs.addAll(
                listOf(
                    "-a", "/vendor",
                    "-f", vendorRoot.absolutePath,
                    targetFile.absolutePath,
                ),
            )
            runTool("libe2fsdroid.so", e2fsdroidArgs, emptyMap(), setOf(0), log)
        }

        val rawTarget = if (mode == Ext4CompressionMode.SPARSE) {
            File(workdir, "vendor.ext4.raw.tmp.img")
        } else {
            outRaw
        }

        when (mode) {
            Ext4CompressionMode.RAW -> {
                val est = (stats.totalBytes * 1.08).toLong() + EXT4_RAW_HEADROOM_BYTES
                buildExt4Container(
                    targetFile = rawTarget,
                    targetBytes = max(est, MIN_EXT4_RAW_BYTES),
                    inodeHeadroom = 512L,
                    stripResizeInode = false,
                )
            }
            Ext4CompressionMode.COMPACT -> {
                val baseBytes = stats.uniqueBytes
                val est = (baseBytes * 1.08).toLong() + EXT4_RAW_HEADROOM_BYTES
                try {
                    buildExt4Container(
                        targetFile = rawTarget,
                        targetBytes = max(est, MIN_EXT4_COMPACT_BYTES),
                        inodeHeadroom = 256L,
                        stripResizeInode = true,
                    )
                } catch (e: PatchException) {
                    log("  WARNING: ukuran awal ext4 kurang (${e.message}); mencoba ulang dengan headroom aman...")
                    val safeEst = (stats.totalBytes * 1.12).toLong() + EXT4_SAFE_RETRY_HEADROOM_BYTES
                    buildExt4Container(
                        targetFile = rawTarget,
                        targetBytes = max(safeEst, MIN_EXT4_RAW_BYTES),
                        inodeHeadroom = 512L,
                        stripResizeInode = true,
                    )
                }
                log("  merapatkan ext4 (tune2fs -m 0 -> e2fsck -f -y -> resize2fs -M)")
                shrinkImage(rawTarget, nativeLibDir, runTool, log)
            }
            Ext4CompressionMode.SPARSE -> {
                val est = (stats.totalBytes * 1.08).toLong() + EXT4_RAW_HEADROOM_BYTES
                buildExt4Container(
                    targetFile = rawTarget,
                    targetBytes = max(est, MIN_EXT4_RAW_BYTES),
                    inodeHeadroom = 512L,
                    stripResizeInode = true,
                )
                log("  merapatkan ext4 (tune2fs -m 0 -> e2fsck -f -y -> resize2fs -M)")
                shrinkImage(rawTarget, nativeLibDir, runTool, log)
                log("  mengonversi ext4 -> Android sparse (libimg2simg.so)")
                runTool(
                    "libimg2simg.so",
                    listOf(rawTarget.absolutePath, outRaw.absolutePath, blockSize.toString()),
                    emptyMap(),
                    setOf(0),
                    log,
                )
                val rawSz = rawTarget.length()
                val sparseSz = outRaw.length()
                val pct = if (rawSz > 0L) ((rawSz - sparseSz) * 100L / rawSz) else 0L
                log("  sparse selesai: $rawSz byte -> $sparseSz byte (hemat $pct%)")
                rawTarget.delete()
            }
            Ext4CompressionMode.TO_EROFS -> {
                throw PatchException("Internal error: mode TO_EROFS ditangani oleh libmkfs_erofs.so.")
            }
        }

        return when (mode) {
            Ext4CompressionMode.RAW -> "ext4"
            Ext4CompressionMode.COMPACT -> "ext4-compact"
            Ext4CompressionMode.SPARSE -> "ext4-sparse"
            Ext4CompressionMode.TO_EROFS -> "erofs"
        }
    }

    private data class Ext4Inode(
        val ino: Int,
        val mode: Int,
        val uid: Int,
        val gid: Int,
        val size: Long,
        val blocks: Long,
        val flags: Int,
        val fileAcl: Long,
        val rawOffset: Long,
        val raw: ByteArray,
    ) {
        val extraIsize: Int
            get() = if (raw.size >= 130) {
                ByteBuffer.wrap(raw, 0x80, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
            } else {
                0
            }
    }

    private data class Ext4DirEntry(
        val inode: Int,
        val fileType: Int,
        val name: String,
    )

    private class Ext4Reader(
        private val raf: RandomAccessFile,
        private val sb: Ext4SuperblockInfo,
    ) {
        private val fileLength = raf.length()
        private val blockSize = sb.blockSize
        private val blockSizeL = blockSize.toLong()
        private val ptrsPerBlock = blockSize / 4
        private val groupCount = ceil(sb.blocksCount.toDouble() / sb.blocksPerGroup.toDouble()).toLong().toInt()
        private val gdtStartBlock = if (blockSize == 1024) 2L else 1L
        private val inodeTableBlocks = LongArray(groupCount)
        private val copyBuf = ByteArray(COPY_BUF_SIZE)
        private val zeroBuf = ByteArray(COPY_BUF_SIZE)

        init {
            val descPerBlock = blockSize / sb.descSize
            val descBuf = ByteArray(sb.descSize)
            val bb = ByteBuffer.wrap(descBuf).order(ByteOrder.LITTLE_ENDIAN)
            for (g in 0 until groupCount) {
                val descOff = if (sb.hasMetaBg && g.toLong() >= sb.firstMetaBg * descPerBlock) {
                    val metaIdx = (g / descPerBlock).toLong()
                    val firstBlk = metaIdx * descPerBlock * sb.blocksPerGroup + sb.firstDataBlock
                    val grpInMeta = g % descPerBlock
                    val gdtBlk = if (metaIdx == 0L || grpInMeta == 0) {
                        firstBlk + 1L
                    } else if (grpInMeta == 1) {
                        firstBlk + sb.blocksPerGroup + 1L
                    } else {
                        firstBlk + (descPerBlock - 1).toLong() * sb.blocksPerGroup + 1L
                    }
                    gdtBlk * blockSizeL + (g % descPerBlock).toLong() * sb.descSize.toLong()
                } else {
                    gdtStartBlock * blockSizeL + g.toLong() * sb.descSize.toLong()
                }
                if (descOff < 0L || descOff + sb.descSize > fileLength) break
                raf.seek(descOff)
                raf.readFully(descBuf)
                val lo = u32(bb, 0x08)
                val hi = if (sb.is64Bit && sb.descSize >= 64) u32(bb, 0x28) else 0L
                inodeTableBlocks[g] = (hi shl 32) or lo
            }
        }

        private fun readBlock(blockNum: Long): ByteArray? {
            if (blockNum <= 0L) return null
            val off = blockNum * blockSizeL
            if (off < 0L || off + blockSizeL > fileLength) return null
            val out = ByteArray(blockSize)
            raf.seek(off)
            raf.readFully(out)
            return out
        }

        fun readInode(ino: Int): Ext4Inode? {
            if (ino <= 0 || ino.toLong() > sb.inodesCount) return null
            val idx0 = (ino - 1).toLong()
            val group = (idx0 / sb.inodesPerGroup).toInt()
            if (group !in 0 until groupCount) return null
            val tableBlk = inodeTableBlocks[group]
            if (tableBlk <= 0L) return null
            val indexInGroup = idx0 % sb.inodesPerGroup
            val off = tableBlk * blockSizeL + indexInGroup * sb.inodeSize.toLong()
            if (off < 0L || off + sb.inodeSize > fileLength) return null

            val raw = ByteArray(sb.inodeSize)
            raf.seek(off)
            raf.readFully(raw)
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

            val mode = u16(bb, 0x00)
            val uidLo = u16(bb, 0x02)
            val sizeLo = u32(bb, 0x04)
            val gidLo = u16(bb, 0x18)
            val blocksLo = u32(bb, 0x1C)
            val flags = bb.getInt(0x20)
            val fileAclLo = u32(bb, 0x68)
            val sizeHi = u32(bb, 0x6C)
            val fileAclHi = u16(bb, 0x76).toLong()
            val uidHi = u16(bb, 0x78)
            val gidHi = u16(bb, 0x7A)

            val isReg = (mode and S_IFMT) == S_IFREG
            val size = if (isReg) (sizeHi shl 32) or sizeLo else sizeLo
            val uid = (uidHi shl 16) or uidLo
            val gid = (gidHi shl 16) or gidLo
            val fileAcl = (fileAclHi shl 32) or fileAclLo

            return Ext4Inode(
                ino = ino,
                mode = mode,
                uid = uid,
                gid = gid,
                size = size,
                blocks = blocksLo,
                flags = flags,
                fileAcl = fileAcl,
                rawOffset = off,
                raw = raw,
            )
        }

        private fun readXattrValue(
            inode: Ext4Inode,
            targetIndex: Int,
            targetName: String,
        ): ByteArray? {
            // 1. Cek inline ibody xattr (tepat setelah 128 + i_extra_isize)
            val extra = inode.extraIsize
            if (inode.raw.size > 128 + extra + 4 && extra > 0) {
                val ibodyStart = 128 + extra
                val ibodyMagic = ByteBuffer.wrap(inode.raw, ibodyStart, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int
                if (ibodyMagic == EXT4_XATTR_MAGIC) {
                    val entriesStart = ibodyStart + 4
                    val found = scanXattrEntries(
                        buf = inode.raw,
                        entriesOffset = entriesStart,
                        valueBaseOffset = entriesStart,
                        targetIndex = targetIndex,
                        targetName = targetName,
                    )
                    if (found != null) return found
                }
            }
            // 2. Cek external xattr block (i_file_acl)
            if (inode.fileAcl > 0L) {
                val block = readBlock(inode.fileAcl) ?: return null
                if (block.size >= 36) {
                    val magic = ByteBuffer.wrap(block, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (magic == EXT4_XATTR_MAGIC) {
                        val found = scanXattrEntries(
                            buf = block,
                            entriesOffset = 32,
                            valueBaseOffset = 0,
                            targetIndex = targetIndex,
                            targetName = targetName,
                        )
                        if (found != null) return found
                    }
                }
            }
            return null
        }

        private fun scanXattrEntries(
            buf: ByteArray,
            entriesOffset: Int,
            valueBaseOffset: Int,
            targetIndex: Int,
            targetName: String,
        ): ByteArray? {
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            var pos = entriesOffset
            while (pos + 16 <= buf.size) {
                val nameLen = buf[pos].toInt() and 0xFF
                val nameIndex = buf[pos + 1].toInt() and 0xFF
                val valueOffs = u16(bb, pos + 2)
                val valueInum = u32(bb, pos + 4).toInt()
                val valueSize = u32(bb, pos + 8).toInt()
                if (nameLen == 0 && nameIndex == 0 && valueOffs == 0 && valueInum == 0) break
                val nameEnd = pos + 16 + nameLen
                if (nameEnd > buf.size) break
                if (nameIndex == targetIndex && nameLen == targetName.length) {
                    val name = String(buf, pos + 16, nameLen, Charsets.UTF_8)
                    if (name == targetName) {
                        if (valueSize <= 0 || valueSize > 65536) return ByteArray(0)
                        if (valueInum != 0) {
                            val eaInode = readInode(valueInum) ?: return null
                            return readInodeBytes(eaInode, min(valueSize.toLong(), eaInode.size).toInt())
                        }
                        val vStart = valueBaseOffset + valueOffs
                        if (vStart < 0 || vStart + valueSize > buf.size) return null
                        return buf.copyOfRange(vStart, vStart + valueSize)
                    }
                }
                pos += ((16 + nameLen + 3) and 3.inv())
            }
            return null
        }

        fun readSelinuxContext(inode: Ext4Inode): String? {
            val raw = readXattrValue(inode, EXT4_XATTR_INDEX_SECURITY, "selinux") ?: return null
            if (raw.isEmpty()) return null
            var end = raw.size
            while (end > 0 && raw[end - 1] == 0.toByte()) end--
            if (end <= 0) return null
            val text = String(raw, 0, end, Charsets.UTF_8).trim()
            return text.takeIf { it.isNotEmpty() && !it.contains('\n') && !it.contains(' ') }
        }

        private fun readInlineData(inode: Ext4Inode, maxBytes: Int): ByteArray {
            val out = ByteArray(maxBytes)
            val firstPart = min(60, maxBytes)
            System.arraycopy(inode.raw, 0x28, out, 0, firstPart)
            if (maxBytes > 60) {
                val rest = readXattrValue(inode, EXT4_XATTR_INDEX_SYSTEM, "data")
                if (rest != null) {
                    val toCopy = min(rest.size, maxBytes - 60)
                    System.arraycopy(rest, 0, out, 60, toCopy)
                }
            }
            return out
        }

        private fun collectExtents(
            nodeBytes: ByteArray,
            nodeOff: Int,
            out: MutableList<Triple<Long, Int, Long>>,
            depthGuard: Int = 0,
        ) {
            if (depthGuard > 8 || nodeOff + 12 > nodeBytes.size) return
            val bb = ByteBuffer.wrap(nodeBytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = u16(bb, nodeOff)
            if (magic != EXT4_EXT_MAGIC) return
            val entries = u16(bb, nodeOff + 2)
            val depth = u16(bb, nodeOff + 6)
            var pos = nodeOff + 12
            if (depth == 0) {
                for (i in 0 until entries) {
                    if (pos + 12 > nodeBytes.size) break
                    val logical = u32(bb, pos)
                    val rawLen = u16(bb, pos + 4)
                    val startHi = u16(bb, pos + 6).toLong()
                    val startLo = u32(bb, pos + 8)
                    val isUnwritten = rawLen > 32768
                    val len = if (isUnwritten) rawLen - 32768 else rawLen
                    val phys = if (isUnwritten) 0L else (startHi shl 32) or startLo
                    if (len > 0) {
                        out.add(Triple(logical, len, phys))
                    }
                    pos += 12
                }
            } else {
                for (i in 0 until entries) {
                    if (pos + 12 > nodeBytes.size) break
                    val leafLo = u32(bb, pos + 4)
                    val leafHi = u16(bb, pos + 8).toLong()
                    val childBlk = (leafHi shl 32) or leafLo
                    val child = readBlock(childBlk)
                    if (child != null) {
                        collectExtents(child, 0, out, depthGuard + 1)
                    }
                    pos += 12
                }
            }
        }

        private fun collectIndirectBlocks(
            blockNum: Long,
            level: Int,
            remainingBlocks: LongArray,
            out: MutableList<Long>,
        ) {
            if (remainingBlocks[0] <= 0L) return
            if (blockNum == 0L) {
                val skip = when (level) {
                    1 -> min(remainingBlocks[0], ptrsPerBlock.toLong())
                    2 -> min(remainingBlocks[0], ptrsPerBlock.toLong() * ptrsPerBlock.toLong())
                    else -> min(remainingBlocks[0], ptrsPerBlock.toLong() * ptrsPerBlock.toLong() * ptrsPerBlock.toLong())
                }
                repeat(skip.toInt()) { out.add(0L) }
                remainingBlocks[0] -= skip
                return
            }
            val data = readBlock(blockNum) ?: return
            val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until ptrsPerBlock) {
                if (remainingBlocks[0] <= 0L) break
                val ptr = u32(bb, i * 4)
                if (level == 1) {
                    out.add(ptr)
                    remainingBlocks[0]--
                } else {
                    collectIndirectBlocks(ptr, level - 1, remainingBlocks, out)
                }
            }
        }

        private fun writeZeros(out: FileOutputStream, count: Long) {
            var rem = count
            while (rem > 0L) {
                val n = min(rem, zeroBuf.size.toLong()).toInt()
                out.write(zeroBuf, 0, n)
                rem -= n
            }
        }

        private fun copyPhysicalRange(out: FileOutputStream, startBlock: Long, byteCount: Long) {
            var off = startBlock * blockSizeL
            if (off < 0L || off >= fileLength) {
                writeZeros(out, byteCount)
                return
            }
            var rem = byteCount
            while (rem > 0L) {
                val avail = fileLength - off
                if (avail <= 0L) {
                    writeZeros(out, rem)
                    return
                }
                val chunk = min(min(rem, copyBuf.size.toLong()), avail).toInt()
                raf.seek(off)
                val read = raf.read(copyBuf, 0, chunk)
                if (read <= 0) {
                    writeZeros(out, rem)
                    return
                }
                out.write(copyBuf, 0, read)
                off += read
                rem -= read
            }
        }

        fun streamFileData(inode: Ext4Inode, out: FileOutputStream) {
            val fileSize = inode.size
            if (fileSize <= 0L) return

            if ((inode.flags and EXT4_INLINE_DATA_FL) != 0) {
                val bytes = readInlineData(inode, fileSize.toInt())
                out.write(bytes)
                return
            }

            if ((inode.flags and EXT4_EXTENTS_FL) != 0) {
                val extents = mutableListOf<Triple<Long, Int, Long>>()
                collectExtents(inode.raw, 0x28, extents)
                extents.sortBy { it.first }
                var written = 0L
                var curLogical = 0L
                for ((logical, len, phys) in extents) {
                    if (written >= fileSize) break
                    if (logical > curLogical) {
                        val gapBytes = min((logical - curLogical) * blockSizeL, fileSize - written)
                        writeZeros(out, gapBytes)
                        written += gapBytes
                        curLogical = logical
                    }
                    if (written >= fileSize) break
                    val extBytes = min(len.toLong() * blockSizeL, fileSize - written)
                    if (phys <= 0L) {
                        writeZeros(out, extBytes)
                    } else {
                        copyPhysicalRange(out, phys, extBytes)
                    }
                    written += extBytes
                    curLogical += len.toLong()
                }
                if (written < fileSize) {
                    writeZeros(out, fileSize - written)
                }
                return
            }

            // Legacy direct + single/double/triple indirect blocks
            val totalBlocks = (fileSize + blockSizeL - 1L) / blockSizeL
            val bb = ByteBuffer.wrap(inode.raw, 0x28, 60).order(ByteOrder.LITTLE_ENDIAN)
            val blocks = mutableListOf<Long>()
            val remaining = longArrayOf(totalBlocks)
            for (i in 0 until 12) {
                if (remaining[0] <= 0L) break
                blocks.add(u32(bb, i * 4))
                remaining[0]--
            }
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 12 * 4), 1, remaining, blocks)
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 13 * 4), 2, remaining, blocks)
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 14 * 4), 3, remaining, blocks)

            var written = 0L
            for (blk in blocks) {
                if (written >= fileSize) break
                val n = min(blockSizeL, fileSize - written)
                if (blk == 0L) writeZeros(out, n) else copyPhysicalRange(out, blk, n)
                written += n
            }
            if (written < fileSize) {
                writeZeros(out, fileSize - written)
            }
        }

        private fun readInodeBytes(inode: Ext4Inode, maxBytes: Int): ByteArray {
            val want = min(maxBytes.toLong(), inode.size).toInt()
            if (want <= 0) return ByteArray(0)
            val tmp = java.io.ByteArrayOutputStream(want)
            val fileOut = object : java.io.OutputStream() {
                override fun write(b: Int) {
                    if (tmp.size() < want) tmp.write(b)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    val rem = want - tmp.size()
                    if (rem > 0) tmp.write(b, off, min(len, rem))
                }
            }
            if ((inode.flags and EXT4_INLINE_DATA_FL) != 0) {
                return readInlineData(inode, want)
            }
            if ((inode.flags and EXT4_EXTENTS_FL) != 0) {
                val extents = mutableListOf<Triple<Long, Int, Long>>()
                collectExtents(inode.raw, 0x28, extents)
                extents.sortBy { it.first }
                var curLogical = 0L
                for ((logical, len, phys) in extents) {
                    if (tmp.size() >= want) break
                    if (logical > curLogical) {
                        val gap = min((logical - curLogical) * blockSizeL, (want - tmp.size()).toLong()).toInt()
                        fileOut.write(ByteArray(gap))
                        curLogical = logical
                    }
                    val extLen = min(len.toLong() * blockSizeL, (want - tmp.size()).toLong()).toInt()
                    if (phys <= 0L) {
                        fileOut.write(ByteArray(extLen))
                    } else {
                        val off = phys * blockSizeL
                        val buf = ByteArray(extLen)
                        if (off >= 0L && off < fileLength) {
                            val avail = min(extLen.toLong(), fileLength - off).toInt()
                            raf.seek(off)
                            raf.readFully(buf, 0, avail)
                        }
                        fileOut.write(buf)
                    }
                    curLogical += len.toLong()
                }
                while (tmp.size() < want) fileOut.write(0)
                return tmp.toByteArray()
            }
            val totalBlocks = (want.toLong() + blockSizeL - 1L) / blockSizeL
            val bb = ByteBuffer.wrap(inode.raw, 0x28, 60).order(ByteOrder.LITTLE_ENDIAN)
            val blocks = mutableListOf<Long>()
            val remaining = longArrayOf(totalBlocks)
            for (i in 0 until 12) {
                if (remaining[0] <= 0L) break
                blocks.add(u32(bb, i * 4))
                remaining[0]--
            }
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 12 * 4), 1, remaining, blocks)
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 13 * 4), 2, remaining, blocks)
            if (remaining[0] > 0L) collectIndirectBlocks(u32(bb, 14 * 4), 3, remaining, blocks)
            for (blk in blocks) {
                if (tmp.size() >= want) break
                val n = min(blockSize, want - tmp.size())
                if (blk == 0L) {
                    fileOut.write(ByteArray(n))
                } else {
                    val data = readBlock(blk)
                    if (data != null) fileOut.write(data, 0, n) else fileOut.write(ByteArray(n))
                }
            }
            while (tmp.size() < want) fileOut.write(0)
            return tmp.toByteArray()
        }

        fun readSymlinkTarget(inode: Ext4Inode): String? {
            val size = inode.size.toInt()
            if (size <= 0 || size > MAX_SYMLINK_BYTES) return null
            val eaSectors = if (inode.fileAcl > 0L) blockSizeL / 512L else 0L
            val isInline = (inode.flags and EXT4_INLINE_DATA_FL) != 0
            val isFast = !isInline && size <= 60 && inode.blocks <= eaSectors
            val rawTarget = when {
                isInline -> readInlineData(inode, size)
                isFast -> inode.raw.copyOfRange(0x28, 0x28 + size)
                else -> readInodeBytes(inode, size)
            }
            val nul = rawTarget.indexOf(0)
            val len = if (nul >= 0) nul else rawTarget.size
            if (len <= 0) return null
            return String(rawTarget, 0, len, Charsets.UTF_8)
        }

        private fun parseDirBlock(buf: ByteArray, startOff: Int, endOff: Int, out: MutableList<Ext4DirEntry>) {
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            var pos = startOff
            while (pos + 8 <= endOff) {
                val inodeNum = u32(bb, pos).toInt()
                val recLen = u16(bb, pos + 4)
                val nameLen = buf[pos + 6].toInt() and 0xFF
                val fileType = if (sb.hasFiletype) buf[pos + 7].toInt() and 0xFF else FT_UNKNOWN
                if (recLen < 8 || pos + recLen > endOff) break
                if (inodeNum != 0 && fileType != FT_DIR_CSUM && nameLen > 0 && pos + 8 + nameLen <= endOff) {
                    val name = String(buf, pos + 8, nameLen, Charsets.UTF_8)
                    out.add(Ext4DirEntry(inodeNum, fileType, name))
                }
                pos += recLen
            }
        }

        fun readDirEntries(inode: Ext4Inode): List<Ext4DirEntry> {
            val size = inode.size.toInt()
            if (size <= 0) return emptyList()
            val out = mutableListOf<Ext4DirEntry>()
            if ((inode.flags and EXT4_INLINE_DATA_FL) != 0) {
                val raw = readInlineData(inode, size)
                if (raw.size > 4) {
                    parseDirBlock(raw, 4, raw.size, out)
                }
                return out
            }
            val all = readInodeBytes(inode, size)
            var off = 0
            while (off < all.size) {
                val end = min(off + blockSize, all.size)
                parseDirBlock(all, off, end, out)
                off += blockSize
            }
            return out
        }
    }
}
