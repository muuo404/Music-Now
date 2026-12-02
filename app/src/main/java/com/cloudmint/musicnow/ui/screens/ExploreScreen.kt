package com.cloudmint.musicnow.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.MoodItem
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.ExploreUiState
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.MusicCardItem
import com.cloudmint.musicnow.ui.components.ShelfHeader
import com.cloudmint.musicnow.ui.components.SkeletonFeed
import com.cloudmint.musicnow.ui.components.YtmPullToRefreshBox

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    bottomPadding: PaddingValues,
    onRetry: () -> Unit,
    onPullRefresh: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onOpenMood: (String) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()

    if (state.loading && state.data == null) {
        SkeletonFeed(modifier = modifier.padding(bottomPadding))
        return
    }

    if (state.data == null && state.error != null) {
        YtmPullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onPullRefresh,
            modifier = modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(bottomPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item(key = "ex_err") {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = state.error, style = MaterialTheme.typography.bodyLarge, color = ytm.textDim)
                        Spacer(Modifier.height(14.dp))
                        ActionPill(label = "Try again", primary = true, onClick = onRetry)
                    }
                }
            }
        }
        return
    }

    val data = state.data ?: return

    YtmPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onPullRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
        item(key = "ex_title") {
            Text(
                text = "Explore",
                style = MaterialTheme.typography.displaySmall,
                color = ytm.text,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        if (data.newReleases.isNotEmpty()) {
            item(key = "ex_new") {
                Column {
                    ShelfHeader(title = "New releases")
                    Spacer(Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(data.newReleases, key = { "${it.title}_${it.subtitle}" }) { card ->
                            MusicCardItem(card = card, onClick = { onOpenTarget(card.target) })
                        }
                    }
                }
            }
        }

        if (data.topSongs.isNotEmpty()) {
            item(key = "ex_top") {
                Column {
                    ShelfHeader(title = "Top songs")
                    Spacer(Modifier.height(6.dp))
                    QuickPicksHorizontalColumns(
                        tracks = data.topSongs,
                        rowsPerColumn = 4,
                        currentTrackId = currentTrack?.id,
                        isPlaying = isPlaying,
                        onTrackClick = { PlayerManager.playQueue(data.topSongs, data.topSongs.indexOf(it)) },
                        onTrackMenu = onTrackMenu
                    )
                }
            }
        }

        if (data.charts.isNotEmpty()) {
            item(key = "ex_charts") {
                Column {
                    ShelfHeader(title = "Charts")
                    Spacer(Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(data.charts, key = { "${it.title}_${it.subtitle}" }) { card ->
                            MusicCardItem(card = card, onClick = { onOpenTarget(card.target) })
                        }
                    }
                }
            }
        }

        data.moodGroups.forEach { group ->
            item(key = "mood_group_${group.title}") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ShelfHeader(title = group.title)
                    Spacer(Modifier.height(8.dp))
                    val rows = group.moods.chunked(2)
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MoodCategoryTile(
                                    mood = pair[0],
                                    onClick = { onOpenMood(pair[0].params) },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pair.size > 1) {
                                    MoodCategoryTile(
                                        mood = pair[1],
                                        onClick = { onOpenMood(pair[1].params) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun MoodCategoryTile(
    mood: MoodItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val radius = (ytm.preset.cardRadiusDp * 0.8f).coerceIn(6f, 12f).dp
    val stripeColor = Color(mood.stripeColorArgb.toInt())
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "mood_tile_scale"
    )

    Row(
        modifier = modifier
            .height(50.dp)
            .scale(scale)
            .clip(RoundedCornerShape(radius))
            .background(ytm.glassWeak)
            .border(0.5.dp, ytm.glassWeak, RoundedCornerShape(radius))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(if (stripeColor.alpha > 0f) stripeColor else ytm.accent)
        )
        Text(
            text = mood.title,
            style = MaterialTheme.typography.titleSmall,
            color = ytm.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
    }
}
