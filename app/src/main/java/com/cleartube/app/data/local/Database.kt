package com.cleartube.app.data.local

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
import androidx.room.Upsert
import com.cleartube.app.data.model.VideoItem
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey val url: String,
    val title: String,
    val thumbnail: String?,
    val uploader: String,
    val uploaderUrl: String?,
    val durationSec: Long,
    val positionMs: Long,
    val watchedAt: Long,
) {
    fun toVideo() = VideoItem(url, title, thumbnail, uploader, uploaderUrl, null, durationSec, -1, null)
    val progress: Float get() = if (durationSec <= 0) 0f else (positionMs / 1000f / durationSec).coerceIn(0f, 1f)
}

@Entity(tableName = "subscriptions")
data class LocalSubscription(
    @PrimaryKey val url: String,
    val name: String,
    val avatar: String?,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "watch_later")
data class SavedVideo(
    @PrimaryKey val url: String,
    val title: String,
    val thumbnail: String?,
    val uploader: String,
    val uploaderUrl: String?,
    val durationSec: Long,
    val savedAt: Long = System.currentTimeMillis(),
) {
    fun toVideo() = VideoItem(url, title, thumbnail, uploader, uploaderUrl, null, durationSec, -1, null)
}

@Entity(tableName = "search_history")
data class SearchQuery(@PrimaryKey val query: String, val at: Long = System.currentTimeMillis())

@Dao
interface LibraryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC LIMIT 500")
    fun history(): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE url = :url")
    suspend fun historyEntry(url: String): HistoryEntry?

    @Upsert suspend fun upsertHistory(entry: HistoryEntry)

    @Query("UPDATE history SET positionMs = :pos, watchedAt = :at WHERE url = :url")
    suspend fun updatePosition(url: String, pos: Long, at: Long)

    @Query("DELETE FROM history WHERE url = :url") suspend fun deleteHistory(url: String)
    @Query("DELETE FROM history") suspend fun clearHistory()

    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun subscriptions(): Flow<List<LocalSubscription>>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun subscribe(sub: LocalSubscription)
    @Query("DELETE FROM subscriptions WHERE url = :url") suspend fun unsubscribe(url: String)

    @Query("SELECT * FROM watch_later ORDER BY savedAt DESC") fun watchLater(): Flow<List<SavedVideo>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(video: SavedVideo)
    @Query("DELETE FROM watch_later WHERE url = :url") suspend fun unsave(url: String)

    @Query("SELECT * FROM search_history ORDER BY at DESC LIMIT 30") fun searches(): Flow<List<SearchQuery>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addSearch(q: SearchQuery)
    @Query("DELETE FROM search_history WHERE `query` = :q") suspend fun deleteSearch(q: String)
    @Query("DELETE FROM search_history") suspend fun clearSearches()
}

@Database(
    entities = [HistoryEntry::class, LocalSubscription::class, SavedVideo::class, SearchQuery::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao

    companion object {
        fun create(context: Context) =
            Room.databaseBuilder(context, AppDatabase::class.java, "cleartube.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
