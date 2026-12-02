package com.cloudmint.musicnow.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.Shelf
import com.cloudmint.musicnow.model.ShelfContent
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.HomeUiState
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.ExplicitBadge
import com.cloudmint.musicnow.ui.components.FilterChipPill
import com.cloudmint.musicnow.ui.components.MusicCardItem
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.PlayingEqualizerBars
import com.cloudmint.musicnow.ui.components.ShelfHeader
import com.cloudmint.musicnow.ui.components.SkeletonFeed
import com.cloudmint.musicnow.ui.components.YtmPullToRefreshBox

@Composable
fun HomeScreen(
    state: HomeUiState,
    bottomPadding: PaddingValues,
    onChipClick: (String?) -> Unit,
    onRetry: () -> Unit,
    onPullRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()

    if (state.loading && state.feed == null) {
        SkeletonFeed(modifier = modifier.padding(bottomPadding))
        return
    }

    if (state.feed == null && state.error != null) {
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
                item(key = "home_err") {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ytm.textDim
                        )
                        Spacer(Modifier.height(14.dp))
                        ActionPill(
                            label = "Try again",
                            primary = true,
                            onClick = onRetry
                        )
                    }
                }
            }
        }
        return
    }

    val feed = state.feed ?: return
    val listState = rememberLazyListState()

    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 2 && lastVisible >= info.totalItemsCount - 2
        }
    }

    LaunchedEffect(nearBottom) {
        if (nearBottom && feed.continuation != null && !state.loadingMore) {
            onLoadMore()
        }
    }

    YtmPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onPullRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 6.dp,
                bottom = bottomPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
        if (feed.chips.isNotEmpty()) {
            item(key = "home_chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(feed.chips, key = { it.title }) { chip ->
                        FilterChipPill(
                            label = chip.title,
                            selected = chip.selected,
                            onClick = { onChipClick(if (chip.selected) null else chip.params) }
                        )
                    }
                }
            }
        }

        items(feed.shelves, key = { "${it.title}_${it.strapline.orEmpty()}" }) { shelf ->
            HomeShelfSection(
                shelf = shelf,
                currentTrackId = currentTrack?.id,
                isPlaying = isPlaying,
                onOpenTarget = onOpenTarget,
                onTrackMenu = onTrackMenu
            )
        }

        if (state.loadingMore) {
            item(key = "home_more_loader") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ytm.accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun HomeShelfSection(
    shelf: Shelf,
    currentTrackId: String?,
    isPlaying: Boolean,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfHeader(
            title = shelf.title,
            strapline = shelf.strapline
        )
        Spacer(Modifier.height(6.dp))
        when (val content = shelf.content) {
            is ShelfContent.Cards -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = content.items,
                        key = { c ->
                            when (val t = c.target) {
                                is BrowseTarget.Album -> "alb_${t.id}"
                                is BrowseTarget.Playlist -> "pl_${t.id}"
                                is BrowseTarget.Artist -> "art_${t.id}"
                                is BrowseTarget.Song -> "sng_${t.track.id}"
                            }
                        }
                    ) { card ->
                        MusicCardItem(
                            card = card,
                            onClick = { onOpenTarget(card.target) },
                            onLongClick = {
                                (card.target as? BrowseTarget.Song)?.track?.let(onTrackMenu)
                            }
                        )
                    }
                }
            }
            is ShelfContent.Songs -> {
                QuickPicksHorizontalColumns(
                    tracks = content.tracks,
                    rowsPerColumn = content.rows.coerceIn(1, 4),
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    onTrackClick = { PlayerManager.playRadio(it) },
                    onTrackMenu = onTrackMenu
                )
            }
        }
    }
}

@Composable
fun QuickPicksHorizontalColumns(
    tracks: List<Track>,
    rowsPerColumn: Int,
    currentTrackId: String?,
    isPlaying: Boolean,
    onTrackClick: (Track) -> Unit,
    onTrackMenu: (Track) -> Unit
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val colWidth = (screenWidthDp * 0.84f).coerceIn(270f, 360f).dp
    val columns = remember(tracks, rowsPerColumn) { tracks.chunked(rowsPerColumn) }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(columns.size) { colIdx ->
            val colTracks = columns[colIdx]
            Column(
                modifier = Modifier.width(colWidth),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                colTracks.forEach { track ->
                    QuickPickRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        onClick = { onTrackClick(track) },
                        onMoreClick = { onTrackMenu(track) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickPickRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val ytm = LocalYtmTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ytm.preset.thumbRadiusDp.dp + 4.dp))
            .background(if (isCurrent) ytm.accent.copy(alpha = 0.14f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onMoreClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingEqualizerBars(isPlaying = isPlaying, color = ytm.accent)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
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
                    Spacer(Modifier.width(5.dp))
                    ExplicitBadge()
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artistLine(),
                style = MaterialTheme.typography.bodySmall,
                color = ytm.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Options",
                tint = ytm.textDim,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
