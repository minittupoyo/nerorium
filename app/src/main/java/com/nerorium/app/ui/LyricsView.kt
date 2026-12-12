package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import android.os.Build
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerorium.app.data.LyricLine
import com.nerorium.app.data.Lyrics
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private const val ANCHOR = 0.2f
private const val MIN_INTERLUDE_MS = 4000L
private const val MANUAL_HOLD_MS = 5000L
private val INTERLUDE_ORIGIN = TransformOrigin(0f, 0.5f)

// 出入りの全アニメーションで速度とイージングをそろえる
private fun <T> interludeSpec(delay: Int = 0) = tween<T>(450, delay, FastOutSlowInEasing)

private const val STAGGER_MS = 120

private const val WAVE_MS = 600f
private const val WAVE_STEP_MS = 45f
private const val WAVE_MAX_LINES = 8

// 行が切り替わったときの追従スクロール分を、アンカーから遠い行ほど遅らせて戻す
private class Wave(val start: Long, val shift: Float, val anchor: Int)

@Composable
fun LyricsView(
    lyrics: Result<Lyrics>?,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fade = modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 0.08f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }

    when {
        lyrics == null -> Box(modifier, Alignment.Center) { CircularProgressIndicator() }
        lyrics.isFailure -> Message(stringResource(R.string.lyrics_failed), modifier)
        else -> {
            val l = lyrics.getOrThrow()
            when {
                l.synced.isNotEmpty() -> SyncedLyrics(l.synced, position, onSeek, fade)
                l.instrumental -> Message(stringResource(R.string.instrumental), modifier)
                !l.plain.isNullOrBlank() -> BoxWithConstraints(fade) {
                    Text(
                        l.plain,
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, top = maxHeight * 0.08f, bottom = maxHeight * 0.15f),
                        style = MaterialTheme.typography.titleMedium,
                        lineHeight = 30.sp,
                    )
                }
                else -> Message(stringResource(R.string.no_lyrics), modifier)
            }
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier) {
    Box(modifier, Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SyncedLyrics(
    raw: List<LyricLine>,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
) {
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            pos = position()
        }
    }
    // 最初の行まで間が空く場合は、先頭に間奏行を足す
    val lines = remember(raw) {
        if (raw.first().timeMs >= MIN_INTERLUDE_MS) listOf(LyricLine(0, "")) + raw else raw
    }
    val lastIndex = lines.lastIndex
    val endsBlank = lines.last().text.isBlank()
    val index by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= pos + 150 } } }

    val list = rememberLazyListState()

    // 無操作時にリフレッシュレートが落ちないよう、歌詞表示中は120Hzを要求する
    val view = LocalView.current
    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= 35) view.requestedFrameRate = 120f
        onDispose {
            if (Build.VERSION.SDK_INT >= 35) view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
    }

    val dragged by list.interactionSource.collectIsDraggedAsState()

    // 手動スクロール中はぼかしを外し、操作が止まって5秒後に現在行へ戻す
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) manual = true }
    LaunchedEffect(manual) {
        if (!manual) return@LaunchedEffect
        val busy = { dragged || list.isScrollInProgress }
        while (true) {
            snapshotFlow(busy).first { !it }
            if (withTimeoutOrNull(MANUAL_HOLD_MS) { snapshotFlow(busy).first { it } } == null) break
        }
        manual = false
    }

    // 末尾の空行は間奏にせず、直前の行を追う
    val trackIndex = if (endsBlank && index == lastIndex) lastIndex - 1 else index

    var waves by remember { mutableStateOf(emptyList<Wave>()) }
    var clock by remember { mutableLongStateOf(0L) }
    val currentTrack by rememberUpdatedState(trackIndex)

    // 毎フレーム現在行をアンカー位置に保つ。行が変わった瞬間だけ、ずれ分をウェーブとして行ごとに遅らせて戻す
    LaunchedEffect(manual) {
        if (manual) {
            waves = emptyList()
            return@LaunchedEffect
        }
        var last = -1
        while (true) {
            val t = withFrameNanos { it }
            if (waves.isNotEmpty()) {
                clock = t
                if ((t - waves[0].start) / 1e6f >= WAVE_MS + WAVE_MAX_LINES * WAVE_STEP_MS) {
                    waves = waves.drop(1)
                }
            }
            if (dragged) continue
            val i = currentTrack.coerceAtLeast(0)
            val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (info == null) {
                list.animateScrollToItem(i)
                last = i
                continue
            }
            val viewport = list.layoutInfo.viewportSize.height
            val err = info.offset + list.layoutInfo.beforeContentPadding - viewport * ANCHOR
            val step = i != last
            val first = last == -1
            last = i
            when {
                abs(err) < 0.5f -> Unit
                step && !first && abs(err) <= viewport * 0.9f && waves.size < 4 -> {
                    val consumed = list.scrollBy(err)
                    if (abs(consumed) > 0.5f) {
                        waves = waves + Wave(t, consumed, i)
                        clock = t
                    }
                }
                step -> list.animateScrollBy(err, tween(450, easing = FastOutSlowInEasing))
                else -> list.scrollBy(err)
            }
        }
    }

    fun waveOffset(index: Int): Float {
        val ws = waves
        if (ws.isEmpty()) return 0f
        val now = clock
        var sum = 0f
        for (k in ws.indices) {
            val w = ws[k]
            val rel = (index - w.anchor).coerceIn(0, WAVE_MAX_LINES)
            val p = (((now - w.start) / 1e6f - rel * WAVE_STEP_MS) / WAVE_MS).coerceIn(0f, 1f)
            sum += w.shift * (1f - FastOutSlowInEasing.transform(p))
        }
        return sum
    }

    BoxWithConstraints(modifier) {
        val h = maxHeight
        LazyColumn(
            state = list,
            // 最後の行でもアンカー位置まで届くよう、下に十分な余白を取る
            contentPadding = PaddingValues(top = h * ANCHOR, bottom = h * (1f - ANCHOR)),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines, contentType = { _, l -> l.text.isBlank() }) { i, line ->
                Box(Modifier.graphicsLayer { translationY = waveOffset(i) }) {
                if (line.text.isBlank()) {
                    val end = lines.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 5000)
                    // 短い空行と末尾の空行は間奏として扱わない
                    if (i != lastIndex && end - line.timeMs >= MIN_INTERLUDE_MS) {
                        AnimatedVisibility(
                            visible = index == i,
                            // 消えるときはスケールが先、高さが少し遅れて縮む。現れるときは逆
                            enter = fadeIn(interludeSpec(STAGGER_MS)) + expandVertically(interludeSpec()) +
                                scaleIn(interludeSpec(STAGGER_MS), 0.6f, INTERLUDE_ORIGIN),
                            exit = fadeOut(interludeSpec()) + shrinkVertically(interludeSpec(STAGGER_MS)) +
                                scaleOut(interludeSpec(), 0.6f, INTERLUDE_ORIGIN),
                        ) {
                            InterludeRow(
                                progress = { ((pos - line.timeMs).toFloat() / (end - line.timeMs)).coerceIn(0f, 1f) },
                            ) { onSeek(line.timeMs) }
                        }
                    }
                } else {
                    LyricRow(line.text, i - index, manual) { onSeek(line.timeMs) }
                }
                }
            }
        }
    }
}

@Composable
private fun LyricRow(text: String, distance: Int, manual: Boolean, onClick: () -> Unit) {
    val d = abs(distance)
    val spec = tween<Float>(500, easing = FastOutSlowInEasing)
    val alpha by animateFloatAsState(
        when {
            d == 0 -> 1f
            manual -> 0.6f
            d == 1 -> 0.45f
            d == 2 -> 0.32f
            else -> 0.22f
        },
        spec, label = "alpha",
    )
    val scale by animateFloatAsState(if (d == 0) 1f else 0.92f, spec, label = "scale")
    val blur by animateDpAsState(if (manual) 0.dp else 1.2.dp * min(d, 4), tween(500), label = "blur")

    Text(
        text,
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
                // blurはアニメーション中の再コンポーズを避けるためレイヤーで適用する
                val r = blur.toPx()
                if (Build.VERSION.SDK_INT >= 31) {
                    renderEffect = if (r > 0f) BlurEffect(r, r, TileMode.Clamp) else null
                    clip = r > 0f
                }
            },
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun InterludeRow(progress: () -> Float, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface

    Box(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .height(34.dp)
            .drawBehind {
                val r = 6.dp.toPx()
                val gap = 12.dp.toPx()
                val p = progress()
                for (i in 0 until 3) {
                    val fill = (p * 3 - i).coerceIn(0f, 1f)
                    drawCircle(
                        color.copy(alpha = 0.3f + 0.7f * fill),
                        radius = r * (0.85f + 0.15f * fill + 0.25f * sin(PI.toFloat() * fill)),
                        // 拡大時に左端が切れないよう余白を取る
                        center = Offset(r * 1.4f + i * (2 * r + gap), size.height / 2),
                    )
                }
            },
    )
}
