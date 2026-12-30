package com.dhakaflix.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val streamUrl: String,
    val title: String,
    val subtitleUrl: String? = null,
    val posterUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "metadata_cache")
data class MetadataCacheEntity(
    @PrimaryKey val cacheKey: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val overview: String?,
    val rating: Double?,
    val cachedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalog_items",
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["cleanTitle"]),
        Index(value = ["modifiedMillis"])
    ]
)
data class CatalogItemEntity(
    @PrimaryKey val url: String,
    val rawName: String,
    val cleanTitle: String,
    val searchText: String,
    val year: Int? = null,
    val quality: String? = null,
    val categoryId: String,
    val categoryTitle: String,
    val mediaType: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val modifiedMillis: Long = 0L,
    val indexedAt: Long = System.currentTimeMillis()
)

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC LIMIT 20")
    fun observeRecent(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE streamUrl = :url LIMIT 1")
    suspend fun getByUrl(url: String): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchHistoryEntity)
}

@Dao
interface MetadataCacheDao {
    @Query("SELECT * FROM metadata_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): MetadataCacheEntity?

    @Query("SELECT * FROM metadata_cache WHERE cacheKey IN (:keys)")
    suspend fun getByKeys(keys: List<String>): List<MetadataCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: MetadataCacheEntity)
}

@Dao
interface CatalogDao {
    @Query("SELECT COUNT(*) FROM catalog_items")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM catalog_items")
    suspend fun count(): Int

    @Query("SELECT MAX(indexedAt) FROM catalog_items")
    suspend fun lastIndexedAt(): Long?

    @Query(
        """
        SELECT * FROM catalog_items
        WHERE (:categoryId IS NULL OR categoryId = :categoryId)
        ORDER BY modifiedMillis DESC
        LIMIT :limit
        """
    )
    suspend fun getRecent(categoryId: String?, limit: Int = 50): List<CatalogItemEntity>

    @Query(
        """
        SELECT * FROM catalog_items
        WHERE (:categoryId IS NULL OR categoryId = :categoryId)
          AND (searchText LIKE '%' || :token || '%' OR rawName LIKE '%' || :token || '%')
        ORDER BY modifiedMillis DESC
        LIMIT :limit
        """
    )
    suspend fun searchCandidates(
        token: String,
        categoryId: String?,
        limit: Int = 800
    ): List<CatalogItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CatalogItemEntity>)

    @Query("DELETE FROM catalog_items WHERE indexedAt < :cutoff")
    suspend fun deleteStaleBefore(cutoff: Long)

    @Query("DELETE FROM catalog_items")
    suspend fun clearAll()
}

@Database(
    entities = [WatchHistoryEntity::class, MetadataCacheEntity::class, CatalogItemEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun catalogDao(): CatalogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `catalog_items` (
                        `url` TEXT NOT NULL,
                        `rawName` TEXT NOT NULL,
                        `cleanTitle` TEXT NOT NULL,
                        `searchText` TEXT NOT NULL,
                        `year` INTEGER,
                        `quality` TEXT,
                        `categoryId` TEXT NOT NULL,
                        `categoryTitle` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `parentPath` TEXT NOT NULL,
                        `isDirectory` INTEGER NOT NULL,
                        `modifiedMillis` INTEGER NOT NULL,
                        `indexedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`url`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_catalog_items_categoryId` ON `catalog_items` (`categoryId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_catalog_items_cleanTitle` ON `catalog_items` (`cleanTitle`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_catalog_items_modifiedMillis` ON `catalog_items` (`modifiedMillis`)"
                )
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "dhakaflix.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
