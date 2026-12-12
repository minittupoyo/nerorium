package com.nerorium.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.navigation.NavBackStackEntry
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nerorium.app.NeroriumApp
import com.nerorium.app.R
import com.nerorium.app.data.Server
import kotlinx.coroutines.launch

@Composable
fun NeroriumRoot(app: NeroriumApp) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> if (dark) darkColorScheme() else lightColorScheme()
        dark -> dynamicDarkColorScheme(ctx)
        else -> dynamicLightColorScheme(ctx)
    }

    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            AppNav(app)
        }
    }
}

@Composable
private fun AppNav(app: NeroriumApp) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf("login") }

    LaunchedEffect(Unit) {
        app.loadServers()
        if (app.client != null) start = "home"
        ready = true
    }
    if (!ready) return

    val client = { app.client!! }
    val player = app.player

    fun AnimatedContentTransitionScope<NavBackStackEntry>.toPlayer() = targetState.destination.route == "player"
    fun AnimatedContentTransitionScope<NavBackStackEntry>.fromPlayer() = initialState.destination.route == "player"

    CompositionLocalProvider(LocalFavorites provides app.favorites) {
    NavHost(
        nav,
        startDestination = start,
        enterTransition = {
            if (toPlayer()) slideInVertically(tween(300)) { it } else slideInHorizontally(tween(300)) { it }
        },
        exitTransition = {
            if (toPlayer()) ExitTransition.None else slideOutHorizontally(tween(300)) { -it / 3 }
        },
        popEnterTransition = {
            if (fromPlayer()) EnterTransition.None else slideInHorizontally(tween(300)) { -it / 3 }
        },
        popExitTransition = {
            if (fromPlayer()) slideOutVertically(tween(300)) { it } else slideOutHorizontally(tween(300)) { it }
        },
    ) {
        composable("login") {
            LoginScreen(
                onBack = if (app.servers.isNotEmpty()) ({ nav.popBackStack() }) else null,
            ) { server: Server ->
                player.stop()
                app.addServer(server)
                nav.navigate("home") { popUpTo(nav.graph.id) { inclusive = true } }
            }
        }
        composable("home") {
            val homeClient = app.client ?: return@composable
            HomeScreen(
                client = homeClient,
                player = player,
                cache = app.albumCache,
                servers = app.servers,
                activeId = app.activeId,
                onAlbum = { nav.navigate("album/$it") },
                onArtist = { nav.navigate("artist/$it") },
                onPlaylist = { nav.navigate("playlist/$it") },
                onPlayer = { nav.navigate("player") },
                onSwitchServer = { server ->
                    player.stop()
                    app.connect(server)
                    nav.navigate("home") { popUpTo(nav.graph.id) { inclusive = true } }
                },
                onAddServer = { nav.navigate("login") },
                onSettings = { nav.navigate("settings") },
                onRemoveServer = { id ->
                    player.stop()
                    app.removeServer(id)
                    val dest = if (app.client != null) "home" else "login"
                    nav.navigate(dest) { popUpTo(nav.graph.id) { inclusive = true } }
                },
            )
        }
        composable("settings") {
            SettingsScreen(
                servers = app.servers,
                activeId = app.activeId,
                lyrics = app.lyrics,
                listenBrainz = app.listenBrainz,
                onListenBrainz = app::updateListenBrainz,
                wifi = app.wifiQuality,
                mobile = app.mobileQuality,
                onStreaming = app::updateStreaming,
                onBack = { nav.popBackStack() },
                onAdd = { nav.navigate("login") },
                onSave = { s ->
                    val wasActive = s.id == app.activeId
                    if (wasActive) player.stop()
                    app.updateServer(s)
                    if (wasActive) nav.navigate("home") { popUpTo(nav.graph.id) { inclusive = true } }
                },
                onDelete = { id ->
                    player.stop()
                    app.removeServer(id)
                    val dest = if (app.client != null) "home" else "login"
                    nav.navigate(dest) { popUpTo(nav.graph.id) { inclusive = true } }
                },
            )
        }
        composable("album/{id}") {
            val id = it.arguments!!.getString("id")!!
            val c = client()
            DetailScreen(
                player = player,
                client = c,
                onBack = nav::popBackStack,
                onPlayer = { nav.navigate("player") },
                loader = {
                    val a = c.album(id)
                    Detail(a.name, a.artist, a.coverArt, a.song, showTrack = true, albumId = id)
                },
                key = id,
            )
        }
        composable("playlist/{id}") {
            val id = it.arguments!!.getString("id")!!
            val c = client()
            DetailScreen(
                player = player,
                client = c,
                onBack = nav::popBackStack,
                onPlayer = { nav.navigate("player") },
                loader = {
                    val p = c.playlist(id)
                    Detail(p.name, ctx.getString(R.string.n_songs, p.songCount), p.coverArt, p.entry, showTrack = false)
                },
                key = id,
            )
        }
        composable("artist/{id}") {
            ArtistScreen(
                client = client(),
                player = player,
                id = it.arguments!!.getString("id")!!,
                onBack = nav::popBackStack,
                onAlbum = { id -> nav.navigate("album/$id") },
                onPlayer = { nav.navigate("player") },
            )
        }
        composable("player") {
            PlayerScreen(
                player, app.lyrics,
                lyricsVisible = app.lyricsVisible,
                onLyricsVisible = app::updateLyricsVisible,
                onBack = nav::popBackStack,
            )
        }
    }
    }
}
