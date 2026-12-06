package pl.bobrnikuj.tv.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val fileId: Long,
    val name: String,
    val sizeBytes: Long,
    val chomikPath: String,
    val localPath: String?,
    val status: String, // QUEUED | DOWNLOADING | DONE | ERROR
    val progressBytes: Long,
    val downloadedAt: Long?,
    val expiresAt: Long?,
    val kind: String, // MOVIE | EPISODE
    val refKey: String?,
    val error: String?,
)

@Entity(tableName = "series_meta", primaryKeys = ["normalizedKey", "language"])
data class SeriesMetaEntity(
    val normalizedKey: String,
    val language: String,
    val tmdbId: Long,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonsJson: String,
    val matchedAt: Long,
)

@Entity(tableName = "movie_meta", primaryKeys = ["normalizedKey", "language"])
data class MovieMetaEntity(
    val normalizedKey: String,
    val language: String,
    val tmdbId: Long,
    val title: String,
    val year: String?,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val matchedAt: Long,
)

@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val mediaKey: String,
    val positionMs: Long,
    val durationMs: Long,
    val audioTrackId: String?,
    val subtitleTrackId: String?,
)

@Entity(tableName = "episode_meta", primaryKeys = ["tmdbId", "season", "episode", "language"])
data class EpisodeMetaEntity(
    val tmdbId: Long,
    val season: Int,
    val episode: Int,
    val language: String,
    val name: String,
    val overview: String,
    val stillPath: String?,
)

@Entity(tableName = "match_override")
data class MatchOverrideEntity(
    @PrimaryKey val normalizedKey: String,
    val tmdbId: Long,
)
