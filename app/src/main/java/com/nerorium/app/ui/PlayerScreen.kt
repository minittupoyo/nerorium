package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import kotlin.math.min
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.MediaItem
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.nerorium.app.player.PlayerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.saveable.rememberSaveable
import com.nerorium.app.data.Lyrics
import com.nerorium.app.data.LyricsRepository
import com.nerorium.app.player.PlayerController
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    player: PlayerController,
    lyricsRepo: LyricsRepository,
    lyricsVisible: Boolean,
    onLyricsVisible: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val state by player.state.collectAsState()
    val meta = state.item?.mediaMetadata
    val mediaId = state.item?.mediaId

    var showQueue by remember { mutableStateOf(false) }
    val showLyrics = lyricsVisible

    val lyrics by produceState<Result<Lyrics>?>(null, mediaId, showLyrics) {
        value = null
        val m = meta
        if (!showLyrics || mediaId == null || m == null) return@produceState
        value = try {
            Result.success(
                lyricsRepo.get(
                    mediaId, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(),
                    m.albumTitle?.toString(), ((m.durationMs ?: 0L) / 1000).toInt(),
                ),
            )
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    val swiping = remember { mutableStateOf(false) }
    val dragY = remember { Animatable(0f) }
    var screenHeight by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { screenHeight = it.height.toFloat() }
            // 下スワイプで閉じる。先に子がスクロールを消費した場合は反応しない
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragY.value > screenHeight * 0.2f) onBack()
                        else scope.launch { dragY.animateTo(0f, spring()) }
                    },
                    onDragCancel = { scope.launch { dragY.animateTo(0f, spring()) } },
                ) { change, dy ->
                    change.consume()
                    scope.launch { dragY.snapTo((dragY.value + dy).coerceAtLeast(0f)) }
                }
            }
            .graphicsLayer { translationY = dragY.value }
            .background(MaterialTheme.colorScheme.surface),
    ) {
        BlurredBackdrop(meta?.artworkUri?.toString())
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            BackTopBar(
                "", onBack, Icons.Default.KeyboardArrowDown,
                containerColor = Color.Transparent,
                titleContent = {
                    AnimatedVisibility(showLyrics, enter = fadeIn(), exit = fadeOut()) {
                        Row(
                            Modifier.clickable { onLyricsVisible(false) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(meta?.artworkUri?.toString(), Modifier.size(44.dp))
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(meta?.title?.toString().orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    meta?.artist?.toString().orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
            )
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showLyrics) {
                    LyricsView(lyrics, player::position, player::seekTo, Modifier.weight(1f).fillMaxWidth())
                } else {
                    SwipeToChange(
                        swiping = swiping,
                        onNext = player::next,
                        onPrevious = player::previousTrack,
                        modifier = Modifier.weight(1f),
                    ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedContent(
                            targetState = TrackInfo(
                                state.index, mediaId,
                                meta?.artworkUri?.toString(), meta?.title?.toString().orEmpty(), meta?.artist?.toString().orEmpty(),
                            ),
                            transitionSpec = {
                                if (swiping.value) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val d = if (targetState.index >= initialState.index) 1 else -1
                                    (slideInHorizontally(tween(350, easing = FastOutSlowInEasing)) { it * d / 3 } +
                                        fadeIn(tween(350)) + scaleIn(tween(350), 0.92f)) togetherWith
                                        (slideOutHorizontally(tween(250)) { -it * d / 3 } +
                                            fadeOut(tween(200)) + scaleOut(tween(250), 0.92f))
                                }
                            },
                            label = "track",
                        ) { t ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Cover(
                                    t.art,
                                    Modifier.fillMaxWidth().aspectRatio(1f),
                                    androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                )
                                Spacer(Modifier.height(24.dp))
                                Text(t.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2)
                                Text(
                                    t.artist,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                        Text(
                            state.audioInfo ?: "—",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                    }
                }
                Controls(
                    state, player,
                    showLyrics = showLyrics,
                    onLyrics = { onLyricsVisible(!showLyrics) },
                    onQueue = { showQueue = true },
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
    }

    if (showQueue) QueueSheet(player, state) { showQueue = false }
}

@Composable
private fun Controls(
    state: PlayerState,
    player: PlayerController,
    showLyrics: Boolean,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 再生位置の更新で再コンポーズされる範囲をコントロール部に閉じ込める
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(state.item, state.isPlaying) {
        while (true) {
            if (dragging == null) position = player.position()
            duration = player.duration()
            delay(500)
        }
    }
    val onDrag = { v: Float? -> dragging = v }

    Column(modifier) {
        // タップ時はonValueChangeとFinishedが同フレームで呼ばれ、draggingが古いままになるため直接保持する
        val last = remember { floatArrayOf(0f) }
        Slider(
            value = dragging ?: if (duration > 0) position.toFloat() / duration else 0f,
            onValueChange = { last[0] = it; onDrag(it) },
            onValueChangeFinished = {
                player.seekTo((last[0] * duration).toLong())
                onDrag(null)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = dragging?.let { (it * duration).toLong() } ?: position
            Text(formatTime(shown), style = MaterialTheme.typography.bodySmall)
            Text(formatTime(duration), style = MaterialTheme.typography.bodySmall)
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = player::toggleShuffle) {
                Icon(
                    Icons.Default.Shuffle, stringResource(R.string.shuffle),
                    tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = player::previous) { Icon(Icons.Default.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
            FilledIconButton(onClick = player::toggle, modifier = Modifier.size(64.dp)) {
                if (state.loading) {
                    CircularProgressIndicator(
                        Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 3.dp,
                    )
                } else {
                    Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(R.string.play_pause), Modifier.size(36.dp))
                }
            }
            IconButton(onClick = player::next) { Icon(Icons.Default.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
            IconButton(onClick = player::cycleRepeat) {
                Icon(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    stringResource(R.string.repeat),
                    tint = if (state.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val fav = LocalFavorites.current
            val id = state.item?.mediaId
            if (fav != null && id != null) {
                val starred = id in fav.songIds
                IconButton(onClick = { fav.toggleSong(id) }) {
                    Icon(
                        if (starred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        stringResource(R.string.favorite),
                        tint = if (starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onLyrics) {
                Icon(
                    Icons.Default.Lyrics, stringResource(R.string.lyrics),
                    tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onQueue) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.queue), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private data class QueueEntry(val key: String, val item: MediaItem)

private fun entries(queue: List<MediaItem>): List<QueueEntry> {
    val seen = mutableMapOf<String, Int>()
    return queue.map {
        val n = seen.merge(it.mediaId, 1, Int::plus)
        QueueEntry("${it.mediaId}#$n", it)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(player: PlayerController, state: PlayerState, onDismiss: () -> Unit) {
    val items = remember { mutableStateListOf<QueueEntry>() }
    var currentKey by remember { mutableStateOf<String?>(null) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val list = rememberLazyListState(maxOf(state.index - 2, 0))

    // ドラッグ中はコントローラからの更新で並びを上書きしない
    LaunchedEffect(state.queue, state.index, dragKey) {
        if (dragKey == null) {
            val e = entries(state.queue)
            items.clear()
            items.addAll(e)
            currentKey = e.getOrNull(state.index)?.key
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.queue), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
        if (items.isEmpty()) {
            Text(stringResource(R.string.empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@ModalBottomSheet
        }
        LazyColumn(state = list) {
            itemsIndexed(items, key = { _, e -> e.key }, contentType = { _, _ -> "queue" }) { i, entry ->
                val dragging = entry.key == dragKey
                val meta = entry.item.mediaMetadata
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (dragging) Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset } else Modifier.animateItem())
                        .background(if (dragging) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { player.skipTo(i) }
                        .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(meta.artworkUri?.toString(), Modifier.size(44.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            meta.title?.toString().orEmpty(),
                            color = if (entry.key == currentKey) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            meta.artist?.toString().orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { player.remove(i) }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                    Icon(
                        Icons.Default.DragHandle, stringResource(R.string.reorder),
                        Modifier
                            .padding(end = 16.dp)
                            .pointerInput(entry.key) {
                                detectDragGestures(
                                    onDragStart = { dragKey = entry.key; dragOffset = 0f },
                                    onDragEnd = { dragKey = null; dragOffset = 0f },
                                    onDragCancel = { dragKey = null; dragOffset = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val from = items.indexOfFirst { it.key == entry.key }
                                    val visible = list.layoutInfo.visibleItemsInfo
                                    val target = when {
                                        dragOffset > 0 -> visible.firstOrNull { it.index == from + 1 }
                                        dragOffset < 0 -> visible.firstOrNull { it.index == from - 1 }
                                        else -> null
                                    }
                                    if (target != null && abs(dragOffset) > target.size / 2f) {
                                        items.add(target.index, items.removeAt(from))
                                        player.move(from, target.index)
                                        dragOffset -= target.size * sign(dragOffset)
                                    }
                                }
                            },
                    )
                }
            }
        }
    }
}

private data class TrackInfo(val index: Int, val id: String?, val art: String?, val title: String, val artist: String)

@Composable
private fun SwipeToChange(
    swiping: MutableState<Boolean>,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)

    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.toFloat() }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val dx = x.value
                        scope.launch {
                            if (abs(dx) > width * 0.15f) {
                                val dir = sign(dx)
                                x.animateTo(dir * width, tween(150))
                                swiping.value = true
                                if (dir < 0) next() else previous()
                                x.snapTo(-dir * width)
                                x.animateTo(0f, tween(250, easing = FastOutSlowInEasing))
                                swiping.value = false
                            } else {
                                x.animateTo(0f, spring())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { x.animateTo(0f, spring()) } },
                ) { change, dx ->
                    change.consume()
                    scope.launch { x.snapTo(x.value + dx) }
                }
            }
            .graphicsLayer {
                translationX = x.value
                alpha = 1f - 0.6f * min(abs(x.value) / width, 1f)
            },
    ) { content() }
}

// 切り替え中は前の画像を残し、新しい画像をその上でフェードインさせる
@Composable
private fun BlurredBackdrop(url: String?) {
    var shown by remember { mutableStateOf(url) }
    var below by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        if (url != shown) {
            below = shown
            shown = url
        }
    }
    val ctx = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 0.35f; compositingStrategy = CompositingStrategy.Offscreen }
            .blur(80.dp),
    ) {
        below?.let {
            AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        shown?.let {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(it).crossfade(600).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
