package pl.bobrnikuj.tv.ui

import android.content.Context
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.data.AppSettings
import pl.bobrnikuj.tv.data.AudioLanguage
import pl.bobrnikuj.tv.playback.PlayerController
import pl.bobrnikuj.tv.playback.PlayerTrack
import pl.bobrnikuj.tv.ui.components.formatPosition
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrDarkText
import pl.bobrnikuj.tv.ui.theme.BobrFocus

@Composable
fun PlayerScreen(
    fileId: Long,
    title: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val controller = remember { PlayerController(context, container.db) }
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val player = controller.player

    var ready by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var audioDialog by remember { mutableStateOf(false) }
    var subtitleDialog by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }

    BackHandler(enabled = true) { onClose() }

    LaunchedEffect(Unit) {
        context.getSharedPreferences("bobrnikuj_playback", Context.MODE_PRIVATE)
            .edit()
            .putLong("playing_file_id", fileId)
            .apply()
        val path = container.downloadManager.localPath(fileId)
        if (path == null || !path.exists()) {
            loadFailed = true
        } else {
            // prepare() already seeks to the stored position: no resume prompt.
            controller.prepare(path.absolutePath, fileId.toString())
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) ready = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            context.getSharedPreferences("bobrnikuj_playback", Context.MODE_PRIVATE)
                .edit()
                .remove("playing_file_id")
                .apply()
            // Use the app scope: this composition's scope dies with the screen.
            container.appScope.launch {
                controller.saveState()
                controller.release()
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            positionMs = player.currentPosition
            durationMs = player.duration.coerceAtLeast(0L)
        }
    }

    LaunchedEffect(ready) {
        while (ready) {
            delay(5000)
            controller.saveState()
        }
    }

    LaunchedEffect(ready) {
        if (!ready || started || loadFailed) return@LaunchedEffect
        started = true
        // Restore per-title tracks, then start playback from the saved position.
        val (savedAudio, savedSubtitles) = controller.savedTrackIds()
        savedAudio?.let { controller.selectTrack(C.TRACK_TYPE_AUDIO, it) }
        savedSubtitles?.let { controller.selectTrack(C.TRACK_TYPE_TEXT, it) }
        if (savedAudio == null && settings.audioLanguage != AudioLanguage.ORIGINAL) {
            controller.applyDefaultAudioLanguage(settings.audioLanguage.code)
        }
        player.play()
    }

    if (loadFailed) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.download_error_generic),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = true
                    this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    // Transparent subtitles with a crisp black outline.
                    subtitleView?.setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null,
                        )
                    )
                    subtitleView?.setApplyEmbeddedStyles(false)
                    setControllerVisibilityListener(
                        object : PlayerView.ControllerVisibilityListener {
                            override fun onVisibilityChanged(visibility: Int) {
                                controlsVisible = visibility == View.VISIBLE
                            }
                        }
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Follows the PlayerView controller: hidden while the video plays
        // without interaction, visible again when OK/up shows the controls.
        if (controlsVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${formatPosition(positionMs)} / ${formatPosition(durationMs)}",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(end = 24.dp),
                )
                Button(
                    onClick = { audioDialog = true },
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(stringResource(R.string.player_audio_track))
                }
                Button(onClick = { subtitleDialog = true }) {
                    Text(stringResource(R.string.player_subtitles))
                }
            }
        }

        if (audioDialog) {
            TrackOverlay(
                title = stringResource(R.string.player_audio_track),
                tracks = controller.audioTracks(),
                onSelect = { id ->
                    controller.selectTrack(C.TRACK_TYPE_AUDIO, id)
                    audioDialog = false
                },
                onClose = { audioDialog = false },
            )
        }
        if (subtitleDialog) {
            val subtitleTracks = controller.subtitleTracks()
            TrackOverlay(
                title = stringResource(R.string.player_subtitles),
                tracks = subtitleTracks,
                extraOffOption = true,
                offSelected = subtitleTracks.none { it.isSelected },
                onSelect = { id ->
                    controller.selectTrack(C.TRACK_TYPE_TEXT, id)
                    subtitleDialog = false
                },
                onClose = { subtitleDialog = false },
            )
        }
    }
}

@Composable
private fun TrackOverlay(
    title: String,
    tracks: List<PlayerTrack>,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
    extraOffOption: Boolean = false,
    offSelected: Boolean = false,
) {
    BackHandler(enabled = true) { onClose() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE617110D)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(48.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (extraOffOption) {
                    item(key = "off") {
                        TrackOption(
                            label = stringResource(R.string.player_off),
                            selected = offSelected,
                            onClick = { onSelect(null) },
                        )
                    }
                }
                items(count = tracks.size, key = { tracks[it].id }) { index ->
                    val track = tracks[index]
                    TrackOption(
                        label = track.label,
                        selected = track.isSelected,
                        onClick = { onSelect(track.id) },
                    )
                }
            }
        }
    }
}

/** Selected/focused rows use the same high-contrast accent as Settings. */
@Composable
private fun TrackOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val highlight = selected || focused
    val textColor = if (highlight) BobrDarkText else MaterialTheme.colorScheme.onSurface
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .onFocusChanged { focused = it.isFocused },
        colors = CardDefaults.colors(
            containerColor = if (selected) BobrAccent else MaterialTheme.colorScheme.surface,
            contentColor = textColor,
            focusedContainerColor = BobrAccent,
            focusedContentColor = BobrDarkText,
        ),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                inset = 1.dp,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Text(
                    text = "✓",
                    color = textColor,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
