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
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ANCHOR = 0.2f
private const val MIN_INTERLUDE_MS = 4000L
private const val MANUAL_HOLD_MS = 5000L
private val INTERLUDE_ORIGIN = TransformOrigin(0f, 0.5f)

// 出入りの全アニメーションで速度とイージングをそろえる
private fun <T> interludeSpec(delay: Int = 0) = tween<T>(450, delay, FastOutSlowInEasing)

private const val STAGGER_MS = 120

private const val SPRING_K = 90f
private const val SPRING_C = 19f
private const val LAG_STEP_MS = 45L
private const val LAG_ROWS = 8
private const val HISTORY = 128

// 行ごとに少し遅れた時点のスクロール位置で描画し、アンカーから遠い行ほど遅れて波打たせる
private class ScrollHistory {
    val times = LongArray(HISTORY)
    val offsets = FloatArray(HISTORY)
    var head = 0
    var count = 0

    fun clear() {
        count = 0
    }

    fun add(t: Long, s: Float) {
        head = (head + 1) % HISTORY
        times[head] = t
        offsets[head] = s
        if (count < HISTORY) count++
    }

    fun at(t: Long): Float {
        var idx = head
        for (k in 0 until count) {
            idx = (head - k + HISTORY) % HISTORY
            if (times[idx] <= t) return offsets[idx]
        }
        return offsets[idx]
    }
}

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

    val history = remember { ScrollHistory() }
    val lag = remember { FloatArray(LAG_ROWS + 1) }
    var tick by remember { mutableLongStateOf(0L) }
    val currentTrack by rememberUpdatedState(trackIndex)

    // 毎フレーム現在行をアンカー位置へばねで追う。行の高さが変わっても追従できる
    LaunchedEffect(manual) {
        if (manual) {
            lag.fill(0f)
            tick++
            return@LaunchedEffect
        }
        var velocity = 0f
        var scrolled = 0f
        var last = 0L
        var lagging = false
        history.clear()
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60 else ((t - last) / 1e9f).coerceAtMost(0.032f)
            last = t
            if (dragged) continue
            val i = currentTrack.coerceAtLeast(0)
            val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (info == null) {
                list.animateScrollToItem(i)
                velocity = 0f
                history.clear()
                lag.fill(0f)
                tick = t
                continue
            }
            val err = info.offset + list.layoutInfo.beforeContentPadding - list.layoutInfo.viewportSize.height * ANCHOR
            // 整数ピクセルの丸めで振動しないよう、1px未満の誤差は追わない
            val settled = abs(err) < 1f
            if (settled) velocity = 0f else velocity += (SPRING_K * err - SPRING_C * velocity) * dt
            val consumed = if (settled) 0f else list.scrollBy(velocity * dt)
            if (consumed == 0f && !settled) velocity = 0f
            scrolled += consumed
            history.add(t, scrolled)

            var any = false
            for (r in 1..LAG_ROWS) {
                // 文字がにじまないよう整数ピクセルに丸める
                lag[r] = (scrolled - history.at(t - r * LAG_STEP_MS * 1_000_000L)).roundToInt().toFloat()
                if (lag[r] != 0f) any = true
            }
            if (any || lagging) tick = t
            lagging = any
        }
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
                Box(
                    Modifier.graphicsLayer {
                        @Suppress("UNUSED_EXPRESSION")
                        tick
                        translationY = lag[(i - currentTrack).coerceIn(0, LAG_ROWS)]
                    },
                ) {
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
