package com.cloudmint.musicnow.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.ui.SearchUiState
import com.cloudmint.musicnow.ui.components.ActionPill
import com.cloudmint.musicnow.ui.components.FilterChipPill
import com.cloudmint.musicnow.ui.components.MusicCardItem
import com.cloudmint.musicnow.ui.components.MusicCover
import com.cloudmint.musicnow.ui.components.ShelfHeader
import com.cloudmint.musicnow.ui.components.TrackRowItem

private enum class SearchTab(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    VIDEOS("Videos")
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    bottomPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    onTrackMenu: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val density = LocalDensity.current

    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()
    val likedIds by LocalStore.likedIds.collectAsState()

    var activeTab by remember { mutableStateOf(SearchTab.ALL) }
    var isFocused by remember { mutableStateOf(false) }
    var wasImeOpen by remember { mutableStateOf(false) }

    // Clear Compose cursor focus automatically whenever the software keyboard is dismissed
    val imeBottom = WindowInsets.ime.getBottom(density)
    val imeOpen = imeBottom > 0
    LaunchedEffect(imeOpen) {
        if (!imeOpen && wasImeOpen && isFocused) {
            focusManager.clearFocus()
        }
        wasImeOpen = imeOpen
    }

    // Pressing Back while typing dismisses focus & cursor cleanly instead of leaving Search tab
    BackHandler(enabled = isFocused) {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    // Reset filter tab whenever new results arrive
    LaunchedEffect(state.results?.query) {
        activeTab = SearchTab.ALL
    }

    fun dismissInputFocus() {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    val searchShape = RoundedCornerShape(ytm.preset.searchRadiusDp.dp)
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) ytm.accent.copy(alpha = 0.75f) else ytm.glassWeak,
        animationSpec = tween(180),
        label = "search_border"
    )
    val fillColor by animateColorAsState(
        targetValue = if (isFocused) ytm.glassMedium else ytm.glassWeak,
        animationSpec = tween(180),
        label = "search_fill"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    if (isFocused) dismissInputFocus()
                }
            }
    ) {
        // Sleek theme-matched search pill with clear focus ring, inline submit, and cursor dismissal
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(48.dp)
                .clip(searchShape)
                .background(fillColor)
                .border(if (isFocused) 1.2.dp else 0.6.dp, borderColor, searchShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (isFocused) ytm.accent else ytm.textDim,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.query.isEmpty()) {
                    Text(
                        text = "Search songs, albums, artists...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ytm.textFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ytm.text),
                    cursorBrush = SolidColor(ytm.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            dismissInputFocus()
                            onSubmit(state.query)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { isFocused = it.isFocused }
                )
            }
            if (state.query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onClear()
                        dismissInputFocus()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = ytm.textDim,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ytm.accent)
                        .clickable {
                            dismissInputFocus()
                            onSubmit(state.query)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Search",
                        tint = ytm.onAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        when {
            state.searching -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottomPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ytm.accent)
                }
            }

            (state.suggestions.isNotEmpty() || state.suggestedHits.isNotEmpty()) &&
                (state.results == null || state.results.query != state.query.trim()) -> {
                val sugListState = rememberLazyListState()
                LaunchedEffect(sugListState.isScrollInProgress) {
                    if (sugListState.isScrollInProgress && isFocused) {
                        dismissInputFocus()
                    }
                }

                LazyColumn(
                    state = sugListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = bottomPadding.calculateBottomPadding() + 24.dp
                    )
                ) {
                    items(state.suggestions, key = { "sug_${it.text}" }) { sug ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    dismissInputFocus()
                                    onSubmit(sug.text)
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = ytm.textDim,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = sug.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = ytm.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (state.suggestedHits.isNotEmpty()) {
                        item(key = "sug_div") {
                            HorizontalDivider(
                                color = ytm.glassWeak,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(state.suggestedHits, key = { "hit_${it.title}_${it.subtitle}" }) { hit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        dismissInputFocus()
                                        onOpenTarget(hit.target)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicCover(
                                    url = hit.bestThumbUrl(240),
                                    contentDescription = hit.title,
                                    shape = if (hit.isRound) CircleShape else RoundedCornerShape(ytm.preset.thumbRadiusDp.dp),
                                    modifier = Modifier.size(46.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = hit.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ytm.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hit.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ytm.textDim,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            state.error != null && state.results == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottomPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ytm.textDim,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        ActionPill(
                            label = "Try again",
                            primary = true,
                            onClick = { onSubmit(state.query) }
                        )
                    }
                }
            }

            state.results != null -> {
                val res = state.results
                if (res.isEmpty) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottomPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No results for \"${res.query}\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = ytm.textDim
                        )
                    }
                } else {
                    val resListState = rememberLazyListState()
                    LaunchedEffect(resListState.isScrollInProgress) {
                        if (resListState.isScrollInProgress && isFocused) {
                            dismissInputFocus()
                        }
                    }

                    LazyColumn(
                        state = resListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = bottomPadding.calculateBottomPadding() + 28.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        item(key = "search_tabs") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(SearchTab.entries) { tab ->
                                    FilterChipPill(
                                        label = tab.label,
                                        selected = activeTab == tab,
                                        onClick = { activeTab = tab }
                                    )
                                }
                            }
                        }

                        if (activeTab == SearchTab.ALL) {
                            val topCard = res.artists.firstOrNull {
                                it.title.equals(res.query, ignoreCase = true)
                            } ?: res.songs.firstOrNull()?.let { s ->
                                MusicCard(
                                    title = s.title,
                                    subtitle = "Song • ${s.artistLine()}",
                                    thumbs = s.thumbs,
                                    target = BrowseTarget.Song(s),
                                    links = s.artists
                                )
                            }
                            if (topCard != null) {
                                item(key = "top_result") {
                                    Column {
                                        ShelfHeader(title = "Top result")
                                        Spacer(Modifier.height(6.dp))
                                        TopResultHeroCard(
                                            card = topCard,
                                            onClick = { onOpenTarget(topCard.target) },
                                            onPlayClick = {
                                                when (val t = topCard.target) {
                                                    is BrowseTarget.Song -> PlayerManager.playRadio(t.track)
                                                    else -> onOpenTarget(t)
                                                }
                                            },
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.SONGS) && res.songs.isNotEmpty()) {
                            item(key = "songs_header") {
                                ShelfHeader(
                                    title = "Songs",
                                    trailing = {
                                        ActionPill(
                                            label = "Play all",
                                            icon = Icons.Rounded.PlayArrow,
                                            primary = true,
                                            onClick = { PlayerManager.playQueue(res.songs, 0) }
                                        )
                                    }
                                )
                            }
                            val shownSongs = if (activeTab == SearchTab.ALL) res.songs.take(6) else res.songs
                            items(shownSongs, key = { "song_${it.id}" }) { track ->
                                TrackRowItem(
                                    track = track,
                                    isCurrent = currentTrack?.id == track.id,
                                    isPlaying = isPlaying,
                                    isLiked = track.id in likedIds,
                                    showAlbum = true,
                                    onClick = { PlayerManager.playRadio(track) },
                                    onLikeToggle = { LocalStore.toggleLike(track) },
                                    onMoreClick = { onTrackMenu(track) },
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ARTISTS) && res.artists.isNotEmpty()) {
                            item(key = "artists_row") {
                                CardSectionRow(title = "Artists", cards = res.artists, onOpenTarget = onOpenTarget)
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ALBUMS) && res.albums.isNotEmpty()) {
                            item(key = "albums_row") {
                                CardSectionRow(title = "Albums", cards = res.albums, onOpenTarget = onOpenTarget)
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.PLAYLISTS) &&
                            (res.playlists.isNotEmpty() || res.communityPlaylists.isNotEmpty())
                        ) {
                            val combined = res.playlists + res.communityPlaylists
                            item(key = "playlists_row") {
                                CardSectionRow(title = "Playlists", cards = combined, onOpenTarget = onOpenTarget)
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.VIDEOS) && res.videos.isNotEmpty()) {
                            item(key = "videos_header") {
                                ShelfHeader(title = "Videos")
                            }
                            val shownVideos = if (activeTab == SearchTab.ALL) res.videos.take(5) else res.videos
                            items(shownVideos, key = { "vid_${it.id}" }) { track ->
                                TrackRowItem(
                                    track = track,
                                    isCurrent = currentTrack?.id == track.id,
                                    isPlaying = isPlaying,
                                    isLiked = track.id in likedIds,
                                    onClick = { PlayerManager.playRadio(track) },
                                    onLikeToggle = { LocalStore.toggleLike(track) },
                                    onMoreClick = { onTrackMenu(track) },
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottomPadding)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = ytm.textFaint,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Search YouTube Music",
                            style = MaterialTheme.typography.titleLarge,
                            color = ytm.text
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Find songs, albums, artists, and playlists",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ytm.textDim
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopResultHeroCard(
    card: MusicCard,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ytm = LocalYtmTheme.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((ytm.preset.cardRadiusDp + 4).dp))
            .background(ytm.glassWeak)
            .border(1.dp, ytm.glassWeak, RoundedCornerShape((ytm.preset.cardRadiusDp + 4).dp))
            .clickable(onClick = onClick)
            .padding(18.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            MusicCover(
                url = card.bestThumbUrl(480),
                contentDescription = card.title,
                shape = if (card.isRound) CircleShape else RoundedCornerShape(ytm.preset.cardRadiusDp.dp),
                modifier = Modifier.size(92.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = card.title,
                style = MaterialTheme.typography.headlineMedium,
                color = ytm.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 60.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = card.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ytm.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 60.dp)
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(48.dp)
                .clip(CircleShape)
                .background(ytm.accent)
                .clickable(onClick = onPlayClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = ytm.onAccent,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun CardSectionRow(
    title: String,
    cards: List<MusicCard>,
    onOpenTarget: (BrowseTarget) -> Unit
) {
    Column {
        ShelfHeader(title = title)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(cards, key = { "${it.title}_${it.subtitle}_${it.target.hashCode()}" }) { card ->
                MusicCardItem(card = card, onClick = { onOpenTarget(card.target) })
            }
        }
    }
}
