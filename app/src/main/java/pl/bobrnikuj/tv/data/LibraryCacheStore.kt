package pl.bobrnikuj.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.bobrnikuj.tv.domain.Episode
import pl.bobrnikuj.tv.domain.Library
import pl.bobrnikuj.tv.domain.Movie
import pl.bobrnikuj.tv.domain.SeasonFolder
import pl.bobrnikuj.tv.domain.Series
import pl.bobrnikuj.tv.domain.VideoFile
import java.io.File

/**
 * Persists the last known chomikuj library snapshot so the UI paints instantly
 * on app start, before the background sync talks to chomikuj again.
 */
class LibraryCacheStore(context: Context) {
    private val file = File(context.filesDir, "library_cache.json")

    suspend fun load(): Library? = withContext(Dispatchers.IO) {
        try {
            if (!file.exists()) return@withContext null
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val movies = root.optJSONArray("movies").orEmptyList().map { m ->
                Movie(fileFrom(m))
            }
            val series = root.optJSONArray("series").orEmptyList().map { s ->
                Series(
                    key = s.getString("key"),
                    metaKey = s.getString("metaKey"),
                    name = s.getString("name"),
                    folderId = s.getLong("folderId"),
                    seasons = s.optJSONArray("seasons").orEmptyList().map { season ->
                        SeasonFolder(
                            folderId = season.getLong("folderId"),
                            number = season.getInt("number"),
                            name = season.getString("name"),
                        )
                    },
                    episodes = s.optJSONArray("episodes").orEmptyList().map { ep ->
                        Episode(
                            file = fileFrom(ep),
                            seasonNumber = ep.getInt("seasonNumber"),
                            episodeNumber = ep.getInt("episodeNumber"),
                        )
                    },
                )
            }
            Library(movies = movies, series = series)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun save(library: Library) = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject()
            root.put("updatedAt", System.currentTimeMillis())
            root.put("movies", JSONArray().apply {
                library.movies.forEach { put(fileToJson(it.file)) }
            })
            root.put("series", JSONArray().apply {
                library.series.forEach { show ->
                    put(
                        JSONObject()
                            .put("key", show.key)
                            .put("metaKey", show.metaKey)
                            .put("name", show.name)
                            .put("folderId", show.folderId)
                            .put("seasons", JSONArray().apply {
                                show.seasons.forEach { season ->
                                    put(
                                        JSONObject()
                                            .put("folderId", season.folderId)
                                            .put("number", season.number)
                                            .put("name", season.name)
                                    )
                                }
                            })
                            .put("episodes", JSONArray().apply {
                                show.episodes.forEach { ep ->
                                    put(
                                        fileToJson(ep.file)
                                            .put("seasonNumber", ep.seasonNumber)
                                            .put("episodeNumber", ep.episodeNumber)
                                    )
                                }
                            })
                    )
                }
            })
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
            // A cache failure must never break the UI.
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
    }

    private fun fileToJson(file: VideoFile): JSONObject = JSONObject()
        .put("fileId", file.fileId)
        .put("name", file.name)
        .put("sizeBytes", file.sizeBytes)
        .put("chomikPath", file.chomikPath)

    private fun fileFrom(json: JSONObject): VideoFile = VideoFile(
        fileId = json.getLong("fileId"),
        name = json.getString("name"),
        sizeBytes = json.getLong("sizeBytes"),
        chomikPath = json.getString("chomikPath"),
    )
}

private fun JSONArray?.orEmptyList(): List<JSONObject> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)
    }
}
