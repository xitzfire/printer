package com.otgprintpro.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.ceil

data class Raster1BitPage(
    val pageNumber: Int,
    val width: Int,
    val height: Int,
    val bytesPerRow: Int,
    val packedBytes: ByteArray
)

object MonochromeDitherer {
    fun dither(bitmap: Bitmap, pageNumber: Int): Raster1BitPage {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val gray = FloatArray(width * height)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c) / 255f
            val r = Color.red(c) * a + 255f * (1f - a)
            val g = Color.green(c) * a + 255f * (1f - a)
            val b = Color.blue(c) * a + 255f * (1f - a)
            gray[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        val bytesPerRow = ceil(width / 8.0).toInt()
        val packed = ByteArray(bytesPerRow * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                val old = gray[idx]
                val isBlack = old < 128f
                val err = old - if (isBlack) 0f else 255f

                if (isBlack) {
                    val byteIdx = y * bytesPerRow + (x ushr 3)
                    packed[byteIdx] = (packed[byteIdx].toInt() or (0x80 ushr (x and 7))).toByte()
                }

                if (x + 1 < width) gray[idx + 1] += err * 7f / 16f
                if (y + 1 < height) {
                    if (x > 0) gray[idx + width - 1] += err * 3f / 16f
                    gray[idx + width] += err * 5f / 16f
                    if (x + 1 < width) gray[idx + width + 1] += err * 1f / 16f
                }
            }
        }

        return Raster1BitPage(pageNumber, width, height, bytesPerRow, packed)
    }
}
