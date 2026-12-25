package com.otgprintpro.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object QueueStatus {
    const val QUEUED = "QUEUED"
    const val RASTERIZING = "RASTERIZING"
    const val ENCODING = "ENCODING"
    const val TRANSFERRING = "TRANSFERRING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

@Entity(tableName = "print_queue")
data class PrintQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentName: String,
    val documentUri: String,
    val isPdf: Boolean,
    val totalPages: Int,
    val pageRangeText: String,
    val copies: Int,
    val collated: Boolean,
    val paperSize: String,
    val paperWidthMm: Int,
    val paperHeightMm: Int,
    val orientation: String,
    val duplex: String,
    val paperTray: String,
    val qualityDpi: Int,
    val scaleMode: String,
    val scalePercent: Int,
    val language: String,
    val variant: String,
    val nUpPagesPerSheet: Int = 1,
    val nUpBorders: Boolean = true,
    val watermarkText: String = "",
    val watermarkOpacity: Int = 24,
    val watermarkAngleDeg: Int = -45,
    val watermarkSizePt: Int = 48,
    val status: String = QueueStatus.QUEUED,
    val progressPercent: Int = 0,
    val currentPage: Int = 0,
    val totalSheetSides: Int = 1,
    val sentBytes: Int = 0,
    val totalBytes: Int = 0,
    val errorCode: String? = null,
    val errorReason: String? = null,
    val retryCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)
