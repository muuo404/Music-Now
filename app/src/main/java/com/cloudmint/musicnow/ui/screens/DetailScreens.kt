package com.cloudmint.musicnow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.YtmApi
import com.cloudmint.musicnow.model.ArtistMoreTarget
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.CollectionPage
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.ShelfContent
import com.cloudmint.musicnow.model.Track
import kotlinx.coroutines.launch
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.DetailUiState
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.MusicCardItem
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.ShelfHeader
import com.cloudmint.musicnow.ui.components.SkeletonFeed
import com.cloudmint.musicnow.ui.components.TrackRowItem
import com.cloudmint.musicnow.ui.components.YtmPullToRefreshBox
import com.cloudmint.musicnow.ui.components.DownloadChoiceDialog
import com.cloudmint.musicnow.ui.components.rememberDownloadChooserState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionDetailScreen(
    state: DetailUiState,
    bottomPadding: PaddingValues,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleSave: (CollectionPage) -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()
    val savedCards by LocalStore.savedCards.collectAsState()
    val downloadStates by DownloadManager.downloadStates.collectAsState()
    val downloadPrefs by LocalStore.appPrefs.collectAsState()
    val downloadChooser = rememberDownloadChooserState()

    if (state.loading && state.collection == null) {
        SkeletonFeed(modifier = modifier.padding(bottomPadding))
        return
    }

    val col = state.collection
    if (col == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(bottomPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(text = state.error ?: "Not found", color = ytm.textDim)
        }
        return
    }

    val target = if (col.isAlbum) BrowseTarget.Album(col.id) else BrowseTarget.Playlist(col.id)
    val isSaved = savedCards.any { it.target == target }

    val listState = rememberLazyListState()
    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 3 && lastVisible >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearBottom) {
        if (nearBottom && col.continuation != null && !state.loadingMorePlaylist) {
            onLoadMore()
        }
    }

    YtmPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
        item(key = "col_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(ytm.accent.copy(alpha = 0.16f), Color.Transparent)
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val radius = (ytm.preset.cardRadiusDp + 4).dp
                    MusicCover(
                        url = col.bestThumbUrl(600),
                        contentDescription = col.title,
                        shape = RoundedCornerShape(radius),
                        modifier = Modifier
                            .size(210.dp)
                            .shadow(20.dp, RoundedCornerShape(radius), ambientColor = Color.Black, spotColor = Color.Black)
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = if (col.isAlbum) "ALBUM" else "PLAYLIST",
                        style = MaterialTheme.typography.labelSmall,
                        color = ytm.textDim,
                        letterSpacing = 1.2.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = col.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = ytm.text,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (col.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = col.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ytm.textDim,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = col.artists.firstOrNull()?.id != null) {
                                col.artists.firstOrNull()?.id?.let { onOpenTarget(BrowseTarget.Artist(it)) }
                            }
                        )
                    }
                    val totalMin = col.tracks.mapNotNull { it.durationSec }.sum() / 60
                    Text(
                        text = if (totalMin > 0) "${col.tracks.size} songs • $totalMin min" else "${col.tracks.size} songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = ytm.textFaint,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionPill(
                            label = "Play",
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = { if (col.tracks.isNotEmpty()) PlayerManager.playQueue(col.tracks, 0) }
                        )
                        ActionPill(
                            label = "Shuffle",
                            icon = Icons.Rounded.Shuffle,
                            onClick = { if (col.tracks.isNotEmpty()) PlayerManager.playQueue(col.tracks.shuffled(), 0) }
                        )
                        col.tracks.firstOrNull()?.let { first ->
                            ActionPill(
                                label = "Radio",
                                icon = Icons.Rounded.Radio,
                                onClick = { PlayerManager.playRadio(first) }
                            )
                        }
                        ActionPill(
                            label = if (isSaved) "Saved" else "Save",
                            icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            onClick = { onToggleSave(col) }
                        )
                        if (col.tracks.isNotEmpty()) {
                            val dlDoneCount = col.tracks.count { DownloadManager.isDownloaded(it.id, downloadPrefs.defaultDownloadFormat) }
                            val dlActiveCount = col.tracks.count { it.id in downloadStates }
                            val allDownloaded = dlDoneCount == col.tracks.size
                            ActionPill(
                                label = when {
                                    allDownloaded -> "Download options"
                                    dlActiveCount > 0 -> "Downloading ($dlDoneCount/${col.tracks.size})"
                                    else -> "Download"
                                },
                                icon = if (allDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                onClick = {
                                    downloadChooser.request(col.tracks)
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        itemsIndexed(col.tracks, key = { idx, t -> "col_${idx}_${t.id}" }) { idx, track ->
            TrackRowItem(
                track = track,
                isCurrent = currentTrack?.id == track.id,
                isPlaying = isPlaying,
                isLiked = track.id in likedIds,
                trackNumber = if (col.isAlbum) (track.trackNr ?: (idx + 1)) else null,
                showAlbum = !col.isAlbum,
                onClick = { PlayerManager.playQueue(col.tracks, idx) },
                onLikeToggle = { LocalStore.toggleLike(track) },
                onMoreClick = { onTrackMenu(track) },
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        if (state.loadingMorePlaylist) {
            item(key = "col_more") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ytm.accent, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
    }
    DownloadChoiceDialog(downloadChooser)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    state: DetailUiState,
    bottomPadding: PaddingValues,
    onRefresh: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()

    if (state.loading && state.artist == null) {
        SkeletonFeed(modifier = modifier.padding(bottomPadding))
        return
    }

    val artist = state.artist
    if (artist == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(bottomPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(text = state.error ?: "Artist unavailable", color = ytm.textDim)
        }
        return
    }

    var expandTopSongs by remember(artist.id) { mutableStateOf(false) }
    var sheetTitle by remember(artist.id) { mutableStateOf<String?>(null) }
    var sheetCards by remember(artist.id) { mutableStateOf<List<MusicCard>>(emptyList()) }
    var sheetLoading by remember(artist.id) { mutableStateOf(false) }

    fun openSectionShowAll(title: String, fallbackCards: List<MusicCard>, moreTarget: ArtistMoreTarget?) {
        if (moreTarget != null && moreTarget.browseId.startsWith("VL")) {
            onOpenTarget(BrowseTarget.Playlist(moreTarget.browseId.removePrefix("VL")))
            return
        }
        sheetTitle = title
        sheetCards = fallbackCards
        if (moreTarget != null) {
            sheetLoading = true
            scope.launch {
                val fetched = runCatching { YtmApi.fetchArtistSectionCards(moreTarget, fallbackCards) }
                    .getOrDefault(fallbackCards)
                sheetCards = fetched
                sheetLoading = false
            }
        } else {
            sheetLoading = false
        }
    }

    YtmPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 6.dp,
                bottom = bottomPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
        item(key = "art_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(220.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ytm.accent.copy(alpha = 0.25f))
            ) {
                val bannerUrl = artist.bannerUrl()
                if (bannerUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(bannerUrl).crossfade(true).build(),
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    artist.subscribers?.let { subs ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subs,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }

        if (artist.topSongs.isNotEmpty()) {
            item(key = "art_actions") {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionPill(
                        label = "Play",
                        icon = Icons.Rounded.PlayArrow,
                        primary = true,
                        onClick = { PlayerManager.playQueue(artist.topSongs, 0) }
                    )
                    ActionPill(
                        label = "Shuffle",
                        icon = Icons.Rounded.Shuffle,
                        onClick = { PlayerManager.playQueue(artist.topSongs.shuffled(), 0) }
                    )
                    ActionPill(
                        label = "Radio",
                        icon = Icons.Rounded.Radio,
                        onClick = { PlayerManager.playRadio(artist.topSongs.first()) }
                    )
                }
            }

            item(key = "art_top_hdr") {
                val canShowAllTop = artist.topPlaylistId != null || artist.topSongs.size > 6
                ShelfHeader(
                    title = "Top songs",
                    trailing = if (canShowAllTop) {
                        {
                            ActionPill(
                                label = if (artist.topPlaylistId == null && expandTopSongs) "Show less" else "Show all",
                                onClick = {
                                    val plId = artist.topPlaylistId
                                    if (plId != null) {
                                        onOpenTarget(BrowseTarget.Playlist(plId))
                                    } else {
                                        expandTopSongs = !expandTopSongs
                                    }
                                }
                            )
                        }
                    } else null
                )
            }

            val displayedTopSongs = if (expandTopSongs) artist.topSongs else artist.topSongs.take(6)
            itemsIndexed(displayedTopSongs, key = { idx, t -> "art_top_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    isCurrent = currentTrack?.id == track.id,
                    isPlaying = isPlaying,
                    isLiked = track.id in likedIds,
                    showAlbum = true,
                    onClick = { PlayerManager.playQueue(artist.topSongs, idx) },
                    onLikeToggle = { LocalStore.toggleLike(track) },
                    onMoreClick = { onTrackMenu(track) },
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }

        if (artist.albums.isNotEmpty()) {
            item(key = "art_albums") {
                ArtistCardShelfWithShowAll(
                    title = "Albums & singles",
                    cards = artist.albums,
                    showAllEnabled = artist.albumsMoreTarget != null || artist.albums.size > 2,
                    onShowAll = { openSectionShowAll("Albums & singles", artist.albums, artist.albumsMoreTarget) },
                    onOpenTarget = onOpenTarget
                )
            }
        }

        if (artist.videos.isNotEmpty()) {
            item(key = "art_videos") {
                ArtistCardShelfWithShowAll(
                    title = "Videos",
                    cards = artist.videos,
                    showAllEnabled = artist.videosMoreTarget != null || artist.videos.size > 2,
                    onShowAll = { openSectionShowAll("Videos", artist.videos, artist.videosMoreTarget) },
                    onOpenTarget = onOpenTarget
                )
            }
        }

        if (artist.playlists.isNotEmpty()) {
            item(key = "art_pl") {
                ArtistCardShelfWithShowAll(
                    title = "Featured on",
                    cards = artist.playlists,
                    showAllEnabled = artist.playlistsMoreTarget != null || artist.playlists.size > 2,
                    onShowAll = { openSectionShowAll("Featured on", artist.playlists, artist.playlistsMoreTarget) },
                    onOpenTarget = onOpenTarget
                )
            }
        }

        if (artist.similar.isNotEmpty()) {
            item(key = "art_sim") {
                ArtistCardShelfWithShowAll(
                    title = "Similar artists",
                    cards = artist.similar,
                    showAllEnabled = artist.similarMoreTarget != null || artist.similar.size > 2,
                    onShowAll = { openSectionShowAll("Similar artists", artist.similar, artist.similarMoreTarget) },
                    onOpenTarget = onOpenTarget
                )
            }
        }

        if (!artist.description.isNullOrBlank()) {
            item(key = "art_about") {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        text = "About",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ytm.text
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = artist.description.trim(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ytm.textDim
                    )
                }
            }
        }
        }
    }

    sheetTitle?.let { activeTitle ->
        ModalBottomSheet(
            onDismissRequest = { sheetTitle = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ytm.menuFill,
            contentColor = ytm.text
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = ytm.text
                    )
                    IconButton(
                        onClick = { sheetTitle = null },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = ytm.textDim,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (sheetLoading && sheetCards.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ytm.accent)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(520.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (sheetLoading) {
                            item(key = "sheet_loading_top") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = ytm.accent, modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                        val pairs = sheetCards.chunked(2)
                        items(pairs.size, key = { "art_sheet_row_$it" }) { rowIdx ->
                            val pair = pairs[rowIdx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MusicCardItem(
                                    card = pair[0],
                                    cardWidth = Dp.Unspecified,
                                    onClick = {
                                        sheetTitle = null
                                        onOpenTarget(pair[0].target)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pair.size > 1) {
                                    MusicCardItem(
                                        card = pair[1],
                                        cardWidth = Dp.Unspecified,
                                        onClick = {
                                            sheetTitle = null
                                            onOpenTarget(pair[1].target)
                                        },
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

@Composable
private fun ArtistCardShelfWithShowAll(
    title: String,
    cards: List<MusicCard>,
    showAllEnabled: Boolean,
    onShowAll: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit
) {
    Column {
        ShelfHeader(
            title = title,
            trailing = if (showAllEnabled) {
                {
                    ActionPill(
                        label = "Show all",
                        onClick = onShowAll
                    )
                }
            } else null
        )
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(cards, key = { "${it.title}_${it.target.hashCode()}" }) { card ->
                MusicCardItem(card = card, onClick = { onOpenTarget(card.target) })
            }
        }
    }
}

@Composable
fun MoodDetailScreen(
    state: DetailUiState,
    bottomPadding: PaddingValues,
    onRefresh: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()

    if (state.loading && state.mood == null) {
        SkeletonFeed(modifier = modifier.padding(bottomPadding))
        return
    }

    val mood = state.mood ?: return

    YtmPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        item(key = "mood_title") {
            Text(
                text = mood.title.ifBlank { "Moods & Genres" },
                style = MaterialTheme.typography.displaySmall,
                color = ytm.text,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        items(mood.shelves, key = { "${it.title}_${it.content.hashCode()}" }) { shelf ->
            Column {
                ShelfHeader(title = shelf.title, strapline = shelf.strapline)
                Spacer(Modifier.height(6.dp))
                when (val content = shelf.content) {
                    is ShelfContent.Cards -> {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(content.items, key = { "${it.title}_${it.subtitle}" }) { card ->
                                MusicCardItem(card = card, onClick = { onOpenTarget(card.target) })
                            }
                        }
                    }
                    is ShelfContent.Songs -> {
                        QuickPicksHorizontalColumns(
                            tracks = content.tracks,
                            rowsPerColumn = content.rows.coerceIn(1, 4),
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying,
                            onTrackClick = { PlayerManager.playRadio(it) },
                            onTrackMenu = onTrackMenu
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalPlaylistDetailScreen(
    playlistId: String,
    bottomPadding: PaddingValues,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val playlists by LocalStore.userPlaylists.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()

    val playlist = playlists.firstOrNull { it.id == playlistId }
    val downloadStates by DownloadManager.downloadStates.collectAsState()
    val downloadPrefs by LocalStore.appPrefs.collectAsState()
    val downloadChooser = rememberDownloadChooserState()
    if (playlist == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(bottomPadding),
            contentAlignment = Alignment.Center
        ) {
            Text("Playlist not found", color = ytm.textDim)
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = bottomPadding.calculateBottomPadding() + 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "local_pl_head") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "LOCAL PLAYLIST",
                    style = MaterialTheme.typography.labelSmall,
                    color = ytm.textDim,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = ytm.text
                )
                Text(
                    text = "${playlist.tracks.size} songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ytm.textDim
                )
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionPill(
                        label = "Play",
                        icon = Icons.Rounded.PlayArrow,
                        primary = true,
                        onClick = { if (playlist.tracks.isNotEmpty()) PlayerManager.playQueue(playlist.tracks, 0) }
                    )
                    ActionPill(
                        label = "Shuffle",
                        icon = Icons.Rounded.Shuffle,
                        onClick = { if (playlist.tracks.isNotEmpty()) PlayerManager.playQueue(playlist.tracks.shuffled(), 0) }
                    )
                    if (playlist.tracks.isNotEmpty()) {
                        val allDl = playlist.tracks.all { DownloadManager.isDownloaded(it.id, downloadPrefs.defaultDownloadFormat) }
                        val activeDl = playlist.tracks.any { it.id in downloadStates }
                        ActionPill(
                            label = when {
                                allDl -> "Download options"
                                activeDl -> "Downloading…"
                                else -> "Download"
                            },
                            icon = if (allDl) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            onClick = { downloadChooser.request(playlist.tracks) }
                        )
                    }
                }
            }
        }

        itemsIndexed(playlist.tracks, key = { idx, t -> "lpl_${idx}_${t.id}" }) { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TrackRowItem(
                        track = track,
                        isCurrent = currentTrack?.id == track.id,
                        isPlaying = isPlaying,
                        isLiked = track.id in likedIds,
                        onClick = { PlayerManager.playQueue(playlist.tracks, idx) },
                        onLikeToggle = { LocalStore.toggleLike(track) },
                        onMoreClick = { onTrackMenu(track) }
                    )
                }
                IconButton(
                    onClick = { LocalStore.removeTrackFromPlaylist(playlist.id, track.id) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove",
                        tint = ytm.textFaint,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
    DownloadChoiceDialog(downloadChooser)
}
