package com.example.iptvapp.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "live_streams", indices = [Index("name")])
data class LiveStreamEntity(
    @PrimaryKey val streamId: Int,
    val num: Int?,
    val name: String,
    val streamIcon: String?,
    val categoryId: String?
)

@Entity(tableName = "vod_streams", indices = [Index("name")])
data class VodEntity(
    @PrimaryKey val streamId: Int,
    val name: String,
    val streamIcon: String?,
    val rating: String?,
    val categoryId: String?,
    val containerExtension: String?
)

@Entity(tableName = "series_streams", indices = [Index("name")])
data class SeriesEntity(
    @PrimaryKey val seriesId: Int,
    val name: String,
    val cover: String?,
    val plot: String?,
    val rating: String?,
    val categoryId: String?
)

@Entity(tableName = "series_episodes", indices = [Index("seriesId")])
data class EpisodeEntity(
    @PrimaryKey val episodeId: String,
    val seriesId: Int,
    val seasonNumber: Int,
    val episodeNum: Int?,
    val title: String?,
    val containerExtension: String?,
    val imageUrl: String?
)

@Entity(tableName = "favorites", primaryKeys = ["mediaType", "mediaId"])
data class FavoriteEntity(
    val mediaType: String, // LIVE, VOD, SERIES
    val mediaId: String,
    val title: String,
    val iconUrl: String?,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playback_progress", primaryKeys = ["mediaType", "mediaId"])
data class PlaybackProgressEntity(
    val mediaType: String, // VOD, EPISODE
    val mediaId: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface IptvDao {
    // Live
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLive(items: List<LiveStreamEntity>)
    @Query("DELETE FROM live_streams")
    suspend fun clearLive()
    @Query("SELECT * FROM live_streams WHERE name LIKE '%' || :q || '%' ORDER BY num ASC, name ASC")
    fun searchLive(q: String): Flow<List<LiveStreamEntity>>

    // VOD
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVods(items: List<VodEntity>)
    @Query("DELETE FROM vod_streams")
    suspend fun clearVods()
    @Query("SELECT * FROM vod_streams WHERE name LIKE '%' || :q || '%' ORDER BY name ASC")
    fun searchVods(q: String): Flow<List<VodEntity>>

    // Series
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeries(items: List<SeriesEntity>)
    @Query("DELETE FROM series_streams")
    suspend fun clearSeries()
    @Query("SELECT * FROM series_streams WHERE name LIKE '%' || :q || '%' ORDER BY name ASC")
    fun searchSeries(q: String): Flow<List<SeriesEntity>>

    // Episodes
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpisodes(items: List<EpisodeEntity>)
    @Query("DELETE FROM series_episodes WHERE seriesId = :seriesId")
    suspend fun clearEpisodes(seriesId: Int)
    @Query("SELECT * FROM series_episodes WHERE seriesId = :seriesId ORDER BY seasonNumber ASC, episodeNum ASC")
    fun observeEpisodes(seriesId: Int): Flow<List<EpisodeEntity>>

    // Favorites
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(item: FavoriteEntity)
    @Query("DELETE FROM favorites WHERE mediaType = :type AND mediaId = :id")
    suspend fun removeFavorite(type: String, id: String)
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    // Progress
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(item: PlaybackProgressEntity)
    @Query("SELECT * FROM playback_progress WHERE mediaType = :type AND mediaId = :id LIMIT 1")
    suspend fun getProgress(type: String, id: String): PlaybackProgressEntity?
}

@Database(
    entities = [
        LiveStreamEntity::class,
        VodEntity::class,
        SeriesEntity::class,
        EpisodeEntity::class,
        FavoriteEntity::class,
        PlaybackProgressEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class IptvDatabase : RoomDatabase() {
    abstract fun dao(): IptvDao

    companion object {
        @Volatile private var INSTANCE: IptvDatabase? = null
        fun get(context: Context): IptvDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    IptvDatabase::class.java,
                    "iptv_app.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}
