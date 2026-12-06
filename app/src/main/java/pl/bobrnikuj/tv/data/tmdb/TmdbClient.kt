package pl.bobrnikuj.tv.data.tmdb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import pl.bobrnikuj.tv.domain.EpisodeMeta
import pl.bobrnikuj.tv.domain.SeasonMeta
import pl.bobrnikuj.tv.domain.SeriesMeta
import pl.bobrnikuj.tv.domain.MovieMeta
import pl.bobrnikuj.tv.domain.TmdbTitle

class TmdbClient(
    private val http: OkHttpClient,
    private val apiKeyProvider: () -> String,
) {
    companion object {
        const val BASE_URL = "https://api.themoviedb.org/3"
        const val IMAGE_BASE = "https://image.tmdb.org/t/p"
    }

    // A few requests in flight make poster loading feel instant without
    // hammering the TMDB rate limit.
    private val rateLimit = Semaphore(permits = 4)

    private suspend fun get(path: String, lang: String, extra: Map<String, String> = emptyMap()): JSONObject? {
        val key = apiKeyProvider().trim().removePrefix("Bearer ").trim()
        if (key.isEmpty()) return null
        return rateLimit.withPermit {
            withContext(Dispatchers.IO) {
                val builder = BASE_URL.toHttpUrl().newBuilder()
                    .addPathSegments(path.trim('/'))
                    .addQueryParameter("language", lang)
                extra.forEach { (k, v) -> builder.addQueryParameter(k, v) }
                // TMDB accepts either the classic v3 API key (?api_key=...)
                // or the v4 "API Read Access Token" as a Bearer JWT.
                val bearer = key.startsWith("eyJ")
                if (!bearer) builder.addQueryParameter("api_key", key)
                val requestBuilder = Request.Builder()
                    .url(builder.build())
                    .header("Accept", "application/json")
                if (bearer) requestBuilder.header("Authorization", "Bearer $key")
                val request = requestBuilder.build()
                http.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val text = res.body?.string().orEmpty()
                    runCatching { JSONObject(text) }.getOrNull()
                }
            }
        }
    }

    private fun JSONObject?.optList(key: String): List<JSONObject> {
        val self = this ?: return emptyList()
        val arr = if (self.has(key) && !self.isNull(key)) self.getJSONArray(key) else return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun pathOrNull(path: String?): String? =
        path?.takeIf { it.isNotBlank() }

    private fun yearOf(date: String?): String? = date?.take(4)

    suspend fun searchTv(query: String, lang: String): List<TmdbTitle> {
        val data = get("search/tv", lang, mapOf("query" to query)) ?: return emptyList()
        return data.optList("results").mapNotNull { r ->
            val id = r.optLong("id", -1)
            if (id <= 0) null else TmdbTitle(
                id = id,
                title = r.optString("name").ifBlank { return@mapNotNull null },
                overview = r.optString("overview"),
                posterPath = pathOrNull(r.optString("poster_path")),
                backdropPath = pathOrNull(r.optString("backdrop_path")),
                year = yearOf(r.optString("first_air_date")),
            )
        }
    }

    suspend fun searchMovie(query: String, lang: String): List<TmdbTitle> {
        val data = get("search/movie", lang, mapOf("query" to query)) ?: return emptyList()
        return data.optList("results").mapNotNull { r ->
            val id = r.optLong("id", -1)
            if (id <= 0) null else TmdbTitle(
                id = id,
                title = r.optString("title").ifBlank { return@mapNotNull null },
                overview = r.optString("overview"),
                posterPath = pathOrNull(r.optString("poster_path")),
                backdropPath = pathOrNull(r.optString("backdrop_path")),
                year = yearOf(r.optString("release_date")),
            )
        }
    }

    suspend fun seriesDetails(tmdbId: Long, lang: String): SeriesMeta? {
        val data = get("tv/$tmdbId", lang) ?: return null
        val seasons = data.optList("seasons")
            .filter { it.optInt("season_number", -1) > 0 }
            .map { s ->
                SeasonMeta(
                    number = s.optInt("season_number"),
                    name = s.optString("name"),
                    overview = s.optString("overview"),
                    posterPath = pathOrNull(s.optString("poster_path")),
                )
            }
        return SeriesMeta(
            normalizedKey = "",
            language = lang,
            tmdbId = tmdbId,
            title = data.optString("name"),
            overview = data.optString("overview"),
            posterPath = pathOrNull(data.optString("poster_path")),
            backdropPath = pathOrNull(data.optString("backdrop_path")),
            seasons = seasons,
        )
    }

    suspend fun movieDetails(tmdbId: Long, lang: String): MovieMeta? {
        val data = get("movie/$tmdbId", lang) ?: return null
        return MovieMeta(
            normalizedKey = "",
            language = lang,
            tmdbId = tmdbId,
            title = data.optString("title"),
            year = yearOf(data.optString("release_date")),
            overview = data.optString("overview"),
            posterPath = pathOrNull(data.optString("poster_path")),
            backdropPath = pathOrNull(data.optString("backdrop_path")),
        )
    }

    suspend fun episodeDetails(tmdbId: Long, season: Int, episode: Int, lang: String): EpisodeMeta? {
        val data = get("tv/$tmdbId/season/$season/episode/$episode", lang) ?: return null
        return EpisodeMeta(
            name = data.optString("name"),
            overview = data.optString("overview"),
            stillPath = pathOrNull(data.optString("still_path")),
        )
    }

    fun imageUrl(path: String, size: String = "w342"): String = "$IMAGE_BASE/$size$path"
}
