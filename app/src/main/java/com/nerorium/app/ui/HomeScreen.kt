package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerorium.app.data.Album
import com.nerorium.app.data.AlbumCache
import com.nerorium.app.data.Server
import com.nerorium.app.data.SubsonicClient
import com.nerorium.app.player.PlayerController
import kotlinx.coroutines.delay

private enum class HomeTab(@param:StringRes val label: Int) {
    Albums(R.string.albums), Artists(R.string.artists), Playlists(R.string.playlists), Favorites(R.string.favorites), Search(R.string.search),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    client: SubsonicClient,
    player: PlayerController,
    cache: AlbumCache,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
    onPlaylist: (String) -> Unit,
    onPlayer: () -> Unit,
    servers: List<Server>,
    activeId: String?,
    onSwitchServer: (Server) -> Unit,
    onAddServer: () -> Unit,
    onRemoveServer: (String) -> Unit,
    onSettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.Albums) }

    WithMiniPlayer(
        player, onPlayer,
        bottomBar = {
            NavigationBar(windowInsets = WindowInsets(0)) {
                HomeTab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    HomeTab.Albums -> Icons.Default.Album
                                    HomeTab.Artists -> Icons.Default.Person
                                    HomeTab.Playlists -> Icons.AutoMirrored.Filled.QueueMusic
                                    HomeTab.Favorites -> Icons.Default.Favorite
                                    HomeTab.Search -> Icons.Default.Search
                                },
                                stringResource(t.label),
                            )
                        },
                        label = { Text(stringResource(t.label), fontSize = 11.sp, maxLines = 1, softWrap = false) },
                    )
                }
            }
        },
    ) {
        Column {
            TopAppBar(
                title = { Text(stringResource(tab.label)) },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                    ServerMenu(servers, activeId, onSwitchServer, onAddServer, onRemoveServer)
                },
                windowInsets = WindowInsets(0),
            )
            when (tab) {
                HomeTab.Albums -> AlbumsTab(client, cache, onAlbum)
                HomeTab.Artists -> ArtistsTab(client, onArtist)
                HomeTab.Playlists -> PlaylistsTab(client, onPlaylist)
                HomeTab.Favorites -> FavoritesTab(client, player, onAlbum)
                HomeTab.Search -> SearchTab(client, player, onAlbum, onArtist)
            }
        }
    }
}

private val sortTypes = listOf(
    "alphabeticalByName" to R.string.sort_az,
    "newest" to R.string.sort_newest,
    "recent" to R.string.sort_recent,
    "frequent" to R.string.sort_frequent,
    "random" to R.string.sort_random,
)

private const val PAGE = 60

@Composable
private fun AlbumsTab(client: SubsonicClient, cache: AlbumCache, onAlbum: (String) -> Unit) {
    var type by rememberSaveable { mutableStateOf(sortTypes[0].first) }
    val page = remember(type) { cache.page(type) }
    val albums = page.albums
    val grid = page.grid
    var done by page::done
    var error by remember(type) { mutableStateOf<String?>(null) }

    val nearEnd by remember(albums) {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= albums.size - 8
        }
    }
    LaunchedEffect(type, nearEnd, albums.size, done) {
        if (!done && nearEnd) {
            runCatching { client.albums(type, PAGE, albums.size) }
                .onSuccess { albums.addAll(it); if (it.size < PAGE) done = true }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    error = it.message
                    done = true
                }
        }
    }

    Column {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sortTypes.forEach { (key, label) ->
                FilterChip(selected = type == key, onClick = { type = key }, label = { Text(stringResource(label)) })
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            state = grid,
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(albums, key = { i, a -> "$i-${a.id}" }, contentType = { _, _ -> "album" }) { _, a -> AlbumCard(client, a, onAlbum) }
        }
    }
}

@Composable
fun AlbumCard(client: SubsonicClient, album: Album, onClick: (String) -> Unit) {
    Column(Modifier.clickable { onClick(album.id) }) {
        Cover(client.coverUrl(album.coverArt), Modifier.fillMaxWidth().aspectRatio(1f))
        Text(album.name, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(album.artist, album.year.takeIf { it > 0 }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArtistsTab(client: SubsonicClient, onArtist: (String) -> Unit) {
    val state = load(Unit) { client.artists() }
    Loaded(state) { artists ->
        LazyColumn {
            items(artists, key = { it.id }, contentType = { "artist" }) { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { onArtist(a.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(client.coverUrl(a.coverArt, 200), Modifier.size(48.dp), CircleShape)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(a.name)
                        Text(
                            "${a.albumCount} albums",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsTab(client: SubsonicClient, onPlaylist: (String) -> Unit) {
    val state = load(Unit) { client.playlists() }
    Loaded(state) { lists ->
        LazyColumn {
            items(lists, key = { it.id }, contentType = { "playlist" }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPlaylist(p.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(client.coverUrl(p.coverArt, 200), Modifier.size(48.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(p.name)
                        Text(
                            stringResource(R.string.n_songs, p.songCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTab(
    client: SubsonicClient,
    player: PlayerController,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(300)
        debounced = query.trim()
    }

    Column {
        OutlinedTextField(
            query, { query = it },
            placeholder = { Text(stringResource(R.string.search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        if (debounced.isBlank()) return@Column
        val state = load(debounced) { client.search(debounced) }
        Loaded(state) { r ->
            LazyColumn {
                if (r.artist.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.artists)) }
                    items(r.artist, key = { "ar${it.id}" }, contentType = { "artist" }) {
                        Text(
                            it.name,
                            Modifier.fillMaxWidth().clickable { onArtist(it.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                if (r.album.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.albums)) }
                    items(r.album, key = { "al${it.id}" }, contentType = { "album" }) {
                        Column(Modifier.fillMaxWidth().clickable { onAlbum(it.id) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                it.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (r.song.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.songs)) }
                    items(r.song.size, key = { "so${r.song[it].id}" }, contentType = { "song" }) { i ->
                        SongRow(
                            r.song[i], client.coverUrl(r.song[i].coverArt, 100), showTrack = false,
                            onPlayNext = { player.playNext(client, listOf(r.song[i])) },
                            onEnqueue = { player.enqueue(client, listOf(r.song[i])) },
                        ) {
                            player.play(client, r.song, i)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesTab(client: SubsonicClient, player: PlayerController, onAlbum: (String) -> Unit) {
    val state = load(Unit) { client.starred() }
    val fav = LocalFavorites.current
    Loaded(state) { r ->
        val albums = r.album.filter { fav == null || it.id in fav.albumIds }
        val songs = r.song.filter { fav == null || it.id in fav.songIds }
        if (albums.isEmpty() && songs.isEmpty()) {
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(
                    Icons.Default.Favorite, null, Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.no_favorites),
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.no_favorites_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Loaded
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            if (albums.isNotEmpty()) {
                item { SectionTitle("${stringResource(R.string.albums)}  ${albums.size}") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(albums, key = { it.id }) {
                            Box(Modifier.width(140.dp)) { AlbumCard(client, it, onAlbum) }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            if (songs.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp, end = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { SectionTitle("${stringResource(R.string.songs)}  ${songs.size}") }
                        FilledTonalButton(
                            onClick = { player.play(client, songs) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.play), Modifier.padding(start = 4.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { player.play(client, songs, shuffle = true) }) {
                            Icon(Icons.Default.Shuffle, stringResource(R.string.shuffle))
                        }
                    }
                }
                items(songs.size, key = { "so${songs[it].id}" }, contentType = { "song" }) { i ->
                    SongRow(
                        songs[i], client.coverUrl(songs[i].coverArt, 100), showTrack = false,
                        onPlayNext = { player.playNext(client, listOf(songs[i])) },
                        onEnqueue = { player.enqueue(client, listOf(songs[i])) },
                    ) {
                        player.play(client, songs, i)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ServerMenu(
    servers: List<Server>,
    activeId: String?,
    onSwitch: (Server) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val active = servers.find { it.id == activeId }

    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.Dns, stringResource(R.string.servers)) }
        DropdownMenu(open, { open = false }) {
            servers.forEach { s ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                s.user, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = {
                        if (s.id == activeId) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        open = false
                        if (s.id != activeId) onSwitch(s)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_server)) },
                leadingIcon = { Icon(Icons.Default.Add, null) },
                onClick = { open = false; onAdd() },
            )
            if (active != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove_named, active.name)) },
                    leadingIcon = { Icon(Icons.Default.Delete, null) },
                    onClick = { open = false; confirmRemove = true },
                )
            }
        }
    }

    if (confirmRemove && active != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.remove_server)) },
            text = { Text(stringResource(R.string.remove_server_confirm, active.name)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemove(active.id) }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
