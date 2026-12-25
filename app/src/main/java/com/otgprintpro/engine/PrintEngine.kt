package com.otgprintpro.engine

import android.net.Uri
import com.otgprintpro.data.PrintLanguage
import com.otgprintpro.data.PrintSettings
import com.otgprintpro.usb.UsbConnectionStatus
import com.otgprintpro.usb.UsbOtgManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class PrintProgress {
    data class Preparing(val message: String) : PrintProgress()
    data class Rasterizing(val page: Int, val total: Int) : PrintProgress()
    data class Transferring(val sentBytes: Int, val totalBytes: Int) : PrintProgress()
    data class Completed(val sentBytes: Int, val pageCount: Int) : PrintProgress()
    data class Failed(val statusCode: String, val reason: String) : PrintProgress()
}

class PrintEngine(
    private val usbManager: UsbOtgManager,
    private val processor: DocumentProcessor
) {
    suspend fun executePrintJob(
        uri: Uri,
        documentName: String,
        isPdf: Boolean,
        totalPages: Int,
        settings: PrintSettings,
        onProgress: (PrintProgress) -> Unit
    ): PrintProgress = withContext(Dispatchers.IO) {
        val usbState = usbManager.state.value
        if (usbState.status != UsbConnectionStatus.CONNECTED_COMPATIBLE) {
            return@withContext PrintProgress.Failed(
                statusCode = if (usbState.status == UsbConnectionStatus.CONNECTED_INCOMPATIBLE) "FAILED_NO_KIT" else "FAILED_NO_DEVICE",
                reason = usbState.lastError ?: "Canon iR3225 is not connected or verified over USB OTG."
            ).also(onProgress)
        }

        if (settings.language == PrintLanguage.UFR_II) {
            return@withContext PrintProgress.Failed(
                "FAILED_UNSUPPORTED_PDL",
                "UFR II is proprietary. Switch to PCL 5e or PCL 6 / PCL-XL."
            ).also(onProgress)
        }

        val pageResult = PageRangeParser.parse(settings.selectedRangeText(totalPages), totalPages)
        val selectedPages = when (pageResult) {
            is PageRangeParser.Result.Success -> pageResult.pages
            is PageRangeParser.Result.Error -> return@withContext PrintProgress.Failed("FAILED_INVALID_PAGES", pageResult.message).also(onProgress)
        }

        val sequence = PageRangeParser.expandCopies(selectedPages, settings.copies, settings.collated)
        val nUp = if (isPdf) settings.nUpPagesPerSheet.coerceIn(1, 9) else 1
        val sheets = sequence.chunked(nUp)
        val rasterPages = mutableListOf<Raster1BitPage>()

        try {
            if (isPdf) {
                processor.openPdfSession(uri).use { session ->
                    sheets.forEachIndexed { idx, sheetPages ->
                        onProgress(PrintProgress.Rasterizing(idx + 1, sheets.size))
                        val bitmap = processor.renderNUpSheet(session, sheetPages, settings)
                        rasterPages += MonochromeDitherer.dither(bitmap, idx + 1)
                        bitmap.recycle()
                    }
                }
            } else {
                sequence.forEachIndexed { idx, pageNumber ->
                    onProgress(PrintProgress.Rasterizing(idx + 1, sequence.size))
                    val bitmap = processor.renderImage(uri, settings)
                    rasterPages += MonochromeDitherer.dither(bitmap, pageNumber)
                    bitmap.recycle()
                }
            }

            onProgress(PrintProgress.Preparing("Encoding ${settings.language.label} stream..."))
            val jobBytes = when (settings.language) {
                PrintLanguage.PCL5E -> Pcl5eEncoder.encode(documentName, rasterPages, settings)
                PrintLanguage.PCL6_XL -> PclXlEncoder.encode(documentName, rasterPages, settings)
                else -> return@withContext PrintProgress.Failed("FAILED_UNSUPPORTED_PDL", "Selected PDL not licensed on this unit.").also(onProgress)
            }

            usbManager.writeBulk(jobBytes) { sent, total ->
                onProgress(PrintProgress.Transferring(sent, total))
            }

            PrintProgress.Completed(jobBytes.size, rasterPages.size).also(onProgress)
        } catch (ex: Exception) {
            PrintProgress.Failed("FAILED_USB_TRANSFER", ex.message ?: "Unexpected print error.").also(onProgress)
        }
    }
}
