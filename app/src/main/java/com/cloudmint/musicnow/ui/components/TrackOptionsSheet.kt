package com.cloudmint.musicnow.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.LocalStore
import kotlinx.coroutines.launch
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackOptionsSheet(
    track: Track,
    onDismiss: () -> Unit,
    onOpenDownloads: () -> Unit,
    onNavigate: (BrowseTarget) -> Unit
) {
    val ytm = LocalYtmTheme.current
    val likedIds by LocalStore.likedIds.collectAsState()
    val downloadedIds by DownloadManager.downloadedIds.collectAsState()
    val downloadStates by DownloadManager.downloadStates.collectAsState()
    val playlists by LocalStore.userPlaylists.collectAsState()
    val isLiked = track.id in likedIds
    val isDownloaded = track.id in downloadedIds
    val downloadStatus = downloadStates[track.id]
    val isVideoDownloaded = DownloadManager.isDownloaded(track.id, DownloadFormat.VIDEO_WITH_AUDIO)
    val chooser = rememberDownloadChooserState()
    val scope = rememberCoroutineScope()
    var exportNotice by remember(track.id) { mutableStateOf<String?>(null) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicCover(
                    url = track.bestThumbUrl(240),
                    contentDescription = track.title,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(52.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ytm.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.artistLine(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ytm.textDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = ytm.glassWeak, modifier = Modifier.padding(vertical = 8.dp))

            if (!showPlaylistPicker) {
                SheetActionRow(
                    icon = Icons.Rounded.Radio,
                    label = "Start radio",
                    onClick = {
                        PlayerManager.playRadio(track)
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    label = "Play next",
                    onClick = {
                        PlayerManager.playNextInQueue(track)
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Add to queue",
                    onClick = {
                        PlayerManager.enqueue(track)
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
                    iconTint = if (isLiked) Color(0xFFFF3048) else ytm.text,
                    onClick = {
                        LocalStore.toggleLike(track)
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = "Add to playlist",
                    onClick = { showPlaylistPicker = true }
                )
                when {
                    downloadStatus != null -> {
                        val pct = downloadStatus.progress?.let { (it * 100).toInt() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenDownloads)
                                .padding(horizontal = 20.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (downloadStatus.progress != null) CircularProgressIndicator(
                                progress = { downloadStatus.progress?.coerceIn(0f, 1f) ?: 0f },
                                color = ytm.accent, strokeWidth = 2.2.dp, modifier = Modifier.size(22.dp)
                            ) else CircularProgressIndicator(color = ytm.accent, strokeWidth = 2.2.dp, modifier = Modifier.size(22.dp))
                            Text(
                                text = "${downloadStatus.format.displayName}: ${downloadStatus.phase.label}${pct?.let { " $it%" } ?: ""} • Open Downloads",
                                style = MaterialTheme.typography.bodyLarge,
                                color = ytm.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    else -> {
                        SheetActionRow(
                            icon = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            label = when {
                                isVideoDownloaded -> "Video with audio saved • Download options"
                                isDownloaded -> "Audio saved • Add video or download"
                                else -> "Download song"
                            },
                            iconTint = ytm.accent,
                            onClick = { chooser.request(listOf(track)) }
                        )
                        if (isDownloaded) {
                            SheetActionRow(
                                icon = Icons.Rounded.LibraryMusic,
                                label = exportNotice ?: "Save copy to Music folder",
                                iconTint = ytm.accent,
                                onClick = {
                                    scope.launch {
                                        val res = DownloadManager.saveCopyToDeviceMusic(track.id)
                                        exportNotice = res.fold(
                                            onSuccess = { it },
                                            onFailure = { it.message ?: "Export failed" }
                                        )
                                    }
                                }
                            )
                            SheetActionRow(
                                icon = Icons.Rounded.DeleteOutline,
                                label = "Remove downloaded song",
                                iconTint = Color(0xFFFF6B6B),
                                onClick = {
                                    DownloadManager.removeDownload(track.id)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
                track.album?.id?.let { albumId ->
                    SheetActionRow(
                        icon = Icons.Rounded.Album,
                        label = "Go to album (${track.album.name})",
                        onClick = {
                            onDismiss()
                            onNavigate(BrowseTarget.Album(albumId))
                        }
                    )
                }
                track.artists.firstOrNull { it.id != null }?.let { artist ->
                    SheetActionRow(
                        icon = Icons.Rounded.Person,
                        label = "Go to artist (${artist.name})",
                        onClick = {
                            onDismiss()
                            onNavigate(BrowseTarget.Artist(artist.id!!))
                        }
                    )
                }
            } else {
                Text(
                    text = "Add to playlist",
                    style = MaterialTheme.typography.titleMedium,
                    color = ytm.text,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                SheetActionRow(
                    icon = Icons.Rounded.Add,
                    label = "New playlist",
                    iconTint = ytm.accent,
                    onClick = { showCreatePlaylist = true }
                )
                playlists.forEach { pl ->
                    SheetActionRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = "${pl.title} (${pl.tracks.size})",
                        onClick = {
                            LocalStore.addTrackToPlaylist(pl.id, track)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
    DownloadChoiceDialog(chooser)

    if (showCreatePlaylist) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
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
                        LocalStore.createPlaylist(newPlaylistName, track)
                        showCreatePlaylist = false
                        onDismiss()
                    }
                ) {
                    Text("Create", color = ytm.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) {
                    Text("Cancel", color = ytm.textDim)
                }
            }
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color? = null,
    onClick: () -> Unit
) {
    val ytm = LocalYtmTheme.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .liquidPress(interaction, 0.97f)
            .liquidGlass(RoundedCornerShape(12.dp), ytm.glassWeak.copy(alpha = 0.35f), highlightAlpha = 0.22f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint ?: ytm.text,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = ytm.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
