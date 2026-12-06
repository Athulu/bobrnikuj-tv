package pl.bobrnikuj.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.bobrnikuj.tv.data.db.AppDatabase
import pl.bobrnikuj.tv.data.db.EpisodeMetaEntity
import pl.bobrnikuj.tv.data.db.MatchOverrideEntity
import pl.bobrnikuj.tv.data.db.MovieMetaEntity
import pl.bobrnikuj.tv.data.db.SeriesMetaEntity
import pl.bobrnikuj.tv.data.tmdb.TmdbClient
import pl.bobrnikuj.tv.domain.EpisodeMeta
import pl.bobrnikuj.tv.domain.MovieMeta
import pl.bobrnikuj.tv.domain.SeasonMeta
import pl.bobrnikuj.tv.domain.SeriesMeta
import pl.bobrnikuj.tv.domain.TmdbTitle
import pl.bobrnikuj.tv.domain.TitleNormalizer

/**
 * TMDB metadata with a permanent, per-language cache. Metadata is only ever
 * refreshed on demand, so once something loads it keeps working offline.
 */
class MetadataRepository(
    private val db: AppDatabase,
    private val tmdb: TmdbClient,
) {
    suspend fun seriesMeta(
        normalizedKey: String,
        folderName: String,
        language: String,
    ): SeriesMeta? = withContext(Dispatchers.IO) {
        db.seriesMetaDao().get(normalizedKey, language)?.toDomain()?.let { return@withContext it }

        val override = db.matchOverrideDao().get(overrideKey('s', normalizedKey))
        val tmdbId = override?.tmdbId
            ?: tmdb.searchTv(TitleNormalizer.normalize(folderName), language)
                .firstOrNull()?.id
            ?: return@withContext null

        val details = tmdb.seriesDetails(tmdbId, language)
            ?: return@withContext null
        val meta = details.copy(normalizedKey = normalizedKey)
        db.seriesMetaDao().upsert(meta.toEntity())
        meta
    }

    /** Cache-only reads used to paint the UI before any network work. */
    suspend fun cachedSeriesMeta(normalizedKey: String, language: String): SeriesMeta? =
        withContext(Dispatchers.IO) {
            db.seriesMetaDao().get(normalizedKey, language)?.toDomain()
        }

    suspend fun cachedMovieMeta(normalizedKey: String, language: String): MovieMeta? =
        withContext(Dispatchers.IO) {
            db.movieMetaDao().get(normalizedKey, language)?.toDomain()
        }

    suspend fun cachedEpisodeMeta(
        tmdbId: Long,
        season: Int,
        episode: Int,
        language: String,
    ): EpisodeMeta? = withContext(Dispatchers.IO) {
        db.episodeMetaDao().get(tmdbId, season, episode, language)?.toDomain()
    }

    suspend fun movieMeta(
        normalizedKey: String,
        fileName: String,
        language: String,
    ): MovieMeta? = withContext(Dispatchers.IO) {
        db.movieMetaDao().get(normalizedKey, language)?.toDomain()?.let { return@withContext it }

        val override = db.matchOverrideDao().get(overrideKey('m', normalizedKey))
        val tmdbId = override?.tmdbId
            ?: tmdb.searchMovie(TitleNormalizer.normalize(fileName), language)
                .firstOrNull()?.id
            ?: return@withContext null

        val details = tmdb.movieDetails(tmdbId, language)
            ?: return@withContext null
        val meta = details.copy(normalizedKey = normalizedKey)
        db.movieMetaDao().upsert(meta.toEntity())
        meta
    }

    suspend fun episodeMeta(
        tmdbId: Long,
        season: Int,
        episode: Int,
        language: String,
    ): EpisodeMeta? = withContext(Dispatchers.IO) {
        db.episodeMetaDao().get(tmdbId, season, episode, language)?.toDomain()
            ?.let { return@withContext it }
        val meta = tmdb.episodeDetails(tmdbId, season, episode, language)
            ?: return@withContext null
        db.episodeMetaDao().upsert(
            EpisodeMetaEntity(
                tmdbId = tmdbId,
                season = season,
                episode = episode,
                language = language,
                name = meta.name,
                overview = meta.overview,
                stillPath = meta.stillPath,
            )
        )
        meta
    }

    suspend fun searchSeries(query: String, language: String): List<TmdbTitle> =
        tmdb.searchTv(query, language)

    suspend fun searchMovies(query: String, language: String): List<TmdbTitle> =
        tmdb.searchMovie(query, language)

    suspend fun setMatchOverride(
        kind: Char,
        normalizedKey: String,
        tmdbId: Long,
        language: String,
    ) {
        withContext(Dispatchers.IO) {
            db.matchOverrideDao().upsert(
                MatchOverrideEntity(overrideKey(kind, normalizedKey), tmdbId)
            )
            // Existing cached rows may point at the old match; drop them so the
            // new match is fetched on the next load.
            db.seriesMetaDao().delete(normalizedKey, language)
            db.movieMetaDao().delete(normalizedKey, language)
        }
    }

    /** Overrides are namespaced per content kind so a movie and a series with
     * the same normalized name never share a TMDB match. */
    private fun overrideKey(kind: Char, normalizedKey: String): String =
        "$kind:$normalizedKey"
}

private fun SeriesMetaEntity.toDomain(): SeriesMeta {
    val seasons = runCatching {
        val arr = JSONArray(seasonsJson)
        (0 until arr.length()).map { i ->
            val s = arr.getJSONObject(i)
            SeasonMeta(
                number = s.optInt("number"),
                name = s.optString("name"),
                overview = s.optString("overview"),
                posterPath = s.optString("posterPath").ifBlank { null },
            )
        }
    }.getOrDefault(emptyList())
    return SeriesMeta(
        normalizedKey = normalizedKey,
        language = language,
        tmdbId = tmdbId,
        title = title,
        overview = overview,
        posterPath = posterPath,
        backdropPath = backdropPath,
        seasons = seasons,
    )
}

private fun SeriesMeta.toEntity(): SeriesMetaEntity {
    val arr = JSONArray()
    seasons.forEach { s ->
        arr.put(
            JSONObject()
                .put("number", s.number)
                .put("name", s.name)
                .put("overview", s.overview)
                .put("posterPath", s.posterPath ?: "")
        )
    }
    return SeriesMetaEntity(
        normalizedKey = normalizedKey,
        language = language,
        tmdbId = tmdbId,
        title = title,
        overview = overview,
        posterPath = posterPath,
        backdropPath = backdropPath,
        seasonsJson = arr.toString(),
        matchedAt = System.currentTimeMillis(),
    )
}

private fun MovieMetaEntity.toDomain(): MovieMeta = MovieMeta(
    normalizedKey = normalizedKey,
    language = language,
    tmdbId = tmdbId,
    title = title,
    year = year,
    overview = overview,
    posterPath = posterPath,
    backdropPath = backdropPath,
)

private fun MovieMeta.toEntity(): MovieMetaEntity = MovieMetaEntity(
    normalizedKey = normalizedKey,
    language = language,
    tmdbId = tmdbId,
    title = title,
    year = year,
    overview = overview,
    posterPath = posterPath,
    backdropPath = backdropPath,
    matchedAt = System.currentTimeMillis(),
)

private fun EpisodeMetaEntity.toDomain(): EpisodeMeta = EpisodeMeta(
    name = name,
    overview = overview,
    stillPath = stillPath,
)
