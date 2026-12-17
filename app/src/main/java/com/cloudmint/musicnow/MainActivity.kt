package com.cloudmint.musicnow

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.cloudmint.musicnow.data.BuildVersion
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.UpdateRepository
import com.cloudmint.musicnow.player.PlayerManager
import com.cloudmint.musicnow.theme.LocalYtmTheme
import com.cloudmint.musicnow.theme.MusicNowTheme
import com.cloudmint.musicnow.ui.AppViewModel
import com.cloudmint.musicnow.ui.NavRoute
import com.cloudmint.musicnow.ui.components.AnimatedArtBackdrop
import com.cloudmint.musicnow.ui.components.FloatingMiniPlayer
import com.cloudmint.musicnow.ui.components.GoogleSignInSheet
import com.cloudmint.musicnow.ui.components.SpotifySignInSheet
import com.cloudmint.musicnow.ui.components.TrackOptionsSheet
import com.cloudmint.musicnow.ui.components.YtmBottomNavBar
import com.cloudmint.musicnow.ui.components.YtmTopBar
import com.cloudmint.musicnow.ui.screens.ArtistDetailScreen
import com.cloudmint.musicnow.ui.screens.CollectionDetailScreen
import com.cloudmint.musicnow.ui.screens.ExploreScreen
import com.cloudmint.musicnow.ui.screens.HomeScreen
import com.cloudmint.musicnow.ui.screens.LibraryScreen
import com.cloudmint.musicnow.ui.screens.LocalPlaylistDetailScreen
import com.cloudmint.musicnow.ui.screens.MoodDetailScreen
import com.cloudmint.musicnow.ui.screens.NowPlayingScreen
import com.cloudmint.musicnow.ui.screens.SearchScreen
import com.cloudmint.musicnow.ui.screens.SettingsScreen

class MainActivity : ComponentActivity() {

    private val updates by lazy { UpdateRepository.create(applicationContext) }
    private val vm by lazy { ViewModelProvider(this)[AppViewModel::class.java] }

    private fun isLauncherIntent(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PlayerManager.connectMediaService(applicationContext)
        vm.attachUpdates(updates)
        if (savedInstanceState == null && isLauncherIntent(intent)) vm.onLauncherEntry()

        setContent {
            val prefs by LocalStore.appPrefs.collectAsState()
            val coverAccent by PlayerManager.dominantColor.collectAsState()
            val nowPlayingOpen by vm.nowPlayingOpen.collectAsState()

            MusicNowTheme(
                prefs = prefs,
                coverAccent = coverAccent,
                nowPlayingOpen = nowPlayingOpen
            ) {
                MusicNowRoot(vm = vm, installedVersion = BuildVersion.name(this@MainActivity) ?: "unknown", onViewRelease = ::viewRelease)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isLauncherIntent(intent)) vm.onLauncherEntry()
    }

    private fun viewRelease(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            vm.dismissUpdate()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No browser available to view this release", Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "Cannot open the release page", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun MusicNowRoot(vm: AppViewModel, installedVersion: String, onViewRelease: (String) -> Unit) {
    val ytm = LocalYtmTheme.current
    val prefs by LocalStore.appPrefs.collectAsState()
    val backStack by vm.backStack.collectAsState()
    val currentRoute = backStack.lastOrNull() ?: NavRoute.Home
    val nowPlayingOpen by vm.nowPlayingOpen.collectAsState()
    val trackForMenu by vm.selectedTrackForMenu.collectAsState()
    val openDownloadsRequest by vm.openDownloadsRequest.collectAsState()

    val homeState by vm.homeState.collectAsState()
    val exploreState by vm.exploreState.collectAsState()
    val searchState by vm.searchState.collectAsState()
    val detailState by vm.detailState.collectAsState()
    val accountState by vm.accountState.collectAsState()
    val spotifyState by vm.spotifyState.collectAsState()
    val availableUpdate by vm.availableUpdate.collectAsState()

    val currentTrack by PlayerManager.currentTrack.collectAsState()
    val isPlaying by PlayerManager.isPlaying.collectAsState()
    val isBuffering by PlayerManager.isBuffering.collectAsState()
    val positionMs by PlayerManager.positionMs.collectAsState()
    val durationMs by PlayerManager.durationMs.collectAsState()
    val paletteColors by PlayerManager.paletteColors.collectAsState()
    val errorMsg by PlayerManager.errorMessage.collectAsState()

    BackHandler(enabled = nowPlayingOpen || backStack.size > 1 || currentRoute != NavRoute.Home) {
        vm.navigateBack()
    }

    val bottomClearance = if (currentTrack != null) 154.dp else 80.dp
    val bottomPadding = PaddingValues(bottom = bottomClearance)

    Box(modifier = Modifier.fillMaxSize()) {
        // ytm-rs animated cover-reactive backdrop behind every page
        AnimatedArtBackdrop(
            paletteColors = paletteColors,
            bgStyle = ytm.preset.pageBgStyle,
            animated = prefs.animatedBg,
            isPlaying = isPlaying,
            isNowPlaying = false,
            brightness = prefs.bgBrightness,
            speedMultiplier = ytm.preset.bgSpeed
        )

        Column(modifier = Modifier.fillMaxSize()) {
            YtmTopBar(
                currentRoute = currentRoute,
                canGoBack = backStack.size > 1 || currentRoute is NavRoute.Settings,
                onBack = { vm.navigateBack() },
                onLogoClick = { vm.selectTab(NavRoute.Home) },
                onAccountClick = {
                    if (accountState.session?.isSignedIn == true) {
                        if (currentRoute !is NavRoute.Settings) vm.navigateTo(NavRoute.Settings)
                    } else {
                        vm.openSignInSheet(true)
                    }
                },
                onSettingsClick = {
                    if (currentRoute is NavRoute.Settings) vm.navigateBack()
                    else vm.navigateTo(NavRoute.Settings)
                },
                isSignedIn = accountState.session?.isSignedIn == true,
                accountName = accountState.session?.accountName.orEmpty(),
                accountAvatarUrl = accountState.session?.accountAvatarUrl
            )

            // Smooth ytm-rs page fade + rise transition
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 28 }) togetherWith
                        fadeOut(tween(140))
                },
                label = "page_transition",
                modifier = Modifier.weight(1f)
            ) { route ->
                when (route) {
                    NavRoute.Home -> HomeScreen(
                        state = homeState,
                        bottomPadding = bottomPadding,
                        onChipClick = { vm.loadHome(it) },
                        onRetry = { vm.loadHome(homeState.selectedChipParams) },
                        onPullRefresh = { vm.loadHome(homeState.selectedChipParams, isPullRefresh = true) },
                        onLoadMore = { vm.loadMoreHome() },
                        onOpenTarget = { vm.openTarget(it) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    NavRoute.Explore -> ExploreScreen(
                        state = exploreState,
                        bottomPadding = bottomPadding,
                        onRetry = { vm.loadExplore(force = true) },
                        onPullRefresh = { vm.loadExplore(force = true, isPullRefresh = true) },
                        onOpenTarget = { vm.openTarget(it) },
                        onOpenMood = { vm.navigateTo(NavRoute.Mood(it)) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    NavRoute.Search -> SearchScreen(
                        state = searchState,
                        bottomPadding = bottomPadding,
                        onQueryChange = { vm.updateSearchQuery(it) },
                        onSubmit = { vm.submitSearch(it) },
                        onClear = { vm.clearSearch() },
                        onOpenTarget = { vm.openTarget(it) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    NavRoute.Library -> LibraryScreen(
                        accountState = accountState,
                        bottomPadding = bottomPadding,
                        openDownloadsRequest = openDownloadsRequest,
                        onDownloadsRequestConsumed = vm::consumeOpenDownloadsRequest,
                        onOpenTarget = { vm.openTarget(it) },
                        onOpenLocalPlaylist = { vm.navigateTo(NavRoute.LocalPlaylist(it)) },
                        onTrackMenu = { vm.openTrackMenu(it) },
                        onSignInClick = { vm.openSignInSheet(true) },
                        onRefreshSync = { vm.syncAccountLibrary() },
                        onOpenSpotifyImport = { vm.navigateTo(NavRoute.Settings) }
                    )

                    NavRoute.Settings -> SettingsScreen(
                        accountState = accountState,
                        spotifyState = spotifyState,
                        manualUpdate = vm.manualUpdate.collectAsState().value,
                        installedVersion = installedVersion,
                        onCheckForUpdates = vm::checkForUpdates,
                        onViewRelease = onViewRelease,
                        bottomPadding = bottomPadding,
                        onRegionChanged = { vm.refreshRegionContent() },
                        onSignInClick = { vm.openSignInSheet(true) },
                        onSignOut = { vm.signOut() },
                        onRefreshAccount = { vm.refreshAccountSessionAndLibrary() },
                        onSwitchChannel = { vm.switchAccountChannel(it) },
                        onSpotifyConnect = { vm.openSpotifySignIn(true) },
                        onSpotifyRefresh = { vm.refreshSpotifyLibrary() },
                        onSpotifyUnlink = { vm.unlinkSpotify() },
                        onSpotifyImportPlaylist = { vm.importSpotifyPlaylist(it) },
                        onSpotifyImportLink = { vm.importSpotifyLink(it) },
                        onDismissSpotifyStatus = { vm.dismissSpotifyStatus() }
                    )

                    is NavRoute.Album, is NavRoute.Playlist -> CollectionDetailScreen(
                        state = detailState,
                        bottomPadding = bottomPadding,
                        onRefresh = { vm.reloadCurrentDetail() },
                        onLoadMore = { vm.loadMorePlaylistTracks() },
                        onToggleSave = { vm.toggleSaveCollection(it) },
                        onOpenTarget = { vm.openTarget(it) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    is NavRoute.Artist -> ArtistDetailScreen(
                        state = detailState,
                        bottomPadding = bottomPadding,
                        onRefresh = { vm.reloadCurrentDetail() },
                        onOpenTarget = { vm.openTarget(it) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    is NavRoute.Mood -> MoodDetailScreen(
                        state = detailState,
                        bottomPadding = bottomPadding,
                        onRefresh = { vm.reloadCurrentDetail() },
                        onOpenTarget = { vm.openTarget(it) },
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )

                    is NavRoute.LocalPlaylist -> LocalPlaylistDetailScreen(
                        playlistId = route.id,
                        bottomPadding = bottomPadding,
                        onTrackMenu = { vm.openTrackMenu(it) }
                    )
                }
            }
        }

        // Bottom floating mini player + nav bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            val bannerError = errorMsg ?: accountState.authError
            AnimatedVisibility(
                visible = bannerError != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFB91C1C))
                        .clickable {
                            if (errorMsg != null) {
                                PlayerManager.clearError()
                                currentTrack?.let { PlayerManager.playTrack(it) }
                            } else {
                                vm.dismissAuthError()
                                vm.openSignInSheet(true)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = bannerError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            if (errorMsg != null) PlayerManager.clearError() else vm.dismissAuthError()
                        },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            AnimatedVisibility(
                visible = currentTrack != null && !nowPlayingOpen,
                enter = fadeIn(tween(220)) + slideInVertically(
                    spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                ) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 }
            ) {
                currentTrack?.let { tr ->
                    FloatingMiniPlayer(
                        track = tr,
                        isPlaying = isPlaying,
                        isBuffering = isBuffering,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onExpand = { vm.openNowPlaying(true) }
                    )
                }
            }

            YtmBottomNavBar(
                currentRoute = currentRoute,
                onSelectTab = { vm.selectTab(it) }
            )
        }

        // Full-screen Now Playing overlay sliding up smoothly
        AnimatedVisibility(
            visible = nowPlayingOpen && currentTrack != null,
            enter = slideInVertically(
                spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
            ) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(280)) { it } + fadeOut(tween(180))
        ) {
            NowPlayingScreen(
                onDismiss = { vm.openNowPlaying(false) },
                onOpenDownloads = vm::openDownloads,
                onNavigateTarget = { vm.openTarget(it) },
                onTrackMenu = { vm.openTrackMenu(it) }
            )
        }

        trackForMenu?.let { track ->
            TrackOptionsSheet(
                track = track,
                onDismiss = { vm.openTrackMenu(null) },
                onOpenDownloads = vm::openDownloads,
                onNavigate = { target ->
                    vm.openNowPlaying(false)
                    vm.openTarget(target)
                }
            )
        }

        if (accountState.signInSheetOpen) {
            GoogleSignInSheet(
                onCookiesCaptured = { cookies -> vm.completeSignInWithCookies(cookies) },
                onDismiss = { vm.openSignInSheet(false) }
            )
        }

        if (spotifyState.signInSheetOpen) {
            SpotifySignInSheet(
                onSpDcCaptured = { spDc -> vm.completeSpotifySignIn(spDc) },
                onDismiss = { vm.openSpotifySignIn(false) }
            )
        }

        availableUpdate?.let { release ->
            AlertDialog(
                onDismissRequest = vm::dismissUpdate,
                title = { Text("Update available") },
                text = { Text("MusicNow ${release.tag.removePrefix("v")} is available. View the release on GitHub to download it.") },
                confirmButton = { TextButton(onClick = { onViewRelease(release.pageUrl) }) { Text("View release") } },
                dismissButton = { TextButton(onClick = vm::dismissUpdate) { Text("Later") } }
            )
        }
    }
}
