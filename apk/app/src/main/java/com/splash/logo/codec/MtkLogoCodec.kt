package com.splash.logo.codec

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

object MtkLogoCodec {
  const val MTK_LOGO_MAGIC: Long = 0x58881688L
  const val HEADER_SIZE: Int = 512
  const val MIN_FILE_SIZE: Int = 600
  const val OFFSET_IMAGE_COUNT: Int = 512
  const val OFFSET_TOTAL_SIZE: Int = 516
  const val OFFSET_TABLE_START: Int = 520
  private const val MAX_IMAGE_COUNT: Long = 4096L
  private const val MAX_INFLATED_BYTES: Int = 64 * 1024 * 1024

  const val MIN_SENSIBLE_SHORT_EDGE: Int = 480
  const val MIN_SENSIBLE_LONG_EDGE: Int = 800
  const val MAX_SENSIBLE_EDGE: Int = 4320
  const val MIN_SENSIBLE_ASPECT_RATIO: Double = 1.25
  const val MAX_SENSIBLE_ASPECT_RATIO: Double = 2.65
  val MIN_SENSIBLE_RAW_BYTES: Int =
    MIN_SENSIBLE_SHORT_EDGE * MIN_SENSIBLE_LONG_EDGE * PixelFormat.RGB565_LE.bytesPerPixel

  val COMMON_RESOLUTIONS: List<Resolution> =
    listOf(
      // Common FHD / FHD+ MTK resolutions
      Resolution(1080, 2408),
      Resolution(1080, 2400),
      Resolution(1080, 1920),
      Resolution(1080, 2340),
      Resolution(1080, 2460),
      Resolution(1080, 2412),
      Resolution(1080, 2436),
      Resolution(1080, 2280),
      Resolution(1080, 2248),
      Resolution(1080, 2246),
      Resolution(1080, 2220),
      Resolution(1080, 2160),
      Resolution(1080, 2520),
      // Common HD / HD+ MTK resolutions
      Resolution(720, 1600),
      Resolution(720, 1612),
      Resolution(720, 1280),
      Resolution(720, 1560),
      Resolution(720, 1520),
      Resolution(720, 1640),
      Resolution(720, 1650),
      Resolution(720, 1680),
      Resolution(720, 1440),
      // 1.5K & QHD / QHD+
      Resolution(1200, 2670),
      Resolution(1220, 2712),
      Resolution(1260, 2800),
      Resolution(1440, 3200),
      Resolution(1440, 3120),
      Resolution(1440, 3088),
      Resolution(1440, 3040),
      Resolution(1440, 2960),
      Resolution(1440, 2880),
      Resolution(1440, 2560),
      // Compact phones & tablets
      Resolution(540, 960),
      Resolution(600, 1024),
      Resolution(480, 854),
      Resolution(480, 800),
      Resolution(800, 1280),
      Resolution(1200, 2000),
      Resolution(1200, 1920),
      Resolution(1600, 2560),
    )

  fun isSensibleResolution(width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0) return false
    val shortEdge = minOf(width, height)
    val longEdge = maxOf(width, height)
    if (shortEdge < MIN_SENSIBLE_SHORT_EDGE || longEdge < MIN_SENSIBLE_LONG_EDGE) return false
    if (longEdge > MAX_SENSIBLE_EDGE) return false
    val aspect = longEdge.toDouble() / shortEdge.toDouble()
    return aspect in MIN_SENSIBLE_ASPECT_RATIO..MAX_SENSIBLE_ASPECT_RATIO
  }

  fun isSensibleScreenEntry(entry: LogoEntryMeta): Boolean {
    val spec = entry.spec
    if (spec != null) {
      return isSensibleResolution(spec.width, spec.height)
    }
    return entry.rawByteSize >= MIN_SENSIBLE_RAW_BYTES
  }

  fun detectSpec(rawByteSize: Int): ImageSpec? {
    if (rawByteSize <= 0) return null
    for (res in COMMON_RESOLUTIONS) {
      for (fmt in PixelFormat.entries) {
        val expected = res.width.toLong() * res.height.toLong() * fmt.bytesPerPixel.toLong()
        if (expected == rawByteSize.toLong()) {
          return ImageSpec(res.width, res.height, fmt, isAutoDetected = true)
        }
      }
    }
    return null
  }

  fun suggestDimensionCandidates(rawByteSize: Int): List<ImageSpec> {
    if (rawByteSize < MIN_SENSIBLE_RAW_BYTES) return emptyList()
    val candidates = mutableListOf<ImageSpec>()
    val commonWidths =
      listOf(1080, 720, 1440, 1200, 1220, 1260, 800, 600, 540, 480, 900, 960, 1116, 1152, 1170, 1280, 1344)
    for (fmt in PixelFormat.entries) {
      if (rawByteSize % fmt.bytesPerPixel != 0) continue
      val pixelCount = rawByteSize / fmt.bytesPerPixel
      for (w in commonWidths) {
        if (pixelCount % w == 0) {
          val h = pixelCount / w
          if (isSensibleResolution(w, h)) {
            candidates.add(ImageSpec(w, h, fmt, isAutoDetected = false))
          }
        }
      }
    }
    return candidates.distinct().take(12)
  }

  fun parse(fileBytes: ByteArray, sourceLabel: String): MtkLogoContainer {
    if (fileBytes.size < MIN_FILE_SIZE) {
      throw MtkLogoException.InvalidFileSize(fileBytes.size)
    }

    val magic = readUInt32LE(fileBytes, 0)
    if (magic != MTK_LOGO_MAGIC) {
      throw MtkLogoException.InvalidMagic(magic)
    }

    val header512 = fileBytes.copyOfRange(0, HEADER_SIZE)
    val offset4 = readUInt32LE(fileBytes, 4)

    val imageCountLong = readUInt32LE(fileBytes, OFFSET_IMAGE_COUNT)
    if (imageCountLong <= 0L || imageCountLong > MAX_IMAGE_COUNT) {
      throw MtkLogoException.CorruptHeader("Invalid image count ($imageCountLong).")
    }
    val imageCount = imageCountLong.toInt()

    val tableEnd = OFFSET_TABLE_START.toLong() + imageCountLong * 4L
    if (tableEnd > fileBytes.size.toLong()) {
      throw MtkLogoException.CorruptHeader(
        "Offset table ($tableEnd B) exceeds file size (${fileBytes.size} B)."
      )
    }

    val tot = readUInt32LE(fileBytes, OFFSET_TOTAL_SIZE)
    val minTot = 8L + imageCountLong * 4L
    if (tot < minTot) {
      throw MtkLogoException.CorruptHeader("Total payload size ($tot) is smaller than table header ($minTot).")
    }
    val payloadAbsoluteEnd = HEADER_SIZE.toLong() + tot
    if (payloadAbsoluteEnd > fileBytes.size.toLong()) {
      throw MtkLogoException.CorruptHeader(
        "Payload end ($payloadAbsoluteEnd B) exceeds file size (${fileBytes.size} B)."
      )
    }

    val hdrDelta = offset4 - tot

    val offsets = LongArray(imageCount) { i ->
      readUInt32LE(fileBytes, OFFSET_TABLE_START + i * 4)
    }

    for (i in 0 until imageCount) {
      val off = offsets[i]
      if (off < minTot || off > tot) {
        throw MtkLogoException.CorruptHeader("Offset #$i ($off) is out of payload bounds [$minTot, $tot].")
      }
      if (i > 0 && off < offsets[i - 1]) {
        throw MtkLogoException.CorruptHeader("Offsets are not monotonic at index #$i ($off < ${offsets[i - 1]}).")
      }
    }

    val rawEntries = ArrayList<LogoEntryMeta>(imageCount)
    for (i in 0 until imageCount) {
      val startAbs = (HEADER_SIZE.toLong() + offsets[i]).toInt()
      val endAbs =
        if (i < imageCount - 1) {
          (HEADER_SIZE.toLong() + offsets[i + 1]).toInt()
        } else {
          payloadAbsoluteEnd.toInt()
        }
      if (endAbs <= startAbs) {
        throw MtkLogoException.CorruptHeader("Image #$i has empty compressed range [$startAbs, $endAbs).")
      }
      val compBytes = fileBytes.copyOfRange(startAbs, endAbs)
      val rawBytes =
        try {
          inflateZlib(compBytes)
        } catch (e: Exception) {
          throw MtkLogoException.ZlibError(i, e.message ?: "Unknown inflate failure")
        }
      val rawHash = sha256Hex(rawBytes)
      val detected = detectSpec(rawBytes.size)
      rawEntries.add(
        LogoEntryMeta(
          index = i,
          compressedBytes = compBytes,
          rawByteSize = rawBytes.size,
          rawSha256 = rawHash,
          spec = detected,
          isBootLogo = false,
          isModified = false,
          originalOffsetRel512 = offsets[i],
          originalCompressedSize = compBytes.size,
        )
      )
    }

    val refEntry = rawEntries.first()
    val markedEntries =
      rawEntries.map { entry ->
        val matchesZero =
          entry.rawByteSize == refEntry.rawByteSize && entry.rawSha256 == refEntry.rawSha256
        entry.copy(isBootLogo = matchesZero)
      }

    return MtkLogoContainer(
      sourceLabel = sourceLabel,
      originalFileSize = fileBytes.size,
      header512 = header512,
      originalTot = tot,
      hdrDelta = hdrDelta,
      entries = markedEntries,
    )
  }

  fun build(
    container: MtkLogoContainer,
    trimTo512: Boolean = true,
    maxFileSizeBytes: Long? = container.originalFileSize.toLong(),
  ): BuildOutput {
    val entries = container.entries
    if (entries.isEmpty()) {
      throw MtkLogoException.CorruptHeader("Cannot build empty logo container.")
    }

    val n = entries.size
    val tableHeaderSize = 8L + n.toLong() * 4L
    val newOffsets = LongArray(n)
    var cursor = tableHeaderSize
    for (i in 0 until n) {
      newOffsets[i] = cursor
      cursor += entries[i].compressedBytes.size.toLong()
    }
    val totNew = cursor
    val payloadEnd = HEADER_SIZE.toLong() + totNew

    if (maxFileSizeBytes != null && payloadEnd > maxFileSizeBytes) {
      throw MtkLogoException.BuildSizeExceeded(payloadEnd, maxFileSizeBytes)
    }

    val originalOffset4 = container.originalTot + container.hdrDelta
    val newOffset4 = if (originalOffset4 == 0L) 0L else totNew + container.hdrDelta
    if (newOffset4 < 0L || newOffset4 > 0xFFFFFFFFL) {
      throw MtkLogoException.CorruptHeader("Computed offset 4 value ($newOffset4) overflows uint32.")
    }

    val aligned = ((payloadEnd + 511L) / 512L) * 512L
    val outputSize: Int =
      if (trimTo512) {
        if (maxFileSizeBytes != null) minOf(aligned, maxFileSizeBytes).toInt()
        else aligned.toInt()
      } else {
        maxOf(aligned, container.originalFileSize.toLong()).toInt()
      }

    val out = ByteArray(outputSize) { 0xFF.toByte() }
    System.arraycopy(container.header512, 0, out, 0, HEADER_SIZE)

    writeUInt32LE(out, 4, newOffset4)
    writeUInt32LE(out, OFFSET_IMAGE_COUNT, n.toLong())
    writeUInt32LE(out, OFFSET_TOTAL_SIZE, totNew)

    for (i in 0 until n) {
      writeUInt32LE(out, OFFSET_TABLE_START + i * 4, newOffsets[i])
      val comp = entries[i].compressedBytes
      System.arraycopy(comp, 0, out, (HEADER_SIZE.toLong() + newOffsets[i]).toInt(), comp.size)
    }

    verifyBuiltImage(out, n, totNew)

    return BuildOutput(
      bytes = out,
      totNew = totNew,
      newOffset4 = newOffset4,
      sha256 = sha256Hex(out),
      trimmedTo512 = trimTo512,
      verifiedImageCount = n,
    )
  }

  private fun verifyBuiltImage(bytes: ByteArray, expectedCount: Int, expectedTot: Long) {
    if (bytes.size < MIN_FILE_SIZE) {
      throw MtkLogoException.VerificationFailed("Output size ${bytes.size} < $MIN_FILE_SIZE bytes.")
    }
    val magic = readUInt32LE(bytes, 0)
    if (magic != MTK_LOGO_MAGIC) {
      throw MtkLogoException.VerificationFailed(
        "Magic mismatch: 0x${magic.toString(16).uppercase()}"
      )
    }
    val n = readUInt32LE(bytes, OFFSET_IMAGE_COUNT).toInt()
    val tot = readUInt32LE(bytes, OFFSET_TOTAL_SIZE)
    if (n != expectedCount || tot != expectedTot) {
      throw MtkLogoException.VerificationFailed("Header n/tot mismatch after write.")
    }
    val offsets = LongArray(n) { i -> readUInt32LE(bytes, OFFSET_TABLE_START + i * 4) }
    for (i in 0 until n) {
      val start = (HEADER_SIZE.toLong() + offsets[i]).toInt()
      val end =
        if (i < n - 1) (HEADER_SIZE.toLong() + offsets[i + 1]).toInt()
        else (HEADER_SIZE.toLong() + tot).toInt()
      val slice = bytes.copyOfRange(start, end)
      try {
        val raw = inflateZlib(slice)
        if (raw.isEmpty()) {
          throw MtkLogoException.VerificationFailed("Image #$i inflated to 0 bytes.")
        }
      } catch (e: MtkLogoException) {
        throw e
      } catch (e: Exception) {
        throw MtkLogoException.VerificationFailed("Image #$i failed inflate check: ${e.message}")
      }
    }
  }

  fun inflateZlib(compressed: ByteArray): ByteArray {
    val inflater = Inflater()
    try {
      inflater.setInput(compressed)
      val out = ByteArrayOutputStream(maxOf(compressed.size * 4, 4096))
      val buffer = ByteArray(16384)
      var total = 0
      while (!inflater.finished()) {
        val count = inflater.inflate(buffer)
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) {
            throw DataFormatException("Truncated or incomplete zlib stream.")
          }
        } else {
          total += count
          if (total > MAX_INFLATED_BYTES) {
            throw DataFormatException("Inflated image exceeds $MAX_INFLATED_BYTES byte limit.")
          }
          out.write(buffer, 0, count)
        }
      }
      return out.toByteArray()
    } finally {
      inflater.end()
    }
  }

  fun deflateZlib(raw: ByteArray, level: Int = Deflater.BEST_COMPRESSION): ByteArray {
    val deflater = Deflater(level)
    try {
      deflater.setInput(raw)
      deflater.finish()
      val out = ByteArrayOutputStream(maxOf(raw.size / 4, 4096))
      val buffer = ByteArray(16384)
      while (!deflater.finished()) {
        val count = deflater.deflate(buffer)
        if (count > 0) {
          out.write(buffer, 0, count)
        }
      }
      return out.toByteArray()
    } finally {
      deflater.end()
    }
  }

  fun readUInt32LE(bytes: ByteArray, offset: Int): Long {
    val b0 = bytes[offset].toLong() and 0xFFL
    val b1 = bytes[offset + 1].toLong() and 0xFFL
    val b2 = bytes[offset + 2].toLong() and 0xFFL
    val b3 = bytes[offset + 3].toLong() and 0xFFL
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  fun writeUInt32LE(bytes: ByteArray, offset: Int, value: Long) {
    bytes[offset] = (value and 0xFFL).toByte()
    bytes[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
    bytes[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
    bytes[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }
}
