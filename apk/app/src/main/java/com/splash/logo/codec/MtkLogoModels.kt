package com.splash.logo.codec

enum class PixelFormat(val bytesPerPixel: Int, val label: String, val shortLabel: String) {
  BGRA(4, "BGRA (32-bit)", "BGRA"),
  BGR(3, "BGR (24-bit)", "BGR"),
  RGB565_LE(2, "RGB565 LE (16-bit)", "RGB565"),
}

enum class FitMode(val label: String, val shortLabel: String) {
  FILL("Fill (Crop)", "Fill"),
  FIT("Fit (Contain)", "Fit"),
  STRETCH("Stretch", "Stretch"),
}

data class Resolution(val width: Int, val height: Int)

data class ImageSpec(
  val width: Int,
  val height: Int,
  val pixelFormat: PixelFormat,
  val isAutoDetected: Boolean,
) {
  val expectedByteSize: Long
    get() = width.toLong() * height.toLong() * pixelFormat.bytesPerPixel.toLong()
}

data class LogoEntryMeta(
  val index: Int,
  val compressedBytes: ByteArray,
  val rawByteSize: Int,
  val rawSha256: String,
  val spec: ImageSpec?,
  val isBootLogo: Boolean,
  val isModified: Boolean,
  val originalOffsetRel512: Long,
  val originalCompressedSize: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LogoEntryMeta) return false
    return index == other.index &&
      rawByteSize == other.rawByteSize &&
      rawSha256 == other.rawSha256 &&
      spec == other.spec &&
      isBootLogo == other.isBootLogo &&
      isModified == other.isModified &&
      originalOffsetRel512 == other.originalOffsetRel512 &&
      originalCompressedSize == other.originalCompressedSize &&
      compressedBytes.contentEquals(other.compressedBytes)
  }

  override fun hashCode(): Int {
    var result = index
    result = 31 * result + compressedBytes.contentHashCode()
    result = 31 * result + rawByteSize
    result = 31 * result + rawSha256.hashCode()
    result = 31 * result + (spec?.hashCode() ?: 0)
    result = 31 * result + isBootLogo.hashCode()
    result = 31 * result + isModified.hashCode()
    return result
  }
}

data class MtkLogoContainer(
  val sourceLabel: String,
  val originalFileSize: Int,
  val header512: ByteArray,
  val originalTot: Long,
  val hdrDelta: Long,
  val entries: List<LogoEntryMeta>,
) {
  val currentPayloadEnd: Long
    get() {
      val tableBytes = 8L + entries.size.toLong() * 4L
      val compBytes = entries.sumOf { it.compressedBytes.size.toLong() }
      return 512L + tableBytes + compBytes
    }

  val isLikelyTrimmed: Boolean
    get() {
      val originalEnd = 512L + originalTot
      val trailing = originalFileSize.toLong() - originalEnd
      return trailing in 0L until 512L
    }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MtkLogoContainer) return false
    return sourceLabel == other.sourceLabel &&
      originalFileSize == other.originalFileSize &&
      originalTot == other.originalTot &&
      hdrDelta == other.hdrDelta &&
      header512.contentEquals(other.header512) &&
      entries == other.entries
  }

  override fun hashCode(): Int {
    var result = sourceLabel.hashCode()
    result = 31 * result + originalFileSize
    result = 31 * result + header512.contentHashCode()
    result = 31 * result + originalTot.hashCode()
    result = 31 * result + hdrDelta.hashCode()
    result = 31 * result + entries.hashCode()
    return result
  }
}

data class BuildOutput(
  val bytes: ByteArray,
  val totNew: Long,
  val newOffset4: Long,
  val sha256: String,
  val trimmedTo512: Boolean,
  val verifiedImageCount: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is BuildOutput) return false
    return totNew == other.totNew &&
      newOffset4 == other.newOffset4 &&
      sha256 == other.sha256 &&
      trimmedTo512 == other.trimmedTo512 &&
      verifiedImageCount == other.verifiedImageCount &&
      bytes.contentEquals(other.bytes)
  }

  override fun hashCode(): Int {
    var result = bytes.contentHashCode()
    result = 31 * result + totNew.hashCode()
    result = 31 * result + newOffset4.hashCode()
    result = 31 * result + sha256.hashCode()
    return result
  }
}

sealed class MtkLogoException(override val message: String) : Exception(message) {
  class InvalidFileSize(actual: Int) :
    MtkLogoException("File is too small ($actual bytes). Minimum valid MTK logo.img size is 600 bytes.")

  class InvalidMagic(found: Long) :
    MtkLogoException(
      "Invalid MTK logo magic: 0x${found.toString(16).uppercase().padStart(8, '0')} (expected 0x58881688)."
    )

  class CorruptHeader(reason: String) : MtkLogoException("Corrupt logo.img structure: $reason")

  class ZlibError(index: Int, detail: String) :
    MtkLogoException("Failed to decompress image #$index: $detail")

  class BuildSizeExceeded(val rebuiltBytes: Long, val originalBytes: Long) :
    MtkLogoException(
      "Rebuilt size (${rebuiltBytes} B) exceeds original file (${originalBytes} B) by ${rebuiltBytes - originalBytes} B. Try using Fit mode or a simpler image."
    )

  class VerificationFailed(detail: String) :
    MtkLogoException("Self-verification failed: $detail")
}
