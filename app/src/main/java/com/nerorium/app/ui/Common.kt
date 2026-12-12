package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import coil.compose.AsyncImage
import com.nerorium.app.data.Song

@Composable
fun <T> load(key: Any?, block: suspend () -> T): State<Result<T>?> =
    produceState<Result<T>?>(null, key) {
        value = null
        value = try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

@Composable
fun <T> Loaded(state: State<Result<T>?>, content: @Composable (T) -> Unit) {
    val r = state.value
    when {
        r == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        r.isFailure -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text(r.exceptionOrNull()?.message ?: stringResource(R.string.error), color = MaterialTheme.colorScheme.error)
        }
        else -> content(r.getOrThrow())
    }
}

@Composable
fun Cover(url: String?, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(shape),
    )
}

val LocalFavorites = androidx.compose.runtime.staticCompositionLocalOf<com.nerorium.app.data.Favorites?> { null }

@Composable
fun SongRow(
    song: Song,
    coverUrl: String?,
    showTrack: Boolean,
    onPlayNext: (() -> Unit)? = null,
    onEnqueue: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showTrack) {
            Text(
                if (song.track > 0) "${song.track}" else "",
                Modifier.width(32.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Cover(coverUrl, Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            song.artist?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(formatTime(song.duration * 1000L), style = MaterialTheme.typography.bodySmall)
        if (onPlayNext != null && onEnqueue != null) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.menu)) }
                DropdownMenu(open, { open = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.play_next)) }, onClick = { open = false; onPlayNext() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.add_to_queue)) }, onClick = { open = false; onEnqueue() })
                    LocalFavorites.current?.let { fav ->
                        val starred = song.id in fav.songIds
                        DropdownMenuItem(
                            text = { Text(if (starred) stringResource(R.string.remove_favorite) else stringResource(R.string.add_favorite)) },
                            onClick = { open = false; fav.toggleSong(song.id) },
                        )
                    }
                }
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val s = ms / 1000
    val sec = s % 60
    return "${s / 60}:${if (sec < 10) "0" else ""}$sec"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(
    title: String,
    onBack: () -> Unit,
    icon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    containerColor: Color = Color.Unspecified,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = titleContent ?: { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(icon, stringResource(R.string.back))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor),
        windowInsets = WindowInsets(0),
    )
}
