package com.otgprintpro.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PrintQueueDao {
    @Query("SELECT * FROM print_queue ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<PrintQueueEntity>>

    @Query("SELECT * FROM print_queue WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PrintQueueEntity?

    @Query("SELECT * FROM print_queue WHERE status = 'QUEUED' ORDER BY createdAtMillis ASC LIMIT 1")
    suspend fun getNextPending(): PrintQueueEntity?

    @Insert
    suspend fun enqueue(job: PrintQueueEntity): Long

    @Query(
        """
        UPDATE print_queue
        SET status = :status,
            progressPercent = :progressPercent,
            currentPage = :currentPage,
            sentBytes = :sentBytes,
            totalBytes = :totalBytes,
            updatedAtMillis = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        progressPercent: Int,
        currentPage: Int,
        sentBytes: Int,
        totalBytes: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE print_queue
        SET status = :status,
            errorCode = :errorCode,
            errorReason = :errorReason,
            updatedAtMillis = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateStatus(
        id: Long,
        status: String,
        errorCode: String? = null,
        errorReason: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE print_queue
        SET status = 'QUEUED',
            progressPercent = 0,
            currentPage = 0,
            sentBytes = 0,
            errorCode = NULL,
            errorReason = NULL,
            retryCount = retryCount + 1,
            updatedAtMillis = :updatedAt
        WHERE id = :id AND status IN ('FAILED', 'CANCELLED')
        """
    )
    suspend fun retryJob(id: Long, updatedAt: Long = System.currentTimeMillis()): Int

    @Query(
        """
        UPDATE print_queue
        SET status = 'CANCELLED',
            errorCode = 'USER_CANCELLED',
            errorReason = 'Cancelled by user.',
            updatedAtMillis = :updatedAt
        WHERE id = :id AND status IN ('QUEUED', 'RASTERIZING', 'ENCODING', 'TRANSFERRING')
        """
    )
    suspend fun cancelJob(id: Long, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("DELETE FROM print_queue WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinished()
}
