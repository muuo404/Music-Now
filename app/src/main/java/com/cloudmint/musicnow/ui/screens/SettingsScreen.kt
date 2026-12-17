package com.cloudmint.musicnow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.cloudmint.musicnow.crash.CrashReporter
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.SpotifyPlaylistEntry
import com.cloudmint.musicnow.data.StreamResolver
import com.cloudmint.musicnow.data.YtChannel
import com.cloudmint.musicnow.data.YtmApi
import com.cloudmint.musicnow.data.formatByteSize
import com.cloudmint.musicnow.model.AudioQualityPref
import com.cloudmint.musicnow.model.VideoQualityPref
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.AccentMode
import com.cloudmint.musicnow.theme.AppFontFamily
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.theme.ThemeMode
import com.cloudmint.musicnow.theme.ThemePresets
import com.cloudmint.musicnow.theme.YtmThemePreset
import com.cloudmint.musicnow.ui.AccountUiState
import com.cloudmint.musicnow.ui.ManualUpdateState
import com.cloudmint.musicnow.ui.SpotifyUiState
import com.cloudmint.musicnow.ui.components.AccountAvatar
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.FilterChipPill
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.animatedLiquidGlass
import com.cloudmint.musicnow.ui.components.liquidGlass
import com.cloudmint.musicnow.ui.components.liquidPress
import com.cloudmint.musicnow.ui.components.displayName
import kotlin.math.roundToInt

private val customSwatches = listOf(
    0xFFFF3048L,
    0xFFFA586AL,
    0xFF3B82F6L,
    0xFF8B5CF6L,
    0xFF10B981L,
    0xFFF59E0BL,
    0xFF06B6D4L,
    0xFFFFB4A9L
)

private val countryOptions = listOf(
    "US" to "United States",
    "KE" to "Kenya",
    "GB" to "United Kingdom",
    "CA" to "Canada",
    "DE" to "Germany",
    "JP" to "Japan",
    "IN" to "India",
    "BR" to "Brazil",
    "NG" to "Nigeria",
    "ZA" to "South Africa",
    "AU" to "Australia"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    accountState: AccountUiState,
    spotifyState: SpotifyUiState,
    manualUpdate: ManualUpdateState,
    installedVersion: String,
    onCheckForUpdates: () -> Unit,
    onViewRelease: (String) -> Unit,
    bottomPadding: PaddingValues,
    onRegionChanged: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOut: () -> Unit,
    onRefreshAccount: () -> Unit,
    onSwitchChannel: (YtChannel) -> Unit,
    onSpotifyConnect: () -> Unit,
    onSpotifyRefresh: () -> Unit,
    onSpotifyUnlink: () -> Unit,
    onSpotifyImportPlaylist: (SpotifyPlaylistEntry) -> Unit,
    onSpotifyImportLink: (String) -> Unit,
    onDismissSpotifyStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val ctx = LocalContext.current
    val prefs by LocalStore.appPrefs.collectAsState()
    var showEqSheet by remember { mutableStateOf(false) }
    var cacheClearedMsg by remember { mutableStateOf<String?>(null) }
    var spotifyLinkInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = bottomPadding.calculateBottomPadding() + 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "set_title") {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.displaySmall,
                color = ytm.text,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Google / YouTube Music Account (ytm-rs sign-in parity)
        item(key = "set_account") {
            val session = accountState.session
            SettingsCardSection(title = "Account & Sync") {
                if (session?.isSignedIn == true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AccountAvatar(
                            isSignedIn = true,
                            name = session.accountName,
                            avatarUrl = session.accountAvatarUrl,
                            size = 50.dp
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = session.accountName.ifBlank { "Signed in" },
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
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (session.accountEmail.isNotBlank()) {
                                Text(
                                    text = session.accountEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ytm.textDim,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (session.accountHandle.isNotBlank() && session.accountHandle != session.accountEmail) {
                                Text(
                                    text = session.accountHandle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ytm.textFaint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (session.channels.size > 1) {
                        SettingsDivider()
                        Text("Switch channel", style = MaterialTheme.typography.titleSmall, color = ytm.text)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            session.channels.forEach { ch ->
                                FilterChipPill(
                                    label = ch.name,
                                    selected = ch.selected,
                                    onClick = { onSwitchChannel(ch) }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActionPill(
                            label = if (accountState.syncingLibrary) "Syncing…" else "Sync library",
                            primary = true,
                            fullWidth = true,
                            onClick = onRefreshAccount,
                            modifier = Modifier.weight(1f)
                        )
                        ActionPill(
                            label = "Sign out",
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            fullWidth = true,
                            onClick = onSignOut,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(ytm.accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (accountState.signingIn) {
                                CircularProgressIndicator(
                                    color = ytm.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PersonOutline,
                                    contentDescription = null,
                                    tint = ytm.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "YouTube Music account",
                                style = MaterialTheme.typography.titleMedium,
                                color = ytm.text
                            )
                            Text(
                                text = "Sign in with Google for personalized Home picks, Liked Music, Playlists, and History.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ytm.textDim
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ActionPill(
                        label = if (accountState.signingIn) "Verifying session…" else "Sign in with Google",
                        icon = Icons.Rounded.PersonOutline,
                        primary = true,
                        fullWidth = true,
                        onClick = onSignInClick
                    )
                }

                accountState.authError?.let { err ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF6B6B)
                    )
                }
            }
        }

        // Spotify Account Link & Playlist Import
        item(key = "set_spotify") {
            val spSession = spotifyState.session
            val spotifyGreen = Color(0xFF1DB954)
            SettingsCardSection("Spotify Link & Import") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(spotifyGreen.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (spotifyState.connecting) {
                            CircularProgressIndicator(
                                color = spotifyGreen,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (spSession != null) Icons.Rounded.CheckCircle else Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = spotifyGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (spSession != null) {
                                spSession.accountName.ifBlank { "Spotify connected" }
                            } else {
                                "Link Spotify account"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = ytm.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (spSession != null) {
                                "${spSession.playlists.size} sources ready • Matches tracks into local MusicNow playlists"
                            } else {
                                "Sign in cleanly via Spotify Web to import Liked Songs & playlists into MusicNow."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ytm.textDim
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (spSession == null) {
                    ActionPill(
                        label = if (spotifyState.connecting) "Connecting…" else "Connect Spotify",
                        icon = Icons.Rounded.Link,
                        primary = true,
                        fullWidth = true,
                        onClick = { if (!spotifyState.connecting) onSpotifyConnect() }
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActionPill(
                            label = if (spotifyState.connecting) "Refreshing…" else "Refresh playlists",
                            icon = Icons.Rounded.Refresh,
                            primary = true,
                            fullWidth = true,
                            onClick = { if (!spotifyState.connecting) onSpotifyRefresh() },
                            modifier = Modifier.weight(1f)
                        )
                        ActionPill(
                            label = "Unlink",
                            icon = Icons.Rounded.LinkOff,
                            fullWidth = true,
                            onClick = onSpotifyUnlink,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (spotifyState.importing) {
                    Spacer(Modifier.height(12.dp))
                    val frac = if (spotifyState.importTotal > 0) {
                        (spotifyState.importDone.toFloat() / spotifyState.importTotal.toFloat()).coerceIn(0f, 1f)
                    } else null
                    Text(
                        text = buildString {
                            append(spotifyState.importStage ?: "Importing…")
                            if (spotifyState.importTotal > 0) {
                                append(" (${spotifyState.importDone}/${spotifyState.importTotal})")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = spotifyGreen
                    )
                    Spacer(Modifier.height(6.dp))
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac },
                            color = spotifyGreen,
                            trackColor = ytm.glassWeak,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        LinearProgressIndicator(
                            color = spotifyGreen,
                            trackColor = ytm.glassWeak,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                spotifyState.statusMessage?.let { msg ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = spotifyGreen,
                        modifier = Modifier.clickable(onClick = onDismissSpotifyStatus)
                    )
                }

                spotifyState.error?.let { err ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF6B6B),
                        modifier = Modifier.clickable(onClick = onDismissSpotifyStatus)
                    )
                }

                if (spSession != null) {
                    SettingsDivider()
                    Text(
                        text = "Paste any Spotify playlist link or pick a playlist below:",
                        style = MaterialTheme.typography.labelMedium,
                        color = ytm.textDim
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = spotifyLinkInput,
                            onValueChange = { spotifyLinkInput = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "https://open.spotify.com/playlist/...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ytm.textFaint
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = spotifyGreen,
                                unfocusedBorderColor = ytm.glassWeak,
                                focusedTextColor = ytm.text,
                                unfocusedTextColor = ytm.text,
                                cursorColor = spotifyGreen
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        ActionPill(
                            label = "Import",
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            primary = true,
                            onClick = {
                                val trimmed = spotifyLinkInput.trim()
                                if (trimmed.isNotEmpty() && !spotifyState.importing) {
                                    onSpotifyImportLink(trimmed)
                                }
                            }
                        )
                    }

                    if (spSession.playlists.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            spSession.playlists.forEach { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ytm.glassWeak)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val art = entry.artUrl.orEmpty()
                                    if (art.isNotEmpty()) {
                                        MusicCover(
                                            url = art,
                                            contentDescription = entry.name,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.size(40.dp)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(spotifyGreen.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                contentDescription = null,
                                                tint = spotifyGreen,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ytm.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = buildList {
                                            if (entry.owner.isNotBlank()) add(entry.owner)
                                            entry.count?.let { add("$it tracks") }
                                        }.joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ytm.textDim,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    ActionPill(
                                        label = "Import",
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        onClick = { if (!spotifyState.importing) onSpotifyImportPlaylist(entry) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Theme Presets (ytm-rs signature!)
        item(key = "set_themes") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Themes", "Rebuilt from ytm-rs presets")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(ThemePresets.ALL, key = { it.id }) { preset ->
                        ThemePresetCard(
                            preset = preset,
                            selected = prefs.themeId == preset.id,
                            onClick = {
                                LocalStore.updatePrefs {
                                    it.copy(
                                        themeId = preset.id,
                                        fontFamily = preset.defaultFont
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        // Colours & Typography
        item(key = "set_colours") {
            SettingsCardSection(title = "Colours & Type") {
                Text("Mode", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ThemeMode.entries) { mode ->
                        FilterChipPill(
                            label = mode.label,
                            selected = prefs.themeMode == mode,
                            onClick = { LocalStore.updatePrefs { it.copy(themeMode = mode) } }
                        )
                    }
                }

                SettingsDivider()

                Text("Accent colour", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AccentMode.entries) { mode ->
                        FilterChipPill(
                            label = mode.label,
                            selected = prefs.accentMode == mode,
                            onClick = { LocalStore.updatePrefs { it.copy(accentMode = mode) } }
                        )
                    }
                }

                if (prefs.accentMode == AccentMode.CUSTOM) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        customSwatches.forEach { argb ->
                            val selected = prefs.customAccentArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb.toInt()))
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) ytm.text else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { LocalStore.updatePrefs { it.copy(customAccentArgb = argb) } }
                            )
                        }
                    }
                }

                SettingsDivider()

                Text("Font", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppFontFamily.entries) { font ->
                        FilterChipPill(
                            label = font.label,
                            selected = prefs.fontFamily == font,
                            onClick = { LocalStore.updatePrefs { it.copy(fontFamily = font) } }
                        )
                    }
                }
            }
        }

        // Appearance toggles
        item(key = "set_appearance") {
            SettingsCardSection(title = "Appearance") {
                SettingToggleRow(
                    title = "Animated background",
                    desc = "Drifting album-art Kawarp gradient behind pages and Now Playing",
                    checked = prefs.animatedBg,
                    onCheckedChange = { v -> LocalStore.updatePrefs { it.copy(animatedBg = v) } }
                )
                SettingsDivider()
                SettingToggleRow(
                    title = "Audio visualizer",
                    desc = "Animated bars along the bottom of Now Playing",
                    checked = prefs.showVisualizer,
                    onCheckedChange = { v -> LocalStore.updatePrefs { it.copy(showVisualizer = v) } }
                )
                SettingsDivider()
                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Background brightness", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                        Text("${(prefs.bgBrightness * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                    }
                    Slider(
                        value = prefs.bgBrightness,
                        onValueChange = { v -> LocalStore.updatePrefs { it.copy(bgBrightness = v) } },
                        valueRange = 0.4f..1.5f,
                        colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                    )
                }
            }
        }

        // Playback & Sound
        item(key = "set_playback") {
            SettingsCardSection(title = "Sound & Quality") {
                Text("Audio streaming quality", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioQualityPref.entries.forEach { q ->
                        val selected = prefs.audioQuality == q
                        val interaction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidPress(interaction, 0.97f)
                                .animatedLiquidGlass(
                                    shape = RoundedCornerShape(12.dp),
                                    tint = if (selected) ytm.accent.copy(alpha = 0.18f) else ytm.glassWeak,
                                    highlightAlpha = if (selected) 0.44f else 0.20f,
                                    glowTint = if (selected) ytm.accent else null
                                )
                                .clickable(interactionSource = interaction, indication = null) {
                                    LocalStore.updatePrefs { it.copy(audioQuality = q) }
                                    StreamResolver.clearCache()
                                    PlayerManager.reapplyCurrentQuality()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(q.label, style = MaterialTheme.typography.titleSmall, color = ytm.text)
                                Text(q.desc, style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                            }
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ytm.accent)
                            }
                        }
                    }
                }
                SettingsDivider()
                Text("Music video quality", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoQualityPref.entries.forEach { v ->
                        val selected = prefs.videoQuality == v
                        val interaction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidPress(interaction, 0.97f)
                                .animatedLiquidGlass(
                                    shape = RoundedCornerShape(12.dp),
                                    tint = if (selected) ytm.accent.copy(alpha = 0.18f) else ytm.glassWeak,
                                    highlightAlpha = if (selected) 0.44f else 0.20f,
                                    glowTint = if (selected) ytm.accent else null
                                )
                                .clickable(interactionSource = interaction, indication = null) {
                                    LocalStore.updatePrefs { it.copy(videoQuality = v) }
                                    StreamResolver.clearCache()
                                    PlayerManager.reapplyCurrentQuality()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(v.label, style = MaterialTheme.typography.titleSmall, color = ytm.text)
                                Text(v.desc, style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                            }
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ytm.accent)
                            }
                        }
                    }
                }
                SettingsDivider()
                ActionPill(
                    label = "Open Equalizer & Speed",
                    icon = Icons.Rounded.Equalizer,
                    primary = true,
                    fullWidth = true,
                    onClick = { showEqSheet = true }
                )
            }
        }

        // Lyrics settings
        item(key = "set_lyrics") {
            SettingsCardSection(title = "Lyrics") {
                SettingToggleRow(
                    title = "Word-by-word karaoke",
                    desc = "Animate individual words when Unison provides syllable or word timing",
                    checked = prefs.karaokeWordSync,
                    onCheckedChange = { v -> LocalStore.updatePrefs { it.copy(karaokeWordSync = v) } }
                )
                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Timing offset", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                        Text(
                            text = "${if (prefs.lyricOffsetMs >= 0) "+" else ""}${prefs.lyricOffsetMs / 1000f} s",
                            style = MaterialTheme.typography.bodySmall,
                            color = ytm.textDim
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionPill(
                            label = "-0.1s",
                            onClick = {
                                LocalStore.updatePrefs { it.copy(lyricOffsetMs = (it.lyricOffsetMs - 100).coerceIn(-3000, 3000)) }
                            }
                        )
                        ActionPill(
                            label = "+0.1s",
                            onClick = {
                                LocalStore.updatePrefs { it.copy(lyricOffsetMs = (it.lyricOffsetMs + 100).coerceIn(-3000, 3000)) }
                            }
                        )
                    }
                }
            }
        }

        // Region
        item(key = "set_region") {
            SettingsCardSection(title = "Content Region") {
                Text(
                    text = "Country for Home feed & Charts (${YtmApi.countryCode})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ytm.textDim
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(countryOptions, key = { it.first }) { (code, name) ->
                        FilterChipPill(
                            label = "$name ($code)",
                            selected = YtmApi.countryCode == code,
                            onClick = {
                                YtmApi.setRegion("en", code)
                                onRegionChanged()
                            }
                        )
                    }
                }
            }
        }

        item(key = "set_downloads") {
            SettingsCardSection(title = "Downloads") {
                SettingToggleRow(
                    title = "Ask every time",
                    desc = "Choose audio or video each time you download a song or batch",
                    checked = prefs.askDownloadFormat,
                    onCheckedChange = { enabled -> LocalStore.updatePrefs { it.copy(askDownloadFormat = enabled) } }
                )
                SettingsDivider()
                Text("Default format", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Text("Used when Ask every time is off", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DownloadFormat.entries.forEach { format ->
                        FilterChipPill(
                            label = format.displayName,
                            selected = prefs.defaultDownloadFormat == format,
                            onClick = { LocalStore.updatePrefs { it.copy(defaultDownloadFormat = format) } }
                        )
                    }
                }
                SettingsDivider()
                Text("Unmetered/Wi-Fi simultaneous downloads: ${prefs.wifiDownloadLimit}", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Text("More parallel tracks can use more bandwidth and battery on unmetered networks.", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                Slider(
                    value = prefs.wifiDownloadLimit.toFloat(),
                    onValueChange = { value -> LocalStore.updatePrefs { it.copy(wifiDownloadLimit = value.roundToInt().coerceIn(1, 6)) } },
                    valueRange = 1f..6f,
                    steps = 4,
                    colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                )
                SettingsDivider()
                Text("Mobile/metered simultaneous downloads: ${prefs.mobileDownloadLimit}", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Text("Parallel downloads can consume mobile data faster; unknown networks use this limit.", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                Slider(
                    value = prefs.mobileDownloadLimit.toFloat(),
                    onValueChange = { value -> LocalStore.updatePrefs { it.copy(mobileDownloadLimit = value.roundToInt().coerceIn(1, 6)) } },
                    valueRange = 1f..6f,
                    steps = 4,
                    colors = SliderDefaults.colors(thumbColor = ytm.accent, activeTrackColor = ytm.accent)
                )
                SettingsDivider()
                Text("MusicNow > Library > Downloads (private app storage)", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
                Text("Uninstalling MusicNow removes offline copies. Save copy to Music folder exports audio separately.", style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
            }
        }

        // Storage & About
        item(key = "set_about") {
            val downloadedList by DownloadManager.downloads.collectAsState()
            val downloadedBytes = remember(downloadedList) { DownloadManager.totalSizeBytes() }
            SettingsCardSection(title = "Storage & About") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Offline songs", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                        Text(
                            text = if (downloadedList.isEmpty()) "No songs downloaded yet"
                            else "${downloadedList.size} songs • ${formatByteSize(downloadedBytes)} stored on device",
                            style = MaterialTheme.typography.bodySmall,
                            color = ytm.textDim
                        )
                    }
                    if (downloadedList.isNotEmpty()) {
                        ActionPill(
                            label = "Delete all",
                            icon = Icons.Rounded.DeleteSweep,
                            onClick = { DownloadManager.clearAllDownloads() }
                        )
                    }
                }
                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stream & image cache", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                        Text(
                            text = cacheClearedMsg ?: "Clear cached audio URLs and album artwork",
                            style = MaterialTheme.typography.bodySmall,
                            color = ytm.textDim
                        )
                    }
                    ActionPill(
                        label = "Clear",
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = {
                            StreamResolver.clearCache()
                            ctx.imageLoader.memoryCache?.clear()
                            cacheClearedMsg = "Cache cleared"
                        }
                    )
                }
                SettingsDivider()
                val crashOptedOut = CrashReporter.isOptedOut(ctx)
                SettingToggleRow(
                    title = "Crash reporting",
                    desc = "Automatically send technical crash/freeze reports to help improve reliability. Reports are kept until manually deleted by operators.",
                    checked = !crashOptedOut,
                    onCheckedChange = { enabled ->
                        CrashReporter.setOptOut(ctx, !enabled)
                    }
                )
                SettingsDivider()
                Text("MusicNow $installedVersion", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Text(
                    text = when (manualUpdate) {
                        ManualUpdateState.Idle -> "Check GitHub for a newer release"
                        ManualUpdateState.Checking -> "Checking GitHub releases..."
                        is ManualUpdateState.Newer -> "Version ${manualUpdate.release.tag.removePrefix("v")} is available"
                        ManualUpdateState.Current -> "You're up to date"
                        ManualUpdateState.Failed -> "Couldn't check right now. Try again later."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ytm.textDim
                )
                Spacer(Modifier.height(8.dp))
                ActionPill(
                    label = "Check for updates",
                    icon = Icons.Rounded.Refresh,
                    onClick = { if (manualUpdate != ManualUpdateState.Checking) onCheckForUpdates() }
                )
                if (manualUpdate is ManualUpdateState.Newer) {
                    Spacer(Modifier.height(8.dp))
                    ActionPill(
                        label = "View release",
                        icon = Icons.Rounded.Verified,
                        onClick = { onViewRelease(manualUpdate.release.pageUrl) }
                    )
                }
                SettingsDivider()
                Text("MusicNow (ytm-rs Android)", style = MaterialTheme.typography.titleMedium, color = ytm.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Native Jetpack Compose + Media3 ExoPlayer port inspired by ytm-rs, using YouTube Music InnerTube, Unison & LRCLib.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ytm.textDim
                )
            }
        }
    }

    if (showEqSheet) {
        SoundAndEqSheet(onDismiss = { showEqSheet = false })
    }
}

@Composable
private fun ThemePresetCard(
    preset: YtmThemePreset,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ytm = LocalYtmTheme.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(176.dp)
            .liquidPress(interaction, 0.955f)
            .animatedLiquidGlass(
                shape = RoundedCornerShape(16.dp),
                tint = ytm.surface.copy(alpha = 0.86f),
                highlightAlpha = if (selected) 0.56f else 0.24f,
                borderWidth = if (selected) 1.5.dp else 0.9.dp,
                glowTint = if (selected) ytm.accent else null
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp)
    ) {
        // Mini visual swatch representing the theme's backdrop + cover + accent
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(preset.darkBg, preset.previewAccent.copy(alpha = 0.55f), preset.darkSurface)
                    )
                )
                .padding(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.CenterStart)
                    .clip(if (preset.coverShape.name == "RECORD") CircleShape else RoundedCornerShape(preset.coverRadiusDp.coerceAtMost(12).dp))
                    .background(preset.previewAccent)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = preset.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = ytm.text,
            maxLines = 1
        )
        Text(
            text = "by ${preset.creator}",
            style = MaterialTheme.typography.labelSmall,
            color = ytm.textFaint
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = preset.blurb,
            style = MaterialTheme.typography.bodySmall,
            color = ytm.textDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionLabel(title: String, subtitle: String? = null) {
    val ytm = LocalYtmTheme.current
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = ytm.text)
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
        }
    }
}

@Composable
private fun SettingsCardSection(
    title: String,
    content: @Composable () -> Unit
) {
    val ytm = LocalYtmTheme.current
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = ytm.text,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    shape = RoundedCornerShape(18.dp),
                    tint = ytm.surface.copy(alpha = 0.84f),
                    highlightAlpha = if (ytm.isLight) 0.42f else 0.24f,
                    borderWidth = 1.dp
                )
                .padding(16.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val ytm = LocalYtmTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ytm.text)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = ytm.textDim)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ytm.onAccent,
                checkedTrackColor = ytm.accent
            )
        )
    }
}

@Composable
private fun SettingsDivider() {
    val ytm = LocalYtmTheme.current
    HorizontalDivider(color = ytm.glassWeak, modifier = Modifier.padding(vertical = 12.dp))
}
