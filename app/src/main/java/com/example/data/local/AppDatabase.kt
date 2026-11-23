package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.ArticleDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.SourceFeedDao
import com.example.data.local.dao.SyncBatchDao
import com.example.data.local.dao.TopicDomainDao
import com.example.data.local.dao.TrackedTopicDao
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.ArticleFtsEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TopicDomainEntity
import com.example.data.local.entity.TrackedTopicEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Database(
    entities = [
        SyncBatchEntity::class,
        TopicDomainEntity::class,
        CategoryEntity::class,
        ArticleEntity::class,
        ArticleFtsEntity::class,
        SourceFeedEntity::class,
        TrackedTopicEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun syncBatchDao(): SyncBatchDao
    abstract fun topicDomainDao(): TopicDomainDao
    abstract fun categoryDao(): CategoryDao
    abstract fun articleDao(): ArticleDao
    abstract fun sourceFeedDao(): SourceFeedDao
    abstract fun trackedTopicDao(): TrackedTopicDao

    companion object {
        const val DATABASE_NAME = "techradar_ai.db"
        private val seedMutex = Mutex()

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN isFullLoaded INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN videoDuration TEXT")
                db.execSQL("ALTER TABLE articles ADD COLUMN channelName TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tracked_topics` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `query` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_tracked_topics_query` ON `tracked_topics` (`query`)"
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN importanceScore INTEGER NOT NULL DEFAULT 5")
                db.execSQL("ALTER TABLE articles ADD COLUMN notifiedAt INTEGER")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `topic_domains` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `accentColorHex` TEXT NOT NULL,
                        `aiSystemPromptAddon` TEXT NOT NULL,
                        `isSelected` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_topic_domains_sortOrder` ON `topic_domains` (`sortOrder`)"
                )
                db.execSQL("ALTER TABLE categories ADD COLUMN domainId TEXT NOT NULL DEFAULT 'it'")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_categories_domainId` ON `categories` (`domainId`)"
                )
                db.execSQL("ALTER TABLE articles ADD COLUMN domainId TEXT NOT NULL DEFAULT 'it'")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_articles_domainId` ON `articles` (`domainId`)"
                )
                db.execSQL("ALTER TABLE source_feeds ADD COLUMN domainId TEXT NOT NULL DEFAULT 'it'")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_source_feeds_domainId` ON `source_feeds` (`domainId`)"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { db ->
                    instance = db
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        populateIfEmpty(db)
                    }
                }
            }
        }

        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        instance?.let { roomDb ->
                            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                                populateIfEmpty(roomDb)
                            }
                        }
                    }
                })
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }

        private suspend fun populateIfEmpty(db: AppDatabase) = seedMutex.withLock {
            // Idempotently insert all global topic domains and categories (OnConflictStrategy.IGNORE)
            db.topicDomainDao().insertAllIgnore(DatabaseSeedData.defaultDomains)
            db.categoryDao().insertAll(DatabaseSeedData.defaultCategories)
            // Insert any newly added starter RSS sources idempotently (unique URL + IGNORE)
            db.sourceFeedDao().insertAll(DatabaseSeedData.defaultSourceFeeds)

            if (db.syncBatchDao().countSync() == 0 && db.articleDao().countSync() == 0) {
                val now = System.currentTimeMillis()
                val batchId = db.syncBatchDao().insert(DatabaseSeedData.createDemoBatch(now))
                db.articleDao().insertAll(DatabaseSeedData.createDemoArticles(batchId, now))
            }
        }
    }
}
