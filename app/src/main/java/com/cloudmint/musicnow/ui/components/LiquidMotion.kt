package com.cloudmint.musicnow.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Apple iOS-inspired spring presets, rubber-band drag physics, fluid splash ripples,
 * and animated Liquid Glass surfaces & sliding droplet tabs.
 */
object LiquidSprings {
    val Bouncy: SpringSpec<Float> = spring(dampingRatio = 0.46f, stiffness = 340f)
    val Snappy: SpringSpec<Float> = spring(dampingRatio = 0.68f, stiffness = 440f)
    val Droplet: SpringSpec<Float> = spring(dampingRatio = 0.54f, stiffness = 330f)
    val Gentle: SpringSpec<Float> = spring(dampingRatio = 0.80f, stiffness = 300f)
}

/**
 * Classic iOS non-linear rubber-band resistance curve for overscroll / boundary drags.
 */
fun rubberBandOffset(rawDrag: Float, maxExtent: Float = 260f): Float {
    if (maxExtent <= 0f) return 0f
    val d = abs(rawDrag)
    val res = (1f - (1f / (d * 0.55f / maxExtent + 1f))) * maxExtent
    return if (rawDrag >= 0f) res else -res
}

/**
 * Translucent iOS-style Liquid Glass surface with subtle vertical glass depth and specular top rim.
 */
fun Modifier.animatedLiquidGlass(
    shape: Shape,
    tint: Color,
    highlightAlpha: Float = 0.28f,
    borderWidth: Dp = 0.9.dp,
    sheenAlpha: Float = 0f,
    animated: Boolean = false,
    durationMs: Int = 4600,
    glowTint: Color? = null
): Modifier = composed {
    val phase = if (animated && sheenAlpha > 0f) {
        val transition = rememberInfiniteTransition(label = "liquid_glass_flow")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "liquid_phase"
        )
        p
    } else 0f

    val rimColor = glowTint ?: Color.White
    val animTint by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(240),
        label = "liquid_tint"
    )

    this
        .clip(shape)
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val baseBrush = Brush.verticalGradient(
                colors = listOf(
                    animTint.copy(alpha = (animTint.alpha * 1.15f).coerceAtMost(0.96f)),
                    animTint
                )
            )
            drawOutline(outline = outline, brush = baseBrush)

            if (animated && sheenAlpha > 0f) {
                val travel = size.width * 1.8f
                val startX = -size.width * 0.4f + phase * travel
                val sheenBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = sheenAlpha),
                        Color.Transparent
                    ),
                    start = Offset(startX, 0f),
                    end = Offset(startX + size.width * 0.55f, size.height)
                )
                drawOutline(outline = outline, brush = sheenBrush)
            }
        }
        .drawWithContent {
            drawContent()
            val strokePx = borderWidth.toPx()
            if (strokePx > 0f && highlightAlpha > 0f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                val rimBrush = Brush.verticalGradient(
                    colors = listOf(
                        rimColor.copy(alpha = highlightAlpha),
                        rimColor.copy(alpha = highlightAlpha * 0.16f),
                        rimColor.copy(alpha = highlightAlpha * 0.34f)
                    )
                )
                drawOutline(
                    outline = outline,
                    brush = rimBrush,
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Calm translucent Liquid Glass styling with static specular top/bottom rim highlight.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color,
    highlightAlpha: Float = 0.28f,
    borderWidth: Dp = 0.9.dp
): Modifier = animatedLiquidGlass(
    shape = shape,
    tint = tint,
    highlightAlpha = highlightAlpha,
    borderWidth = borderWidth,
    sheenAlpha = 0f,
    animated = false
)

/**
 * Elastic iOS fluid squish (volume-preserving X/Y deformation + spring wobble) without color flash.
 */
fun Modifier.liquidPress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val compression = (1f - pressedScale).coerceIn(0.01f, 0.20f)
    val targetScaleX = if (pressed) 1f + compression * 0.42f else 1f
    val targetScaleY = if (pressed) 1f - compression * 0.90f else 1f

    val scaleXAnim by animateFloatAsState(
        targetValue = targetScaleX,
        animationSpec = LiquidSprings.Bouncy,
        label = "liquid_sx"
    )
    val scaleYAnim by animateFloatAsState(
        targetValue = targetScaleY,
        animationSpec = LiquidSprings.Bouncy,
        label = "liquid_sy"
    )

    graphicsLayer {
        scaleX = scaleXAnim
        scaleY = scaleYAnim
    }
}

/**
 * Reusable iOS animated Liquid Glass circular or custom-shaped button.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    shape: Shape = CircleShape,
    tint: Color = Color.Black.copy(alpha = 0.28f),
    highlightAlpha: Float = 0.26f,
    glowTint: Color? = null,
    pressedScale: Float = 0.88f,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .liquidPress(interactionSource, pressedScale)
            .animatedLiquidGlass(
                shape = shape,
                tint = tint,
                highlightAlpha = highlightAlpha,
                glowTint = glowTint,
                sheenAlpha = 0f,
                animated = false
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Sliding iOS 26-style Liquid Glass capsule that organically flows, stretches mid-flight,
 * and settles with damped spring bounce onto whichever tab is selected.
 */
@Composable
fun LiquidSlidingTabRow(
    selectedIndex: Int,
    itemCount: Int,
    modifier: Modifier = Modifier,
    containerModifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    capsuleShape: Shape = CircleShape,
    capsuleTint: Color = Color.White.copy(alpha = 0.22f),
    capsuleHighlightAlpha: Float = 0.55f,
    capsuleGlowTint: Color? = null,
    capsuleVerticalPadding: Dp = 3.dp,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(2.dp),
    content: @Composable RowScope.(registerTab: (index: Int, Modifier) -> Modifier) -> Unit
) {
    val density = LocalDensity.current
    val boundsX = remember { mutableStateMapOf<Int, Float>() }
    val boundsW = remember { mutableStateMapOf<Int, Float>() }

    val targetX = boundsX[selectedIndex] ?: 0f
    val targetW = boundsW[selectedIndex] ?: 0f

    val animX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = LiquidSprings.Droplet,
        label = "droplet_x"
    )
    val animW by animateFloatAsState(
        targetValue = targetW,
        animationSpec = LiquidSprings.Droplet,
        label = "droplet_w"
    )

    // Mid-flight stretch along the axis of motion like a real surface-tension droplet
    val flightDelta = abs(targetX - animX)
    val stretchFactor = (flightDelta / 90f).coerceIn(0f, 1f)
    val dropletScaleX = 1f + stretchFactor * 0.20f
    val dropletScaleY = 1f - stretchFactor * 0.13f

    Box(modifier = modifier.then(containerModifier)) {
        if (targetW > 0f && selectedIndex in 0 until itemCount) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(vertical = capsuleVerticalPadding)
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animX.roundToInt(), 0) }
                        .width(with(density) { animW.coerceAtLeast(1f).toDp() })
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = dropletScaleX
                            scaleY = dropletScaleY
                        }
                        .animatedLiquidGlass(
                            shape = capsuleShape,
                            tint = capsuleTint,
                            highlightAlpha = capsuleHighlightAlpha,
                            glowTint = capsuleGlowTint,
                            sheenAlpha = 0f,
                            animated = false
                        )
                )
            }
        }

        Row(
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = Alignment.CenterVertically
        ) {
            content { index, baseMod ->
                Modifier
                    .onGloballyPositioned { coords ->
                        boundsX[index] = coords.positionInParent().x
                        boundsW[index] = coords.size.width.toFloat()
                    }
                    .then(baseMod)
            }
        }
    }
}
