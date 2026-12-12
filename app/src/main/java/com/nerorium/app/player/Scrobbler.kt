package com.nerorium.app.player

import com.nerorium.app.data.ListenBrainzClient
import com.nerorium.app.data.ListenBrainzConfig
import com.nerorium.app.data.ListenQueue
import com.nerorium.app.data.PendingListen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class Scrobbler(
    private val player: PlayerController,
    private val config: () -> ListenBrainzConfig,
    private val queue: ListenQueue,
    private val scope: CoroutineScope,
) {
    private var key: String? = null
    private var startedAt = 0L
    private var played = 0L
    private var lastPos = 0L
    private var submitted = false
    private var nowSent = false

    fun start() {
        scope.launch {
            while (true) {
                delay(1000)
                tick()
            }
        }
        flushPending()
    }

    private fun client(cfg: ListenBrainzConfig) = ListenBrainzClient(cfg.url, cfg.token)

    private fun flushPending() {
        val cfg = config()
        if (!cfg.ready) return
        scope.launch { quietly { queue.flush(client(cfg)) } }
    }

    private fun tick() {
        val cfg = config()
        val s = player.state.value
        val item = s.item
        if (!cfg.ready || item == null) {
            key = null
            return
        }
        val pos = player.position()
        val k = "${s.index}:${item.mediaId}"
        // 同じ曲のリピートも新しい再生として扱う
        if (k != key || (submitted && pos + 5000 < lastPos)) {
            key = k
            startedAt = 0
            played = 0
            submitted = false
            nowSent = false
        }
        lastPos = pos
        if (!s.isPlaying || s.loading) return

        val m = item.mediaMetadata
        val listen = PendingListen(
            listenedAt = startedAt.takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000).also { startedAt = it },
            artist = m.artist?.toString().orEmpty(),
            track = m.title?.toString().orEmpty(),
            release = m.albumTitle?.toString(),
            durationMs = m.durationMs ?: 0L,
        )
        if (listen.artist.isBlank() || listen.track.isBlank()) return

        if (!nowSent) {
            nowSent = true
            scope.launch { quietly { client(cfg).playingNow(listen) } }
        }
        played += 1000
        val threshold = if (listen.durationMs > 0) minOf(listen.durationMs / 2, 240_000L) else 240_000L
        if (!submitted && listen.durationMs >= 30_000 && played >= threshold) {
            submitted = true
            scope.launch {
                queue.add(listen)
                quietly { queue.flush(client(cfg)) }
            }
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}
