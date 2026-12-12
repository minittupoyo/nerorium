package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nerorium.app.data.Song
import com.nerorium.app.data.SubsonicClient
import com.nerorium.app.player.PlayerController

data class Detail(
    val title: String,
    val subtitle: String?,
    val coverArt: String?,
    val songs: List<Song>,
    val showTrack: Boolean,
    val albumId: String? = null,
)

@Composable
fun DetailScreen(
    player: PlayerController,
    client: SubsonicClient,
    onBack: () -> Unit,
    onPlayer: () -> Unit,
    key: Any,
    loader: suspend () -> Detail,
) {
    val state = load(key, loader)
    WithMiniPlayer(player, onPlayer) {
        Column {
            BackTopBar(state.value?.getOrNull()?.title.orEmpty(), onBack)
            Loaded(state) { d ->
                LazyColumn {
                    item {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(client.coverUrl(d.coverArt, 500), Modifier.size(120.dp))
                            Column(Modifier.padding(start = 16.dp)) {
                                Text(d.title, style = MaterialTheme.typography.titleLarge)
                                d.subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { player.play(client, d.songs) }) {
                                        Icon(Icons.Default.PlayArrow, null)
                                        Text(stringResource(R.string.play))
                                    }
                                    OutlinedButton(onClick = { player.play(client, d.songs, shuffle = true) }) {
                                        Icon(Icons.Default.Shuffle, stringResource(R.string.shuffle))
                                    }
                                    val fav = LocalFavorites.current
                                    if (d.albumId != null && fav != null) {
                                        val starred = d.albumId in fav.albumIds
                                        IconButton(onClick = { fav.toggleAlbum(d.albumId) }) {
                                            Icon(
                                                if (starred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                stringResource(R.string.favorite),
                                                tint = if (starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(d.songs, contentType = { _, _ -> "song" }) { i, s ->
                        SongRow(
                            s, client.coverUrl(s.coverArt, 100), d.showTrack,
                            onPlayNext = { player.playNext(client, listOf(s)) },
                            onEnqueue = { player.enqueue(client, listOf(s)) },
                        ) { player.play(client, d.songs, i) }
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistScreen(
    client: SubsonicClient,
    player: PlayerController,
    id: String,
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    onPlayer: () -> Unit,
) {
    val state = load(id) { client.artist(id) }
    WithMiniPlayer(player, onPlayer) {
        Column {
            BackTopBar(state.value?.getOrNull()?.name.orEmpty(), onBack)
            Loaded(state) { a ->
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(a.album, key = { it.id }, contentType = { "album" }) { AlbumCard(client, it, onAlbum) }
                }
            }
        }
    }
}
