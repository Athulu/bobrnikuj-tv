package pl.bobrnikuj.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** PlayerView that reports D-pad interaction so the custom bar can follow it. */
private class BobrPlayerView(
    context: Context,
    private val onKeyDown: (KeyEvent) -> Boolean,
    private val onBackKey: () -> Unit,
) : PlayerView(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    onBackKey()
                    return true
                }
                if (onKeyDown(event)) return true
            }
            KeyEvent.ACTION_UP -> {
                // Media3 force-shows the controller on ANY D-pad key event
                // while it is not fully visible. The UP half of an OK press
                // arrived right after we hid the controller and re-showed it
                // for a moment (double fade-out). Own the UP half as well.
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    event.keyCode == KeyEvent.KEYCODE_ENTER ||
                    event.keyCode == KeyEvent.KEYCODE_BUTTON_A
                ) {
                    return true
                }
            }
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
    val activity = remember(context) { context.findActivity() }

    var ready by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var settingsDialog by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var forceHidden by remember { mutableStateOf(false) }
    val playerViewFocusRequester = remember { FocusRequester() }

    // TV devices enter their Ambient screensaver when the screen timeout
    // expires and video rendering does not count as user activity. Hold
    // FLAG_KEEP_SCREEN_ON on the window only while playback is actually
    // running, and release it on pause/end/close.
    fun updateKeepScreenOn() {
        val window = activity?.window ?: return
        if (player.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun showControlsNow() {
        forceHidden = false
        controlsVisible = true
        interactionTick++
        // With controllerAutoShow=false Media3 never treats the controller as
        // "show indefinitely", so manage the timeout ourselves: paused shows
        // stay until the user acts, playing shows hide after 5 s.
        playerViewRef?.controllerShowTimeoutMs = if (player.isPlaying) 5_000 else 0
        playerViewRef?.showController()
    }

    fun hideControlsNow() {
        forceHidden = true
        controlsVisible = false
        playerViewRef?.hideController()
        playerViewRef?.post {
            if (forceHidden) {
                playerViewRef?.hideController()
                controlsVisible = false
            }
        }
        // Safety net against any transient re-show in the first frames after
        // the hide animation (no-op when the user already re-opened controls).
        playerViewRef?.postDelayed({
            if (forceHidden) {
                playerViewRef?.hideController()
                controlsVisible = false
            }
        }, 150)
        playerViewFocusRequester.requestFocus()
    }

    fun hideSettingsByContentDescription(parent: View) {
        if (parent is ImageView) {
            val description = parent.contentDescription?.toString().orEmpty()
            if (description.equals("Settings", ignoreCase = true) ||
                description.equals("Ustawienia", ignoreCase = true)
            ) {
                parent.visibility = View.GONE
                Log.d("BobrnikujKeys", "native settings gear hidden (by description)")
            }
        }
        if (parent is ViewGroup) {
            for (i in 0 until parent.childCount) {
                hideSettingsByContentDescription(parent.getChildAt(i))
            }
        }
    }

    fun hideNativeSettingsButton() {
        val view = playerViewRef ?: return
        val id = view.resources.getIdentifier("exo_settings", "id", "androidx.media3.ui")
        if (id != 0) {
            val button = view.findViewById<View>(id)
            if (button != null && button.visibility != View.GONE) {
                button.visibility = View.GONE
                Log.d("BobrnikujKeys", "native settings gear hidden")
            }
        }
        hideSettingsByContentDescription(view)
    }

    fun handleBack() {
        when {
            closing -> Log.d("BobrnikujKeys", "handleBack ignored: closing")
            settingsDialog -> {
                Log.d("BobrnikujKeys", "handleBack: close settings dialog")
                settingsDialog = false
            }
            controlsVisible -> {
                Log.d("BobrnikujKeys", "handleBack: hide controls")
                hideControlsNow()
            }
            else -> {
                Log.d("BobrnikujKeys", "handleBack: close player")
                closing = true
                onClose()
            }
        }
    }

    // Activity-level fallback for remotes/boxes where focus is lost after the
    // controller hides. It only acts while the player is actually visible.
    fun handleActivityKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> {
            handleBack()
            true
        }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
            val wasHidden = !controlsVisible
            if (wasHidden) {
                if (player.isPlaying) player.pause()
                Log.d("BobrnikujKeys", "ok hidden -> pause + show controls")
                showControlsNow()
            } else {
                // Stop keeps the player visible; play hides it immediately.
                if (player.isPlaying) {
                    player.pause()
                    Log.d("BobrnikujKeys", "ok visible -> pause (controls stay)")
                    showControlsNow()
                } else {
                    player.play()
                    Log.d("BobrnikujKeys", "ok visible -> play (controls hide)")
                    hideControlsNow()
                }
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
            val wasHidden = !controlsVisible
            if (wasHidden) {
                showControlsNow()
            } else {
                playerViewFocusRequester.requestFocus()
            }
            wasHidden
        }
        else -> false
    }
    val currentActivityKeyHandler by rememberUpdatedState { code: Int ->
        handleActivityKey(code)
    }

    DisposableEffect(Unit) {
        PlayerKeyDispatch.onKeyDown = { currentActivityKeyHandler(it) }
        PlayerKeyDispatch.setBackHandler { handleBack() }
        onDispose {
            PlayerKeyDispatch.onKeyDown = null
            PlayerKeyDispatch.setBackHandler(null)
        }
    }

    // Media3 re-shows the settings gear on various events; keep it hidden.
    // The same loop also stomps any stray re-show of the controller while
    // we forced it hidden (belt and braces on top of controllerAutoShow=false).
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            hideNativeSettingsButton()
            if (forceHidden) {
                playerViewRef?.hideController()
                controlsVisible = false
            }
        }
    }

    // The player is rendered outside NavHost, so this is the only Back
    // handler while it is visible.
    BackHandler(enabled = true) {
        handleBack()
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
            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) {
                updateKeepScreenOn()
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    // controllerAutoShow is off, so Media3 no longer reveals the
                    // controller on its own. Show it explicitly only on the very
                    // first READY so the session starts with controls visible.
                    val firstReady = !ready
                    ready = true
                    if (firstReady && !forceHidden) {
                        playerViewRef?.showController()
                        controlsVisible = true
                    }
                }
                hideNativeSettingsButton()
                updateKeepScreenOn()
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                hideNativeSettingsButton()
            }

            override fun onEvents(player: Player, events: Player.Events) {
                hideNativeSettingsButton()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
        // While paused the controls stay visible until the user acts.
        if (!player.isPlaying) return@LaunchedEffect
        val timeoutMs = (playerViewRef?.controllerShowTimeoutMs ?: 5_000).coerceAtLeast(1_000)
        delay(timeoutMs.toLong())
        if (player.isPlaying) {
            hideControlsNow()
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
                BobrPlayerView(
                    ctx,
                    onKeyDown = { event ->
                        if (!controlsVisible) {
                            when (event.keyCode) {
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                                KeyEvent.KEYCODE_BUTTON_A -> {
                                    // Hidden: OK opens the player UI and pauses.
                                    if (player.isPlaying) player.pause()
                                    Log.d("BobrnikujKeys", "ok hidden -> pause + show controls")
                                    showControlsNow()
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    // One arrow press reveals both bars.
                                    showControlsNow()
                                    true
                                }
                                else -> {
                                    interactionTick++
                                    false
                                }
                            }
                        } else {
                            when (event.keyCode) {
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                                KeyEvent.KEYCODE_BUTTON_A -> {
                                    // Visible: stop keeps it visible, play hides it.
                                    if (player.isPlaying) {
                                        player.pause()
                                        Log.d("BobrnikujKeys", "ok visible -> pause (controls stay)")
                                        showControlsNow()
                                    } else {
                                        player.play()
                                        Log.d("BobrnikujKeys", "ok visible -> play (controls hide)")
                                        hideControlsNow()
                                    }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    interactionTick++
                                    false
                                }
                                else -> {
                                    interactionTick++
                                    false
                                }
                            }
                        }
                    },
                    onBackKey = { handleBack() },
                ).apply {
                    playerViewRef = this
                    useController = true
                    // Never let Media3 reveal controls on playback events
                    // (start/pause/buffer transitions). We show/hide them
                    // explicitly, so OK->play hides them for good.
                    controllerAutoShow = false
                    this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    // Native gear is redundant: tracks are selected in our
                    // single custom settings button.
                    hideNativeSettingsButton()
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
                                if (forceHidden) {
                                    playerViewRef?.post {
                                        if (forceHidden) {
                                            playerViewRef?.hideController()
                                            controlsVisible = false
                                        }
                                    }
                                } else {
                                    controlsVisible = visibility == View.VISIBLE
                                }
                            }
                        }
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(playerViewFocusRequester),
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
                Button(
                    onClick = { settingsDialog = true },
                    colors = topBarButtonColors(),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = stringResource(R.string.player_settings),
                        modifier = Modifier.size(20.dp),
                        colorFilter = ColorFilter.tint(BobrDarkText),
                    )
                }
            }
        }

        if (settingsDialog) {
            PlayerSettingsDialog(
                audioTracks = controller.audioTracks(),
                subtitleTracks = controller.subtitleTracks(),
                onAudioSelected = { id -> controller.selectTrack(C.TRACK_TYPE_AUDIO, id) },
                onSubtitleSelected = { id -> controller.selectTrack(C.TRACK_TYPE_TEXT, id) },
                onClose = { settingsDialog = false },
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

/**
 * Compact settings panel with audio and subtitle choices in one place.
 * It uses a Dialog window, so D-pad focus cannot escape to the player.
 */
@Composable
private fun PlayerSettingsDialog(
    audioTracks: List<PlayerTrack>,
    subtitleTracks: List<PlayerTrack>,
    onAudioSelected: (String) -> Unit,
    onSubtitleSelected: (String?) -> Unit,
    onClose: () -> Unit,
) {
    var selectedAudioId by remember(audioTracks) {
        mutableStateOf(audioTracks.firstOrNull { it.isSelected }?.id)
    }
    var selectedSubtitleId by remember(subtitleTracks) {
        mutableStateOf(subtitleTracks.firstOrNull { it.isSelected }?.id)
    }
    val initialFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val audioFocusId = audioTracks.firstOrNull { it.id == selectedAudioId }?.id
        ?: audioTracks.firstOrNull()?.id
    val subtitleFocusId = subtitleTracks.firstOrNull { it.id == selectedSubtitleId }?.id
    val focusLazyIndex = when {
        audioFocusId != null -> {
            val local = audioTracks.indexOfFirst { it.id == audioFocusId }
            1 + local.coerceAtLeast(0)
        }
        subtitleFocusId != null -> {
            val local = subtitleTracks.indexOfFirst { it.id == subtitleFocusId }
            if (audioTracks.isNotEmpty()) {
                1 + audioTracks.size + 2 + local.coerceAtLeast(0)
            } else {
                2 + local.coerceAtLeast(0)
            }
        }
        else -> if (audioTracks.isNotEmpty()) 1 + audioTracks.size + 1 else 1
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LaunchedEffect(Unit) {
            runCatching { listState.scrollToItem(focusLazyIndex) }
            delay(80)
            runCatching { initialFocus.requestFocus() }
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
                    .heightIn(max = 500.dp),
                shape = RoundedCornerShape(16.dp),
                colors = SurfaceDefaults.colors(containerColor = BobrSurface),
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(R.string.player_settings),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (audioTracks.isNotEmpty()) {
                            item(key = "audio_header") {
                                SectionHeader(stringResource(R.string.player_audio_track))
                            }
                            items(audioTracks, key = { "audio_${it.id}" }) { track ->
                                TrackOption(
                                    label = track.label,
                                    selected = track.id == selectedAudioId,
                                    focusRequester = if (track.id == audioFocusId) {
                                        initialFocus
                                    } else null,
                                    onClick = {
                                        selectedAudioId = track.id
                                        onAudioSelected(track.id)
                                    },
                                )
                            }
                        }
                        item(key = "subtitle_header") {
                            SectionHeader(stringResource(R.string.player_subtitles))
                        }
                        item(key = "subtitle_off") {
                            TrackOption(
                                label = stringResource(R.string.player_off),
                                selected = selectedSubtitleId == null,
                                focusRequester = if (audioFocusId == null &&
                                    subtitleFocusId == null
                                ) initialFocus else null,
                                onClick = {
                                    selectedSubtitleId = null
                                    onSubtitleSelected(null)
                                },
                            )
                        }
                        items(subtitleTracks, key = { "subtitle_${it.id}" }) { track ->
                            TrackOption(
                                label = track.label,
                                selected = track.id == selectedSubtitleId,
                                focusRequester = if (audioFocusId == null &&
                                    track.id == subtitleFocusId
                                ) initialFocus else null,
                                onClick = {
                                    selectedSubtitleId = track.id
                                    onSubtitleSelected(track.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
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
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 0.98f),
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
                .padding(horizontal = 20.dp, vertical = 12.dp),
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
