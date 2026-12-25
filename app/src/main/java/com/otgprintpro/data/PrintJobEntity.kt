package com.otgprintpro.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "print_jobs")
data class PrintJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentName: String,
    val pageCount: Int,
    val copies: Int,
    val collated: Boolean,
    val paperSize: String,
    val language: String,
    val bytesTransferred: Int,
    val status: String,
    val statusReason: String,
    val timestampMillis: Long
)
