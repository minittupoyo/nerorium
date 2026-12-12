package com.nerorium.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.nerorium.app.data.AlbumCache
import com.nerorium.app.data.Favorites
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nerorium.app.data.ListenBrainzConfig
import com.nerorium.app.data.ListenQueue
import com.nerorium.app.player.Scrobbler
import com.nerorium.app.data.Server
import com.nerorium.app.data.StreamQuality
import com.nerorium.app.data.LyricsRepository
import com.nerorium.app.data.SettingsStore
import com.nerorium.app.data.SubsonicClient
import com.nerorium.app.player.PlayerController

class NeroriumApp : Application() {
    lateinit var settings: SettingsStore
    lateinit var player: PlayerController
    lateinit var lyrics: LyricsRepository

    var client: SubsonicClient? = null

    var lyricsVisible by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun updateLyricsVisible(value: Boolean) {
        lyricsVisible = value
        scope.launch { settings.setLyricsVisible(value) }
    }
    var albumCache = AlbumCache()

    var favorites by mutableStateOf<Favorites?>(null)
        private set

    var wifiQuality by mutableStateOf(StreamQuality())
        private set
    var mobileQuality by mutableStateOf(StreamQuality())
        private set

    fun updateStreaming(wifi: StreamQuality, mobile: StreamQuality) {
        wifiQuality = wifi
        mobileQuality = mobile
        scope.launch { settings.setStreaming(wifi, mobile) }
    }

    private fun currentQuality(): StreamQuality {
        val cm = getSystemService(ConnectivityManager::class.java)
        val unmetered = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ?: true
        return if (unmetered) wifiQuality else mobileQuality
    }

    var listenBrainz by mutableStateOf(ListenBrainzConfig())
        private set

    fun updateListenBrainz(c: ListenBrainzConfig) {
        listenBrainz = c
        scope.launch { settings.setListenBrainz(c) }
    }

    var servers by mutableStateOf<List<Server>>(emptyList())
        private set
    var activeId by mutableStateOf<String?>(null)
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        player = PlayerController(this)
        lyrics = LyricsRepository(java.io.File(cacheDir, "lyrics"))
        scope.launch {
            lyricsVisible = settings.lyricsVisible()
            listenBrainz = settings.listenBrainz()
            Scrobbler(player, { listenBrainz }, ListenQueue(java.io.File(filesDir, "pending_listens.json")), scope).start()
        }
    }

    suspend fun loadServers() {
        settings.streaming().let { wifiQuality = it.first; mobileQuality = it.second }
        servers = settings.loadServers()
        val saved = settings.activeId()
        (servers.find { it.id == saved } ?: servers.firstOrNull())?.let(::connect)
    }

    fun connect(s: Server) {
        client = SubsonicClient(s.url, s.user, s.password).also { it.quality = ::currentQuality }
        albumCache = AlbumCache()
        favorites = Favorites(client!!, scope)
        activeId = s.id
        lyrics.serverId = s.id
        scope.launch { settings.setActiveId(s.id) }
    }

    fun addServer(s: Server) {
        servers = servers + s
        scope.launch { settings.saveServers(servers) }
        connect(s)
    }

    fun updateServer(s: Server) {
        servers = servers.map { if (it.id == s.id) s else it }
        scope.launch { settings.saveServers(servers) }
        if (activeId == s.id) connect(s)
    }

    fun removeServer(id: String) {
        servers = servers.filter { it.id != id }
        scope.launch { settings.saveServers(servers) }
        if (activeId != id) return
        val next = servers.firstOrNull()
        if (next != null) {
            connect(next)
        } else {
            client = null
            favorites = null
            activeId = null
            scope.launch { settings.setActiveId(null) }
        }
    }
}
