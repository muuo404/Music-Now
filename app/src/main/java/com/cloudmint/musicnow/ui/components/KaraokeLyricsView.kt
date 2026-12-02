package com.cloudmint.musicnow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudmint.musicnow.model.LyricLine
import com.cloudmint.musicnow.model.LyricSyncType
import com.cloudmint.musicnow.model.LyricsData
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Better Lyrics / ytm-rs style synced karaoke lyrics renderer.
 * Uses frame-synced vsync interpolation + unified AnnotatedString word sweep so
 * long lines wrap cleanly without clipping and highlight smoothly letter-by-letter.
 */
@Composable
fun KaraokeLyricsView(
    sources: List<LyricsData>,
    selectedIndex: Int,
    loading: Boolean,
    positionMs: Long,
    isPlaying: Boolean,
    wordSyncEnabled: Boolean,
    offsetMs: Int,
    onSelectSource: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val lyrics = sources.getOrNull(selectedIndex)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var lastManualScrollAt by remember { mutableLongStateOf(0L) }
    var showResumePill by remember { mutableStateOf(false) }

    // Vsync-smooth frame clock anchored to player positionMs
    val latestPlayerPos by rememberUpdatedState(positionMs)
    var smoothPosMs by remember { mutableLongStateOf(positionMs) }

    LaunchedEffect(isPlaying, lyrics?.sync) {
        smoothPosMs = latestPlayerPos
        if (!isPlaying || lyrics == null || lyrics.sync == LyricSyncType.NONE) return@LaunchedEffect
        var anchorPos = latestPlayerPos
        var anchorNanos = -1L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (anchorNanos < 0L) {
                    anchorNanos = frameNanos
                    anchorPos = latestPlayerPos
                    smoothPosMs = anchorPos
                } else {
                    val elapsedMs = ((frameNanos - anchorNanos) / 1_000_000L).coerceAtLeast(0L)
                    val projected = anchorPos + elapsedMs
                    val actual = latestPlayerPos
                    if (abs(projected - actual) > 70L) {
                        anchorPos = actual
                        anchorNanos = frameNanos
                        smoothPosMs = actual
                    } else {
                        smoothPosMs = projected
                    }
                }
            }
        }
    }

    LaunchedEffect(positionMs) {
        if (!isPlaying) {
            smoothPosMs = positionMs
        }
    }

    // Timing lead matching Better Lyrics / ytm-rs (150ms word, 115ms line)
    val leadMs = if (lyrics?.sync == LyricSyncType.WORD) 150 else 115
    val clockMs = (smoothPosMs + offsetMs + leadMs).toInt()

    val activeLineIndex = remember(lyrics, clockMs) {
        if (lyrics == null || lyrics.sync == LyricSyncType.NONE) -1
        else {
            var found = -1
            for (i in lyrics.lines.indices) {
                if (clockMs >= lyrics.lines[i].startMs) found = i else break
            }
            found
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            lastManualScrollAt = System.currentTimeMillis()
            showResumePill = true
        }
    }

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex < 0 || lyrics == null) return@LaunchedEffect
        val sinceManual = System.currentTimeMillis() - lastManualScrollAt
        if (sinceManual > 5500L) {
            showResumePill = false
            val targetIdx = (activeLineIndex - 1).coerceAtLeast(0)
            runCatching {
                listState.animateScrollToItem(index = targetIdx, scrollOffset = -60)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            loading && lyrics == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White.copy(alpha = 0.8f), strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Finding lyrics...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                }
            }

            lyrics == null || lyrics.lines.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "No lyrics available for this track",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (sources.size > 1 || lyrics.creditName != null) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            itemsIndexed(sources) { idx, src ->
                                val selected = idx == selectedIndex
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) Color.White.copy(alpha = 0.22f)
                                            else Color.White.copy(alpha = 0.08f)
                                        )
                                        .clickable { onSelectSource(idx) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "${src.provider.displayName} • ${src.provider.syncLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { idx, line -> "${idx}_${line.startMs}_${line.text.take(12)}" }
                        ) { idx, line ->
                            if (line.isInstrumental) {
                                val isActive = idx == activeLineIndex
                                InstrumentalBreakRow(
                                    isActive = isActive,
                                    onClick = { onSeekTo(line.startMs.toLong()) }
                                )
                            } else {
                                val distance = if (activeLineIndex >= 0) idx - activeLineIndex else 0
                                val isActive = lyrics.sync != LyricSyncType.NONE && idx == activeLineIndex
                                val targetAlpha = when {
                                    lyrics.sync == LyricSyncType.NONE -> 0.90f
                                    isActive -> 1.0f
                                    distance < 0 -> (0.42f - (-distance - 1) * 0.08f).coerceAtLeast(0.18f)
                                    else -> (0.50f - (distance - 1) * 0.08f).coerceAtLeast(0.22f)
                                }
                                val targetScale = when {
                                    lyrics.sync == LyricSyncType.NONE -> 1.0f
                                    isActive -> 1.02f
                                    else -> 0.96f
                                }
                                val nextLine = lyrics.lines.getOrNull(idx + 1)

                                KaraokeLyricLineRow(
                                    line = line,
                                    nextLineStartMs = nextLine?.startMs,
                                    isActive = isActive,
                                    isPast = activeLineIndex >= 0 && idx < activeLineIndex,
                                    sync = lyrics.sync,
                                    wordSyncEnabled = wordSyncEnabled,
                                    clockMs = clockMs,
                                    targetAlpha = targetAlpha,
                                    targetScale = targetScale,
                                    onClick = {
                                        if (lyrics.sync != LyricSyncType.NONE) {
                                            lastManualScrollAt = 0L
                                            showResumePill = false
                                            onSeekTo(line.startMs.toLong())
                                        }
                                    }
                                )
                            }
                        }

                        if (!lyrics.creditName.isNullOrBlank()) {
                            item(key = "lyrics_credit") {
                                Text(
                                    text = "Lyrics provided by ${lyrics.creditName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showResumePill && activeLineIndex >= 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .clickable {
                        lastManualScrollAt = 0L
                        showResumePill = false
                        scope.launch {
                            listState.animateScrollToItem((activeLineIndex - 1).coerceAtLeast(0), scrollOffset = -60)
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Sync to current line",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun KaraokeLyricLineRow(
    line: LyricLine,
    nextLineStartMs: Int?,
    isActive: Boolean,
    isPast: Boolean,
    sync: LyricSyncType,
    wordSyncEnabled: Boolean,
    clockMs: Int,
    targetAlpha: Float,
    targetScale: Float,
    onClick: () -> Unit
) {
    val animAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(260),
        label = "line_alpha"
    )
    val animScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "line_scale"
    )
    val interactionSource = remember { MutableInteractionSource() }

    val styledText = if (isActive && wordSyncEnabled && sync != LyricSyncType.NONE) {
        buildSmoothLineAnnotatedString(
            line = line,
            nextLineStartMs = nextLineStartMs,
            sync = sync,
            clockMs = clockMs
        )
    } else {
        AnnotatedString(line.text)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            // Padding inside container + left-anchored transform avoids cutting off first/last letters when scaled
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
                transformOrigin = TransformOrigin(0f, 0.5f)
                alpha = animAlpha
            }
    ) {
        Text(
            text = styledText,
            fontSize = 25.sp,
            lineHeight = 35.sp,
            fontWeight = if (isActive || sync == LyricSyncType.NONE) FontWeight.Bold else FontWeight.SemiBold,
            color = when {
                isActive -> Color.White
                isPast -> Color.White.copy(alpha = 0.85f)
                else -> Color.White.copy(alpha = 0.85f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 6.dp)
        )
    }
}

private fun buildSmoothLineAnnotatedString(
    line: LyricLine,
    nextLineStartMs: Int?,
    sync: LyricSyncType,
    clockMs: Int
): AnnotatedString = buildAnnotatedString {
    val dimMain = Color.White.copy(alpha = 0.34f)
    val litMain = Color.White
    val dimBg = Color.White.copy(alpha = 0.24f)
    val litBg = Color.White.copy(alpha = 0.82f)

    if (sync == LyricSyncType.WORD && line.parts.isNotEmpty()) {
        for (part in line.parts) {
            val dur = part.durationMs.coerceAtLeast(90)
            val progress = ((clockMs - part.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val dimColor = if (part.isBg) dimBg else dimMain
            val litColor = if (part.isBg) litBg else litMain
            val size = if (part.isBg) 20.sp else 25.sp

            appendSweptSegment(
                text = part.text,
                progress = progress,
                dimColor = dimColor,
                litColor = litColor,
                fontSize = size
            )
        }
    } else {
        // Progressive word sweep for standard LRC (LINE-synced) tracks
        val lineEnd = when {
            line.durationMs > 250 -> line.startMs + line.durationMs
            nextLineStartMs != null && nextLineStartMs > line.startMs ->
                (nextLineStartMs - 120).coerceIn(line.startMs + 800, line.startMs + 7500)
            else -> line.startMs + 3800
        }
        val lineDur = (lineEnd - line.startMs).coerceAtLeast(600)
        val lineProgress = ((clockMs - line.startMs).toFloat() / lineDur.toFloat()).coerceIn(0f, 1f)
        appendSweptSegment(
            text = line.text,
            progress = lineProgress,
            dimColor = dimMain,
            litColor = litMain,
            fontSize = 25.sp
        )
    }
}

private fun AnnotatedString.Builder.appendSweptSegment(
    text: String,
    progress: Float,
    dimColor: Color,
    litColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    if (text.isEmpty()) return
    when {
        progress <= 0f -> {
            withStyle(SpanStyle(color = dimColor, fontSize = fontSize)) {
                append(text)
            }
        }
        progress >= 1f -> {
            withStyle(SpanStyle(color = litColor, fontSize = fontSize)) {
                append(text)
            }
        }
        else -> {
            val len = text.length
            val feather = 2.4f
            val cursor = progress * (len + feather)
            for (i in 0 until len) {
                val t = smoothStep(((cursor - i) / feather).coerceIn(0f, 1f))
                val c = lerp(dimColor, litColor, t)
                withStyle(SpanStyle(color = c, fontSize = fontSize)) {
                    append(text[i])
                }
            }
        }
    }
}

private fun smoothStep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun InstrumentalBreakRow(
    isActive: Boolean,
    onClick: () -> Unit
) {
    val alpha by animateFloatAsState(if (isActive) 0.95f else 0.25f, tween(300), label = "inst_a")
    val transition = rememberInfiniteTransition(label = "inst_dots")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "inst_p"
    )

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .alpha(alpha)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { i ->
            val wave = if (isActive) 0.55f + 0.45f * sin(pulse - i * 0.8f) else 0.5f
            Box(
                modifier = Modifier
                    .size((10f * wave + 2f).dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = wave))
            )
        }
    }
}
