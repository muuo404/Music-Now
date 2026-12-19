package com.cloudmint.musicnow.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.DownloadPhase
import com.cloudmint.musicnow.data.DownloadStatus
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.formatByteSize
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.AccountUiState
import com.cloudmint.musicnow.ui.components.AccountAvatar
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.FilterChipPill
import com.cloudmint.musicnow.ui.components.LiquidGlassButton
import com.cloudmint.musicnow.ui.components.MusicCardItem
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.ShelfHeader
import com.cloudmint.musicnow.ui.components.TrackRowItem
import com.cloudmint.musicnow.ui.components.YtmPullToRefreshBox
import com.cloudmint.musicnow.ui.components.liquidGlass
import com.cloudmint.musicnow.ui.components.liquidPress
import com.cloudmint.musicnow.ui.components.DownloadChoiceDialog
import com.cloudmint.musicnow.ui.components.DownloadBatchUiState
import com.cloudmint.musicnow.ui.components.displayName
import com.cloudmint.musicnow.ui.components.rememberDownloadChooserState

private enum class LibraryTab(val label: String) {
    LIKED("Liked"),
    DOWNLOADS("Downloads"),
    PLAYLISTS("Playlists"),
    SAVED("Saved"),
    HISTORY("History"),
    QUEUE("Queue")
}

internal fun downloadsTileSubtitle(statuses: Collection<DownloadStatus>, savedCount: Int, savedBytes: Long): String {
    if (statuses.isEmpty()) return if (savedCount == 0) "Offline" else "$savedCount • ${formatByteSize(savedBytes)}"
    val current = statuses.firstOrNull { it.phase != DownloadPhase.QUEUED } ?: statuses.first()
    return "${current.track.title} • ${current.format.displayName}" +
        if (statuses.size > 1) " +${statuses.size - 1} more" else ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    accountState: AccountUiState,
    bottomPadding: PaddingValues,
    openDownloadsRequest: Long? = null,
    onDownloadsRequestConsumed: (Long) -> Unit = {},
    onOpenTarget: (BrowseTarget) -> Unit,
    onOpenLocalPlaylist: (String) -> Unit,
    onTrackMenu: (Track) -> Unit,
    onSignInClick: () -> Unit,
    onRefreshSync: () -> Unit,
    onOpenSpotifyImport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val likedTracks by LocalStore.likedTracks.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()
    val history by LocalStore.history.collectAsState()
    val savedCards by LocalStore.savedCards.collectAsState()
    val userPlaylists by LocalStore.userPlaylists.collectAsState()
    val downloadsList by DownloadManager.downloads.collectAsState()
    val downloadStates by DownloadManager.downloadStates.collectAsState()
    val downloadedIds by DownloadManager.downloadedIds.collectAsState()
    val downloadPrefs by LocalStore.appPrefs.collectAsState()
    val downloadErrors by DownloadManager.downloadErrors.collectAsState()

    val session = accountState.session
    val synced = accountState.syncedLibrary
    val combinedSaved = remember(savedCards, synced.albums, synced.artists) {
        (savedCards + synced.albums + synced.artists).distinctBy { it.target }
    }
    val mergedHistory = remember(history, synced.history) {
        (history + synced.history).distinctBy { it.id }
    }

    val queue by PlayerManager.queue.collectAsState()
    val currentIndex by PlayerManager.currentIndex.collectAsState()
    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()

    var activeTab by remember { mutableStateOf(LibraryTab.LIKED) }
    LaunchedEffect(openDownloadsRequest) {
        openDownloadsRequest?.let {
            activeTab = LibraryTab.DOWNLOADS
            onDownloadsRequestConsumed(it)
        }
    }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    val downloadChooser = rememberDownloadChooserState()

    val totalPlaylistsCount = userPlaylists.size + synced.playlists.size
    val totalOfflineBytes = remember(downloadsList) { downloadsList.sumOf { it.sizeBytes + it.videoSizeBytes } }
    val cardShape = RoundedCornerShape((ytm.preset.cardRadiusDp + 2).dp)

    YtmPullToRefreshBox(
        isRefreshing = accountState.syncingLibrary,
        onRefresh = onRefreshSync,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "lib_title") {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.displaySmall,
                    color = ytm.text,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            item(key = "lib_account_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .liquidGlass(cardShape, ytm.glassWeak, highlightAlpha = 0.28f)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccountAvatar(
                        isSignedIn = session?.isSignedIn == true,
                        name = session?.accountName.orEmpty(),
                        avatarUrl = session?.accountAvatarUrl,
                        size = 44.dp
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        if (session?.isSignedIn == true) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = session.accountName.ifBlank { "YouTube Music Account" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ytm.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (session.isPremium) {
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "Premium",
                                        tint = ytm.accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            val accountSubLine = buildList {
                                if (session.accountEmail.isNotBlank()) add(session.accountEmail)
                                if (session.accountHandle.isNotBlank() && session.accountHandle != session.accountEmail) {
                                    add(session.accountHandle)
                                }
                            }.joinToString(" • ")
                            Text(
                                text = when {
                                    accountState.syncingLibrary -> "Syncing library…"
                                    accountSubLine.isNotEmpty() -> accountSubLine
                                    else -> "Synced • Drag down to refresh"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ytm.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "YouTube Music sync",
                                style = MaterialTheme.typography.titleSmall,
                                color = ytm.text
                            )
                            Text(
                                text = "Sign in to sync likes, playlists & history",
                                style = MaterialTheme.typography.bodySmall,
                                color = ytm.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (session?.isSignedIn == true) {
                        if (accountState.syncingLibrary) {
                            CircularProgressIndicator(
                                color = ytm.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        ActionPill(
                            label = if (accountState.signingIn) "Signing in…" else "Sign in",
                            primary = true,
                            onClick = onSignInClick
                        )
                    }
                }
            }

            // 2x2 Quick Bento styled purely with active ytm theme tokens
            item(key = "lib_bento") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LibraryHubTile(
                            title = "Liked Songs",
                            subtitle = "${likedTracks.size} songs",
                            icon = Icons.Rounded.Favorite,
                            selected = activeTab == LibraryTab.LIKED,
                            onClick = { activeTab = LibraryTab.LIKED },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryHubTile(
                            title = "Downloads",
                            subtitle = downloadsTileSubtitle(downloadStates.values, downloadsList.size, totalOfflineBytes),
                            icon = Icons.Rounded.DownloadDone,
                            selected = activeTab == LibraryTab.DOWNLOADS,
                            onClick = { activeTab = LibraryTab.DOWNLOADS },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LibraryHubTile(
                            title = "Playlists",
                            subtitle = "$totalPlaylistsCount playlists",
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            selected = activeTab == LibraryTab.PLAYLISTS,
                            onClick = { activeTab = LibraryTab.PLAYLISTS },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryHubTile(
                            title = "History",
                            subtitle = "${mergedHistory.size} played",
                            icon = Icons.Rounded.History,
                            selected = activeTab == LibraryTab.HISTORY,
                            onClick = { activeTab = LibraryTab.HISTORY },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Theme FilterChipPill strip with counts
            item(key = "lib_tabs") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(LibraryTab.entries) { tab ->
                        val count = when (tab) {
                            LibraryTab.LIKED -> likedTracks.size
                            LibraryTab.DOWNLOADS -> downloadsList.size
                            LibraryTab.PLAYLISTS -> totalPlaylistsCount
                            LibraryTab.SAVED -> combinedSaved.size
                            LibraryTab.HISTORY -> mergedHistory.size
                            LibraryTab.QUEUE -> queue.size
                        }
                        val label = if (count > 0) "${tab.label} ($count)" else tab.label
                        FilterChipPill(
                            label = label,
                            selected = activeTab == tab,
                            onClick = { activeTab = tab }
                        )
                    }
                }
            }

            when (activeTab) {
                LibraryTab.LIKED -> {
                    if (likedTracks.isEmpty()) {
                        item(key = "empty_liked") {
                            EmptyLibraryNote(
                                icon = Icons.Rounded.Favorite,
                                title = "No Liked Songs yet",
                                message = "Tap the heart on any song to keep it here and sync with your account."
                            )
                        }
                    } else {
                        item(key = "liked_actions") {
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionPill(
                                    label = "Play",
                                    icon = Icons.Rounded.PlayArrow,
                                    primary = true,
                                    onClick = { PlayerManager.playQueue(likedTracks, 0) }
                                )
                                ActionPill(
                                    label = "Shuffle",
                                    icon = Icons.Rounded.Shuffle,
                                    onClick = { PlayerManager.playQueue(likedTracks.shuffled(), 0) }
                                )
                                val allLikedDl = likedTracks.all { DownloadManager.isDownloaded(it.id, downloadPrefs.defaultDownloadFormat) }
                                ActionPill(
                                    label = if (allLikedDl) "Download options" else "Download",
                                    icon = if (allLikedDl) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                    onClick = {
                                        downloadChooser.request(likedTracks)
                                    }
                                )
                            }
                        }
                        itemsIndexed(likedTracks, key = { _, t -> "liked_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isCurrent = currentTrack?.id == track.id,
                                isPlaying = isPlaying,
                                isLiked = true,
                                showAlbum = true,
                                onClick = { PlayerManager.playQueue(likedTracks, idx) },
                                onLikeToggle = { LocalStore.toggleLike(track) },
                                onMoreClick = { onTrackMenu(track) },
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }

                LibraryTab.DOWNLOADS -> {
                    item(key = "dl_location") {
                        Text(
                            "MusicNow > Library > Downloads (private app storage). Uninstalling the app removes offline copies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ytm.textDim,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                    if (downloadStates.isNotEmpty() || DownloadBatchUiState.latest != null) {
                        item(key = "dl_queue_summary") {
                            val batch = DownloadBatchUiState.latest
                            val done = batch?.trackIds?.count { it in downloadedIds && DownloadManager.isDownloaded(it, batch.format) } ?: 0
                            Text(
                                if (batch != null) "Last batch: $done/${batch.trackIds.size} complete • ${downloadStates.size} queued or active"
                                else "Download queue • ${downloadsList.size} saved, ${downloadStates.size} queued or active",
                                style = MaterialTheme.typography.titleSmall,
                                color = ytm.text,
                                modifier = Modifier.padding(horizontal = 18.dp)
                            )
                        }
                    }
                    if (downloadStates.isNotEmpty()) {
                        items(downloadStates.entries.toList(), key = { "dl_act_${it.key}" }) { (id, status) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(cardShape)
                                    .background(ytm.glassWeak)
                                    .border(0.5.dp, ytm.glassWeak, cardShape)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = status.track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ytm.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${status.format.displayName} • ${status.phase.label}${status.progress?.let { " • ${(it * 100).toInt()}%" } ?: ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ytm.textDim,
                                        maxLines = 2
                                    )
                                    if (status.phase == DownloadPhase.QUEUED) {
                                        Text("Waiting for a download slot", style = MaterialTheme.typography.labelSmall, color = ytm.textFaint)
                                    } else if (status.progress != null) LinearProgressIndicator(
                                        progress = { status.progress?.coerceIn(0f, 1f) ?: 0f },
                                        color = ytm.accent, trackColor = ytm.glassMedium,
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                    ) else LinearProgressIndicator(
                                        color = ytm.accent, trackColor = ytm.glassMedium,
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { DownloadManager.cancelDownload(id) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel download of ${status.track.title}",
                                        tint = ytm.textDim,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (downloadErrors.isNotEmpty()) {
                        items(downloadErrors.entries.toList(), key = { "dl_err_${it.key}" }) { (id, err) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(RoundedCornerShape(ytm.preset.cardRadiusDp.dp))
                                    .background(ytm.glassWeak)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${downloadsList.firstOrNull { it.track.id == id }?.track?.title ?: likedTracks.firstOrNull { it.id == id }?.title ?: id}: $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ytm.textDim,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { DownloadManager.clearError(id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = ytm.textDim, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    if (downloadsList.isEmpty() && downloadStates.isEmpty() && downloadErrors.isEmpty()) {
                        item(key = "empty_dl") {
                            EmptyLibraryNote(
                                icon = Icons.Rounded.Download,
                                title = "No Downloads yet",
                                message = "Tap Download on any song, album, or playlist for offline listening."
                            )
                        }
                    } else if (downloadsList.isNotEmpty()) {
                        val dlTracks = downloadsList.map { it.track }
                        item(key = "dl_actions") {
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionPill(
                                    label = "Play all",
                                    icon = Icons.Rounded.PlayArrow,
                                    primary = true,
                                    onClick = { PlayerManager.playQueue(dlTracks, 0) }
                                )
                                ActionPill(
                                    label = "Shuffle",
                                    icon = Icons.Rounded.Shuffle,
                                    onClick = { PlayerManager.playQueue(dlTracks.shuffled(), 0) }
                                )
                                ActionPill(
                                    label = "Remove all (${formatByteSize(totalOfflineBytes)})",
                                    icon = Icons.Rounded.DeleteOutline,
                                    onClick = { DownloadManager.clearAllDownloads() }
                                )
                            }
                        }

                        itemsIndexed(downloadsList, key = { _, d -> "dl_${d.track.id}" }) { idx, dl ->
                            Column {
                                TrackRowItem(
                                    track = dl.track,
                                    isCurrent = currentTrack?.id == dl.track.id,
                                    isPlaying = isPlaying,
                                    isLiked = dl.track.id in likedIds,
                                    showAlbum = true,
                                    onClick = { PlayerManager.playQueue(dlTracks, idx) },
                                    onLikeToggle = { LocalStore.toggleLike(dl.track) },
                                    onMoreClick = { onTrackMenu(dl.track) },
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                Text(
                                    "${if (DownloadManager.isDownloaded(dl.track.id, DownloadFormat.VIDEO_WITH_AUDIO)) "Video with audio" else "Audio only"} • ${formatByteSize(dl.sizeBytes + dl.videoSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall, color = ytm.textDim,
                                    modifier = Modifier.padding(start = 74.dp, bottom = 4.dp)
                                )
                            }
                        }
                    }
                }

                LibraryTab.PLAYLISTS -> {
                    item(key = "new_pl_btn") {
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActionPill(
                                label = "New playlist",
                                icon = Icons.Rounded.Add,
                                primary = true,
                                onClick = {
                                    newPlaylistName = ""
                                    showNewPlaylistDialog = true
                                }
                            )
                            ActionPill(
                                label = "Import from Spotify",
                                icon = Icons.Rounded.LibraryMusic,
                                onClick = onOpenSpotifyImport
                            )
                        }
                    }
                    if (userPlaylists.isEmpty() && synced.playlists.isEmpty()) {
                        item(key = "empty_pl") {
                            EmptyLibraryNote(
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                title = "No Playlists yet",
                                message = "Create local playlists or sign in to load your YouTube Music playlists."
                            )
                        }
                    } else {
                        items(userPlaylists, key = { it.id }) { pl ->
                            val plInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .liquidPress(plInteraction, 0.975f)
                                    .liquidGlass(cardShape, ytm.glassWeak, highlightAlpha = 0.26f)
                                    .clickable(interactionSource = plInteraction, indication = null) { onOpenLocalPlaylist(pl.id) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val coverUrl = pl.tracks.firstOrNull()?.bestThumbUrl(240).orEmpty()
                                if (coverUrl.isNotEmpty()) {
                                    MusicCover(
                                        url = coverUrl,
                                        contentDescription = pl.title,
                                        shape = RoundedCornerShape(ytm.preset.thumbRadiusDp.dp),
                                        modifier = Modifier.size(52.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(ytm.preset.thumbRadiusDp.dp))
                                            .background(ytm.accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            contentDescription = null,
                                            tint = ytm.accent,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ytm.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "${pl.tracks.size} songs • Local",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ytm.textDim
                                    )
                                }
                                if (pl.tracks.isNotEmpty()) {
                                    LiquidGlassButton(
                                        onClick = { PlayerManager.playQueue(pl.tracks, 0) },
                                        size = 34.dp,
                                        tint = ytm.accent.copy(alpha = 0.16f),
                                        highlightAlpha = 0.36f,
                                        glowTint = ytm.accent
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play playlist",
                                            tint = ytm.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                LiquidGlassButton(
                                    onClick = { LocalStore.deletePlaylist(pl.id) },
                                    size = 34.dp,
                                    tint = ytm.surface.copy(alpha = 0.65f),
                                    highlightAlpha = 0.22f,
                                    glowTint = if (ytm.isLight) ytm.text.copy(alpha = 0.22f) else null
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete playlist",
                                        tint = ytm.text.copy(alpha = 0.84f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (synced.playlists.isNotEmpty()) {
                        item(key = "ytm_pl_hdr") {
                            Spacer(Modifier.height(4.dp))
                            ShelfHeader(title = "YouTube Music playlists")
                        }
                        val plPairs = synced.playlists.chunked(2)
                        items(plPairs.size, key = { "ytm_pl_row_$it" }) { rowIdx ->
                            val pair = plPairs[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MusicCardItem(
                                    card = pair[0],
                                    cardWidth = Dp.Unspecified,
                                    onClick = { onOpenTarget(pair[0].target) },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pair.size > 1) {
                                    MusicCardItem(
                                        card = pair[1],
                                        cardWidth = Dp.Unspecified,
                                        onClick = { onOpenTarget(pair[1].target) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                LibraryTab.SAVED -> {
                    if (combinedSaved.isEmpty()) {
                        item(key = "empty_saved") {
                            EmptyLibraryNote(
                                icon = Icons.Rounded.Bookmark,
                                title = "Nothing saved yet",
                                message = "Bookmark albums, playlists, or artists to reach them quickly here."
                            )
                        }
                    } else {
                        val pairs = combinedSaved.chunked(2)
                        items(pairs.size, key = { "saved_row_$it" }) { rowIdx ->
                            val pair = pairs[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MusicCardItem(
                                    card = pair[0],
                                    cardWidth = Dp.Unspecified,
                                    onClick = { onOpenTarget(pair[0].target) },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pair.size > 1) {
                                    MusicCardItem(
                                        card = pair[1],
                                        cardWidth = Dp.Unspecified,
                                        onClick = { onOpenTarget(pair[1].target) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                LibraryTab.HISTORY -> {
                    if (mergedHistory.isEmpty()) {
                        item(key = "empty_hist") {
                            EmptyLibraryNote(
                                icon = Icons.Rounded.History,
                                title = "No listening history",
                                message = "Songs you play will show up here for instant replay."
                            )
                        }
                    } else {
                        item(key = "hist_actions") {
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionPill(
                                    label = "Play recent",
                                    icon = Icons.Rounded.PlayArrow,
                                    primary = true,
                                    onClick = { PlayerManager.playQueue(mergedHistory, 0) }
                                )
                                if (history.isNotEmpty()) {
                                    ActionPill(
                                        label = "Clear local",
                                        icon = Icons.Rounded.DeleteOutline,
                                        onClick = { LocalStore.clearHistory() }
                                    )
                                }
                            }
                        }
                        itemsIndexed(mergedHistory, key = { _, t -> "hist_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isCurrent = currentTrack?.id == track.id,
                                isPlaying = isPlaying,
                                isLiked = track.id in likedIds,
                                showAlbum = true,
                                onClick = { PlayerManager.playQueue(mergedHistory, idx) },
                                onLikeToggle = { LocalStore.toggleLike(track) },
                                onMoreClick = { onTrackMenu(track) },
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }

                LibraryTab.QUEUE -> {
                    if (queue.isEmpty()) {
                        item(key = "empty_q") {
                            EmptyLibraryNote(
                                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                title = "Queue is empty",
                                message = "Play a song, radio, or playlist to build your Up Next queue."
                            )
                        }
                    } else {
                        itemsIndexed(queue, key = { idx, t -> "q_${idx}_${t.id}" }) { idx, track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    TrackRowItem(
                                        track = track,
                                        isCurrent = idx == currentIndex,
                                        isPlaying = isPlaying,
                                        isLiked = track.id in likedIds,
                                        onClick = { PlayerManager.playQueue(queue, idx) },
                                        onLikeToggle = { LocalStore.toggleLike(track) },
                                        onMoreClick = { onTrackMenu(track) }
                                    )
                                }
                                IconButton(
                                    onClick = { PlayerManager.removeFromQueue(idx) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove from queue",
                                        tint = ytm.textFaint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    DownloadChoiceDialog(downloadChooser)

    if (showNewPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showNewPlaylistDialog = false },
            containerColor = ytm.menuFill,
            titleContentColor = ytm.text,
            textContentColor = ytm.text,
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        LocalStore.createPlaylist(newPlaylistName)
                        showNewPlaylistDialog = false
                    }
                ) {
                    Text("Create", color = ytm.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaylistDialog = false }) {
                    Text("Cancel", color = ytm.textDim)
                }
            }
        )
    }
}

@Composable
private fun LibraryHubTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val shape = RoundedCornerShape(ytm.preset.cardRadiusDp.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "hub_scale"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) ytm.accent.copy(alpha = 0.16f) else ytm.glassWeak,
        animationSpec = tween(220),
        label = "hub_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ytm.accent.copy(alpha = 0.55f) else ytm.glassWeak,
        animationSpec = tween(220),
        label = "hub_border"
    )

    Row(
        modifier = modifier
            .height(62.dp)
            .scale(scale)
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.dp else 0.5.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(ytm.preset.thumbRadiusDp.dp + 2.dp))
                .background(if (selected) ytm.accent.copy(alpha = 0.22f) else ytm.glassMedium),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ytm.accent else ytm.text,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ytm.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ytm.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyLibraryNote(
    icon: ImageVector,
    title: String,
    message: String
) {
    val ytm = LocalYtmTheme.current
    val shape = RoundedCornerShape((ytm.preset.cardRadiusDp + 2).dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(shape)
            .background(ytm.glassWeak)
            .border(0.5.dp, ytm.glassWeak, shape)
            .padding(horizontal = 24.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(ytm.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ytm.accent,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ytm.text,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = ytm.textDim,
            textAlign = TextAlign.Center
        )
    }
}
