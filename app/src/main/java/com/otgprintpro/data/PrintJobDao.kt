package com.otgprintpro.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PrintJobDao {
    @Query("SELECT * FROM print_jobs ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<PrintJobEntity>>

    @Insert
    suspend fun insert(job: PrintJobEntity): Long

    @Query("DELETE FROM print_jobs")
    suspend fun clearAll()
}
