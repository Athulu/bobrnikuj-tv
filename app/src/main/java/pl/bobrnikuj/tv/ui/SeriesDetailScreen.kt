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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import pl.bobrnikuj.tv.domain.Episode
import pl.bobrnikuj.tv.domain.EpisodeMeta
import pl.bobrnikuj.tv.domain.MediaKind
import pl.bobrnikuj.tv.domain.Series
import pl.bobrnikuj.tv.domain.SeriesMeta
import pl.bobrnikuj.tv.ui.components.CachedImage
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrFocus

@Composable
fun SeriesDetailScreen(
    seriesFolderId: Long,
    onPlay: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val downloads by container.downloadManager.items.collectAsState()

    var series by remember { mutableStateOf<Series?>(null) }
    var libraryLoaded by remember { mutableStateOf(false) }
    var meta by remember { mutableStateOf<SeriesMeta?>(null) }
    var selectedSeason by remember { mutableStateOf(1) }
    val episodeMetas = remember { mutableStateMapOf<Long, EpisodeMeta>() }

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
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(show.seasons.sortedBy { it.number }, key = { it.number }) { season ->
                        val selected = season.number == selectedSeason
                        Button(
                            onClick = { selectedSeason = season.number },
                            modifier = Modifier.onFocusChanged { focus ->
                                // D-pad left/right changes seasons immediately.
                                if (focus.isFocused) selectedSeason = season.number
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
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(episodes, key = { it.file.fileId }) { episode ->
                    EpisodeRow(
                        episode = episode,
                        meta = episodeMetas[episode.file.fileId],
                        download = downloads.firstOrNull { it.fileId == episode.file.fileId },
                        onClick = {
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
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp),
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
