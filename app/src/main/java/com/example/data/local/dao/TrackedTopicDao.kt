package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.TrackedTopicEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackedTopicDao {
    @Query("SELECT * FROM tracked_topics ORDER BY id DESC")
    fun getAllTopics(): Flow<List<TrackedTopicEntity>>

    @Query("SELECT * FROM tracked_topics ORDER BY id DESC")
    suspend fun getAllTopicsSync(): List<TrackedTopicEntity>

    @Query("SELECT * FROM tracked_topics WHERE isEnabled = 1 ORDER BY id DESC")
    suspend fun getEnabledTopicsSync(): List<TrackedTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(topic: TrackedTopicEntity): Long

    @Query("UPDATE tracked_topics SET isEnabled = :isEnabled WHERE id = :topicId")
    suspend fun setEnabled(topicId: Long, isEnabled: Boolean)

    @Query("DELETE FROM tracked_topics WHERE id = :topicId")
    suspend fun deleteById(topicId: Long)

    @Query("DELETE FROM tracked_topics WHERE LOWER(query) = LOWER(:query)")
    suspend fun deleteByQuery(query: String)
}
