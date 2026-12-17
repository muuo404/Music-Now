package com.cloudmint.musicnow.ui.screens

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimationRepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.cloudmint.musicnow.R
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.ui.components.DownloadChoiceDialog
import com.cloudmint.musicnow.ui.components.rememberDownloadChooserState
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.StreamResolver
import com.cloudmint.musicnow.model.AudioQualityPref
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.model.VideoQualityPref
import com.cloudmint.musicnow.player.AudioEqualizer
import com.cloudmint.musicnow.player.EqPreset
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.player.RepeatMode
import com.cloudmint.musicnow.theme.CoverShape
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.components.AnimatedArtBackdrop
import com.cloudmint.musicnow.ui.components.ExplicitBadge
import com.cloudmint.musicnow.ui.components.FilterChipPill
import com.cloudmint.musicnow.ui.components.KaraokeLyricsView
import com.cloudmint.musicnow.ui.components.LiquidGlassButton
import com.cloudmint.musicnow.ui.components.LiquidSlidingTabRow
import com.cloudmint.musicnow.ui.components.LiquidSprings
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.TrackRowItem
import com.cloudmint.musicnow.ui.components.VisualizerStrip
import com.cloudmint.musicnow.ui.components.animatedLiquidGlass
import com.cloudmint.musicnow.ui.components.liquidGlass
import com.cloudmint.musicnow.ui.components.liquidPress
import com.cloudmint.musicnow.ui.components.rubberBandOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class NowPlayingTab(val label: String) {
    ART("Art"),
    VIDEO("Video"),
    LYRICS("Lyrics"),
    UP_NEXT("Up next")
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun NowPlayingScreen(
    onDismiss: () -> Unit,
    onOpenDownloads: () -> Unit,
    onNavigateTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val ctx = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val prefs by LocalStore.appPrefs.collectAsState()
    val track by PlayerManager.currentTrack.collectAsState()
    val queue by PlayerManager.queue.collectAsState()
    val currentIndex by PlayerManager.currentIndex.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()
    val isBuffering by PlayerManager.isBuffering.collectAsState()
    val positionMs by PlayerManager.positionMs.collectAsState()
    val durationMs by PlayerManager.durationMs.collectAsState()
    val isShuffle by PlayerManager.isShuffle.collectAsState()
    val repeatMode by PlayerManager.repeatMode.collectAsState()
    val paletteColors by PlayerManager.paletteColors.collectAsState()
    val lyricsSources by PlayerManager.lyricsSources.collectAsState()
    val selectedLyricsIdx by PlayerManager.selectedLyricsIndex.collectAsState()
    val lyricsLoading by PlayerManager.lyricsLoading.collectAsState()
    val streamInfo by PlayerManager.streamInfo.collectAsState()
    val sleepMinutesLeft by PlayerManager.sleepTimerMinutesLeft.collectAsState()
    val videoMode by PlayerManager.videoMode.collectAsState()
    val fullscreenVideoBg by PlayerManager.fullscreenVideo.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()

    var activeTab by remember {
        mutableStateOf(if (PlayerManager.preferredVideoMode.value && videoMode) NowPlayingTab.VIDEO else NowPlayingTab.ART)
    }
    var hideFullscreenChrome by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }

    // Interactive iOS-style rubber-band vertical sheet drag
    val sheetOffsetY = remember { Animatable(0f) }

    LaunchedEffect(track?.id, videoMode) {
        if (videoMode && (activeTab == NowPlayingTab.ART || activeTab == NowPlayingTab.VIDEO)) {
            activeTab = NowPlayingTab.VIDEO
        } else if (!videoMode && activeTab == NowPlayingTab.VIDEO) {
            activeTab = NowPlayingTab.ART
            hideFullscreenChrome = false
        }
    }

    val current = track ?: return
    val showFullBgVideo = videoMode && fullscreenVideoBg
    val currentSheetDrag = sheetOffsetY.value
    val sheetScale = (1f - (currentSheetDrag.coerceAtLeast(0f) / 2600f)).coerceIn(0.92f, 1f)
    val sheetCornerRadius = (currentSheetDrag.coerceAtLeast(0f) / 9f).coerceIn(0f, 30f).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = if (currentSheetDrag >= 0f) currentSheetDrag else rubberBandOffset(currentSheetDrag, 90f)
                scaleX = sheetScale
                scaleY = sheetScale
                clip = currentSheetDrag > 2f
                shape = RoundedCornerShape(sheetCornerRadius)
            }
            .background(if (showFullBgVideo) Color.Black else ytm.preset.darkBg)
    ) {
        if (showFullBgVideo) {
            TexturePlayerSurface(
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { hideFullscreenChrome = !hideFullscreenChrome }
                        )
                    }
            )
            // Legibility gradient scrim over full-phone video
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = if (hideFullscreenChrome) 0.14f else 0.56f),
                                Color.Black.copy(alpha = if (hideFullscreenChrome) 0.05f else 0.22f),
                                Color.Black.copy(alpha = if (hideFullscreenChrome) 0.16f else 0.72f)
                            )
                        )
                    )
            )
        } else {
            AnimatedArtBackdrop(
                paletteColors = paletteColors,
                bgStyle = ytm.preset.npBgStyle,
                animated = prefs.animatedBg,
                isPlaying = isPlaying,
                isNowPlaying = true,
                brightness = prefs.bgBrightness,
                speedMultiplier = ytm.preset.bgSpeed
            )
        }

        if (prefs.showVisualizer && activeTab == NowPlayingTab.ART) {
            VisualizerStrip(
                isPlaying = isPlaying,
                accent = ytm.accent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(64.dp)
            )
        }

        AnimatedVisibility(
            visible = !(showFullBgVideo && hideFullscreenChrome),
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar with iOS sheet drag handle, Liquid Glass Art | Video | Lyrics | Up next pill tabs, and menu
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dy ->
                                    uiScope.launch {
                                        sheetOffsetY.snapTo((sheetOffsetY.value + dy).coerceAtLeast(-120f))
                                    }
                                },
                                onDragEnd = {
                                    uiScope.launch {
                                        if (sheetOffsetY.value > 220f) {
                                            sheetOffsetY.animateTo(1600f, tween(210))
                                            onDismiss()
                                        } else {
                                            sheetOffsetY.animateTo(0f, LiquidSprings.Bouncy)
                                        }
                                    }
                                },
                                onDragCancel = {
                                    uiScope.launch { sheetOffsetY.animateTo(0f, LiquidSprings.Bouncy) }
                                }
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val closeInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onDismiss,
                        interactionSource = closeInteraction,
                        modifier = Modifier
                            .size(38.dp)
                            .liquidPress(closeInteraction, 0.88f)
                            .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.28f), highlightAlpha = 0.30f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    // Morphing sliding Liquid Glass droplet tabs
                    LiquidSlidingTabRow(
                        selectedIndex = NowPlayingTab.entries.indexOf(activeTab),
                        itemCount = NowPlayingTab.entries.size,
                        containerModifier = Modifier
                            .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.30f), highlightAlpha = 0.30f)
                            .padding(horizontal = 4.dp),
                        capsuleShape = CircleShape,
                        capsuleTint = Color.White.copy(alpha = 0.22f),
                        capsuleHighlightAlpha = 0.50f,
                        capsuleGlowTint = ytm.accent,
                        capsuleVerticalPadding = 4.dp,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) { registerTab ->
                        NowPlayingTab.entries.forEachIndexed { idx, tab ->
                            val selected = activeTab == tab
                            val tabInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = registerTab(
                                    idx,
                                    Modifier
                                        .liquidPress(tabInteraction, 0.92f)
                                        .clip(CircleShape)
                                        .clickable(interactionSource = tabInteraction, indication = null) {
                                            activeTab = tab
                                            when (tab) {
                                                NowPlayingTab.VIDEO -> {
                                                    PlayerManager.setVideoMode(true)
                                                    hideFullscreenChrome = false
                                                }
                                                NowPlayingTab.ART -> {
                                                    hideFullscreenChrome = false
                                                    PlayerManager.setVideoMode(false)
                                                }
                                                else -> Unit
                                            }
                                        }
                                        .padding(horizontal = 13.dp, vertical = 8.dp)
                                )
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    val menuInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = { onTrackMenu(current) },
                        interactionSource = menuInteraction,
                        modifier = Modifier
                            .size(38.dp)
                            .liquidPress(menuInteraction, 0.88f)
                            .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.28f), highlightAlpha = 0.30f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Track options",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val enterSlide = slideInHorizontally(
                            spring(dampingRatio = 0.78f, stiffness = 380f)
                        ) { w -> if (forward) w / 9 else -w / 9 }
                        val exitSlide = slideOutHorizontally(tween(180)) { w ->
                            if (forward) -w / 14 else w / 14
                        }
                        (fadeIn(tween(220)) + enterSlide + scaleIn(initialScale = 0.985f, animationSpec = tween(220))) togetherWith
                            (fadeOut(tween(150)) + exitSlide + scaleOut(targetScale = 0.985f, animationSpec = tween(150)))
                    },
                    label = "np_tab",
                    modifier = Modifier.weight(1f)
                ) { tab ->
                    when (tab) {
                        NowPlayingTab.ART, NowPlayingTab.VIDEO -> {
                            ArtPlayerBody(
                                track = current,
                                showVideo = tab == NowPlayingTab.VIDEO,
                                fullscreenVideoBg = showFullBgVideo,
                                onToggleFullscreenBg = {
                                    PlayerManager.setFullscreenVideo(!fullscreenVideoBg)
                                    hideFullscreenChrome = false
                                },
                                onTapFullscreenBgSurface = { hideFullscreenChrome = !hideFullscreenChrome },
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                isLiked = current.id in likedIds,
                                positionMs = positionMs,
                                durationMs = durationMs,
                                isShuffle = isShuffle,
                                repeatMode = repeatMode,
                                streamInfo = streamInfo,
                                sleepMinutesLeft = sleepMinutesLeft,
                                onArtistClick = {
                                    current.artists.firstOrNull { it.id != null }?.id?.let { artId ->
                                        onDismiss()
                                        onNavigateTarget(BrowseTarget.Artist(artId))
                                    }
                                },
                                onDragSheetDelta = { dy ->
                                    uiScope.launch {
                                        sheetOffsetY.snapTo((sheetOffsetY.value + dy).coerceAtLeast(-100f))
                                    }
                                },
                                onDragSheetRelease = {
                                    uiScope.launch {
                                        if (sheetOffsetY.value > 220f) {
                                            sheetOffsetY.animateTo(1600f, tween(210))
                                            onDismiss()
                                        } else {
                                            sheetOffsetY.animateTo(0f, LiquidSprings.Bouncy)
                                        }
                                    }
                                },
                                onOpenLyrics = { activeTab = NowPlayingTab.LYRICS },
                                onOpenQueue = { activeTab = NowPlayingTab.UP_NEXT },
                                onOpenDownloads = onOpenDownloads,
                                onOpenAudioSheet = { showAudioSheet = true }
                            )
                        }

                    NowPlayingTab.LYRICS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Compact song header strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicCover(
                                    url = current.bestThumbUrl(240),
                                    contentDescription = current.title,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = current.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = current.artistLine(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { LocalStore.toggleLike(current) }) {
                                    Icon(
                                        imageVector = if (current.id in likedIds) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Like",
                                        tint = if (current.id in likedIds) Color(0xFFFF3048) else Color.White.copy(alpha = 0.75f)
                                    )
                                }
                            }

                            KaraokeLyricsView(
                                sources = lyricsSources,
                                selectedIndex = selectedLyricsIdx,
                                loading = lyricsLoading,
                                positionMs = positionMs,
                                isPlaying = isPlaying,
                                wordSyncEnabled = prefs.karaokeWordSync,
                                offsetMs = prefs.lyricOffsetMs,
                                onSelectSource = { PlayerManager.selectLyricsSource(it) },
                                onSeekTo = { PlayerManager.seekTo(it) },
                                modifier = Modifier.weight(1f)
                            )

                            CompactTransportStrip(
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                positionMs = positionMs,
                                durationMs = durationMs
                            )
                        }
                    }

                    NowPlayingTab.UP_NEXT -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            item(key = "q_hdr") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Up next (${queue.size})",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Tap to play",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                                }
                            }
                            itemsIndexed(queue, key = { idx, t -> "np_q_${idx}_${t.id}" }) { idx, qTrack ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        TrackRowItem(
                                            track = qTrack,
                                            isCurrent = idx == currentIndex,
                                            isPlaying = isPlaying,
                                            isLiked = qTrack.id in likedIds,
                                            onClick = { PlayerManager.playQueue(queue, idx) },
                                            onLikeToggle = { LocalStore.toggleLike(qTrack) },
                                            onMoreClick = { onTrackMenu(qTrack) }
                                        )
                                    }
                                    if (idx > 0) {
                                        IconButton(
                                            onClick = { PlayerManager.moveQueueItem(idx, idx - 1) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowUpward,
                                                contentDescription = "Move up",
                                                tint = Color.White.copy(alpha = 0.55f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    if (idx < queue.lastIndex) {
                                        IconButton(
                                            onClick = { PlayerManager.moveQueueItem(idx, idx + 1) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDownward,
                                                contentDescription = "Move down",
                                                tint = Color.White.copy(alpha = 0.55f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { PlayerManager.removeFromQueue(idx) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove",
                                            tint = Color.White.copy(alpha = 0.55f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // Minimal floating restore-controls button when chrome is hidden in Fullscreen Video mode
        AnimatedVisibility(
            visible = showFullBgVideo && hideFullscreenChrome,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.45f), highlightAlpha = 0.35f)
                    .clickable {
                        PlayerManager.setFullscreenVideo(false)
                        hideFullscreenChrome = false
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FullscreenExit,
                    contentDescription = "Normal video view",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Normal",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }
    }

    if (showAudioSheet) {
        SoundAndEqSheet(onDismiss = { showAudioSheet = false })
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun TexturePlayerSurface(
    resizeMode: Int,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    AndroidView(
        modifier = modifier,
        factory = { viewCtx ->
            val inflated = LayoutInflater.from(viewCtx).inflate(R.layout.player_texture_view, null, false)
            (inflated as PlayerView).apply {
                useController = false
                this.resizeMode = resizeMode
                setKeepContentOnPlayerReset(true)
                player = PlayerManager.getOrCreatePlayer(viewCtx)
            }
        },
        update = { pv ->
            if (pv.resizeMode != resizeMode) {
                pv.resizeMode = resizeMode
            }
            val p = PlayerManager.getOrCreatePlayer(ctx)
            if (pv.player !== p) pv.player = p
        }
    )
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ArtPlayerBody(
    track: Track,
    showVideo: Boolean,
    fullscreenVideoBg: Boolean,
    onToggleFullscreenBg: () -> Unit,
    onTapFullscreenBgSurface: () -> Unit,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isLiked: Boolean,
    positionMs: Long,
    durationMs: Long,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    streamInfo: String?,
    sleepMinutesLeft: Int?,
    onArtistClick: () -> Unit,
    onDragSheetDelta: (Float) -> Unit,
    onDragSheetRelease: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAudioSheet: () -> Unit
) {
    val ytm = LocalYtmTheme.current
    val isRecord = ytm.preset.coverShape == CoverShape.RECORD
    val downloadChooser = rememberDownloadChooserState()
    val coverShape = if (isRecord) CircleShape else RoundedCornerShape(ytm.preset.coverRadiusDp.dp)

    val spinAngle = if (isRecord && isPlaying && !showVideo) {
        val transition = rememberInfiniteTransition(label = "vinyl_spin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), AnimationRepeatMode.Restart),
            label = "vinyl_deg"
        )
        deg
    } else 0f

    val artActiveScale by animateFloatAsState(
        targetValue = if (isPlaying || showVideo) 1.0f else 0.92f,
        animationSpec = LiquidSprings.Bouncy,
        label = "np_cover_breathe"
    )

    var draggingPos by remember(track.id) { mutableFloatStateOf(-1f) }
    val totalFloat = durationMs.coerceAtLeast(1L).toFloat()
    val shownPosMs = if (draggingPos >= 0f) (draggingPos * totalFloat).toLong() else positionMs
    val likeScale by animateFloatAsState(
        targetValue = if (isLiked) 1.16f else 1f,
        animationSpec = LiquidSprings.Bouncy,
        label = "np_like_pop"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(4.dp))

        if (showVideo && fullscreenVideoBg) {
            // Open viewport over the full-phone background video with quick toggle pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onTapFullscreenBgSurface() })
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dy -> onDragSheetDelta(dy) },
                            onDragEnd = onDragSheetRelease,
                            onDragCancel = onDragSheetRelease
                        )
                    }
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp)
                        .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.42f), highlightAlpha = 0.34f)
                        .clickable(onClick = onToggleFullscreenBg)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FullscreenExit,
                        contentDescription = "Normal view",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Normal view",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        } else {
            // Album art / Vinyl disc / Normal 16:9 Music Video surface
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (showVideo) 0.98f else 0.84f)
                    .aspectRatio(if (showVideo) 16f / 9f else 1f)
                    .scale(artActiveScale)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dy -> onDragSheetDelta(dy) },
                            onDragEnd = onDragSheetRelease,
                            onDragCancel = onDragSheetRelease
                        )
                    }
                    .shadow(
                        elevation = if (isPlaying) 28.dp else 14.dp,
                        shape = if (showVideo) RoundedCornerShape(18.dp) else coverShape,
                        ambientColor = ytm.accent,
                        spotColor = ytm.accent
                    )
                    .rotate(spinAngle),
                contentAlignment = Alignment.Center
            ) {
                if (showVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        TexturePlayerSurface(
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .liquidGlass(CircleShape, Color.Black.copy(alpha = 0.48f), highlightAlpha = 0.36f)
                                .clickable(onClick = onToggleFullscreenBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "Fullscreen background video",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Fullscreen",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                } else {
                MusicCover(
                    url = track.hiResThumbUrl(),
                    contentDescription = track.title,
                    shape = coverShape,
                    modifier = Modifier.fillMaxSize()
                )
                if (isRecord) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        for (i in 1..4) {
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.22f),
                                radius = r * (0.45f + i * 0.11f),
                                style = Stroke(width = 1.5f)
                            )
                        }
                        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = r * 0.13f)
                        drawCircle(color = Color(0xFF101012), radius = r * 0.045f)
                    }
                }
            }
        }
        }

        // Title, Artist, Like & Audio codec badge
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (track.explicit) {
                            Spacer(Modifier.width(8.dp))
                            ExplicitBadge()
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = track.artistLine(),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onArtistClick)
                    )
                }

                LiquidGlassButton(
                    onClick = { LocalStore.toggleLike(track) },
                    size = 42.dp,
                    tint = if (isLiked) Color(0xFFFF3048).copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.26f),
                    highlightAlpha = if (isLiked) 0.48f else 0.30f,
                    glowTint = if (isLiked) Color(0xFFFF3048) else null
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) Color(0xFFFF3048) else Color.White,
                        modifier = Modifier
                            .size(22.dp)
                            .scale(likeScale)
                    )
                }
            }

            if (!streamInfo.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                val qualityInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .liquidPress(qualityInteraction, 0.94f)
                        .animatedLiquidGlass(
                            shape = CircleShape,
                            tint = Color.Black.copy(alpha = 0.28f),
                            highlightAlpha = 0.32f
                        )
                        .clickable(
                            interactionSource = qualityInteraction,
                            indication = null,
                            onClick = onOpenAudioSheet
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = streamInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
        }

        // Sleek ytm-rs seek bar + timestamps
        Column(modifier = Modifier.fillMaxWidth()) {
            val sliderVal = if (draggingPos >= 0f) draggingPos else (positionMs.toFloat() / totalFloat).coerceIn(0f, 1f)
            SleekSeekBar(
                progress = sliderVal,
                accentColor = Color.White,
                trackColor = Color.White.copy(alpha = 0.22f),
                isDragging = draggingPos >= 0f,
                onSeekStartOrDrag = { draggingPos = it },
                onSeekEnd = {
                    val target = if (draggingPos >= 0f) draggingPos else sliderVal
                    PlayerManager.seekTo((target * totalFloat).toLong())
                    draggingPos = -1f
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMs(shownPosMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Text(
                    text = formatMs(durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }

        // Transport controls (iOS animated Liquid Glass buttons)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassButton(
                onClick = { PlayerManager.toggleShuffle() },
                size = 44.dp,
                tint = if (isShuffle) ytm.accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.26f),
                highlightAlpha = if (isShuffle) 0.50f else 0.30f,
                glowTint = if (isShuffle) ytm.accent else null
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (isShuffle) ytm.accent else Color.White.copy(alpha = 0.84f),
                    modifier = Modifier.size(21.dp)
                )
            }

            LiquidGlassButton(
                onClick = { PlayerManager.skipPrevious() },
                size = 54.dp,
                tint = Color.Black.copy(alpha = 0.28f),
                highlightAlpha = 0.36f
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(31.dp)
                )
            }

            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playCircleScale by animateFloatAsState(
                targetValue = when {
                    playPressed -> 0.90f
                    isPlaying -> 1.04f
                    else -> 1f
                },
                animationSpec = LiquidSprings.Bouncy,
                label = "np_play_scale"
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(playCircleScale)
                    .animatedLiquidGlass(
                        shape = CircleShape,
                        tint = Color.White.copy(alpha = 0.94f),
                        highlightAlpha = 0.65f,
                        glowTint = if (isPlaying) ytm.accent else Color.White
                    )
                    .clickable(
                        interactionSource = playInteraction,
                        indication = null,
                        onClick = { PlayerManager.togglePlayPause() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = Color(0xFF121216),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color(0xFF121216),
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            LiquidGlassButton(
                onClick = { PlayerManager.skipNext() },
                size = 54.dp,
                tint = Color.Black.copy(alpha = 0.28f),
                highlightAlpha = 0.36f
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(31.dp)
                )
            }

            LiquidGlassButton(
                onClick = { PlayerManager.cycleRepeat() },
                size = 44.dp,
                tint = if (repeatMode != RepeatMode.OFF) ytm.accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.26f),
                highlightAlpha = if (repeatMode != RepeatMode.OFF) 0.50f else 0.30f,
                glowTint = if (repeatMode != RepeatMode.OFF) ytm.accent else null
            ) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != RepeatMode.OFF) ytm.accent else Color.White.copy(alpha = 0.84f),
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        // Bottom utility pills (Lyrics, Download, EQ/Speed & Sleep, Queue)
        val downloadedIds by DownloadManager.downloadedIds.collectAsState()
        val downloadStates by DownloadManager.downloadStates.collectAsState()
        val status = downloadStates[track.id]
        val isDownloaded = track.id in downloadedIds
        val hasVideo = DownloadManager.isDownloaded(track.id, DownloadFormat.VIDEO_WITH_AUDIO)
        val dlPct = status?.progress

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassButton(
                onClick = onOpenLyrics,
                size = 44.dp,
                tint = Color.Black.copy(alpha = 0.28f),
                highlightAlpha = 0.34f
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = "Lyrics",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(20.dp)
                )
            }
            LiquidGlassButton(
                onClick = {
                    when {
                        status != null -> onOpenDownloads()
                        else -> downloadChooser.request(listOf(track))
                    }
                },
                size = 44.dp,
                tint = if (isDownloaded || status != null) ytm.accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.28f),
                highlightAlpha = if (isDownloaded || status != null) 0.48f else 0.34f,
                glowTint = if (isDownloaded || status != null) ytm.accent else null
            ) {
                if (status != null) {
                    if (dlPct != null) CircularProgressIndicator(
                        progress = { dlPct.coerceIn(0f, 1f) }, color = ytm.accent,
                        strokeWidth = 2.2.dp, modifier = Modifier.size(20.dp).semantics { contentDescription = "${status.phase.label}, open Downloads" }
                    ) else CircularProgressIndicator(color = ytm.accent, strokeWidth = 2.2.dp, modifier = Modifier.size(20.dp).semantics { contentDescription = "${status.phase.label}, open Downloads" })
                } else {
                    Icon(
                        imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        contentDescription = when {
                            hasVideo -> "Video with audio downloaded, tap for download choices"
                            isDownloaded -> "Audio downloaded, tap for download choices"
                            else -> "Download song"
                        },
                        tint = if (isDownloaded) ytm.accent else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            LiquidGlassButton(
                onClick = onOpenAudioSheet,
                size = 44.dp,
                tint = if (sleepMinutesLeft != null) ytm.accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.28f),
                highlightAlpha = if (sleepMinutesLeft != null) 0.48f else 0.34f,
                glowTint = if (sleepMinutesLeft != null) ytm.accent else null
            ) {
                Icon(
                    imageVector = Icons.Rounded.Equalizer,
                    contentDescription = "Equalizer & Quality",
                    tint = if (sleepMinutesLeft != null) ytm.accent else Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(20.dp)
                )
            }
            LiquidGlassButton(
                onClick = onOpenQueue,
                size = 44.dp,
                tint = Color.Black.copy(alpha = 0.28f),
                highlightAlpha = 0.34f
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "Up next",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        DownloadChoiceDialog(downloadChooser)
    }
}

@Composable
private fun SleekSeekBar(
    progress: Float,
    accentColor: Color,
    trackColor: Color,
    isDragging: Boolean,
    onSeekStartOrDrag: (Float) -> Unit,
    onSeekEnd: () -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val clamped = progress.coerceIn(0f, 1f)
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "seek_h"
    )
    val thumbRadius by animateDpAsState(
        targetValue = if (isDragging) 7.5.dp else 5.5.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "seek_r"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.coerceAtLeast(1).toFloat()
                    onSeekStartOrDrag((offset.x / w).coerceIn(0f, 1f))
                    onSeekEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.coerceAtLeast(1).toFloat()
                        onSeekStartOrDrag((offset.x / w).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.coerceAtLeast(1).toFloat()
                        onSeekStartOrDrag((change.position.x / w).coerceIn(0f, 1f))
                    },
                    onDragEnd = { onSeekEnd() },
                    onDragCancel = { onSeekEnd() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
            val w = size.width
            val h = trackHeight.toPx()
            val y = (size.height - h) / 2f
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, y),
                size = Size(w, h),
                cornerRadius = corner
            )
            val fillW = (w * clamped).coerceIn(0f, w)
            if (fillW > 0f) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, y),
                    size = Size(fillW, h),
                    cornerRadius = corner
                )
            }
            drawCircle(
                color = accentColor,
                radius = thumbRadius.toPx(),
                center = Offset(fillW.coerceIn(thumbRadius.toPx(), (w - thumbRadius.toPx()).coerceAtLeast(thumbRadius.toPx())), size.height / 2f)
            )
        }
    }
}

@Composable
private fun CompactTransportStrip(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long
) {
    val total = durationMs.coerceAtLeast(1L).toFloat()
    val frac = (positionMs.toFloat() / total).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.2f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(3.dp)
                    .background(Color.White)
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatMs(positionMs),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                IconButton(onClick = { PlayerManager.skipPrevious() }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { PlayerManager.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                IconButton(onClick = { PlayerManager.skipNext() }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
            Text(
                text = formatMs(durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundAndEqSheet(onDismiss: () -> Unit) {
    val ytm = LocalYtmTheme.current
    val eqState by AudioEqualizer.state.collectAsState()
    val speed by PlayerManager.playbackSpeed.collectAsState()
    val pitch by PlayerManager.playbackPitch.collectAsState()
    val sleepMinutes by PlayerManager.sleepTimerMinutesLeft.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ytm.menuFill,
        contentColor = ytm.text
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "eq_head") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = ytm.accent)
                        Spacer(Modifier.width(10.dp))
                        Text("Equalizer", style = MaterialTheme.typography.titleLarge, color = ytm.text)
                    }
                    Switch(
                        checked = eqState.enabled,
                        onCheckedChange = { AudioEqualizer.setEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = ytm.onAccent, checkedTrackColor = ytm.accent)
                    )
                }
            }

            if (eqState.supported) {
                item(key = "eq_presets") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(listOf(EqPreset.FLAT, EqPreset.BASS_BOOST, EqPreset.VOCAL, EqPreset.ROCK, EqPreset.POP)) { p ->
                            FilterChipPill(
                                label = p.displayName,
                                selected = eqState.preset == p && eqState.enabled,
                                onClick = { AudioEqualizer.selectPreset(p) }
                            )
                        }
                    }
                }

                itemsIndexed(eqState.bands, key = { _, b -> "band_${b.index}" }) { _, band ->
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(band.label, style = MaterialTheme.typography.bodyMedium, color = ytm.text)
                            Text(
                                text = "${if (band.levelDb >= 0) "+" else ""}${(band.levelDb * 10).roundToInt() / 10f} dB",
                                style = MaterialTheme.typography.bodySmall,
                                color = ytm.textDim
                            )
                        }
                        Slider(
                            value = band.levelDb,
                            onValueChange = { AudioEqualizer.setBandLevel(band.index, it) },
                            valueRange = eqState.minDb..eqState.maxDb,
                            colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                        )
                    }
                }

                item(key = "bass_boost") {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Bass Boost", style = MaterialTheme.typography.bodyMedium, color = ytm.text)
                            Text("${eqState.bassBoostStrength / 10}%", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                        }
                        Slider(
                            value = eqState.bassBoostStrength.toFloat(),
                            onValueChange = { AudioEqualizer.setBassBoost(it.toInt()) },
                            valueRange = 0f..1000f,
                            colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                        )
                    }
                }
            } else {
                item(key = "eq_unsup") {
                    Text(
                        text = "Start playing a track to attach the device hardware Equalizer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ytm.textDim
                    )
                }
            }

            item(key = "tempo_ctrl") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = ytm.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Playback speed & pitch", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Speed", style = MaterialTheme.typography.bodyMedium, color = ytm.text)
                        Text("${((speed * 100).roundToInt() / 100f)}x", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                    }
                    Slider(
                        value = speed,
                        onValueChange = { PlayerManager.setTempo(it, pitch) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pitch", style = MaterialTheme.typography.bodyMedium, color = ytm.text)
                        Text("${((pitch * 100).roundToInt() / 100f)}x", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                    }
                    Slider(
                        value = pitch,
                        onValueChange = { PlayerManager.setTempo(speed, it) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                    )
                }
            }

            item(key = "sleep_timer") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = ytm.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (sleepMinutes != null) "Sleep timer ($sleepMinutes min left)" else "Sleep timer",
                            style = MaterialTheme.typography.titleMedium,
                            color = ytm.text
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(null to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m")) { (mins, label) ->
                            FilterChipPill(
                                label = label,
                                selected = (mins == null && sleepMinutes == null) || (mins != null && sleepMinutes != null && kotlin.math.abs(sleepMinutes!! - mins) <= 1),
                                onClick = { PlayerManager.setSleepTimer(mins) }
                            )
                        }
                    }
                }
            }

            item(key = "quick_quality") {
                val appPrefs by LocalStore.appPrefs.collectAsState()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Audio quality", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudioQualityPref.entries, key = { it.name }) { q ->
                            FilterChipPill(
                                label = q.label.substringBefore(" (").ifBlank { q.label },
                                selected = appPrefs.audioQuality == q,
                                onClick = {
                                    LocalStore.updatePrefs { it.copy(audioQuality = q) }
                                    StreamResolver.clearCache()
                                    PlayerManager.reapplyCurrentQuality()
                                }
                            )
                        }
                    }
                    Text("Video quality", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(VideoQualityPref.entries, key = { it.name }) { v ->
                            FilterChipPill(
                                label = v.label,
                                selected = appPrefs.videoQuality == v,
                                onClick = {
                                    LocalStore.updatePrefs { it.copy(videoQuality = v) }
                                    StreamResolver.clearCache()
                                    PlayerManager.reapplyCurrentQuality()
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
