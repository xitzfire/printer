package com.otgprintpro.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.otgprintpro.data.Orientation
import com.otgprintpro.data.PrintSettings
import com.otgprintpro.data.ScaleMode
import java.io.Closeable
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Keeps a single ParcelFileDescriptor + PdfRenderer open across an entire print job
 * and renders strictly one page at a time into a recycled scratch bitmap to minimize peak RAM.
 */
class PdfPrintSession(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) : Closeable {
    val pageCount: Int get() = renderer.pageCount

    fun renderSinglePageInto(
        pageIndexZeroBased: Int,
        targetCanvas: Canvas,
        cellRect: RectF,
        settings: PrintSettings,
        drawBorder: Boolean
    ) {
        require(pageIndexZeroBased in 0 until renderer.pageCount) {
            "Page index out of bounds: $pageIndexZeroBased"
        }
        renderer.openPage(pageIndexZeroBased).use { page ->
            val placement = DocumentProcessor.computePlacement(
                page.width.toFloat(),
                page.height.toFloat(),
                cellRect,
                settings
            )
            val scratchW = maxOf(1, placement.width().roundToInt())
            val scratchH = maxOf(1, placement.height().roundToInt())
            val scratch = Bitmap.createBitmap(scratchW, scratchH, Bitmap.Config.ARGB_8888)
            try {
                scratch.eraseColor(Color.WHITE)
                page.render(scratch, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                targetCanvas.drawBitmap(scratch, null, placement, null)
            } finally {
                scratch.recycle()
            }
        }
        if (drawBorder) {
            val borderPaint = Paint().apply {
                color = Color.rgb(148, 163, 184)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            targetCanvas.drawRect(cellRect, borderPaint)
        }
    }

    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

class DocumentProcessor(private val context: Context) {
    fun openPdfSession(uri: Uri): PdfPrintSession {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open PDF file descriptor.")
        return try {
            PdfPrintSession(pfd, PdfRenderer(pfd))
        } catch (ex: Exception) {
            runCatching { pfd.close() }
            throw ex
        }
    }

    /**
     * Composes 1, 2, 4, 6, or 9 PDF pages onto a single physical sheet using the open PdfPrintSession,
     * applying optional cell borders and custom diagonal/horizontal text watermark.
     */
    fun renderNUpSheet(
        session: PdfPrintSession,
        pageNumbersOneBased: List<Int>,
        settings: PrintSettings
    ): Bitmap {
        val (sheetW, sheetH) = computeCanvasSizePx(settings)
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)

        val (cols, rows) = computeNUpGrid(settings.nUpPagesPerSheet, settings.orientation)
        val margin = if (cols == 1 && rows == 1) 0f else (sheetW * 0.03f)
        val gap = if (cols == 1 && rows == 1) 0f else (sheetW * 0.018f)
        val cellW = (sheetW - margin * 2 - gap * (cols - 1)) / cols
        val cellH = (sheetH - margin * 2 - gap * (rows - 1)) / rows

        pageNumbersOneBased.forEachIndexed { idx, pageNumber ->
            val col = idx % cols
            val row = idx / cols
            if (row < rows) {
                val left = margin + col * (cellW + gap)
                val top = margin + row * (cellH + gap)
                val cellRect = RectF(left, top, left + cellW, top + cellH)
                session.renderSinglePageInto(
                    pageIndexZeroBased = pageNumber - 1,
                    targetCanvas = canvas,
                    cellRect = cellRect,
                    settings = settings,
                    drawBorder = settings.nUpBorders && settings.nUpPagesPerSheet > 1
                )
            }
        }

        drawWatermark(canvas, sheetW, sheetH, settings)
        return sheet
    }

    fun renderImage(uri: Uri, settings: PrintSettings): Bitmap {
        val (sheetW, sheetH) = computeCanvasSizePx(settings)
        val decoded = decodeSampledBitmap(uri, maxOf(sheetW, sheetH))
            ?: throw IllegalStateException("Unsupported or corrupted image file.")

        val out = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val rect = RectF(0f, 0f, sheetW.toFloat(), sheetH.toFloat())
        val placement = computePlacement(decoded.width.toFloat(), decoded.height.toFloat(), rect, settings)
        canvas.drawBitmap(decoded, null, placement, null)
        decoded.recycle()
        drawWatermark(canvas, sheetW, sheetH, settings)
        return out
    }

    /** Low-memory interactive preview sheet (PDF N-up or photo) with live watermark for Compose preview. */
    fun renderPreviewSheet(
        uri: Uri,
        isPdf: Boolean,
        pageNumbersOneBased: List<Int>,
        settings: PrintSettings,
        maxDimensionPx: Int = 1280
    ): Bitmap {
        val aspect = if (settings.orientation == Orientation.LANDSCAPE) {
            settings.paperHeightMm.toFloat() / settings.paperWidthMm.coerceAtLeast(1)
        } else {
            settings.paperWidthMm.toFloat() / settings.paperHeightMm.coerceAtLeast(1)
        }
        val (sheetW, sheetH) = if (aspect >= 1f) {
            maxDimensionPx to maxOf(1, (maxDimensionPx / aspect).roundToInt())
        } else {
            maxOf(1, (maxDimensionPx * aspect).roundToInt()) to maxDimensionPx
        }

        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)

        if (isPdf) {
            openPdfSession(uri).use { session ->
                val (cols, rows) = computeNUpGrid(settings.nUpPagesPerSheet, settings.orientation)
                val margin = if (cols == 1 && rows == 1) 0f else (sheetW * 0.03f)
                val gap = if (cols == 1 && rows == 1) 0f else (sheetW * 0.018f)
                val cellW = (sheetW - margin * 2 - gap * (cols - 1)) / cols
                val cellH = (sheetH - margin * 2 - gap * (rows - 1)) / rows
                pageNumbersOneBased.forEachIndexed { idx, pageNumber ->
                    val col = idx % cols
                    val row = idx / cols
                    if (row < rows && pageNumber in 1..session.pageCount) {
                        val left = margin + col * (cellW + gap)
                        val top = margin + row * (cellH + gap)
                        session.renderSinglePageInto(
                            pageIndexZeroBased = pageNumber - 1,
                            targetCanvas = canvas,
                            cellRect = RectF(left, top, left + cellW, top + cellH),
                            settings = settings,
                            drawBorder = settings.nUpBorders && settings.nUpPagesPerSheet > 1
                        )
                    }
                }
            }
        } else {
            val decoded = decodeSampledBitmap(uri, maxDimensionPx)
                ?: throw IllegalStateException("Unsupported or corrupted image file.")
            val rect = RectF(0f, 0f, sheetW.toFloat(), sheetH.toFloat())
            val placement = computePlacement(decoded.width.toFloat(), decoded.height.toFloat(), rect, settings)
            canvas.drawBitmap(decoded, null, placement, null)
            decoded.recycle()
        }

        drawWatermark(canvas, sheetW, sheetH, settings)
        return sheet
    }

    private fun decodeSampledBitmap(uri: Uri, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > maxDimPx * 2 || bounds.outHeight / sample > maxDimPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun drawWatermark(canvas: Canvas, width: Int, height: Int, settings: PrintSettings) {
        val text = settings.watermarkText.trim()
        if (text.isEmpty()) return

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            alpha = ((settings.watermarkOpacity.coerceIn(5, 90) / 100f) * 255f).roundToInt()
            textSize = settings.watermarkSizePt.coerceIn(14, 120) * (width / 595f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(settings.watermarkAngleDeg.toFloat())
        canvas.drawText(text, 0f, -(paint.descent() + paint.ascent()) / 2f, paint)
        canvas.restore()
    }

    private fun computeCanvasSizePx(settings: PrintSettings): Pair<Int, Int> {
        val dpi = if (settings.qualityDpi == 1200) 600 else settings.qualityDpi
        val baseW = (settings.paperWidthMm / 25.4 * dpi).roundToInt()
        val baseH = (settings.paperHeightMm / 25.4 * dpi).roundToInt()
        val w = if (settings.orientation == Orientation.LANDSCAPE) baseH else baseW
        val h = if (settings.orientation == Orientation.LANDSCAPE) baseW else baseH
        return w.coerceAtMost(4960) to h.coerceAtMost(4960)
    }

    companion object {
        fun computeNUpGrid(nUp: Int, orientation: Orientation): Pair<Int, Int> {
            val landscape = orientation == Orientation.LANDSCAPE
            return when (nUp) {
                2 -> if (landscape) 2 to 1 else 1 to 2
                4 -> 2 to 2
                6 -> if (landscape) 3 to 2 else 2 to 3
                9 -> 3 to 3
                else -> 1 to 1
            }
        }

        fun computePlacement(srcW: Float, srcH: Float, dst: RectF, settings: PrintSettings): RectF {
            val fit = min(dst.width() / srcW, dst.height() / srcH)
            val scale = when (settings.scaleMode) {
                ScaleMode.FIT -> fit
                ScaleMode.ACTUAL -> min(1f, fit)
                ScaleMode.CUSTOM -> fit * (settings.scalePercent.coerceIn(25, 200) / 100f)
            }
            val drawW = srcW * scale
            val drawH = srcH * scale
            val left = dst.left + (dst.width() - drawW) / 2f
            val top = dst.top + (dst.height() - drawH) / 2f
            return RectF(left, top, left + drawW, top + drawH)
        }
    }
}
