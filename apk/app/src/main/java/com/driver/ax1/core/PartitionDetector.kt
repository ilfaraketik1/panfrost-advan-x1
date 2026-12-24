package com.driver.ax1.core

import android.content.Context
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class VendorPartitionInfo(
    val fs: String,
    val isSparse: Boolean = false,
    val blockSize: Int? = null,
    val hasCompression: Boolean? = null,
    val volumeName: String = "",
    val errorMessage: String? = null,
) {
    val isSupported: Boolean get() = !isSparse && (fs == "erofs" || fs == "ext4")

    fun shortBadge(): String = when {
        isSparse -> "SPARSE"
        fs == "erofs" -> "EROFS"
        fs == "ext4" -> "EXT4"
        fs == "error" -> "ERROR"
        else -> "UNKNOWN"
    }

    fun summary(): String = when {
        fs == "error" -> errorMessage ?: "Gagal membaca header partisi."
        isSparse -> "Android sparse — belum didukung langsung di APK. Konversi ke raw EROFS/ext4 dengan simg2img dulu."
        fs == "erofs" -> {
            val parts = mutableListOf("raw")
            if (blockSize != null) parts.add("block ${blockSize} B")
            if (hasCompression == true) parts.add("terkompresi")
            else if (hasCompression == false) parts.add("tanpa kompresi")
            if (volumeName.isNotBlank()) parts.add("label=$volumeName")
            "EROFS (${parts.joinToString(", ")})"
        }
        fs == "ext4" -> {
            val parts = mutableListOf("raw")
            if (blockSize != null) parts.add("block ${blockSize} B")
            if (volumeName.isNotBlank()) parts.add("label=$volumeName")
            "EXT4 (${parts.joinToString(", ")})"
        }
        else -> "Format tidak dikenal (hanya mendukung EROFS raw dan ext4 raw)."
    }
}

object VendorPartitionDetector {
    private const val HEADER_READ_SIZE = 4096
    private const val SB_OFFSET = 1024
    private const val EROFS_MAGIC = 0xe0f5e1e2.toInt()
    private const val EROFS_INCOMPAT_COMPR_CFGS = 0x0002
    private const val EXT4_MAGIC = 0xef53

    fun detectFromUri(context: Context, uri: Uri): VendorPartitionInfo {
        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return VendorPartitionInfo(
                    fs = "error",
                    errorMessage = "Tidak bisa membuka file input untuk mengecek tipe partisi.",
                )
            val head = ByteArray(HEADER_READ_SIZE)
            var totalRead = 0
            input.use { stream ->
                while (totalRead < HEADER_READ_SIZE) {
                    val n = stream.read(head, totalRead, HEADER_READ_SIZE - totalRead)
                    if (n <= 0) break
                    totalRead += n
                }
            }
            detectFromHeader(head, totalRead)
        } catch (e: Exception) {
            VendorPartitionInfo(
                fs = "error",
                errorMessage = "Gagal membaca header vendor.img: ${e.message ?: "error"}",
            )
        }
    }

    internal fun detectFromHeader(head: ByteArray, length: Int): VendorPartitionInfo {
        if (length < 4) {
            return VendorPartitionInfo(fs = "error", errorMessage = "File input terlalu kecil ($length byte).")
        }
        val isSparse = head[0] == 0x3a.toByte() &&
            head[1] == 0xff.toByte() &&
            head[2] == 0x26.toByte() &&
            head[3] == 0xed.toByte()
        if (isSparse) {
            return VendorPartitionInfo(fs = "sparse", isSparse = true)
        }
        if (length < SB_OFFSET + 96) {
            return VendorPartitionInfo(fs = "error", errorMessage = "File input terlalu kecil ($length byte).")
        }

        val buf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)

        // Cek magic EROFS di offset 1024
        val erofsMagic = buf.getInt(SB_OFFSET)
        if (erofsMagic == EROFS_MAGIC) {
            val blkszbits = head[SB_OFFSET + 12].toInt() and 0xff
            val blockSize = if (blkszbits in 9..16) 1 shl blkszbits else null
            val featureIncompat = buf.getInt(SB_OFFSET + 80)
            val u1 = buf.getShort(SB_OFFSET + 84).toInt() and 0xffff
            val hasCompression = if ((featureIncompat and EROFS_INCOMPAT_COMPR_CFGS) != 0) {
                u1 != 0
            } else {
                u1 > 0
            }
            val volumeName = readCString(head, SB_OFFSET + 64, 16)
            return VendorPartitionInfo(
                fs = "erofs",
                blockSize = blockSize,
                hasCompression = hasCompression,
                volumeName = volumeName,
            )
        }

        // Cek magic ext4 di offset 1024 + 0x38 (1080)
        val ext4Magic = buf.getShort(SB_OFFSET + 0x38).toInt() and 0xffff
        if (ext4Magic == EXT4_MAGIC) {
            val logBlockSize = buf.getInt(SB_OFFSET + 0x18)
            val blockSize = if (logBlockSize in 0..6) 1024 shl logBlockSize else null
            val volumeName = if (length >= SB_OFFSET + 0x88) {
                readCString(head, SB_OFFSET + 0x78, 16)
            } else {
                ""
            }
            return VendorPartitionInfo(
                fs = "ext4",
                blockSize = blockSize,
                volumeName = volumeName,
            )
        }

        return VendorPartitionInfo(fs = "unknown")
    }

    private fun readCString(bytes: ByteArray, offset: Int, maxLen: Int): String {
        val endLimit = minOf(bytes.size, offset + maxLen)
        var end = offset
        while (end < endLimit && bytes[end] != 0.toByte()) end++
        return String(bytes, offset, end - offset, Charsets.UTF_8).trim()
    }
}
