package com.cloudmint.musicnow.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.theme.LocalYtmTheme

@Composable
fun MusicCover(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp)
) {
    val ytm = LocalYtmTheme.current
    val ctx = LocalContext.current
    Box(
        modifier = modifier
            .clip(shape)
            .background(ytm.glassWeak),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = ytm.textFaint,
            modifier = Modifier.size(24.dp)
        )
        if (url.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(ctx)
                    .data(url)
                    .crossfade(220)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    val ytm = LocalYtmTheme.current
    Box(
        modifier = modifier
            .size(15.dp)
            .clip(RoundedCornerShape(3.5.dp))
            .background(ytm.textDim.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "E",
            color = ytm.bg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 10.sp
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicCardItem(
    card: MusicCard,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    cardWidth: Dp = 156.dp,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = if (card.isRound) CircleShape else RoundedCornerShape(ytm.preset.cardRadiusDp.dp)

    Column(
        modifier = modifier
            .let { if (cardWidth != Dp.Unspecified) it.width(cardWidth) else it }
            .liquidPress(interactionSource, 0.955f)
            .clip(RoundedCornerShape((ytm.preset.cardRadiusDp + 4).dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(4.dp),
        horizontalAlignment = if (card.isRound) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
        ) {
            MusicCover(
                url = card.bestThumbUrl(480),
                contentDescription = card.title,
                shape = shape,
                modifier = Modifier
                    .fillMaxSize()
                    .border(0.75.dp, Color.White.copy(alpha = 0.18f), shape)
            )
            if (!card.isRound) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(34.dp)
                        .animatedLiquidGlass(
                            shape = CircleShape,
                            tint = Color.Black.copy(alpha = 0.45f),
                            highlightAlpha = 0.36f
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            color = ytm.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (card.subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = card.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ytm.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRowItem(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    trackNumber: Int? = null,
    showAlbum: Boolean = false,
    onClick: () -> Unit,
    onLikeToggle: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val rowShape = RoundedCornerShape(ytm.preset.thumbRadiusDp.dp + 6.dp)
    val rowBg by animateColorAsState(
        targetValue = if (isCurrent) ytm.accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(250),
        label = "row_bg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .liquidPress(interactionSource, 0.98f)
            .then(
                if (isCurrent) {
                    Modifier.animatedLiquidGlass(
                        shape = rowShape,
                        tint = rowBg,
                        highlightAlpha = 0.30f,
                        glowTint = ytm.accent
                    )
                } else {
                    Modifier
                        .clip(rowShape)
                        .background(rowBg)
                }
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onMoreClick
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (trackNumber != null) {
            Box(
                modifier = Modifier.width(30.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrent) {
                    PlayingEqualizerBars(isPlaying = isPlaying, color = ytm.accent)
                } else {
                    Text(
                        text = trackNumber.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ytm.textDim
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        } else {
            Box(modifier = Modifier.size(48.dp)) {
                MusicCover(
                    url = track.bestThumbUrl(240),
                    contentDescription = track.title,
                    shape = RoundedCornerShape(ytm.preset.thumbRadiusDp.dp),
                    modifier = Modifier.fillMaxSize()
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(ytm.preset.thumbRadiusDp.dp))
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayingEqualizerBars(isPlaying = isPlaying, color = ytm.accent)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrent) ytm.accent else ytm.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.explicit) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            Spacer(Modifier.height(2.dp))
            val subParts = buildList {
                add(track.artistLine())
                if (showAlbum && !track.album?.name.isNullOrBlank()) {
                    add(track.album!!.name)
                }
                track.plays?.takeIf { it.isNotBlank() }?.let { add("$it plays") }
            }
            Text(
                text = subParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = ytm.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val downloadedIds by DownloadManager.downloadedIds.collectAsState()
        val downloadStates by DownloadManager.downloadStates.collectAsState()
        val isDownloaded = track.id in downloadedIds
        val dlState = downloadStates[track.id]

        if (dlState != null) {
            Spacer(Modifier.width(6.dp))
            if (dlState.progress != null) {
                CircularProgressIndicator(
                    progress = { dlState.progress.coerceAtLeast(0.02f) },
                    color = ytm.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                CircularProgressIndicator(color = ytm.accent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            }
        } else if (isDownloaded) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = "Downloaded",
                tint = ytm.accent,
                modifier = Modifier.size(15.dp)
            )
        }

        val dur = track.durationFormatted()
        if (dur.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = dur,
                style = MaterialTheme.typography.bodySmall,
                color = ytm.textFaint
            )
        }

        val likeInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(36.dp)
                .liquidPress(likeInteraction, 0.84f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = likeInteraction,
                    indication = null,
                    onClick = onLikeToggle
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isLiked) "Unlike" else "Like",
                tint = if (isLiked) Color(0xFFFF3048) else ytm.text.copy(alpha = 0.78f),
                modifier = Modifier.size(19.dp)
            )
        }

        val moreInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(36.dp)
                .liquidPress(moreInteraction, 0.84f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = moreInteraction,
                    indication = null,
                    onClick = onMoreClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Options",
                tint = ytm.text.copy(alpha = 0.78f),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
fun PlayingEqualizerBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val heights = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "eq_bars")
        val h1 by transition.animateFloat(
            initialValue = 0.3f, targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1"
        )
        val h2 by transition.animateFloat(
            initialValue = 0.9f, targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "b2"
        )
        val h3 by transition.animateFloat(
            initialValue = 0.4f, targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "b3"
        )
        listOf(h1, h2, h3)
    } else {
        listOf(0.45f, 0.7f, 0.35f)
    }

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((15f * frac).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun ActionPill(
    label: String,
    icon: ImageVector? = null,
    primary: Boolean = false,
    fullWidth: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val bg = if (primary) ytm.text.copy(alpha = 0.92f) else ytm.glassMedium
    val fg = if (primary) (if (ytm.isLight) Color.White else Color(0xFF101014)) else ytm.text

    Row(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .liquidPress(interactionSource, 0.94f)
            .animatedLiquidGlass(
                shape = CircleShape,
                tint = bg,
                highlightAlpha = if (primary) 0.44f else 0.28f,
                glowTint = if (primary) Color.White else ytm.accent
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (fullWidth) 12.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) ytm.chipSelectedFill else ytm.glassWeak,
        animationSpec = tween(200),
        label = "chip_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) ytm.chipSelectedText else ytm.text,
        animationSpec = tween(200),
        label = "chip_fg"
    )
    val chipShape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .liquidPress(interactionSource, 0.92f)
            .animatedLiquidGlass(
                shape = chipShape,
                tint = bg,
                highlightAlpha = if (selected) 0.40f else 0.22f,
                glowTint = if (selected) ytm.accent else null
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun ShelfHeader(
    title: String,
    strapline: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val ytm = LocalYtmTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!strapline.isNullOrBlank()) {
                Text(
                    text = strapline.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = ytm.textDim,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = ytm.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun SkeletonFeed(modifier: Modifier = Modifier) {
    val ytm = LocalYtmTheme.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer_x"
    )
    val brush = Brush.linearGradient(
        colors = listOf(ytm.glassWeak, ytm.glassMedium, ytm.glassWeak),
        start = Offset(x, 0f),
        end = Offset(x + 300f, 180f)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(4) {
                Box(
                    modifier = Modifier
                        .size(width = 76.dp, height = 34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(brush)
                )
            }
        }
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(width = 160.dp, height = 24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(brush)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(146.dp)
                                    .clip(RoundedCornerShape(ytm.preset.cardRadiusDp.dp))
                                    .background(brush)
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 110.dp, height = 14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(brush)
                            )
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(4) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(brush)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 180.dp, height = 14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(brush)
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 120.dp, height = 12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(brush)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val ytm = LocalYtmTheme.current
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = isRefreshing,
                containerColor = ytm.menuFill,
                color = ytm.accent,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        content = content
    )
}

@Composable
fun AccountAvatar(
    isSignedIn: Boolean,
    name: String,
    avatarUrl: String?,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val ctx = LocalContext.current
    var imageLoaded by remember(avatarUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .animatedLiquidGlass(
                shape = CircleShape,
                tint = if (isSignedIn) ytm.accent.copy(alpha = 0.22f) else ytm.glassWeak,
                highlightAlpha = if (isSignedIn) 0.60f else 0.24f,
                borderWidth = if (isSignedIn) 1.3.dp else 0.8.dp,
                glowTint = if (isSignedIn) ytm.accent else null
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!isSignedIn) {
            Icon(
                imageVector = Icons.Rounded.PersonOutline,
                contentDescription = "Sign in",
                tint = ytm.textDim,
                modifier = Modifier.size(size * 0.54f)
            )
        } else {
            if (!imageLoaded) {
                Text(
                    text = name.trim().firstOrNull()?.uppercase() ?: "Y",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.42f).sp
                    ),
                    color = ytm.accent
                )
            }
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(avatarUrl)
                        .crossfade(200)
                        .build(),
                    contentDescription = name.ifBlank { "Account" },
                    contentScale = ContentScale.Crop,
                    onSuccess = { imageLoaded = true },
                    onError = { imageLoaded = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }
    }
}
