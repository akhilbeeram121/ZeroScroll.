package com.akhil.instalight.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.akhil.instalight.core.model.SessionSource
import com.akhil.instalight.core.model.TargetPlatform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Entity(tableName = "daily_block_stats")
data class DailyBlockStatEntity(
    @PrimaryKey val dateKey: String,
    val youtubeBlocked: Int = 0,
    val instagramBlocked: Int = 0,
    val sharedWatched: Int = 0
) {
    val totalBlocked: Int get() = youtubeBlocked + instagramBlocked
}

@Entity(tableName = "shared_history")
data class SharedHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val platform: String,
    val mediaId: String,
    val source: String,
    val timestampMs: Long
)

@Dao
interface StatsDao {
    @Query("SELECT * FROM daily_block_stats WHERE dateKey = :dateKey LIMIT 1")
    fun observeDayStats(dateKey: String): Flow<DailyBlockStatEntity?>

    @Query("SELECT * FROM daily_block_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDayStats(dateKey: String): DailyBlockStatEntity?

    @Query("SELECT * FROM daily_block_stats ORDER BY dateKey DESC LIMIT 7")
    fun observeRecentDailyStats(): Flow<List<DailyBlockStatEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayStats(stat: DailyBlockStatEntity)

    @Transaction
    suspend fun incrementYoutubeBlocked(dateKey: String) {
        val existing = getDayStats(dateKey) ?: DailyBlockStatEntity(dateKey = dateKey)
        upsertDayStats(existing.copy(youtubeBlocked = existing.youtubeBlocked + 1))
    }

    @Transaction
    suspend fun incrementInstagramBlocked(dateKey: String) {
        val existing = getDayStats(dateKey) ?: DailyBlockStatEntity(dateKey = dateKey)
        upsertDayStats(existing.copy(instagramBlocked = existing.instagramBlocked + 1))
    }

    @Transaction
    suspend fun incrementSharedWatched(dateKey: String) {
        val existing = getDayStats(dateKey) ?: DailyBlockStatEntity(dateKey = dateKey)
        upsertDayStats(existing.copy(sharedWatched = existing.sharedWatched + 1))
    }

    @Insert
    suspend fun insertSharedHistory(entry: SharedHistoryEntity)

    @Query("SELECT * FROM shared_history ORDER BY timestampMs DESC LIMIT 100")
    fun observeSharedHistory(): Flow<List<SharedHistoryEntity>>

    @Query("DELETE FROM shared_history")
    suspend fun clearSharedHistory()
}

@Database(
    entities = [DailyBlockStatEntity::class, SharedHistoryEntity::class],
    version = 1,
    exportSchema = true
)
abstract class StatsDatabase : RoomDatabase() {
    abstract fun statsDao(): StatsDao

    companion object {
        @Volatile
        private var INSTANCE: StatsDatabase? = null

        fun getInstance(context: Context): StatsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StatsDatabase::class.java,
                    "sociallite_stats.db"
                ).build().also { INSTANCE = it }
            }
        }

        fun todayKey(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
}

class StatsRepository(private val dao: StatsDao) {
    fun observeTodayStats(): Flow<DailyBlockStatEntity> {
        val today = StatsDatabase.todayKey()
        return dao.observeDayStats(today).map { entity ->
            entity ?: DailyBlockStatEntity(today)
        }
    }

    fun observeRecentDailyStats(): Flow<List<DailyBlockStatEntity>> = dao.observeRecentDailyStats()

    fun observeSharedHistory(): Flow<List<SharedHistoryEntity>> = dao.observeSharedHistory()

    suspend fun recordBlocked(platform: TargetPlatform) {
        val today = StatsDatabase.todayKey()
        when (platform) {
            TargetPlatform.YOUTUBE -> dao.incrementYoutubeBlocked(today)
            TargetPlatform.INSTAGRAM -> dao.incrementInstagramBlocked(today)
        }
    }

    suspend fun recordSharedWatch(
        platform: TargetPlatform,
        mediaId: String,
        source: SessionSource,
        logHistoryEntry: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        dao.incrementSharedWatched(StatsDatabase.todayKey())
        if (logHistoryEntry) {
            dao.insertSharedHistory(
                SharedHistoryEntity(
                    platform = platform.name,
                    mediaId = mediaId,
                    source = source.name,
                    timestampMs = timestampMs
                )
            )
        }
    }

    suspend fun clearHistory() {
        dao.clearSharedHistory()
    }
}
