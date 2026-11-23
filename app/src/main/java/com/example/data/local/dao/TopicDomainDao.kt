package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.TopicDomainEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TopicDomainDao {
    @Query("SELECT * FROM topic_domains ORDER BY sortOrder ASC, title ASC")
    fun getAllDomains(): Flow<List<TopicDomainEntity>>

    @Query("SELECT * FROM topic_domains WHERE isSelected = 1 ORDER BY sortOrder ASC, title ASC")
    fun getSelectedDomains(): Flow<List<TopicDomainEntity>>

    @Query("SELECT * FROM topic_domains ORDER BY sortOrder ASC, title ASC")
    suspend fun getAllDomainsSync(): List<TopicDomainEntity>

    @Query("SELECT * FROM topic_domains WHERE isSelected = 1 ORDER BY sortOrder ASC, title ASC")
    suspend fun getSelectedDomainsSync(): List<TopicDomainEntity>

    @Query("SELECT * FROM topic_domains WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TopicDomainEntity?

    @Query("SELECT COUNT(*) FROM topic_domains")
    suspend fun countSync(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(domains: List<TopicDomainEntity>)

    @Query("UPDATE topic_domains SET isSelected = :isSelected WHERE id = :id")
    suspend fun setSelected(id: String, isSelected: Boolean)

    @Query("UPDATE topic_domains SET isSelected = 0")
    suspend fun clearAllSelections()

    @Query("UPDATE topic_domains SET isSelected = 1 WHERE id IN (:selectedIds)")
    suspend fun markSelected(selectedIds: List<String>)

    @Transaction
    suspend fun updateSelectedDomains(selectedIds: Set<String>) {
        if (selectedIds.isEmpty()) return
        clearAllSelections()
        markSelected(selectedIds.toList())
    }
}
