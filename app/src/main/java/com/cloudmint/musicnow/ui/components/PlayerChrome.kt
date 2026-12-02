package com.cloudmint.musicnow.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.CoverShape
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.NavRoute

@Composable
fun YtmTopBar(
    currentRoute: NavRoute,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onLogoClick: () -> Unit,
    onAccountClick: () -> Unit,
    onSettingsClick: () -> Unit,
    isSignedIn: Boolean = false,
    accountName: String = "",
    accountAvatarUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canGoBack) {
            LiquidGlassButton(
                onClick = onBack,
                size = 36.dp,
                tint = ytm.surface.copy(alpha = 0.72f),
                highlightAlpha = if (ytm.isLight) 0.22f else 0.30f,
                glowTint = if (ytm.isLight) ytm.text.copy(alpha = 0.24f) else null
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ytm.text,
                    modifier = Modifier.size(19.dp)
                )
            }
        } else {
            // ytm-rs signature red play-disc logo + MusicNow wordmark
            val logoInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .liquidPress(logoInteraction, 0.94f)
                    .clip(CircleShape)
                    .clickable(interactionSource = logoInteraction, indication = null, onClick = onLogoClick)
                    .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3048)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(17.dp)
                            .border(1.4.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Music",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp),
                    color = ytm.text
                )
                Text(
                    text = "Now",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp),
                    color = ytm.accent
                )
            }
        }

        Spacer(Modifier.weight(1f))

        if (currentRoute !is NavRoute.Settings) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val avatarInteraction = remember { MutableInteractionSource() }
                AccountAvatar(
                    isSignedIn = isSignedIn,
                    name = accountName,
                    avatarUrl = accountAvatarUrl,
                    size = 34.dp,
                    modifier = Modifier
                        .liquidPress(avatarInteraction, 0.90f)
                        .clickable(interactionSource = avatarInteraction, indication = null, onClick = onAccountClick)
                )

                LiquidGlassButton(
                    onClick = onSettingsClick,
                    size = 34.dp,
                    tint = ytm.surface.copy(alpha = 0.72f),
                    highlightAlpha = if (ytm.isLight) 0.22f else 0.30f,
                    glowTint = if (ytm.isLight) ytm.text.copy(alpha = 0.24f) else null
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = ytm.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingMiniPlayer(
    track: Track,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val scope = rememberCoroutineScope()
    val likedIds by LocalStore.likedIds.collectAsState()
    val isLiked = track.id in likedIds
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val barRadius = ytm.preset.barRadiusDp.dp
    val dragOffsetY = remember { Animatable(0f) }

    val discSpin = if (ytm.preset.coverShape == CoverShape.RECORD && isPlaying) {
        val transition = rememberInfiniteTransition(label = "mini_disc")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
            label = "mini_deg"
        )
        deg
    } else 0f

    val borderGlow by animateColorAsState(
        targetValue = if (isPlaying) ytm.accent.copy(alpha = 0.44f) else ytm.glassWeak,
        animationSpec = tween(400),
        label = "mini_border_glow"
    )
    val playBtnScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.04f else 1f,
        animationSpec = LiquidSprings.Bouncy,
        label = "mini_play_scale"
    )
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .graphicsLayer {
                translationY = rubberBandOffset(dragOffsetY.value, 90f)
            }
            .liquidPress(cardInteraction, 0.985f)
            .shadow(
                elevation = if (isPlaying) 18.dp else 12.dp,
                shape = RoundedCornerShape(barRadius),
                ambientColor = if (isPlaying) ytm.accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.5f),
                spotColor = if (isPlaying) ytm.accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.5f)
            )
            .animatedLiquidGlass(
                shape = RoundedCornerShape(barRadius),
                tint = ytm.barFill,
                highlightAlpha = if (ytm.isLight) 0.48f else 0.30f,
                glowTint = if (isPlaying) ytm.accent else null
            )
            .border(1.dp, borderGlow, RoundedCornerShape(barRadius))
            .pointerInput(Unit) {
                var rawSum = 0f
                detectVerticalDragGestures(
                    onDragStart = { rawSum = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        rawSum += dragAmount
                        scope.launch { dragOffsetY.snapTo(rawSum) }
                    },
                    onDragEnd = {
                        val didExpand = rawSum < -48f
                        scope.launch {
                            dragOffsetY.animateTo(0f, LiquidSprings.Bouncy)
                        }
                        if (didExpand) onExpand()
                    },
                    onDragCancel = {
                        scope.launch { dragOffsetY.animateTo(0f, LiquidSprings.Bouncy) }
                    }
                )
            }
            .clickable(interactionSource = cardInteraction, indication = null, onClick = onExpand)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ytm-rs signature edge progress hairline
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(ytm.glassWeak)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(ytm.accent)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val thumbShape = if (ytm.preset.coverShape == CoverShape.RECORD) {
                    CircleShape
                } else {
                    RoundedCornerShape(ytm.preset.thumbRadiusDp.dp)
                }
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 4 })
                    },
                    contentKey = { it.id },
                    label = "mini_track_transition",
                    modifier = Modifier.weight(1f)
                ) { activeTrack ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MusicCover(
                            url = activeTrack.bestThumbUrl(240),
                            contentDescription = activeTrack.title,
                            shape = thumbShape,
                            modifier = Modifier
                                .size(44.dp)
                                .rotate(discSpin)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTrack.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = ytm.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeTrack.artistLine(),
                                style = MaterialTheme.typography.bodySmall,
                                color = ytm.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val likeScale by animateFloatAsState(
                    targetValue = if (isLiked) 1.12f else 1f,
                    animationSpec = LiquidSprings.Bouncy,
                    label = "mini_like_scale"
                )
                LiquidGlassButton(
                    onClick = { LocalStore.toggleLike(track) },
                    size = 34.dp,
                    tint = if (isLiked) Color(0xFFFF3048).copy(alpha = 0.18f) else ytm.surface.copy(alpha = 0.65f),
                    highlightAlpha = if (isLiked) 0.42f else 0.24f,
                    glowTint = if (isLiked) Color(0xFFFF3048) else if (ytm.isLight) ytm.text.copy(alpha = 0.22f) else null
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) Color(0xFFFF3048) else ytm.text,
                        modifier = Modifier
                            .size(18.dp)
                            .scale(likeScale)
                    )
                }

                Spacer(Modifier.width(6.dp))
                val miniPlayInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .scale(playBtnScale)
                        .liquidPress(miniPlayInteraction, 0.88f)
                        .animatedLiquidGlass(
                            shape = CircleShape,
                            tint = ytm.text.copy(alpha = 0.94f),
                            highlightAlpha = 0.45f,
                            glowTint = if (isPlaying) ytm.accent else Color.White
                        )
                        .clickable(
                            interactionSource = miniPlayInteraction,
                            indication = null,
                            onClick = { PlayerManager.togglePlayPause() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val iconTint = if (ytm.isLight) Color.White else Color(0xFF101014)
                    if (isBuffering) {
                        CircularProgressIndicator(
                            color = iconTint,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))
                LiquidGlassButton(
                    onClick = { PlayerManager.skipNext() },
                    size = 34.dp,
                    tint = ytm.surface.copy(alpha = 0.65f),
                    highlightAlpha = 0.24f,
                    glowTint = if (ytm.isLight) ytm.text.copy(alpha = 0.22f) else null
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = ytm.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun YtmBottomNavBar(
    currentRoute: NavRoute,
    onSelectTab: (NavRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val tabs = listOf(
        Triple(NavRoute.Home, "Home", Icons.Rounded.Home),
        Triple(NavRoute.Explore, "Explore", Icons.Rounded.Explore),
        Triple(NavRoute.Search, "Search", Icons.Rounded.Search),
        Triple(NavRoute.Library, "Library", Icons.Rounded.LibraryMusic)
    )
    val selectedIdx = tabs.indexOfFirst { (route, _, _) ->
        currentRoute == route ||
            (route == NavRoute.Explore && currentRoute is NavRoute.Mood) ||
            (route == NavRoute.Library && currentRoute is NavRoute.LocalPlaylist)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ytm.surface.copy(alpha = if (ytm.isLight) 0.90f else 0.84f))
    ) {
        HorizontalDivider(thickness = 0.75.dp, color = Color.White.copy(alpha = if (ytm.isLight) 0.35f else 0.14f))
        LiquidSlidingTabRow(
            selectedIndex = selectedIdx,
            itemCount = tabs.size,
            fillWidth = true,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            capsuleShape = RoundedCornerShape(16.dp),
            capsuleTint = ytm.navSelectedFill,
            capsuleHighlightAlpha = 0.45f,
            capsuleGlowTint = ytm.accent,
            capsuleVerticalPadding = 2.dp,
            horizontalArrangement = Arrangement.SpaceAround
        ) { registerTab ->
            tabs.forEachIndexed { idx, (route, label, icon) ->
                val selected = idx == selectedIdx
                NavTabItem(
                    label = label,
                    icon = icon,
                    selected = selected,
                    onClick = { onSelectTab(route) },
                    modifier = registerTab(idx, Modifier.weight(1f))
                )
            }
        }
    }
}

@Composable
private fun NavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val navInteraction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.95f,
        animationSpec = LiquidSprings.Bouncy,
        label = "nav_scale"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) ytm.text else ytm.textDim,
        animationSpec = tween(200),
        label = "nav_fg"
    )

    Column(
        modifier = modifier
            .liquidPress(navInteraction, 0.90f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = navInteraction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier
                .size(21.dp)
                .scale(scale)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = fg
        )
    }
}
