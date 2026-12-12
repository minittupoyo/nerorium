package com.nerorium.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class Favorites(private val client: SubsonicClient, private val scope: CoroutineScope) {
    var songIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var albumIds by mutableStateOf<Set<String>>(emptySet())
        private set

    init {
        scope.launch {
            try {
                val r = client.starred()
                songIds = r.song.map { it.id }.toSet()
                albumIds = r.album.map { it.id }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun toggleSong(id: String) = toggle(id, album = false)

    fun toggleAlbum(id: String) = toggle(id, album = true)

    private fun toggle(id: String, album: Boolean) {
        val on = id !in (if (album) albumIds else songIds)
        set(id, album, on)
        scope.launch {
            try {
                client.setStar(id, on, album)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                set(id, album, !on)
            }
        }
    }

    private fun set(id: String, album: Boolean, on: Boolean) {
        if (album) albumIds = if (on) albumIds + id else albumIds - id
        else songIds = if (on) songIds + id else songIds - id
    }
}
