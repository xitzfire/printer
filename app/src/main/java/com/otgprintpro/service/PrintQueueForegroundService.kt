package com.otgprintpro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.otgprintpro.MainActivity
import com.otgprintpro.data.*
import com.otgprintpro.engine.*
import com.otgprintpro.usb.UsbConnectionStatus
import com.otgprintpro.usb.UsbOtgManager
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class PrintQueueForegroundService : Service() {
    companion object {
        const val CHANNEL_ID = "otg_print_queue_channel"
        const val NOTIFICATION_ID = 4025
        const val ACTION_START_QUEUE = "com.otgprintpro.action.START_QUEUE"
        const val ACTION_CANCEL_JOB = "com.otgprintpro.action.CANCEL_JOB"
        const val ACTION_RETRY_JOB = "com.otgprintpro.action.RETRY_JOB"
        const val EXTRA_JOB_ID = "extra_job_id"

        fun startOrWake(context: Context) {
            val intent = Intent(context, PrintQueueForegroundService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelJob(context: Context, jobId: Long) {
            val intent = Intent(context, PrintQueueForegroundService::class.java).apply {
                action = ACTION_CANCEL_JOB
                putExtra(EXTRA_JOB_ID, jobId)
            }
            context.startService(intent)
        }

        fun retryJob(context: Context, jobId: Long) {
            val intent = Intent(context, PrintQueueForegroundService::class.java).apply {
                action = ACTION_RETRY_JOB
                putExtra(EXTRA_JOB_ID, jobId)
            }
            startOrWake(context)
            context.startService(intent)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workerMutex = Mutex()
    private val activeJobId = AtomicLong(-1L)
    private val cancelActiveFlag = AtomicBoolean(false)

    private lateinit var queueDao: PrintQueueDao
    private lateinit var historyDao: PrintJobDao
    private lateinit var usbManager: UsbOtgManager
    private lateinit var processor: DocumentProcessor

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        queueDao = db.printQueueDao()
        historyDao = db.printJobDao()
        usbManager = UsbOtgManager(this).also { it.register() }
        processor = DocumentProcessor(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground("Preparing USB print queue...", 0, true, activeJobId.get())

        when (intent?.action) {
            ACTION_CANCEL_JOB -> {
                val jobId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
                if (jobId > 0) {
                    if (activeJobId.get() == jobId) {
                        cancelActiveFlag.set(true)
                    }
                    scope.launch { queueDao.cancelJob(jobId) }
                }
            }
            ACTION_RETRY_JOB -> {
                val jobId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
                if (jobId > 0) {
                    scope.launch {
                        queueDao.retryJob(jobId)
                        drainQueueLoop()
                    }
                }
            }
            else -> {
                scope.launch { drainQueueLoop() }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun drainQueueLoop() = workerMutex.withLock {
        while (currentCoroutineContext().isActive) {
            val next = queueDao.getNextPending() ?: break
            activeJobId.set(next.id)
            cancelActiveFlag.set(false)
            processSingleJob(next)
            activeJobId.set(-1L)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun processSingleJob(job: PrintQueueEntity) {
        val usbState = usbManager.state.value
        if (usbState.status != UsbConnectionStatus.CONNECTED_COMPATIBLE) {
            val code = if (usbState.status == UsbConnectionStatus.CONNECTED_INCOMPATIBLE) "FAILED_NO_KIT" else "FAILED_NO_DEVICE"
            val reason = usbState.lastError ?: "Canon iR3225 is not connected or verified over USB OTG."
            queueDao.updateStatus(job.id, QueueStatus.FAILED, code, reason)
            recordHistory(job, code, reason, 0)
            return
        }

        val settings = job.toPrintSettings()
        if (settings.language == PrintLanguage.UFR_II || settings.language == PrintLanguage.PS3) {
            val reason = "${settings.language.label} is not supported by the open raster engine. Switch to PCL 5e or PCL 6 / PCL-XL."
            queueDao.updateStatus(job.id, QueueStatus.FAILED, "FAILED_UNSUPPORTED_PDL", reason)
            recordHistory(job, "FAILED_UNSUPPORTED_PDL", reason, 0)
            return
        }

        val report = usbState.deviceIdReport
        val pdlAllowed = when (settings.language) {
            PrintLanguage.PCL5E -> report?.supportsPcl5e == true
            PrintLanguage.PCL6_XL -> report?.supportsPcl6 == true
            else -> false
        }
        if (!pdlAllowed) {
            val reason = "Connected unit did not report ${settings.language.label} in IEEE 1284 CMD. Check PCL Printer Kit-AA1 or choose a reported language."
            queueDao.updateStatus(job.id, QueueStatus.FAILED, "FAILED_NO_KIT", reason)
            recordHistory(job, "FAILED_NO_KIT", reason, 0)
            return
        }

        val parsed = PageRangeParser.parse(job.pageRangeText, job.totalPages)
        val pages = when (parsed) {
            is PageRangeParser.Result.Success -> parsed.pages
            is PageRangeParser.Result.Error -> {
                queueDao.updateStatus(job.id, QueueStatus.FAILED, "FAILED_INVALID_PAGES", parsed.message)
                recordHistory(job, "FAILED_INVALID_PAGES", parsed.message, 0)
                return
            }
        }

        val sequence = PageRangeParser.expandCopies(pages, settings.copies, settings.collated)
        val nUp = if (job.isPdf) settings.nUpPagesPerSheet.coerceIn(1, 9) else 1
        val sheets = sequence.chunked(nUp)
        val uri = Uri.parse(job.documentUri)
        val rasterPages = mutableListOf<Raster1BitPage>()

        try {
            if (job.isPdf) {
                processor.openPdfSession(uri).use { session ->
                    sheets.forEachIndexed { idx, sheetPages ->
                        if (cancelActiveFlag.get()) {
                            queueDao.cancelJob(job.id)
                            recordHistory(job, QueueStatus.CANCELLED, "Cancelled during rasterization.", 0)
                            return
                        }
                        val pct = ((idx.toFloat() / sheets.size.coerceAtLeast(1)) * 35f).toInt()
                        val currentPageLabel = sheetPages.firstOrNull() ?: 1
                        queueDao.updateProgress(job.id, QueueStatus.RASTERIZING, pct, currentPageLabel, 0, 0)
                        updateNotification("Rasterizing ${job.documentName} (sheet ${idx + 1}/${sheets.size})", pct, false, job.id)

                        val bmp = processor.renderNUpSheet(session, sheetPages, settings)
                        rasterPages += MonochromeDitherer.dither(bmp, idx + 1)
                        bmp.recycle()
                    }
                }
            } else {
                sequence.forEachIndexed { idx, pageNumber ->
                    if (cancelActiveFlag.get()) {
                        queueDao.cancelJob(job.id)
                        recordHistory(job, QueueStatus.CANCELLED, "Cancelled during rasterization.", 0)
                        return
                    }
                    val pct = ((idx.toFloat() / sequence.size.coerceAtLeast(1)) * 35f).toInt()
                    queueDao.updateProgress(job.id, QueueStatus.RASTERIZING, pct, pageNumber, 0, 0)
                    updateNotification("Rasterizing ${job.documentName} (${idx + 1}/${sequence.size})", pct, false, job.id)

                    val bmp = processor.renderImage(uri, settings)
                    rasterPages += MonochromeDitherer.dither(bmp, pageNumber)
                    bmp.recycle()
                }
            }

            if (cancelActiveFlag.get()) {
                queueDao.cancelJob(job.id)
                return
            }

            queueDao.updateProgress(job.id, QueueStatus.ENCODING, 40, sequence.lastOrNull() ?: 1, 0, 0)
            updateNotification("Encoding ${settings.language.label}...", 40, false, job.id)

            val jobBytes = when (settings.language) {
                PrintLanguage.PCL5E -> Pcl5eEncoder.encode(job.documentName, rasterPages, settings)
                PrintLanguage.PCL6_XL -> PclXlEncoder.encode(job.documentName, rasterPages, settings)
                else -> throw IllegalStateException("Unsupported PDL: ${settings.language}")
            }

            queueDao.updateProgress(job.id, QueueStatus.TRANSFERRING, 45, sequence.lastOrNull() ?: 1, 0, jobBytes.size)
            var lastNotifyMs = 0L
            var lastPct = -1
            usbManager.writeBulk(
                data = jobBytes,
                isCancelled = { cancelActiveFlag.get() },
                onProgress = { sent, total ->
                    val pct = (45 + ((sent.toFloat() / total.coerceAtLeast(1)) * 55f).toInt()).coerceAtMost(99)
                    val now = System.currentTimeMillis()
                    if (pct != lastPct && (now - lastNotifyMs >= 200L || sent >= total)) {
                        lastNotifyMs = now
                        lastPct = pct
                        runBlocking {
                            queueDao.updateProgress(job.id, QueueStatus.TRANSFERRING, pct, sequence.size, sent, total)
                        }
                        updateNotification("Printing ${job.documentName} ($pct%)", pct, false, job.id)
                    }
                }
            )

            if (cancelActiveFlag.get()) {
                usbManager.sendAbortReset()
                queueDao.cancelJob(job.id)
                recordHistory(job, QueueStatus.CANCELLED, "Transfer aborted by user.", 0)
                return
            }

            queueDao.updateProgress(job.id, QueueStatus.COMPLETED, 100, sequence.size, jobBytes.size, jobBytes.size)
            queueDao.updateStatus(job.id, QueueStatus.COMPLETED, null, null)
            recordHistory(job, QueueStatus.COMPLETED, "Transferred ${jobBytes.size} bytes over USB OTG.", jobBytes.size)
        } catch (ex: CancellationException) {
            usbManager.sendAbortReset()
            queueDao.cancelJob(job.id)
            recordHistory(job, QueueStatus.CANCELLED, "Job cancelled by user.", 0)
        } catch (ex: Exception) {
            val code = if (cancelActiveFlag.get()) QueueStatus.CANCELLED else QueueStatus.FAILED
            val errMsg = ex.message ?: "USB bulk transfer failed."
            queueDao.updateStatus(job.id, code, if (code == QueueStatus.CANCELLED) "USER_CANCELLED" else "FAILED_USB_TRANSFER", errMsg)
            recordHistory(job, code, errMsg, 0)
        }
    }

    private suspend fun recordHistory(job: PrintQueueEntity, status: String, reason: String, bytes: Int) {
        historyDao.insert(
            PrintJobEntity(
                documentName = job.documentName,
                pageCount = job.totalSheetSides,
                copies = job.copies,
                collated = job.collated,
                paperSize = job.paperSize,
                language = job.language,
                bytesTransferred = bytes,
                status = status,
                statusReason = reason,
                timestampMillis = System.currentTimeMillis()
            )
        )
    }

    private fun PrintQueueEntity.toPrintSettings() = PrintSettings(
        variant = PrinterVariant.valueOf(variant),
        customRangeText = pageRangeText,
        copies = copies,
        collated = collated,
        scaleMode = ScaleMode.valueOf(scaleMode),
        scalePercent = scalePercent,
        paperSize = PaperSize.valueOf(paperSize),
        paperWidthMm = paperWidthMm,
        paperHeightMm = paperHeightMm,
        orientation = Orientation.valueOf(orientation),
        duplex = DuplexMode.valueOf(duplex),
        qualityDpi = qualityDpi,
        paperTray = PaperTray.valueOf(paperTray),
        language = PrintLanguage.valueOf(language),
        nUpPagesPerSheet = nUpPagesPerSheet,
        nUpBorders = nUpBorders,
        watermarkText = watermarkText,
        watermarkOpacity = watermarkOpacity,
        watermarkAngleDeg = watermarkAngleDeg,
        watermarkSizePt = watermarkSizePt
    )

    private fun promoteToForeground(text: String, progress: Int, indeterminate: Boolean, jobId: Long) {
        val notification = buildNotification(text, progress, indeterminate, jobId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String, progress: Int, indeterminate: Boolean, jobId: Long) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text, progress, indeterminate, jobId))
    }

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean, jobId: Long): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("OTG PRINT PRO — USB Queue")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setProgress(100, progress, indeterminate)

        if (jobId > 0) {
            val cancelIntent = PendingIntent.getService(
                this,
                jobId.toInt(),
                Intent(this, PrintQueueForegroundService::class.java).apply {
                    action = ACTION_CANCEL_JOB
                    putExtra(EXTRA_JOB_ID, jobId)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
        }
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "USB Print Queue", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows live progress and cancel controls for Canon iR3225 USB print transfers."
                }
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        usbManager.unregister()
        super.onDestroy()
    }
}
