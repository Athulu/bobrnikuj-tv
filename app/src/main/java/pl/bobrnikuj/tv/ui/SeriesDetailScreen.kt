package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.data.AppLanguage
import pl.bobrnikuj.tv.data.AppSettings
import pl.bobrnikuj.tv.domain.DownloadItem
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.domain.Episode
import pl.bobrnikuj.tv.domain.EpisodeMeta
import pl.bobrnikuj.tv.domain.MediaKind
import pl.bobrnikuj.tv.domain.Series
import pl.bobrnikuj.tv.domain.SeriesMeta
import pl.bobrnikuj.tv.ui.components.CachedImage
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SeriesDetailScreen(
    seriesFolderId: Long,
    onPlay: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val downloads by container.downloadManager.items.collectAsState()
    val downloadsLoaded by container.downloadManager.itemsLoaded.collectAsState()

    var series by remember { mutableStateOf<Series?>(null) }
    var libraryLoaded by remember { mutableStateOf(false) }
    var meta by remember { mutableStateOf<SeriesMeta?>(null) }
    var selectedSeason by remember { mutableStateOf(1) }
    val episodeMetas = remember { mutableStateMapOf<Long, EpisodeMeta>() }
    val seasonListState = rememberLazyListState()
    val episodeListState = rememberLazyListState()
    var focusTarget by remember(seriesFolderId) {
        mutableStateOf<InitialFocusTarget?>(null)
    }
    var initialFocusPlanned by remember(seriesFolderId) { mutableStateOf(false) }
    var initialFocusApplied by remember(seriesFolderId) { mutableStateOf(false) }
    var allowSeasonFocusSelection by remember(seriesFolderId) { mutableStateOf(false) }
    var lastOpenedEpisodeId by rememberSaveable(seriesFolderId) {
        mutableStateOf(
            container.lastSelectedEpisode
                ?.takeIf { it.first == seriesFolderId }
                ?.second
        )
    }

    val lang = if (settings.language == AppLanguage.POLISH) "pl-PL" else "en"

    LaunchedEffect(seriesFolderId) {
        // Instant: use the saved library snapshot; no chomikuj request unless
        // the cache is missing.
        series = container.libraryCache.load()?.series
            ?.firstOrNull { it.folderId == seriesFolderId }
        if (series == null) {
            val lib = runCatching { container.library.loadLibrary() }.getOrNull()
            series = lib?.series?.firstOrNull { it.folderId == seriesFolderId }
        }
        libraryLoaded = true
    }

    // Runs once the series is known; this is the auto-match the user expects
    // before any interaction on the detail screen.
    LaunchedEffect(series?.metaKey, lang) {
        series?.let { s ->
            meta = container.metadata.seriesMeta(s.metaKey, s.name, lang)
        }
    }

    LaunchedEffect(series) {
        val s = series ?: return@LaunchedEffect
        if (s.seasons.none { it.number == selectedSeason }) {
            selectedSeason = s.seasons.firstOrNull()?.number ?: 1
        }
    }

    // On entry: highest season containing a downloaded episode, and the
    // highest downloaded episode in it. With no downloads -> Season 1.
    LaunchedEffect(series?.folderId, downloadsLoaded) {
        val s = series ?: return@LaunchedEffect
        if (!downloadsLoaded || initialFocusPlanned) return@LaunchedEffect
        initialFocusPlanned = true
        val resumedId = container.lastSelectedEpisode
            ?.takeIf { it.first == s.folderId }
            ?.second
            ?: lastOpenedEpisodeId
        val lastOpenedEpisode = resumedId?.let { id ->
            s.episodes.firstOrNull { it.file.fileId == id }
        }
        if (lastOpenedEpisode != null) {
            selectedSeason = lastOpenedEpisode.seasonNumber
            focusTarget = InitialFocusTarget.Episode(lastOpenedEpisode.file.fileId)
            return@LaunchedEffect
        }
        val downloadedEpisodes = s.episodes.filter { episode ->
            downloads.any {
                it.fileId == episode.file.fileId && it.status == DownloadStatus.DONE
            }
        }
        val targetSeasonNumber = downloadedEpisodes.maxOfOrNull { it.seasonNumber } ?: 1
        val availableSeasons = s.seasons.map { it.number }
        val effectiveSeason = when {
            targetSeasonNumber in availableSeasons -> targetSeasonNumber
            downloadedEpisodes.isEmpty() ->
                if (1 in availableSeasons) 1 else availableSeasons.minOrNull() ?: 1
            else -> availableSeasons.minOrNull() ?: 1
        }
        selectedSeason = effectiveSeason
        val targetEpisode = downloadedEpisodes
            .filter { it.seasonNumber == effectiveSeason }
            .maxByOrNull { it.episodeNumber }
        val firstEpisodeWhenNoSeasonBar = if (s.seasons.size <= 1) {
            s.episodes.filter { it.seasonNumber == effectiveSeason }
                .minByOrNull { it.episodeNumber }?.file?.fileId
        } else null
        focusTarget = when {
            targetEpisode != null -> InitialFocusTarget.Episode(targetEpisode.file.fileId)
            firstEpisodeWhenNoSeasonBar != null -> InitialFocusTarget.Episode(firstEpisodeWhenNoSeasonBar)
            else -> InitialFocusTarget.Season(effectiveSeason)
        }
    }

    LaunchedEffect(meta, selectedSeason) {
        val m = meta ?: return@LaunchedEffect
        val s = series ?: return@LaunchedEffect
        episodeMetas.clear()
        s.episodes.filter { it.seasonNumber == selectedSeason }.forEach { ep ->
            container.metadata.episodeMeta(m.tmdbId, ep.seasonNumber, ep.episodeNumber, lang)
                ?.let { episodeMetas[ep.file.fileId] = it }
        }
    }

    val show = series
    if (show == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!libraryLoaded) {
                androidx.compose.material3.CircularProgressIndicator(color = BobrAccent)
            } else {
                Text(
                    text = stringResource(R.string.library_error),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val episodes = show.episodes.filter { it.seasonNumber == selectedSeason }
        .sortedBy { it.episodeNumber }
    val sortedSeasons = show.seasons.sortedBy { it.number }
    val seasonRequesters = remember(show.folderId) {
        sortedSeasons.associate { it.number to FocusRequester() }
    }
    val episodeRequesters = remember(show.folderId) {
        show.episodes.associate { it.file.fileId to FocusRequester() }
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(focusTarget, selectedSeason, meta) {
        val target = focusTarget ?: return@LaunchedEffect
        if (initialFocusApplied) return@LaunchedEffect
        when (target) {
            is InitialFocusTarget.Episode -> {
                val index = episodes.indexOfFirst { it.file.fileId == target.fileId }
                if (index >= 0) {
                    episodeListState.scrollToItem(index)
                    delay(80)
                    runCatching {
                        episodeRequesters[target.fileId]?.requestFocus()
                    }
                    allowSeasonFocusSelection = true
                    initialFocusApplied = true
                }
            }
            is InitialFocusTarget.Season -> {
                val index = sortedSeasons.indexOfFirst { it.number == target.number }
                if (index >= 0) {
                    seasonListState.scrollToItem(index)
                    delay(80)
                    runCatching {
                        seasonRequesters[target.number]?.requestFocus()
                    }
                    allowSeasonFocusSelection = true
                    initialFocusApplied = true
                }
            }
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(380.dp)
                .fillMaxHeight()
                .padding(24.dp),
        ) {
            val backdropUrl = meta?.backdropPath?.let { container.tmdb.imageUrl(it, "w780") }
                ?: meta?.posterPath?.let { container.tmdb.imageUrl(it, "w342") }
            CachedImage(
                url = backdropUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = meta?.title ?: show.name,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = meta?.overview?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.no_metadata),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 24.dp, horizontal = 16.dp),
        ) {
            if (show.seasons.size > 1) {
                LazyRow(
                    state = seasonListState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sortedSeasons, key = { it.number }) { season ->
                        val selected = season.number == selectedSeason
                        val index = sortedSeasons.indexOf(season)
                        Button(
                            onClick = { selectedSeason = season.number },
                            modifier = Modifier
                                .focusRequester(seasonRequesters.getValue(season.number))
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) {
                                        return@onPreviewKeyEvent false
                                    }
                                    if (event.key == Key.DirectionLeft && index == 0) {
                                        true
                                    } else if (event.key == Key.DirectionRight &&
                                        index == sortedSeasons.lastIndex
                                    ) {
                                        true
                                    } else false
                                }
                                .onFocusChanged { focus ->
                                    // D-pad left/right changes seasons immediately.
                                    if (focus.isFocused && allowSeasonFocusSelection) {
                                        selectedSeason = season.number
                                    }
                                },
                            colors = if (selected) {
                                ButtonDefaults.colors(
                                    containerColor = BobrAccent,
                                    contentColor = Color(0xFF17110D),
                                    focusedContainerColor = BobrFocus,
                                    focusedContentColor = Color(0xFF17110D),
                                )
                            } else {
                                ButtonDefaults.colors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    focusedContainerColor = BobrAccent,
                                    focusedContentColor = Color(0xFF17110D),
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.season_number, season.number),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
            LazyColumn(
                state = episodeListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(episodes, key = { it.file.fileId }) { episode ->
                    val index = episodes.indexOf(episode)
                    EpisodeRow(
                        episode = episode,
                        meta = episodeMetas[episode.file.fileId],
                        download = downloads.firstOrNull { it.fileId == episode.file.fileId },
                        modifier = Modifier
                            .focusRequester(episodeRequesters.getValue(episode.file.fileId))
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                if (event.key == Key.DirectionLeft ||
                                    event.key == Key.DirectionRight
                                ) {
                                    val currentSeasonIndex = sortedSeasons.indexOfFirst {
                                        it.number == selectedSeason
                                    }
                                    val nextSeasonIndex = currentSeasonIndex +
                                        if (event.key == Key.DirectionLeft) -1 else 1
                                    if (currentSeasonIndex < 0 ||
                                        nextSeasonIndex !in sortedSeasons.indices
                                    ) {
                                        true
                                    } else {
                                        val nextSeason = sortedSeasons[nextSeasonIndex]
                                        val nextEpisodes = show.episodes
                                            .filter { it.seasonNumber == nextSeason.number }
                                            .sortedBy { it.episodeNumber }
                                        val targetEpisode = nextEpisodes.firstOrNull {
                                            it.episodeNumber == episode.episodeNumber
                                        } ?: nextEpisodes.firstOrNull()
                                        if (targetEpisode == null) {
                                            true
                                        } else {
                                            selectedSeason = nextSeason.number
                                            scope.launch {
                                                runCatching {
                                                    seasonListState.scrollToItem(nextSeasonIndex)
                                                }
                                                delay(80)
                                                val targetIndex = nextEpisodes.indexOf(targetEpisode)
                                                episodeListState.scrollToItem(targetIndex)
                                                episodeRequesters[targetEpisode.file.fileId]
                                                    ?.requestFocus()
                                            }
                                            true
                                        }
                                    }
                                } else if (event.key == Key.DirectionDown &&
                                    index == episodes.lastIndex &&
                                    episodes.isNotEmpty()
                                ) {
                                    scope.launch {
                                        episodeListState.scrollToItem(0)
                                        delay(40)
                                        episodeRequesters[episodes.first().file.fileId]?.requestFocus()
                                    }
                                    true
                                } else if (event.key == Key.DirectionUp &&
                                    index == 0 && episodes.isNotEmpty()
                                ) {
                                    scope.launch {
                                        episodeListState.scrollToItem(episodes.lastIndex)
                                        delay(40)
                                        episodeRequesters[episodes.last().file.fileId]?.requestFocus()
                                    }
                                    true
                                } else false
                            },
                        onClick = {
                            lastOpenedEpisodeId = episode.file.fileId
                            container.lastSelectedEpisode =
                                seriesFolderId to episode.file.fileId
                            onVideoClicked(
                                container = container,
                                video = episode.file,
                                kind = MediaKind.EPISODE,
                                refKey = "${show.key}:s${episode.seasonNumber}e${episode.episodeNumber}",
                                onPlay = { onPlay(episode.file.fileId, episode.file.name) },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    meta: EpisodeMeta?,
    download: DownloadItem?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp),
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 0.98f),
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
            ),
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        ) {
            val stillUrl = meta?.stillPath?.let {
                BobrnikujAppHolder.app?.container?.tmdb?.imageUrl(it, "w300")
            }
            CachedImage(
                url = stillUrl,
                modifier = Modifier
                    .width(140.dp)
                    .aspectRatio(16f / 9f),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = "${stringResource(R.string.episode_number, episode.episodeNumber)}${
                        meta?.name?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                    }",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta?.overview?.takeIf { it.isNotBlank() }
                        ?: "${formatBytes(episode.file.sizeBytes)} · ${episode.file.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusBadge(
                status = download?.status,
                progress = if (download != null && download.sizeBytes > 0) {
                    (download.progressBytes * 100 / download.sizeBytes).toInt()
                } else 0,
                sizeBytes = episode.file.sizeBytes,
            )
        }
    }
}

private sealed interface InitialFocusTarget {
    data class Episode(val fileId: Long) : InitialFocusTarget
    data class Season(val number: Int) : InitialFocusTarget
}
