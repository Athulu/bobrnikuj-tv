package pl.bobrnikuj.tv.playback

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.bobrnikuj.tv.data.db.AppDatabase
import pl.bobrnikuj.tv.data.db.PlaybackStateEntity
import java.io.File

data class PlayerTrack(
    val id: String,
    val label: String,
    val isSelected: Boolean,
    val trackType: Int,
)

/**
 * Thin wrapper over Media3 ExoPlayer with playback-position persistence and
 * audio/subtitle track helpers.
 */
class PlayerController(
    context: Context,
    private val db: AppDatabase,
) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setWakeMode(C.WAKE_MODE_LOCAL)
    }

    @Volatile
    private var mediaKey: String? = null

    suspend fun prepare(localPath: String, key: String) {
        mediaKey = key
        val state = withContext(Dispatchers.IO) { db.playbackStateDao().get(key) }
        val position = state?.takeIf {
            it.durationMs > 0 && it.positionMs > 0 && it.positionMs < it.durationMs - 3000
        }?.positionMs ?: 0L
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(localPath))))
        player.prepare()
        if (position > 0) player.seekTo(position)
    }

    /** Stored per-title track preferences (audio, subtitle). */
    suspend fun savedTrackIds(): Pair<String?, String?> {
        val key = mediaKey ?: return null to null
        val state = withContext(Dispatchers.IO) { db.playbackStateDao().get(key) }
        return state?.audioTrackId to state?.subtitleTrackId
    }

    fun resumePosition(): Long = runCatching {
        player.currentPosition.coerceAtLeast(0L)
    }.getOrDefault(0L)

    suspend fun saveState() {
        val key = mediaKey ?: return
        // Media3 requires all player access on the main thread.
        val state = withContext(Dispatchers.Main.immediate) {
            PlaybackStateEntity(
                mediaKey = key,
                positionMs = resumePosition(),
                durationMs = runCatching { player.duration }.getOrDefault(0L),
                audioTrackId = selectedTrackId(C.TRACK_TYPE_AUDIO),
                subtitleTrackId = selectedTrackId(C.TRACK_TYPE_TEXT),
            )
        }
        withContext(Dispatchers.IO) { db.playbackStateDao().upsert(state) }
    }

    private fun selectedTrackId(type: Int): String? {
        val group = player.currentTracks.groups
            .firstOrNull { it.type == type && it.isSelected }
            ?: return null
        val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
            ?: 0
        return trackIdOf(group, index)
    }

    fun audioTracks(): List<PlayerTrack> =
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { group ->
                (0 until group.length).map { index ->
                    val format = group.getTrackFormat(index)
                    PlayerTrack(
                        id = trackIdOf(group, index),
                        label = trackLabel(format.language, format.label, index, group.length),
                        isSelected = group.isTrackSelected(index),
                        trackType = C.TRACK_TYPE_AUDIO,
                    )
                }
            }

    fun subtitleTracks(): List<PlayerTrack> =
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT }
            .flatMap { group ->
                (0 until group.length).map { index ->
                    val format = group.getTrackFormat(index)
                    PlayerTrack(
                        id = trackIdOf(group, index),
                        label = trackLabel(format.language, format.label, index, group.length),
                        isSelected = group.isTrackSelected(index),
                        trackType = C.TRACK_TYPE_TEXT,
                    )
                }
            }

    fun selectTrack(type: Int, id: String?) {
        val builder = player.trackSelectionParameters.buildUpon()
        val override = if (id == null) null else overrideFor(type, id)
        // Exactly one track per type may stay overridden. Keeping the previous
        // override caused English subtitles to remain active after picking
        // Polish (and two subtitle tracks could render on top of each other).
        builder.clearOverridesOfType(type)
        if (id == null) {
            builder.setTrackTypeDisabled(type, true)
        } else {
            builder.setTrackTypeDisabled(type, false)
            if (override != null) builder.addOverride(override)
        }
        player.trackSelectionParameters = builder.build()
    }

    /** Applies the preferred audio language once, when tracks become known. */
    fun applyDefaultAudioLanguage(code: String) {
        val wanted = setOf(code.lowercase(), code.take(2).lowercase())
        val group = player.currentTracks.groups.firstOrNull { group ->
            group.type == C.TRACK_TYPE_AUDIO &&
                (0 until group.length).any { index ->
                    group.getTrackFormat(index).language?.lowercase() in wanted
                }
        } ?: return
        val index = (0 until group.length).firstOrNull { i ->
            group.getTrackFormat(i).language?.lowercase() in wanted
        } ?: 0
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    private fun overrideFor(type: Int, id: String): TrackSelectionOverride? {
        val group = player.currentTracks.groups.firstOrNull { group ->
            group.type == type && (0 until group.length).any { index ->
                trackIdOf(group, index) == id
            }
        } ?: return null
        val index = (0 until group.length).firstOrNull { i -> trackIdOf(group, i) == id }
            ?: 0
        return TrackSelectionOverride(group.mediaTrackGroup, index)
    }

    private fun trackIdOf(group: Tracks.Group, index: Int): String {
        val format = group.getTrackFormat(index)
        return format.id ?: "${group.mediaTrackGroup.id}:$index"
    }

    private fun trackLabel(language: String?, label: String?, index: Int, count: Int): String {
        val lang = language?.takeIf { it.isNotBlank() && it != "und" }
        val base = label?.takeIf { it.isNotBlank() }
            ?: lang?.let { langName(it) }
            ?: "Track ${index + 1}"
        return if (lang != null && base == langName(lang)) base else
            if (lang != null && label?.isNotBlank() == true) "$label ($lang)" else base
    }

    private fun langName(code: String): String = when (code.lowercase()) {
        "pl", "pol" -> "Polish"
        "en", "eng" -> "English"
        else -> code
    }

    fun release() {
        val mainHandler = Handler(Looper.getMainLooper())
        if (Looper.myLooper() == Looper.getMainLooper()) {
            player.release()
        } else {
            mainHandler.post { player.release() }
        }
    }
}
