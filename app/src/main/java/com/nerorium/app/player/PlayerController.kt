package com.nerorium.app.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nerorium.app.data.Song
import com.nerorium.app.data.SubsonicClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayerState(
    val item: MediaItem? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<MediaItem> = emptyList(),
    val index: Int = 0,
    val loading: Boolean = false,
    val audioInfo: String? = null,
)

class PlayerController(context: Context) {
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val pending = mutableListOf<(MediaController) -> Unit>()

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) =
                    sync(player, events.contains(Player.EVENT_TIMELINE_CHANGED))
            })
            sync(c)
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun sync(p: Player, queueChanged: Boolean = true) {
        val queue = if (queueChanged) List(p.mediaItemCount) { p.getMediaItemAt(it) } else _state.value.queue
        _state.value = PlayerState(
            p.currentMediaItem, p.isPlaying, p.shuffleModeEnabled, p.repeatMode, queue, p.currentMediaItemIndex,
            p.playWhenReady && p.playbackState == Player.STATE_BUFFERING,
            audioInfo(p),
        )
    }

    private fun audioInfo(p: Player): String? {
        val f = p.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
            ?: return null
        val codec = when (f.sampleMimeType) {
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_VORBIS -> "Vorbis"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_ALAC -> "ALAC"
            MimeTypes.AUDIO_WAV, MimeTypes.AUDIO_RAW -> "WAV"
            else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
        }
        val rate = f.sampleRate.takeIf { it > 0 }?.let { "${"%.1f".format(it / 1000.0).removeSuffix(".0")} kHz" }
        val bitrate = (if (f.averageBitrate > 0) f.averageBitrate else f.peakBitrate)
            .takeIf { it > 0 }?.let { "${it / 1000} kbps" }
        return listOfNotNull(codec, rate, bitrate).joinToString(" · ").ifEmpty { null }
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let(block) ?: pending.add(block)
    }

    private fun mediaItems(client: SubsonicClient, songs: List<Song>) =
        songs.map { s ->
            MediaItem.Builder()
                .setMediaId(s.id)
                .setUri(client.streamUrl(s.id))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(s.title)
                        .setArtist(s.artist)
                        .setAlbumTitle(s.album)
                        .setDurationMs(s.duration * 1000L)
                        .setArtworkUri(client.coverUrl(s.coverArt, 512)?.toUri())
                        .build(),
                )
                .build()
        }

    fun play(client: SubsonicClient, songs: List<Song>, index: Int = 0, shuffle: Boolean = false) {
        val items = mediaItems(client, songs)
        withController {
            it.shuffleModeEnabled = shuffle
            it.setMediaItems(items, if (shuffle) 0 else index, 0)
            it.prepare()
            it.play()
        }
    }

    fun playNext(client: SubsonicClient, songs: List<Song>) {
        val items = mediaItems(client, songs)
        withController {
            if (it.mediaItemCount == 0) {
                it.setMediaItems(items)
                it.prepare()
                it.play()
            } else {
                it.addMediaItems(it.currentMediaItemIndex + 1, items)
            }
        }
    }

    fun enqueue(client: SubsonicClient, songs: List<Song>) {
        val items = mediaItems(client, songs)
        withController {
            val empty = it.mediaItemCount == 0
            it.addMediaItems(items)
            if (empty) {
                it.prepare()
                it.play()
            }
        }
    }

    fun skipTo(index: Int) = withController {
        it.seekTo(index, 0)
        it.play()
    }

    fun move(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }

    fun remove(index: Int) = withController { it.removeMediaItem(index) }

    fun toggle() = withController { if (it.isPlaying) it.pause() else it.play() }
    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { it.seekToPrevious() }
    fun previousTrack() = withController { it.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun position(): Long = controller?.currentPosition ?: 0
    fun duration(): Long = controller?.duration?.takeIf { it > 0 } ?: 0

    fun stop() {
        controller?.run {
            stop()
            clearMediaItems()
        }
    }
}
