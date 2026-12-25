package com.otgprintpro.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.otgprintpro.data.AppDatabase
import com.otgprintpro.data.PrintQueueEntity
import com.otgprintpro.data.PrintSettings
import com.otgprintpro.engine.DocumentProcessor
import com.otgprintpro.service.PrintQueueForegroundService
import com.otgprintpro.usb.UsbOtgManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

data class SelectedDocMeta(
    val uri: Uri,
    val name: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val sizeBytes: Long
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val usbManager = UsbOtgManager(app)
    private val processor = DocumentProcessor(app)
    private val db = AppDatabase.get(app)
    private val dao = db.printJobDao()
    private val queueDao = db.printQueueDao()

    val history = dao.observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val queueItems = queueDao.observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val usbState = usbManager.state

    val settings = MutableStateFlow(PrintSettings())
    val selectedDoc = MutableStateFlow<SelectedDocMeta?>(null)
    val recentDocs = MutableStateFlow<List<SelectedDocMeta>>(emptyList())

    init {
        usbManager.register()
    }

    fun selectDocument(uri: Uri, fallbackName: String, isPdf: Boolean) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val (displayName, sizeBytes) = queryFileMetadata(uri, fallbackName)
            val pageCount = if (isPdf) countPdfPages(uri) else 1
            val meta = SelectedDocMeta(uri, displayName, isPdf, pageCount.coerceAtLeast(1), sizeBytes)
            selectedDoc.value = meta
            recentDocs.value = (listOf(meta) + recentDocs.value.filterNot { it.uri == uri }).take(5)
        }
    }

    fun reopenDocument(meta: SelectedDocMeta) {
        selectedDoc.value = meta
    }

    suspend fun renderPreviewSheet(
        doc: SelectedDocMeta,
        sheetPages: List<Int>,
        currentSettings: PrintSettings
    ): Bitmap = withContext(Dispatchers.IO) {
        processor.renderPreviewSheet(
            uri = doc.uri,
            isPdf = doc.isPdf,
            pageNumbersOneBased = sheetPages,
            settings = currentSettings,
            maxDimensionPx = 1280
        )
    }

    fun updateSettings(transform: (PrintSettings) -> PrintSettings) {
        settings.value = transform(settings.value)
    }

    fun enqueueCurrentPrint() {
        val doc = selectedDoc.value ?: return
        val current = settings.value
        val nUp = if (doc.isPdf) current.nUpPagesPerSheet.coerceIn(1, 9) else 1
        val sheetSides = ceil((doc.pageCount * current.copies).toDouble() / nUp).toInt().coerceAtLeast(1)

        viewModelScope.launch {
            queueDao.enqueue(
                PrintQueueEntity(
                    documentName = doc.name,
                    documentUri = doc.uri.toString(),
                    isPdf = doc.isPdf,
                    totalPages = doc.pageCount,
                    pageRangeText = current.selectedRangeText(doc.pageCount),
                    copies = current.copies,
                    collated = current.collated,
                    paperSize = current.paperSize.name,
                    paperWidthMm = current.paperWidthMm,
                    paperHeightMm = current.paperHeightMm,
                    orientation = current.orientation.name,
                    duplex = current.duplex.name,
                    paperTray = current.paperTray.name,
                    qualityDpi = current.qualityDpi,
                    scaleMode = current.scaleMode.name,
                    scalePercent = current.scalePercent,
                    language = current.language.name,
                    variant = current.variant.name,
                    nUpPagesPerSheet = nUp,
                    nUpBorders = current.nUpBorders,
                    watermarkText = current.watermarkText,
                    watermarkOpacity = current.watermarkOpacity,
                    watermarkAngleDeg = current.watermarkAngleDeg,
                    watermarkSizePt = current.watermarkSizePt,
                    totalSheetSides = sheetSides
                )
            )
            PrintQueueForegroundService.startOrWake(getApplication())
        }
    }

    fun cancelQueueJob(jobId: Long) = PrintQueueForegroundService.cancelJob(getApplication(), jobId)

    fun retryQueueJob(jobId: Long) = PrintQueueForegroundService.retryJob(getApplication(), jobId)

    fun clearFinishedQueue() = viewModelScope.launch { queueDao.clearFinished() }

    fun clearHistory() = viewModelScope.launch { dao.clearAll() }

    private fun queryFileMetadata(uri: Uri, fallbackName: String): Pair<String, Long> {
        var name = fallbackName
        var size = 0L
        runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun countPdfPages(uri: Uri): Int = runCatching {
        getApplication<Application>().contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { it.pageCount }
        } ?: 0
    }.getOrDefault(0)

    override fun onCleared() {
        usbManager.unregister()
        super.onCleared()
    }
}
