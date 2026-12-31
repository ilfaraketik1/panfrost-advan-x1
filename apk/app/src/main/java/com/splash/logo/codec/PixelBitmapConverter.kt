package com.splash.logo.codec

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PixelBitmapConverter {

  fun decodeThumbnail(rawPixels: ByteArray, spec: ImageSpec, maxEdgePx: Int = 360): Bitmap {
    val srcW = spec.width
    val srcH = spec.height
    val bpp = spec.pixelFormat.bytesPerPixel
    require(rawPixels.size == srcW * srcH * bpp) {
      "Raw pixel length ${rawPixels.size} does not match ${srcW}x${srcH}x$bpp."
    }

    val scale = min(1f, maxEdgePx.toFloat() / max(srcW, srcH).toFloat())
    val dstW = max(1, (srcW * scale).roundToInt())
    val dstH = max(1, (srcH * scale).roundToInt())
    val pixels = IntArray(dstW * dstH)
    val sxTable = IntArray(dstW) { dx -> min(srcW - 1, (dx.toLong() * srcW / dstW).toInt()) }

    when (spec.pixelFormat) {
      PixelFormat.BGRA -> {
        for (dy in 0 until dstH) {
          val sy = min(srcH - 1, (dy.toLong() * srcH / dstH).toInt())
          val rowOffset = sy * srcW
          val dstRow = dy * dstW
          for (dx in 0 until dstW) {
            val offset = (rowOffset + sxTable[dx]) shl 2
            val b = rawPixels[offset].toInt() and 0xFF
            val g = rawPixels[offset + 1].toInt() and 0xFF
            val r = rawPixels[offset + 2].toInt() and 0xFF
            val a = rawPixels[offset + 3].toInt() and 0xFF
            pixels[dstRow + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
          }
        }
      }
      PixelFormat.BGR -> {
        for (dy in 0 until dstH) {
          val sy = min(srcH - 1, (dy.toLong() * srcH / dstH).toInt())
          val rowOffset = sy * srcW
          val dstRow = dy * dstW
          for (dx in 0 until dstW) {
            val offset = (rowOffset + sxTable[dx]) * 3
            val b = rawPixels[offset].toInt() and 0xFF
            val g = rawPixels[offset + 1].toInt() and 0xFF
            val r = rawPixels[offset + 2].toInt() and 0xFF
            pixels[dstRow + dx] = -0x1000000 or (r shl 16) or (g shl 8) or b
          }
        }
      }
      PixelFormat.RGB565_LE -> {
        for (dy in 0 until dstH) {
          val sy = min(srcH - 1, (dy.toLong() * srcH / dstH).toInt())
          val rowOffset = sy * srcW
          val dstRow = dy * dstW
          for (dx in 0 until dstW) {
            val offset = (rowOffset + sxTable[dx]) shl 1
            val lo = rawPixels[offset].toInt() and 0xFF
            val hi = rawPixels[offset + 1].toInt() and 0xFF
            val v = lo or (hi shl 8)
            val r5 = (v ushr 11) and 0x1F
            val g6 = (v ushr 5) and 0x3F
            val b5 = v and 0x1F
            val r = (r5 shl 3) or (r5 ushr 2)
            val g = (g6 shl 2) or (g6 ushr 4)
            val b = (b5 shl 3) or (b5 ushr 2)
            pixels[dstRow + dx] = -0x1000000 or (r shl 16) or (g shl 8) or b
          }
        }
      }
    }

    return Bitmap.createBitmap(pixels, dstW, dstH, Bitmap.Config.ARGB_8888)
  }

  fun decodeFullBitmap(rawPixels: ByteArray, spec: ImageSpec): Bitmap {
    val pixels = rawToArgb(rawPixels, spec.width, spec.height, spec.pixelFormat)
    return Bitmap.createBitmap(pixels, spec.width, spec.height, Bitmap.Config.ARGB_8888)
  }

  fun rawToArgb(rawPixels: ByteArray, width: Int, height: Int, format: PixelFormat): IntArray {
    val bpp = format.bytesPerPixel
    require(rawPixels.size == width * height * bpp) {
      "Raw pixel length ${rawPixels.size} does not match ${width}x${height}x$bpp."
    }
    val pixels = IntArray(width * height)
    when (format) {
      PixelFormat.BGRA -> {
        var byteIdx = 0
        for (i in pixels.indices) {
          val b = rawPixels[byteIdx].toInt() and 0xFF
          val g = rawPixels[byteIdx + 1].toInt() and 0xFF
          val r = rawPixels[byteIdx + 2].toInt() and 0xFF
          val a = rawPixels[byteIdx + 3].toInt() and 0xFF
          pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
          byteIdx += 4
        }
      }
      PixelFormat.BGR -> {
        var byteIdx = 0
        for (i in pixels.indices) {
          val b = rawPixels[byteIdx].toInt() and 0xFF
          val g = rawPixels[byteIdx + 1].toInt() and 0xFF
          val r = rawPixels[byteIdx + 2].toInt() and 0xFF
          pixels[i] = -0x1000000 or (r shl 16) or (g shl 8) or b
          byteIdx += 3
        }
      }
      PixelFormat.RGB565_LE -> {
        var byteIdx = 0
        for (i in pixels.indices) {
          val lo = rawPixels[byteIdx].toInt() and 0xFF
          val hi = rawPixels[byteIdx + 1].toInt() and 0xFF
          val v = lo or (hi shl 8)
          val r5 = (v ushr 11) and 0x1F
          val g6 = (v ushr 5) and 0x3F
          val b5 = v and 0x1F
          val r = (r5 shl 3) or (r5 ushr 2)
          val g = (g6 shl 2) or (g6 ushr 4)
          val b = (b5 shl 3) or (b5 ushr 2)
          pixels[i] = -0x1000000 or (r shl 16) or (g shl 8) or b
          byteIdx += 2
        }
      }
    }
    return pixels
  }

  fun encodeBitmapToRaw(source: Bitmap, targetSpec: ImageSpec, fitMode: FitMode): ByteArray {
    val targetW = targetSpec.width
    val targetH = targetSpec.height
    val rendered = renderBitmapWithFitMode(source, targetW, targetH, fitMode)
    val argb = IntArray(targetW * targetH)
    rendered.getPixels(argb, 0, targetW, 0, 0, targetW, targetH)
    if (rendered !== source) {
      rendered.recycle()
    }
    return argbToRawBytes(argb, targetSpec.pixelFormat)
  }

  fun argbToRawBytes(argb: IntArray, format: PixelFormat): ByteArray {
    val bpp = format.bytesPerPixel
    val out = ByteArray(argb.size * bpp)

    when (format) {
      PixelFormat.BGRA -> {
        var idx = 0
        for (px in argb) {
          out[idx] = (px and 0xFF).toByte() // B
          out[idx + 1] = ((px ushr 8) and 0xFF).toByte() // G
          out[idx + 2] = ((px ushr 16) and 0xFF).toByte() // R
          out[idx + 3] = ((px ushr 24) and 0xFF).toByte() // A
          idx += 4
        }
      }
      PixelFormat.BGR -> {
        var idx = 0
        for (px in argb) {
          out[idx] = (px and 0xFF).toByte() // B
          out[idx + 1] = ((px ushr 8) and 0xFF).toByte() // G
          out[idx + 2] = ((px ushr 16) and 0xFF).toByte() // R
          idx += 3
        }
      }
      PixelFormat.RGB565_LE -> {
        var idx = 0
        for (px in argb) {
          val r = (px ushr 16) and 0xFF
          val g = (px ushr 8) and 0xFF
          val b = px and 0xFF
          val r5 = (r ushr 3) and 0x1F
          val g6 = (g ushr 2) and 0x3F
          val b5 = (b ushr 3) and 0x1F
          val rgb565 = (r5 shl 11) or (g6 shl 5) or b5
          out[idx] = (rgb565 and 0xFF).toByte()
          out[idx + 1] = ((rgb565 ushr 8) and 0xFF).toByte()
          idx += 2
        }
      }
    }

    return out
  }

  private fun renderBitmapWithFitMode(
    source: Bitmap,
    targetW: Int,
    targetH: Int,
    fitMode: FitMode,
  ): Bitmap {
    val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawColor(Color.BLACK)

    val srcW = source.width.toFloat().coerceAtLeast(1f)
    val srcH = source.height.toFloat().coerceAtLeast(1f)
    val dstW = targetW.toFloat()
    val dstH = targetH.toFloat()

    val matrix = Matrix()
    when (fitMode) {
      FitMode.FILL -> {
        val scale = max(dstW / srcW, dstH / srcH)
        val dx = (dstW - srcW * scale) * 0.5f
        val dy = (dstH - srcH * scale) * 0.5f
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
      }
      FitMode.FIT -> {
        val scale = min(dstW / srcW, dstH / srcH)
        val dx = (dstW - srcW * scale) * 0.5f
        val dy = (dstH - srcH * scale) * 0.5f
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
      }
      FitMode.STRETCH -> {
        matrix.setScale(dstW / srcW, dstH / srcH)
      }
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    canvas.drawBitmap(source, matrix, paint)
    return output
  }
}
