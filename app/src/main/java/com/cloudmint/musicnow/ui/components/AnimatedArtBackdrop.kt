package com.cloudmint.musicnow.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.cloudmint.musicnow.theme.BgStyle
import com.cloudmint.musicnow.theme.LocalYtmTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hardware-accelerated Kawarp-inspired animated backdrop from ytm-rs.
 * Smoothly blends cover-extracted palette blobs with drifting orbital motion at 60fps.
 */
@Composable
fun AnimatedArtBackdrop(
    paletteColors: List<Color>,
    bgStyle: BgStyle,
    animated: Boolean,
    isPlaying: Boolean,
    isNowPlaying: Boolean,
    brightness: Float = 1.0f,
    speedMultiplier: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val baseColor = if (isNowPlaying) ytm.preset.darkBg else ytm.bg

    val c1 by animateColorAsState(
        paletteColors.getOrElse(0) { ytm.accent },
        tween(1200),
        label = "blob1"
    )
    val c2 by animateColorAsState(
        paletteColors.getOrElse(1) { ytm.accent.copy(alpha = 0.7f) },
        tween(1400),
        label = "blob2"
    )
    val c3 by animateColorAsState(
        paletteColors.getOrElse(2) { Color(0xFF20183A) },
        tween(1600),
        label = "blob3"
    )

    if (bgStyle == BgStyle.SOLID || (ytm.isLight && !isNowPlaying)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(baseColor)
        ) {
            if (ytm.isLight && !isNowPlaying && bgStyle != BgStyle.SOLID) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(c1.copy(alpha = 0.08f), Color.Transparent)
                        )
                    )
                }
            }
        }
        return
    }

    val shouldAnimate = animated && bgStyle == BgStyle.KAWARP && (isPlaying || isNowPlaying)
    val phase = if (shouldAnimate) {
        val periodMs = (18_000f / speedMultiplier.coerceIn(0.4f, 3.0f)).toInt()
        val transition = rememberInfiniteTransition(label = "kawarp")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        p
    } else {
        0.7f
    }

    val strength = (if (isNowPlaying) ytm.preset.npDim else ytm.preset.pageDim) * brightness.coerceIn(0.3f, 1.6f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (bgStyle == BgStyle.ACCENT_GRADIENT) {
            val topTint = c1.copy(alpha = (0.28f * strength).coerceIn(0.05f, 0.55f))
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(topTint, Color.Transparent),
                    center = Offset(w * 0.25f, h * 0.12f),
                    radius = maxOf(w, h) * 0.85f
                )
            )
            return@Canvas
        }

        // Kawarp multi-blob orbital aurora
        val a1 = (0.58f * strength).coerceIn(0.10f, 0.88f)
        val a2 = (0.48f * strength).coerceIn(0.08f, 0.80f)
        val a3 = (0.42f * strength).coerceIn(0.08f, 0.72f)

        val p1 = Offset(
            x = w * (0.28f + 0.22f * cos(phase)),
            y = h * (0.24f + 0.16f * sin(phase * 1.1f))
        )
        val p2 = Offset(
            x = w * (0.76f + 0.20f * sin(phase * 0.9f + 1.4f)),
            y = h * (0.42f + 0.22f * cos(phase * 0.8f + 0.5f))
        )
        val p3 = Offset(
            x = w * (0.45f + 0.25f * cos(phase * 0.7f + 3.1f)),
            y = h * (0.78f + 0.15f * sin(phase * 1.2f + 2.2f))
        )

        val r1 = maxOf(w, h) * 0.78f
        val r2 = maxOf(w, h) * 0.72f
        val r3 = maxOf(w, h) * 0.68f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = a1), c1.copy(alpha = a1 * 0.35f), Color.Transparent),
                center = p1,
                radius = r1
            ),
            radius = r1,
            center = p1
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = a2), c2.copy(alpha = a2 * 0.3f), Color.Transparent),
                center = p2,
                radius = r2
            ),
            radius = r2,
            center = p2
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3.copy(alpha = a3), c3.copy(alpha = a3 * 0.25f), Color.Transparent),
                center = p3,
                radius = r3
            ),
            radius = r3,
            center = p3
        )

        // Subtle scrim at bottom for contrast
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = if (isNowPlaying) 0.15f else 0.12f),
                    Color.Black.copy(alpha = if (isNowPlaying) 0.38f else 0.52f)
                )
            )
        )
    }
}

/**
 * Subtle audio visualizer bar strip at bottom of Now Playing, matching ytm-rs `visualizer()`.
 */
@Composable
fun VisualizerStrip(
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val barCount = 24
    val transition = rememberInfiniteTransition(label = "viz")
    val tick by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "viz_tick"
    )

    Canvas(modifier = modifier) {
        if (!isPlaying) return@Canvas
        val gap = 4f
        val barW = ((size.width - gap * (barCount + 1)) / barCount).coerceAtLeast(2f)
        val maxH = size.height
        val barColor = accent.copy(alpha = 0.28f)
        for (i in 0 until barCount) {
            val wave = 0.5f + 0.5f * sin(tick * (1.2f + (i % 4) * 0.35f) + i * 0.65f)
            val env = 0.35f + 0.65f * sin((i.toFloat() / (barCount - 1)) * PI.toFloat())
            val h = (maxH * wave * env).coerceAtLeast(3f)
            val x = gap + i * (barW + gap)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, size.height - h),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}
