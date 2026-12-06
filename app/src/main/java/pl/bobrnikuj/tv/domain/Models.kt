package pl.bobrnikuj.tv.domain

/** A video file discovered on chomikuj. */
data class VideoFile(
    val fileId: Long,
    val name: String,
    val sizeBytes: Long,
    val chomikPath: String,
)

data class SeasonFolder(
    val folderId: Long,
    val number: Int,
    val name: String,
)

data class Episode(
    val file: VideoFile,
    val seasonNumber: Int,
    val episodeNumber: Int,
)

data class Movie(
    val file: VideoFile,
)

data class Series(
    val key: String,
    val metaKey: String,
    val name: String,
    val folderId: Long,
    val seasons: List<SeasonFolder>,
    val episodes: List<Episode>,
)

data class Library(
    val movies: List<Movie>,
    val series: List<Series>,
)

data class SeriesMeta(
    val normalizedKey: String,
    val language: String,
    val tmdbId: Long,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasons: List<SeasonMeta>,
)

data class SeasonMeta(
    val number: Int,
    val name: String,
    val overview: String,
    val posterPath: String?,
)

data class MovieMeta(
    val normalizedKey: String,
    val language: String,
    val tmdbId: Long,
    val title: String,
    val year: String?,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
)

data class EpisodeMeta(
    val name: String,
    val overview: String,
    val stillPath: String?,
)

data class TmdbTitle(
    val id: Long,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String?,
)

enum class DownloadStatus { QUEUED, DOWNLOADING, DONE, ERROR }

enum class MediaKind { MOVIE, EPISODE }

data class DownloadItem(
    val fileId: Long,
    val name: String,
    val sizeBytes: Long,
    val status: DownloadStatus,
    val progressBytes: Long,
    val downloadedAt: Long?,
    val expiresAt: Long?,
    val kind: MediaKind,
    val refKey: String?,
    val error: String?,
)

data class DownloadRequest(
    val fileId: Long,
    val name: String,
    val sizeBytes: Long,
    val chomikPath: String,
    val kind: MediaKind,
    val refKey: String?,
)
