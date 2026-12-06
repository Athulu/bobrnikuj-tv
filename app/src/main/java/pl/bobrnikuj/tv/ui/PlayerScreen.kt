package pl.bobrnikuj.tv.ui

import android.content.Context
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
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
import pl.bobrnikuj.tv.ui.theme.BobrSurface

/** PlayerView that reports D-pad interaction so the custom bar can follow it. */
private class BobrPlayerView(
    context: Context,
    private val onKeyDown: (KeyEvent) -> Boolean,
) : PlayerView(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_BACK) {
            if (onKeyDown(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }
}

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
    var interactionTick by remember { mutableStateOf(0) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var audioDialog by remember { mutableStateOf(false) }
    var subtitleDialog by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Back: close a dialog first, then hide controls, and only exit when the
    // player UI is already hidden.
    BackHandler(enabled = true) {
        when {
            audioDialog -> audioDialog = false
            subtitleDialog -> subtitleDialog = false
            controlsVisible -> {
                playerViewRef?.hideController()
                controlsVisible = false
            }
            else -> onClose()
        }
    }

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
        val (savedAudio, savedSubtitles) = controller.savedTrackIds()
        savedAudio?.let { controller.selectTrack(C.TRACK_TYPE_AUDIO, it) }
        savedSubtitles?.let { controller.selectTrack(C.TRACK_TYPE_TEXT, it) }
        if (savedAudio == null && settings.audioLanguage != AudioLanguage.ORIGINAL) {
            controller.applyDefaultAudioLanguage(settings.audioLanguage.code)
        }
        player.play()
    }

    // Hide the top bar at the same time as the native bottom controls.
    LaunchedEffect(controlsVisible, interactionTick, ready) {
        if (!controlsVisible || !ready) return@LaunchedEffect
        val timeoutMs = (playerViewRef?.controllerShowTimeoutMs ?: 5_000).coerceAtLeast(1_000)
        delay(timeoutMs.toLong())
        if (player.isPlaying) {
            playerViewRef?.hideController()
            controlsVisible = false
        }
    }

    if (loadFailed) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.download_error_generic),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                BobrPlayerView(ctx) { event ->
                    if (!controlsVisible) {
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                // First OK pauses, the next one resumes, without
                                // forcing the player controls to appear.
                                if (player.isPlaying) player.pause() else player.play()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                // One arrow press is enough to reveal both bars.
                                controlsVisible = true
                                interactionTick++
                                playerViewRef?.showController()
                                true
                            }
                            else -> false
                        }
                    } else {
                        interactionTick++
                        false
                    }
                }.apply {
                    playerViewRef = this
                    useController = true
                    this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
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

        if (controlsVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x66000000))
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
                    colors = topBarButtonColors(),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(stringResource(R.string.player_audio_track))
                }
                Button(
                    onClick = { subtitleDialog = true },
                    colors = topBarButtonColors(),
                ) {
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
private fun topBarButtonColors() = ButtonDefaults.colors(
    containerColor = Color(0xF2FFFFFF),
    contentColor = BobrDarkText,
    focusedContainerColor = BobrAccent,
    focusedContentColor = BobrDarkText,
    pressedContainerColor = BobrFocus,
    pressedContentColor = BobrDarkText,
)

private data class TrackEntry(
    val key: String,
    val label: String,
    val selected: Boolean,
    val onSelect: () -> Unit,
)

/**
 * Compact, focus-trapping track chooser. A Dialog uses its own window, so the
 * D-pad can never escape to the player buttons behind it.
 */
@Composable
private fun TrackOverlay(
    title: String,
    tracks: List<PlayerTrack>,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
    extraOffOption: Boolean = false,
    offSelected: Boolean = false,
) {
    val offLabel = stringResource(R.string.player_off)
    val entries = buildList {
        if (extraOffOption) {
            add(
                TrackEntry(
                    key = "off",
                    label = offLabel,
                    selected = offSelected,
                    onSelect = { onSelect(null) },
                )
            )
        }
        tracks.forEach { track ->
            add(
                TrackEntry(
                    key = track.id,
                    label = track.label,
                    selected = track.isSelected,
                    onSelect = { onSelect(track.id) },
                )
            )
        }
    }
    val initialFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val focusIndex = entries.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LaunchedEffect(Unit) {
            if (entries.isNotEmpty()) {
                runCatching { listState.scrollToItem(focusIndex) }
                delay(80)
                runCatching { initialFocus.requestFocus() }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000)),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .width(520.dp)
                    .heightIn(max = 560.dp),
                shape = RoundedCornerShape(16.dp),
                colors = SurfaceDefaults.colors(containerColor = BobrSurface),
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(entries.size, key = { entries[it].key }) { index ->
                            val entry = entries[index]
                            TrackOption(
                                label = entry.label,
                                selected = entry.selected,
                                focusRequester = if (index == focusIndex) initialFocus else null,
                                onClick = entry.onSelect,
                            )
                        }
                    }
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
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val highlight = selected || focused
    val textColor = if (highlight) BobrDarkText else MaterialTheme.colorScheme.onSurface
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
            )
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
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
