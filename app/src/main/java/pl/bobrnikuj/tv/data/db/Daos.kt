package pl.bobrnikuj.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY CASE status WHEN 'DOWNLOADING' THEN 0 WHEN 'QUEUED' THEN 1 WHEN 'DONE' THEN 2 ELSE 3 END, downloadedAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads")
    suspend fun getAll(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE fileId = :fileId")
    suspend fun get(fileId: Long): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE fileId = :fileId")
    suspend fun delete(fileId: Long)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()

    @Query("UPDATE downloads SET status = 'ERROR', error = :message WHERE fileId = :fileId")
    suspend fun markError(fileId: Long, message: String)
}

@Dao
interface SeriesMetaDao {
    @Query("SELECT * FROM series_meta WHERE normalizedKey = :key AND language = :language")
    suspend fun get(key: String, language: String): SeriesMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SeriesMetaEntity)

    @Query("DELETE FROM series_meta WHERE normalizedKey = :key AND language = :language")
    suspend fun delete(key: String, language: String)
}

@Dao
interface MovieMetaDao {
    @Query("SELECT * FROM movie_meta WHERE normalizedKey = :key AND language = :language")
    suspend fun get(key: String, language: String): MovieMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MovieMetaEntity)

    @Query("DELETE FROM movie_meta WHERE normalizedKey = :key AND language = :language")
    suspend fun delete(key: String, language: String)
}

@Dao
interface PlaybackStateDao {
    @Query("SELECT * FROM playback_state WHERE mediaKey = :key")
    suspend fun get(key: String): PlaybackStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlaybackStateEntity)
}

@Dao
interface EpisodeMetaDao {
    @Query("SELECT * FROM episode_meta WHERE tmdbId = :tmdbId AND season = :season AND episode = :episode AND language = :language")
    suspend fun get(tmdbId: Long, season: Int, episode: Int, language: String): EpisodeMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EpisodeMetaEntity)
}

@Dao
interface MatchOverrideDao {
    @Query("SELECT * FROM match_override WHERE normalizedKey = :key")
    suspend fun get(key: String): MatchOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MatchOverrideEntity)
}
