package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.SourceFeedEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceFeedDao {
    @Query("SELECT * FROM source_feeds ORDER BY name ASC")
    fun getAllFeeds(): Flow<List<SourceFeedEntity>>

    @Query("SELECT * FROM source_feeds WHERE isEnabled = 1 ORDER BY name ASC")
    fun getEnabledFeeds(): Flow<List<SourceFeedEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(feeds: List<SourceFeedEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(feed: SourceFeedEntity): Long

    @Query("UPDATE source_feeds SET isEnabled = :isEnabled WHERE id = :feedId")
    suspend fun updateEnabled(feedId: Long, isEnabled: Boolean)

    @Query("DELETE FROM source_feeds WHERE id = :feedId")
    suspend fun deleteById(feedId: Long)

    @Query("SELECT * FROM source_feeds ORDER BY name ASC")
    suspend fun getAllFeedsSync(): List<SourceFeedEntity>

    @Query("SELECT * FROM source_feeds WHERE isEnabled = 1 ORDER BY name ASC")
    suspend fun getEnabledFeedsSync(): List<SourceFeedEntity>

    @Query("SELECT COUNT(*) FROM source_feeds")
    suspend fun countSync(): Int
}
