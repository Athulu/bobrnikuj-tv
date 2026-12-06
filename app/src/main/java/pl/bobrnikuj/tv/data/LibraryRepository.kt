package pl.bobrnikuj.tv.data

import pl.bobrnikuj.tv.data.chomikuj.ChomikujFile
import pl.bobrnikuj.tv.data.chomikuj.ChomikujFolder
import pl.bobrnikuj.tv.data.chomikuj.ChomikujFolderPage
import pl.bobrnikuj.tv.ChomikujSession
import pl.bobrnikuj.tv.domain.Episode
import pl.bobrnikuj.tv.domain.EpisodeParser
import pl.bobrnikuj.tv.domain.Library
import pl.bobrnikuj.tv.domain.Movie
import pl.bobrnikuj.tv.domain.NaturalSort
import pl.bobrnikuj.tv.domain.SeasonFolder
import pl.bobrnikuj.tv.domain.Series
import pl.bobrnikuj.tv.domain.TitleNormalizer
import pl.bobrnikuj.tv.domain.VideoFile

class LibraryRepository(
    private val session: ChomikujSession,
) {
    companion object {
        const val MOVIES_FOLDER = "filmy"
        const val SERIES_FOLDER = "seriale"
        val VIDEO_EXTENSIONS = setOf("mp4", "mkv")
    }

    suspend fun loadLibrary(): Library {
        val root = listAll(0)
        val moviesFolder = root.folders.firstOrNull {
            it.name.trim().lowercase() == MOVIES_FOLDER
        }
        val seriesFolder = root.folders.firstOrNull {
            it.name.trim().lowercase() == SERIES_FOLDER
        }

        val movies = moviesFolder?.let { folder ->
            val page = listAll(folder.id)
            page.files.filter { it.isVideo() }.sortedWith(compareBy(NaturalSort::compare) { it.name })
                .map { Movie(VideoFile(it.fileId, it.name, it.sizeKB * 1024L, "/${folder.name}/${it.name}")) }
        } ?: emptyList()

        val rawSeries = seriesFolder?.let { folder ->
            val children = listAll(folder.id)
            children.folders
                .filter { !it.isHidden }
                .mapNotNull { child -> buildSeries(child, folder.name) }
        } ?: emptyList()

        // Make keys unique: two shows with the same normalized name must not
        // open the same detail screen.
        val seen = mutableMapOf<String, Int>()
        val series = rawSeries
            .map { show ->
                val count = seen.merge(show.key, 1, Int::plus)!!
                if (count == 1) show else show.copy(key = "${show.key}#${show.folderId}")
            }
            .sortedBy { it.name.lowercase() }

        return Library(movies = movies, series = series)
    }

    private suspend fun buildSeries(folder: ChomikujFolder, parentName: String): Series? {
        val contents = listAll(folder.id)
        val childFolders = contents.folders.filter { !it.isHidden }
        val directFiles = contents.files.filter { it.isVideo() }
        if (childFolders.isEmpty() && directFiles.isEmpty()) return null

        val seasonFolders = childFolders.filter {
            EpisodeParser.looksLikeSeasonFolder(it.name)
        }

        val seasons = mutableListOf<SeasonFolder>()
        val episodes = mutableListOf<Episode>()

        if (seasonFolders.isNotEmpty()) {
            seasons += seasonFolders.mapIndexed { index, sub ->
                SeasonFolder(
                    folderId = sub.id,
                    number = EpisodeParser.parseSeasonNumber(sub.name) ?: (index + 1),
                    name = sub.name,
                )
            }
            if (directFiles.isNotEmpty()) {
                // Files lying directly in the series folder are treated as season 1.
                val seasonOne = seasons.firstOrNull { it.number == 1 }
                    ?: SeasonFolder(folderId = folder.id, number = 1, name = folder.name).also {
                        seasons.add(0, it)
                    }
                episodes += episodesOf(directFiles, seasonOne, "/$parentName/${folder.name}")
            }
            for (season in seasons) {
                if (season.folderId == folder.id) continue
                val page = listAll(season.folderId)
                episodes += episodesOf(
                    page.files.filter { it.isVideo() },
                    season,
                    "/$parentName/${folder.name}/${season.name}",
                )
            }
        } else {
            val single = SeasonFolder(folderId = folder.id, number = 1, name = folder.name)
            seasons += single
            episodes += episodesOf(directFiles, single, "/$parentName/${folder.name}")
        }

        return Series(
            key = TitleNormalizer.normalize(folder.name).ifBlank { folder.id.toString() },
            metaKey = TitleNormalizer.normalize(folder.name).ifBlank { folder.id.toString() },
            name = TitleNormalizer.displayTitle(folder.name),
            folderId = folder.id,
            seasons = seasons.sortedBy { it.number },
            episodes = episodes.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber })),
        )
    }

    private fun episodesOf(
        files: List<ChomikujFile>,
        season: SeasonFolder,
        basePath: String,
    ): List<Episode> {
        val sorted = files.sortedWith(compareBy(NaturalSort::compare) { it.name })
        return sorted.mapIndexed { index, file ->
            Episode(
                file = VideoFile(file.fileId, file.name, file.sizeKB * 1024L, "$basePath/${file.name}"),
                seasonNumber = season.number,
                episodeNumber = EpisodeParser.parseEpisodeNumber(file.name) ?: (index + 1),
            )
        }
    }

    private suspend fun listAll(parentId: Long): ChomikujFolderPage {
        val folders = mutableListOf<ChomikujFolder>()
        val files = mutableListOf<ChomikujFile>()
        var page = 1
        var hasNext = true
        while (hasNext) {
            val result = session.call { it.listFolder(parentId, page) }
            folders += result.folders
            files += result.files
            hasNext = result.hasNext
            page++
            if (page > 50) break // safety cap
        }
        return ChomikujFolderPage(folders, files, false)
    }
}

private fun ChomikujFile.isVideo(): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in LibraryRepository.VIDEO_EXTENSIONS
}
