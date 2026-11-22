package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.SyncBatchEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncBatchDao {
    @Query("SELECT * FROM sync_batches ORDER BY createdAt DESC")
    fun getAllBatches(): Flow<List<SyncBatchEntity>>

    @Query("SELECT * FROM sync_batches WHERE id = :batchId")
    suspend fun getBatchById(batchId: Long): SyncBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(batch: SyncBatchEntity): Long

    @Update
    suspend fun update(batch: SyncBatchEntity)

    @Query("DELETE FROM sync_batches WHERE id = :batchId")
    suspend fun deleteById(batchId: Long)

    @Query("SELECT COUNT(*) FROM sync_batches")
    suspend fun countSync(): Int

    @Query(
        """
        UPDATE sync_batches
        SET articlesCount = :articlesCount,
            mediaBytesSize = :mediaBytesSize
        WHERE id = :batchId
        """
    )
    suspend fun updateBatchMetrics(batchId: Long, articlesCount: Int, mediaBytesSize: Long)

    @Query(
        """
        DELETE FROM sync_batches
        WHERE id NOT IN (SELECT DISTINCT batchId FROM articles)
        """
    )
    suspend fun deleteEmptyBatches()
}
