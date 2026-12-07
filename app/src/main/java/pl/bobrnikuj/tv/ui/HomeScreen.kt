package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.data.AppLanguage
import pl.bobrnikuj.tv.data.AppSettings
import pl.bobrnikuj.tv.data.chomikuj.ChomikujApiException
import pl.bobrnikuj.tv.download.StorageMath
import pl.bobrnikuj.tv.domain.DownloadItem
import pl.bobrnikuj.tv.domain.DownloadRequest
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.domain.Library
import pl.bobrnikuj.tv.domain.MediaKind
import pl.bobrnikuj.tv.domain.Movie
import pl.bobrnikuj.tv.domain.MovieMeta
import pl.bobrnikuj.tv.domain.Series
import pl.bobrnikuj.tv.domain.SeriesMeta
import pl.bobrnikuj.tv.domain.TitleNormalizer
import pl.bobrnikuj.tv.domain.VideoFile
import pl.bobrnikuj.tv.ui.components.CachedImage
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrError
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import pl.bobrnikuj.tv.ui.theme.BobrSurface
import pl.bobrnikuj.tv.ui.theme.BobrSurfaceHigh
import pl.bobrnikuj.tv.ui.theme.BobrTextPrimary

private enum class HomeTab { MOVIES, SERIES, DOWNLOADS, SETTINGS }

@Composable
fun HomeScreen(
    onOpenSeries: (Long) -> Unit,
    onPlay: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val downloads by container.downloadManager.items.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable {
        mutableStateOf(
            container.lastHomeTabName?.let { name ->
                runCatching { HomeTab.valueOf(name) }.getOrNull()
            } ?: HomeTab.MOVIES
        )
    }
    var library by remember { mutableStateOf<Library?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var syncing by remember { mutableStateOf(false) }
    var moviesFocusFirstTick by remember { mutableStateOf(0) }
    var seriesFocusFirstTick by remember { mutableStateOf(0) }
    var lastSelectedMovieId by remember { mutableStateOf(container.lastSelectedMovieId) }
    val seriesMetas = remember { mutableStateMapOf<String, SeriesMeta>() }
    val movieMetas = remember { mutableStateMapOf<String, MovieMeta>() }
    val metadataMutex = remember { Mutex() }
    val prefetchMutex = remember { Mutex() }
    val headerFocus = remember { List(5) { FocusRequester() } }

    fun setTab(selected: HomeTab) {
        tab = selected
        container.lastHomeTabName = selected.name
        loadError = null
    }

    val lang = if (settings.language == AppLanguage.POLISH) "pl-PL" else "en"
    val effectiveTmdbKey = settings.tmdbApiKey.ifBlank { container.config.tmdbApiKey }

    suspend fun hydrateCachedMetadata(lib: Library, language: String) {
        lib.series.forEach { show ->
            container.metadata.cachedSeriesMeta(show.metaKey, language)?.let {
                seriesMetas[show.key] = it
            }
        }
        lib.movies.forEach { movie ->
            val key = TitleNormalizer.normalize(movie.file.name)
            container.metadata.cachedMovieMeta(key, language)?.let { movieMetas[key] = it }
        }
    }

    suspend fun fetchMissingMetadata(lib: Library, language: String) {
        metadataMutex.withLock {
            val missingShows = lib.series.filter { seriesMetas[it.key] == null }
            val missingMovies = lib.movies.filter {
                movieMetas[TitleNormalizer.normalize(it.file.name)] == null
            }
            if (missingShows.isNotEmpty() || missingMovies.isNotEmpty()) {
                val (showResults, movieResults) = coroutineScope {
                    val shows = missingShows.map { show ->
                        async { show to container.metadata.seriesMeta(show.metaKey, show.name, language) }
                    }
                    val movies = missingMovies.map { movie ->
                        async {
                            movie to container.metadata.movieMeta(
                                TitleNormalizer.normalize(movie.file.name),
                                movie.file.name,
                                language,
                            )
                        }
                    }
                    shows.awaitAll() to movies.awaitAll()
                }
                showResults.forEach { (show, meta) ->
                    if (meta != null) seriesMetas[show.key] = meta
                }
                movieResults.forEach { (movie, meta) ->
                    if (meta != null) {
                        movieMetas[TitleNormalizer.normalize(movie.file.name)] = meta
                    }
                }
            }
        }
    }

    /**
     * Downloads every poster/backdrop and all episode stills once, in the
     * background. Later launches read them from the persistent image cache.
     */
    suspend fun prefetchArtwork(lib: Library, language: String) = prefetchMutex.withLock {
        val tmdb = container.tmdb
        val urls = mutableListOf<String>()
        lib.movies.forEach { movie ->
            val key = TitleNormalizer.normalize(movie.file.name)
            val meta = movieMetas[key] ?: container.metadata.cachedMovieMeta(key, language)
            meta?.posterPath?.let { urls += tmdb.imageUrl(it, "w342") }
            meta?.backdropPath?.let { urls += tmdb.imageUrl(it, "w780") }
        }
        lib.series.forEach { show ->
            val meta = seriesMetas[show.key]
                ?: container.metadata.cachedSeriesMeta(show.metaKey, language)
            if (meta != null) {
                meta.posterPath?.let { urls += tmdb.imageUrl(it, "w342") }
                meta.backdropPath?.let { urls += tmdb.imageUrl(it, "w780") }
                show.episodes.forEach { episode ->
                    container.metadata.episodeMeta(
                        meta.tmdbId,
                        episode.seasonNumber,
                        episode.episodeNumber,
                        language,
                    )?.stillPath?.let { urls += tmdb.imageUrl(it, "w300") }
                }
            }
        }
        urls.forEach { url ->
            if (container.prefetchedImageUrls.add(url)) container.imageCache.prefetch(url)
        }
    }

    suspend fun syncWithChomikuj() {
        // One chomikuj sync at a time, even across screen recompositions.
        if (!container.librarySyncMutex.tryLock()) return
        container.librarySyncedThisProcess = true
        syncing = true
        try {
            loadError = null
            val fresh = container.library.loadLibrary()
            container.libraryCache.save(fresh)
            library = fresh
            loading = false
            hydrateCachedMetadata(fresh, lang)
            fetchMissingMetadata(fresh, lang)
            container.appScope.launch { prefetchArtwork(fresh, lang) }
        } catch (e: ChomikujApiException) {
            if (e.isAuth) {
                    container.sessionManager.onAuthFailure()
            } else {
                loadError = context.getString(R.string.library_error)
            }
        } catch (e: Exception) {
            loadError = context.getString(R.string.library_error)
        } finally {
            syncing = false
            loading = false
            container.librarySyncMutex.unlock()
        }
    }

    // Instant paint from the saved snapshot, then one background sync per
    // launch (no repeated chomikuj polling while switching tabs).
    LaunchedEffect(Unit) {
        val cached = container.libraryCache.load()
        if (cached != null) {
            library = cached
            loading = false
            hydrateCachedMetadata(cached, lang)
            container.appScope.launch { prefetchArtwork(cached, lang) }
        }
        if (!container.librarySyncedThisProcess) {
            // Run in the app scope so leaving Home (opening a series) does not
            // cancel the startup sync. Automatic sync happens once per process.
            container.appScope.launch { syncWithChomikuj() }
        }
    }

    // Language changes only re-read/re-fetch TMDB metadata; the chomikuj tree
    // is not queried again.
    LaunchedEffect(lang) {
        val lib = library ?: return@LaunchedEffect
        hydrateCachedMetadata(lib, lang)
        fetchMissingMetadata(lib, lang)
        container.appScope.launch { prefetchArtwork(lib, lang) }
    }

    // Saving a TMDB key fills only the metadata that was still missing.
    LaunchedEffect(effectiveTmdbKey) {
        val lib = library ?: return@LaunchedEffect
        if (effectiveTmdbKey.isNotBlank()) {
            fetchMissingMetadata(lib, lang)
            container.appScope.launch { prefetchArtwork(lib, lang) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppHeader(
            selected = tab,
            syncing = syncing,
            focusRequesters = headerFocus,
            onSelect = ::setTab,
            onRefresh = { scope.launch { syncWithChomikuj() } },
        )

        when (tab) {
            HomeTab.MOVIES -> MoviesTab(
                loading = loading,
                error = if (library == null) loadError else null,
                movies = library?.movies ?: emptyList(),
                metas = movieMetas,
                downloads = downloads,
                onRetry = { scope.launch { syncWithChomikuj() } },
                focusFirstTick = moviesFocusFirstTick,
                focusMovieId = lastSelectedMovieId,
                onEdgeLeft = {
                    setTab(HomeTab.DOWNLOADS)
                    headerFocus[2].requestFocus()
                },
                onEdgeRight = {
                    seriesFocusFirstTick++
                    setTab(HomeTab.SERIES)
                    headerFocus[1].requestFocus()
                },
                onVideoClick = { video ->
                    lastSelectedMovieId = video.fileId
                    container.lastSelectedMovieId = video.fileId
                    onVideoClicked(
                        container = container,
                        video = video,
                        kind = MediaKind.MOVIE,
                        refKey = TitleNormalizer.normalize(video.name),
                        onPlay = { onPlay(video.fileId, video.name) },
                    )
                },
            )
            HomeTab.SERIES -> SeriesTab(
                loading = loading,
                error = if (library == null) loadError else null,
                series = library?.series ?: emptyList(),
                metas = seriesMetas,
                onRetry = { scope.launch { syncWithChomikuj() } },
                focusFirstTick = seriesFocusFirstTick,
                onEdgeLeft = {
                    moviesFocusFirstTick++
                    setTab(HomeTab.MOVIES)
                    headerFocus[0].requestFocus()
                },
                onEdgeRight = {
                    setTab(HomeTab.DOWNLOADS)
                    headerFocus[2].requestFocus()
                },
                onOpenSeries = onOpenSeries,
            )
            HomeTab.DOWNLOADS -> DownloadsScreen(
                onPlay = { fileId, name ->
                    container.lastPlayedDownloadId = fileId
                    onPlay(fileId, name)
                },
                onEdgeLeft = {
                    seriesFocusFirstTick++
                    setTab(HomeTab.SERIES)
                    headerFocus[1].requestFocus()
                },
                onEdgeRight = {
                    setTab(HomeTab.SETTINGS)
                    headerFocus[4].requestFocus()
                },
            )
            HomeTab.SETTINGS -> SettingsScreen()
        }
    }
}

@Composable
private fun AppHeader(
    selected: HomeTab,
    syncing: Boolean,
    focusRequesters: List<FocusRequester>,
    onSelect: (HomeTab) -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BobrSurface)
            .padding(horizontal = 28.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.logo_beaver),
            contentDescription = null,
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = BobrTextPrimary,
        )
        Spacer(Modifier.width(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavItem(
                label = stringResource(R.string.tab_movies),
                selected = selected == HomeTab.MOVIES,
                focusRequester = focusRequesters[0],
                wrapLeft = focusRequesters[4],
                wrapRight = null,
            ) {
                onSelect(HomeTab.MOVIES)
            }
            NavItem(
                label = stringResource(R.string.tab_series),
                selected = selected == HomeTab.SERIES,
                focusRequester = focusRequesters[1],
                wrapLeft = null,
                wrapRight = null,
            ) {
                onSelect(HomeTab.SERIES)
            }
            NavItem(
                label = stringResource(R.string.tab_downloads),
                selected = selected == HomeTab.DOWNLOADS,
                focusRequester = focusRequesters[2],
                wrapLeft = null,
                wrapRight = focusRequesters[3],
            ) {
                onSelect(HomeTab.DOWNLOADS)
            }
        }
        Spacer(Modifier.weight(1f))
        HeaderIcon(
            iconRes = R.drawable.ic_refresh,
            contentDescription = stringResource(R.string.refresh),
            selected = false,
            busy = syncing,
            selectOnFocus = false,
            focusRequester = focusRequesters[3],
            wrapLeft = null,
            wrapRight = null,
            onClick = onRefresh,
        )
        Spacer(Modifier.width(8.dp))
        HeaderIcon(
            iconRes = R.drawable.ic_settings,
            contentDescription = stringResource(R.string.tab_settings),
            selected = selected == HomeTab.SETTINGS,
            busy = false,
            selectOnFocus = true,
            focusRequester = focusRequesters[4],
            wrapLeft = null,
            wrapRight = focusRequesters[0],
            onClick = { onSelect(HomeTab.SETTINGS) },
        )
    }
}

/** Moving the D-pad onto a nav item selects it immediately; OK is optional. */
@Composable
private fun NavItem(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    wrapLeft: FocusRequester?,
    wrapRight: FocusRequester?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.DirectionLeft && wrapLeft != null) {
                        wrapLeft.requestFocus()
                        true
                    } else if (event.key == Key.DirectionRight && wrapRight != null) {
                        wrapRight.requestFocus()
                        true
                    } else false
                } else false
            }
            .onFocusChanged { focus ->
                focused = focus.isFocused
                if (focus.isFocused) onClick()
            },
        colors = navColors(selected, focused),
        border = CardDefaults.border(
            border = androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                inset = 1.dp,
            ),
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun HeaderIcon(
    iconRes: Int,
    contentDescription: String,
    selected: Boolean,
    busy: Boolean,
    selectOnFocus: Boolean,
    focusRequester: FocusRequester,
    wrapLeft: FocusRequester?,
    wrapRight: FocusRequester?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.DirectionLeft && wrapLeft != null) {
                        wrapLeft.requestFocus()
                        true
                    } else if (event.key == Key.DirectionRight && wrapRight != null) {
                        wrapRight.requestFocus()
                        true
                    } else false
                } else false
            }
            .onFocusChanged { focus ->
                focused = focus.isFocused
                if (focus.isFocused && selectOnFocus) onClick()
            },
        colors = navColors(selected, focused),
        border = CardDefaults.border(
            border = androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                inset = 1.dp,
            ),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = if (focused) Color(0xFF17110D) else
                        if (selected) BobrFocus else BobrTextPrimary,
                )
            } else {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = contentDescription,
                    modifier = Modifier.size(20.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                        LocalContentColor.current
                    ),
                )
            }
        }
    }
}

@Composable
private fun navColors(selected: Boolean, focused: Boolean) = CardDefaults.colors(
    containerColor = if (selected || focused) BobrAccent else BobrSurfaceHigh,
    contentColor = when {
        selected || focused -> Color(0xFF17110D)
        else -> BobrTextPrimary
    },
    focusedContainerColor = BobrAccent,
    focusedContentColor = Color(0xFF17110D),
    pressedContainerColor = BobrFocus,
    pressedContentColor = Color(0xFF17110D),
)

fun onVideoClicked(
    container: pl.bobrnikuj.tv.AppContainer,
    video: VideoFile,
    kind: MediaKind,
    refKey: String,
    onPlay: () -> Unit,
) {
    val item = container.downloadManager.item(video.fileId)
    when {
        item == null -> {
            val free = StorageMath.freeBytes(container.downloadsDir)
            val deficit = StorageMath.deficitBytes(
                free = free,
                needed = video.sizeBytes,
                reserve = container.currentSettings.reserveBytes,
            )
            val request = DownloadRequest(
                fileId = video.fileId,
                name = video.name,
                sizeBytes = video.sizeBytes,
                chomikPath = video.chomikPath,
                kind = kind,
                refKey = refKey,
            )
            if (deficit > 0) {
                PendingStorageDialog.value.value =
                    StorageDialogRequest(request = request, deficitBytes = deficit)
            } else {
                container.downloadManager.enqueue(request)
            }
        }
        item.status == DownloadStatus.DONE -> onPlay()
        item.status == DownloadStatus.ERROR -> container.downloadManager.retry(video.fileId)
        else -> container.downloadManager.cancel(video.fileId)
    }
}

@Composable
private fun MoviesTab(
    loading: Boolean,
    error: String?,
    movies: List<Movie>,
    metas: Map<String, MovieMeta>,
    downloads: List<DownloadItem>,
    onRetry: () -> Unit,
    focusFirstTick: Int,
    focusMovieId: Long?,
    onEdgeLeft: () -> Unit,
    onEdgeRight: () -> Unit,
    onVideoClick: (VideoFile) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val focusRequesters = remember(movies) { movies.map { FocusRequester() } }
    val scope = rememberCoroutineScope()
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(movies) {
        if (!initialFocusDone && movies.isNotEmpty() &&
            focusMovieId == null && focusFirstTick == 0
        ) {
            initialFocusDone = true
            delay(80)
            runCatching { focusRequesters.first().requestFocus() }
        }
    }
    LaunchedEffect(focusFirstTick) {
        if (focusFirstTick > 0 && movies.isNotEmpty()) {
            gridState.scrollToItem(0)
            delay(40)
            runCatching { focusRequesters.first().requestFocus() }
        }
    }
    LaunchedEffect(movies, focusMovieId) {
        val selectedIndex = movies.indexOfFirst { it.file.fileId == focusMovieId }
        if (selectedIndex >= 0) {
            gridState.scrollToItem(selectedIndex)
            delay(40)
            runCatching { focusRequesters[selectedIndex].requestFocus() }
        }
    }
    LibraryContent(loading = loading, error = error, empty = movies.isEmpty(), onRetry = onRetry) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(movies, key = { _, movie -> movie.file.fileId }) { index, movie ->
                val meta = metas[TitleNormalizer.normalize(movie.file.name)]
                val download = downloads.firstOrNull { it.fileId == movie.file.fileId }
                MovieCard(
                    movie = movie,
                    meta = meta,
                    download = download,
                    modifier = Modifier
                        .focusRequester(focusRequesters[index])
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            if (event.key == Key.DirectionRight && index % 3 == 2) {
                                onEdgeRight()
                                true
                            } else if (event.key == Key.DirectionLeft && index % 3 == 0) {
                                onEdgeLeft()
                                true
                            } else false
                        },
                    onClick = { onVideoClick(movie.file) },
                )
            }
        }
    }
}

@Composable
private fun SeriesTab(
    loading: Boolean,
    error: String?,
    series: List<Series>,
    metas: Map<String, SeriesMeta>,
    onRetry: () -> Unit,
    focusFirstTick: Int,
    onEdgeLeft: () -> Unit,
    onEdgeRight: () -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val focusRequesters = remember(series) { series.map { FocusRequester() } }
    val scope = rememberCoroutineScope()
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(series) {
        if (!initialFocusDone && series.isNotEmpty() && focusFirstTick == 0) {
            initialFocusDone = true
            delay(80)
            runCatching { focusRequesters.first().requestFocus() }
        }
    }
    LaunchedEffect(focusFirstTick) {
        if (focusFirstTick > 0 && series.isNotEmpty()) {
            gridState.scrollToItem(0)
            delay(40)
            runCatching { focusRequesters.first().requestFocus() }
        }
    }
    LibraryContent(loading = loading, error = error, empty = series.isEmpty(), onRetry = onRetry) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(series, key = { _, show -> show.folderId }) { index, show ->
                SeriesCard(
                    show = show,
                    meta = metas[show.key],
                    modifier = Modifier
                        .focusRequester(focusRequesters[index])
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            if (event.key == Key.DirectionRight && index % 3 == 2) {
                                onEdgeRight()
                                true
                            } else if (event.key == Key.DirectionLeft && index % 3 == 0) {
                                onEdgeLeft()
                                true
                            } else false
                        },
                    onClick = { onOpenSeries(show.folderId) },
                )
            }
        }
    }
}

@Composable
private fun LibraryContent(
    loading: Boolean,
    error: String?,
    empty: Boolean,
    onRetry: () -> Unit,
    content: @Composable () -> Unit,
) {
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = BobrAccent)
        }
        error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(error, color = BobrError)
                androidx.tv.material3.Button(onClick = onRetry) {
                    Text(stringResource(R.string.library_retry))
                }
            }
        }
        empty -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.library_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> content()
    }
}

@Composable
private fun MovieCard(
    movie: Movie,
    meta: MovieMeta?,
    download: DownloadItem?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    LandscapeCard(
        title = meta?.title ?: TitleNormalizer.displayTitle(movie.file.name),
        subtitle = listOfNotNull(meta?.year, formatBytes(movie.file.sizeBytes)).joinToString(" · "),
        backdropPath = meta?.backdropPath,
        posterPath = meta?.posterPath,
        download = download,
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
private fun SeriesCard(
    show: Series,
    meta: SeriesMeta?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val count = show.seasons.size
    LandscapeCard(
        title = meta?.title ?: show.name,
        subtitle = if (count == 1) stringResource(R.string.season_count_one, 1)
        else stringResource(R.string.season_count_many, count),
        backdropPath = meta?.backdropPath,
        posterPath = meta?.posterPath,
        download = null,
        modifier = modifier,
        onClick = onClick,
    )
}

/** Netflix-style landscape tile: 16:9 artwork with title and status below. */
@Composable
private fun LandscapeCard(
    title: String,
    subtitle: String,
    backdropPath: String?,
    posterPath: String?,
    download: DownloadItem?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val app = BobrnikujAppHolder.app
    val imageUrl = backdropPath?.let { app?.container?.tmdb?.imageUrl(it, "w780") }
        ?: posterPath?.let { app?.container?.tmdb?.imageUrl(it, "w342") }
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        // Instant focus feedback instead of scaling the whole artwork: much
        // smoother on low-power TV boxes (Mi Box / TV Stick class).
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 0.98f),
        colors = CardDefaults.colors(
            containerColor = BobrSurface,
            focusedContainerColor = BobrSurfaceHigh,
        ),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                inset = 1.dp,
            ),
        ),
    ) {
        Column {
            Box {
                CachedImage(
                    url = imageUrl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                if (download != null) {
                    DownloadOverlay(download)
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.DownloadOverlay(download: DownloadItem) {
    val color = when (download.status) {
        DownloadStatus.DONE -> BobrAccent
        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> BobrFocus
        DownloadStatus.ERROR -> BobrError
    }
    val text = when (download.status) {
        DownloadStatus.DONE -> stringResource(R.string.download_done)
        DownloadStatus.ERROR -> stringResource(R.string.download_error)
        DownloadStatus.QUEUED -> stringResource(R.string.download_queued)
        DownloadStatus.DOWNLOADING -> {
            val percent = if (download.sizeBytes > 0) {
                (download.progressBytes * 100 / download.sizeBytes).toInt()
            } else 0
            stringResource(R.string.download_in_progress, percent)
        }
    }
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xCC14100C))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

object BobrnikujAppHolder {
    @Volatile
    var app: BobrnikujApp? = null
}

@Composable
fun StatusBadge(status: DownloadStatus?, progress: Int, sizeBytes: Long) {
    val color = when (status) {
        DownloadStatus.DONE -> BobrAccent
        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> BobrFocus
        DownloadStatus.ERROR -> BobrError
        null -> return
    }
    val text = when (status) {
        DownloadStatus.DONE -> stringResource(R.string.download_done)
        DownloadStatus.ERROR -> stringResource(R.string.download_error)
        DownloadStatus.QUEUED -> stringResource(R.string.download_queued)
        DownloadStatus.DOWNLOADING -> stringResource(R.string.download_in_progress, progress)
        null -> ""
    }
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
