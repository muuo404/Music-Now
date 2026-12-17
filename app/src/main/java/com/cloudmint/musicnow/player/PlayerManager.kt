package com.cloudmint.musicnow.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.LyricsRepository
import com.cloudmint.musicnow.data.ResolvedStream
import com.cloudmint.musicnow.data.StreamResolver
import com.cloudmint.musicnow.data.YtmApi
import com.cloudmint.musicnow.model.LyricsData
import com.cloudmint.musicnow.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

enum class RepeatMode {
    OFF, ALL, ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

@OptIn(UnstableApi::class)
object PlayerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @Volatile
    private var storedMediaSourceFactory: DefaultMediaSourceFactory? = null

    @Volatile
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var trackSelector: DefaultTrackSelector? = null

    @Volatile
    private var activeUserAgent: String = StreamResolver.VISIONOS_UA

    private var positionJob: Job? = null
    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var radioJob: Job? = null
    private var prefetchJob: Job? = null
    private var videoPrewarmJob: Job? = null
    private var sleepJob: Job? = null
    private var colorJob: Job? = null

    private var currentResolvedStream: ResolvedStream? = null
    private var currentHasVideoTrackInPlayer = false
    private var triedHlsFallbackForCurrent = false
    private var mediaSessionConnected = false

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    private val _dominantColor = MutableStateFlow(Color(0xFFFF3048))
    val dominantColor: StateFlow<Color> = _dominantColor.asStateFlow()

    private val _paletteColors = MutableStateFlow(
        listOf(Color(0xFF4A1525), Color(0xFF1D1033), Color(0xFF0E1B33))
    )
    val paletteColors: StateFlow<List<Color>> = _paletteColors.asStateFlow()

    private val _lyricsSources = MutableStateFlow<List<LyricsData>>(emptyList())
    val lyricsSources: StateFlow<List<LyricsData>> = _lyricsSources.asStateFlow()

    private val _selectedLyricsIndex = MutableStateFlow(0)
    val selectedLyricsIndex: StateFlow<Int> = _selectedLyricsIndex.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _sleepTimerMinutesLeft = MutableStateFlow<Int?>(null)
    val sleepTimerMinutesLeft: StateFlow<Int?> = _sleepTimerMinutesLeft.asStateFlow()

    private val _streamInfo = MutableStateFlow<String?>(null)
    val streamInfo: StateFlow<String?> = _streamInfo.asStateFlow()

    private val _videoMode = MutableStateFlow(false)
    val videoMode: StateFlow<Boolean> = _videoMode.asStateFlow()

    private val _preferredVideoMode = MutableStateFlow(false)
    val preferredVideoMode: StateFlow<Boolean> = _preferredVideoMode.asStateFlow()

    private val _fullscreenVideo = MutableStateFlow(false)
    val fullscreenVideo: StateFlow<Boolean> = _fullscreenVideo.asStateFlow()

    private val _hasVideo = MutableStateFlow(false)
    val hasVideo: StateFlow<Boolean> = _hasVideo.asStateFlow()

    fun getOrCreatePlayer(context: Context): ExoPlayer {
        val ctx = context.applicationContext
        appContext = ctx
        exoPlayer?.let { return it }

        val streamHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(Interceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", activeUserAgent)
                    .build()
                chain.proceed(req)
            })
            .build()

        val httpFactory = OkHttpDataSource.Factory(streamHttpClient)
        val cache = simpleCache ?: SimpleCache(
            File(ctx.cacheDir, "exo_media_cache"),
            LeastRecentlyUsedCacheEvictor(180L * 1024L * 1024L),
            StandaloneDatabaseProvider(ctx)
        ).also { simpleCache = it }

        val cachedFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        cacheDataSourceFactory = cachedFactory

        val dataSourceFactory = DefaultDataSource.Factory(ctx, cachedFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        storedMediaSourceFactory = mediaSourceFactory

        val selector = DefaultTrackSelector(ctx).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !_videoMode.value)
                .build()
        }
        trackSelector = selector

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(ctx)
            .setTrackSelector(selector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                _isPlaying.value = isPlayingNow
                if (isPlayingNow) {
                    startPositionUpdater()
                } else {
                    positionJob?.cancel()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> _isBuffering.value = true
                    Player.STATE_READY -> {
                        _isBuffering.value = false
                        val d = player.duration.coerceAtLeast(0L)
                        if (d > 0L) _durationMs.value = d
                        AudioEqualizer.attachToSession(player.audioSessionId)
                    }
                    Player.STATE_ENDED -> {
                        _isBuffering.value = false
                        onTrackEnded()
                    }
                    Player.STATE_IDLE -> _isBuffering.value = false
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioEqualizer.attachToSession(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _currentTrack.value ?: return
                val stream = currentResolvedStream
                // If video track inside merged source failed while in audio-only mode, drop video cleanly and keep audio playing
                if (currentHasVideoTrackInPlayer && !_videoMode.value && stream != null) {
                    currentHasVideoTrackInPlayer = false
                    val audioOnly = stream.copy(videoUrl = null, videoWidth = 0, videoHeight = 0)
                    currentResolvedStream = audioOnly
                    playResolvedStream(track, audioOnly, playImmediately = true, startPositionMs = player.currentPosition.coerceAtLeast(0L))
                    return
                }
                // Automatic fallback to HLS or fresh stream URL if progressive fails (e.g. 403 or 1MiB cap)
                if (!triedHlsFallbackForCurrent && stream?.fallbackHlsUrl != null) {
                    triedHlsFallbackForCurrent = true
                    val hlsStream = stream.copy(url = stream.fallbackHlsUrl, isHls = true, codecLabel = "HLS AAC")
                    currentResolvedStream = hlsStream
                    playResolvedStream(track, hlsStream, playImmediately = true)
                    return
                }
                if (!triedHlsFallbackForCurrent && stream?.codecLabel?.startsWith("Offline ") != true) {
                    triedHlsFallbackForCurrent = true
                    StreamResolver.invalidate(track.id)
                    resolveAndPlay(track, playImmediately = true, forceRefresh = true)
                    return
                }
                _isBuffering.value = false
                _isPlaying.value = false
                _errorMessage.value = "Playback failed (${error.errorCodeName}). Tap to retry."
            }
        })

        exoPlayer = player
        return player
    }

    fun connectMediaService(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        getOrCreatePlayer(ctx)
        if (!mediaSessionConnected) {
            mediaSessionConnected = true
            runCatching {
                val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
                MediaController.Builder(ctx, token).buildAsync()
            }
        }
    }

    private fun startPositionUpdater() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                exoPlayer?.let { p ->
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    _positionMs.value = pos
                    val dur = p.duration.coerceAtLeast(0L)
                    if (dur > 0L) _durationMs.value = dur
                }
                delay(24L)
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    // ------------------------------------------------------------------ Playback Actions

    fun playQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _queue.value = tracks
        _currentIndex.value = safeIdx
        startTrack(tracks[safeIdx], playImmediately = true)
    }

    fun playTrack(track: Track) {
        val list = _queue.value
        val existingIdx = list.indexOfFirst { it.id == track.id }
        if (existingIdx != -1) {
            _currentIndex.value = existingIdx
            startTrack(list[existingIdx], playImmediately = true)
        } else {
            val updated = list + track
            _queue.value = updated
            _currentIndex.value = updated.lastIndex
            startTrack(track, playImmediately = true)
        }
    }

    fun playRadio(seedTrack: Track) {
        _queue.value = listOf(seedTrack)
        _currentIndex.value = 0
        startTrack(seedTrack, playImmediately = true)

        radioJob?.cancel()
        radioJob = scope.launch {
            val radioTracks = runCatching { YtmApi.fetchRadio(seedTrack.id) }.getOrDefault(emptyList())
            val filtered = radioTracks.filter { it.id != seedTrack.id }
            if (filtered.isNotEmpty() && _currentTrack.value?.id == seedTrack.id) {
                _queue.value = listOf(seedTrack) + filtered
                prefetchNext()
            }
        }
    }

    fun playNextInQueue(track: Track) {
        val curList = _queue.value.toMutableList()
        if (curList.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        val insertIdx = (_currentIndex.value + 1).coerceIn(0, curList.size)
        curList.add(insertIdx, track)
        _queue.value = curList
        if (insertIdx == _currentIndex.value + 1) prefetchNext()
    }

    fun enqueue(track: Track) {
        val curList = _queue.value.toMutableList()
        if (curList.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        curList.add(track)
        _queue.value = curList
    }

    fun removeFromQueue(index: Int) {
        val curList = _queue.value.toMutableList()
        if (index !in curList.indices) return
        val curIdx = _currentIndex.value
        curList.removeAt(index)
        _queue.value = curList
        if (curList.isEmpty()) {
            exoPlayer?.stop()
            _currentIndex.value = -1
            _currentTrack.value = null
            return
        }
        when {
            index < curIdx -> _currentIndex.value = curIdx - 1
            index == curIdx -> {
                val nextIdx = curIdx.coerceIn(0, curList.lastIndex)
                _currentIndex.value = nextIdx
                startTrack(curList[nextIdx], playImmediately = _isPlaying.value)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val curList = _queue.value.toMutableList()
        if (fromIndex !in curList.indices || toIndex !in curList.indices || fromIndex == toIndex) return
        val item = curList.removeAt(fromIndex)
        curList.add(toIndex, item)
        val curIdx = _currentIndex.value
        val newCurIdx = when {
            curIdx == fromIndex -> toIndex
            fromIndex < curIdx && toIndex >= curIdx -> curIdx - 1
            fromIndex > curIdx && toIndex <= curIdx -> curIdx + 1
            else -> curIdx
        }
        _queue.value = curList
        _currentIndex.value = newCurIdx
    }

    fun togglePlayPause() {
        val track = _currentTrack.value
        val player = exoPlayer
        if (player == null && track != null) {
            appContext?.let { getOrCreatePlayer(it) }
        }
        val p = exoPlayer ?: return
        if (p.playbackState == Player.STATE_IDLE && track != null) {
            startTrack(track, playImmediately = true)
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            p.play()
        }
    }

    fun skipNext() {
        val list = _queue.value
        if (list.isEmpty()) return
        val nextIdx = if (_isShuffle.value && list.size > 1) {
            val candidates = list.indices.filter { it != _currentIndex.value }
            candidates.random()
        } else {
            (_currentIndex.value + 1) % list.size
        }
        _currentIndex.value = nextIdx
        startTrack(list[nextIdx], playImmediately = true)
    }

    fun skipPrevious() {
        val list = _queue.value
        if (list.isEmpty()) return
        val p = exoPlayer
        if (p != null && p.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (_currentIndex.value > 0) _currentIndex.value - 1 else list.lastIndex
        _currentIndex.value = prevIdx
        startTrack(list[prevIdx], playImmediately = true)
    }

    private fun onTrackEnded() {
        val list = _queue.value
        if (list.isEmpty()) return
        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                seekTo(0L)
                exoPlayer?.play()
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                if (_currentIndex.value + 1 < list.size) {
                    skipNext()
                } else {
                    _isPlaying.value = false
                    _positionMs.value = _durationMs.value
                }
            }
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _durationMs.value.coerceAtLeast(ms))
        exoPlayer?.seekTo(clamped)
        _positionMs.value = clamped
    }

    fun toggleShuffle() {
        _isShuffle.value = !_isShuffle.value
    }

    fun cycleRepeat() {
        _repeatMode.value = _repeatMode.value.next()
    }

    fun setTempo(speed: Float, pitch: Float = _playbackPitch.value) {
        val s = speed.coerceIn(0.5f, 2.0f)
        val p = pitch.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = s
        _playbackPitch.value = p
        exoPlayer?.playbackParameters = PlaybackParameters(s, p)
    }

    fun selectLyricsSource(index: Int) {
        if (index in _lyricsSources.value.indices) {
            _selectedLyricsIndex.value = index
        }
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _sleepTimerMinutesLeft.value = null
            return
        }
        _sleepTimerMinutesLeft.value = minutes
        sleepJob = scope.launch {
            var remaining = minutes
            while (remaining > 0 && isActive) {
                delay(60_000L)
                remaining--
                _sleepTimerMinutesLeft.value = remaining
            }
            if (isActive) {
                exoPlayer?.pause()
                _sleepTimerMinutesLeft.value = null
            }
        }
    }

    fun setFullscreenVideo(enabled: Boolean) {
        _fullscreenVideo.value = enabled
        if (enabled && !_preferredVideoMode.value) {
            setVideoMode(true)
        }
    }

    fun setVideoMode(enabled: Boolean) {
        _preferredVideoMode.value = enabled
        if (!enabled) {
            _fullscreenVideo.value = false
        }
        if (_videoMode.value == enabled) return
        _videoMode.value = enabled
        val track = _currentTrack.value ?: return
        val stream = currentResolvedStream

        val localVideo = DownloadManager.localVideoUriFor(track.id)
        if (enabled && localVideo != null && (stream == null || stream.videoUrl.isNullOrBlank())) {
            val resumePos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value
            val wasPlaying = _isPlaying.value || exoPlayer?.playWhenReady == true
            offlineStream(track)?.let {
                currentResolvedStream = it
                _hasVideo.value = true
                playResolvedStream(track, it, wasPlaying, resumePos)
                return
            }
        }

        // Fast zero-delay track toggle when merged video+audio or HLS source is already loaded
        if (currentHasVideoTrackInPlayer && stream != null && !stream.videoUrl.isNullOrBlank()) {
            trackSelector?.let { sel ->
                sel.parameters = sel.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled)
                    .build()
            }
            updateStreamInfoBadge(stream)
            return
        }

        val resumePos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value
        val wasPlaying = _isPlaying.value || exoPlayer?.playWhenReady == true
        if (enabled && (stream == null || stream.videoUrl.isNullOrBlank())) {
            // Re-resolve online stream (e.g. if playing offline audio) to get HD video track
            resolveJob?.cancel()
            resolveJob = scope.launch {
                val prefs = LocalStore.appPrefs.value
                val online = StreamResolver.resolve(
                    track.id,
                    prefs.audioQuality,
                    forceRefresh = false,
                    videoQualityPref = prefs.videoQuality
                )
                if (_currentTrack.value?.id != track.id || online == null) return@launch
                currentResolvedStream = online
                val hasVid = !online.videoUrl.isNullOrBlank()
                _hasVideo.value = hasVid
                if (!hasVid) {
                    // Audio-only track: keep Art view for this track without resetting preferredVideoMode
                    _videoMode.value = false
                    return@launch
                }
                playResolvedStream(track, online, playImmediately = wasPlaying, startPositionMs = resumePos)
            }
            return
        }
        if (stream != null) {
            playResolvedStream(track, stream, playImmediately = wasPlaying, startPositionMs = resumePos)
        }
    }

    fun reapplyCurrentQuality() {
        val track = _currentTrack.value ?: return
        if (offlineStream(track) != null) return
        val resumePos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value
        val wasPlaying = _isPlaying.value || exoPlayer?.playWhenReady == true
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val prefs = LocalStore.appPrefs.value
            val updated = StreamResolver.resolve(
                track.id,
                prefs.audioQuality,
                forceRefresh = false,
                videoQualityPref = prefs.videoQuality
            ) ?: return@launch
            if (_currentTrack.value?.id != track.id) return@launch
            currentResolvedStream = updated
            _hasVideo.value = !updated.videoUrl.isNullOrBlank()
            playResolvedStream(track, updated, playImmediately = wasPlaying, startPositionMs = resumePos)
            prefetchNext()
        }
    }

    private fun updateStreamInfoBadge(stream: ResolvedStream) {
        val autoTag = if (stream.isAutoQuality) " (Auto)" else ""
        val vTag = if (_videoMode.value && !stream.videoUrl.isNullOrBlank()) {
            if (stream.videoHeight > 0) " • ${stream.videoHeight}p Video" else " • Video"
        } else ""
        _streamInfo.value = "${stream.codecLabel} • ${stream.bitrateKbps} kbps$autoTag$vTag"
    }

    // ------------------------------------------------------------------ Internals

    private fun startTrack(track: Track, playImmediately: Boolean) {
        _errorMessage.value = null
        _currentTrack.value = track
        _positionMs.value = 0L
        _durationMs.value = (track.durationSec ?: 0) * 1000L
        _isBuffering.value = playImmediately
        _streamInfo.value = null
        // Preserve user's chosen visual mode across songs (Art by default until switched to Video/Fullscreen)
        _videoMode.value = _preferredVideoMode.value
        _hasVideo.value = track.isVideo || track.isMusicVideo
        currentHasVideoTrackInPlayer = false
        triedHlsFallbackForCurrent = false
        currentResolvedStream = null
        videoPrewarmJob?.cancel()

        LocalStore.recordPlay(track)
        extractCoverPalette(track)
        fetchLyricsAsync(track)
        resolveAndPlay(track, playImmediately, forceRefresh = false)
    }

    private fun resolveAndPlay(track: Track, playImmediately: Boolean, forceRefresh: Boolean) {
        resolveJob?.cancel()
        resolveJob = scope.launch {
            if (!forceRefresh) {
                val offlineStream = offlineStream(track)
                if (offlineStream != null && (!_preferredVideoMode.value || offlineStream.videoUrl != null)) {
                    currentResolvedStream = offlineStream
                    _hasVideo.value = offlineStream.videoUrl != null || track.isVideo || track.isMusicVideo
                    updateStreamInfoBadge(offlineStream)
                    playResolvedStream(track, offlineStream, playImmediately)
                    prefetchNext()
                    return@launch
                }
            }

            val prefs = LocalStore.appPrefs.value
            val stream = StreamResolver.resolve(
                track.id,
                prefs.audioQuality,
                forceRefresh,
                videoQualityPref = prefs.videoQuality
            )
            if (_currentTrack.value?.id != track.id) return@launch
            if (stream == null) {
                val fallbackOffline = offlineStream(track)
                if (fallbackOffline != null) {
                    _videoMode.value = _preferredVideoMode.value && fallbackOffline.videoUrl != null
                    currentResolvedStream = fallbackOffline
                    _hasVideo.value = fallbackOffline.videoUrl != null
                    updateStreamInfoBadge(fallbackOffline)
                    playResolvedStream(track, fallbackOffline, playImmediately)
                    prefetchNext()
                    return@launch
                }
                _isBuffering.value = false
                _isPlaying.value = false
                _errorMessage.value = "Could not load stream for \"${track.title}\""
                return@launch
            }
            currentResolvedStream = stream
            val hasVid = !stream.videoUrl.isNullOrBlank()
            _hasVideo.value = hasVid
            // If user prefers Video but this track has no video stream, display Art temporarily without losing preference
            _videoMode.value = _preferredVideoMode.value && hasVid
            updateStreamInfoBadge(stream)
            if (stream.durationMs > 0L) {
                _durationMs.value = stream.durationMs
            }
            playResolvedStream(track, stream, playImmediately)
            prefetchNext()
        }
    }

    private fun offlineStream(track: Track): ResolvedStream? {
        val downloaded = DownloadManager.getDownloaded(track.id) ?: return null
        val audio = DownloadManager.localUriFor(track.id) ?: return null
        return ResolvedStream(
            videoId = track.id,
            url = audio.toString(),
            videoUrl = DownloadManager.localVideoUriFor(track.id)?.toString(),
            userAgent = StreamResolver.VISIONOS_UA,
            isHls = false,
            durationMs = (track.durationSec ?: 0) * 1000L,
            loudnessDb = null,
            codecLabel = "Offline ${downloaded.codecLabel}",
            bitrateKbps = downloaded.bitrateKbps,
        )
    }

    private fun playResolvedStream(
        track: Track,
        stream: ResolvedStream,
        playImmediately: Boolean,
        startPositionMs: Long = 0L
    ) {
        val ctx = appContext ?: return
        val player = getOrCreatePlayer(ctx)
        activeUserAgent = stream.userAgent

        trackSelector?.let { sel ->
            sel.parameters = sel.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !_videoMode.value)
                .build()
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artistLine())
            .setAlbumTitle(track.album?.name)
            .setArtworkUri(Uri.parse(track.hiResThumbUrl()))
            .build()

        val audioItemBuilder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(stream.url)
            .setMediaMetadata(metadata)

        if (stream.isHls) {
            audioItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val vUrl = stream.videoUrl
        val msFactory = storedMediaSourceFactory
        if (_videoMode.value && !vUrl.isNullOrBlank() && msFactory != null) {
            currentHasVideoTrackInPlayer = true
            updateStreamInfoBadge(stream)

            if (vUrl.contains(".m3u8")) {
                val hlsItem = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(vUrl)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .setMediaMetadata(metadata)
                    .build()
                player.setMediaItem(hlsItem, startPositionMs)
            } else {
                val videoItem = MediaItem.Builder()
                    .setMediaId("${track.id}_video")
                    .setUri(vUrl)
                    .setMediaMetadata(metadata)
                    .build()
                val merged = MergingMediaSource(
                    true,
                    msFactory.createMediaSource(videoItem),
                    msFactory.createMediaSource(audioItemBuilder.build())
                )
                player.setMediaSource(merged, startPositionMs)
            }
        } else {
            // Fetch pure audio stream alone first for instant playback; pre-buffer a small 768 KB video head cleanly
            currentHasVideoTrackInPlayer = false
            updateStreamInfoBadge(stream)
            player.setMediaItem(audioItemBuilder.build(), startPositionMs)
            if (!vUrl.isNullOrBlank() && !vUrl.contains(".m3u8") && !vUrl.startsWith("file:")) {
                prewarmStreamBytes(track.id, vUrl, stream.userAgent, 768L * 1024L, isVideoWarm = true)
            }
        }

        player.playbackParameters = PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
        player.prepare()
        if (playImmediately) {
            player.play()
        }
    }

    private fun prewarmStreamBytes(
        trackId: String,
        url: String,
        userAgent: String,
        byteCount: Long,
        isVideoWarm: Boolean
    ) {
        val factory = cacheDataSourceFactory ?: return
        val job = scope.launch(Dispatchers.IO) {
            delay(if (isVideoWarm) 900L else 300L)
            if (_currentTrack.value?.id != trackId && isVideoWarm) return@launch
            activeUserAgent = userAgent
            runCatching {
                val ds = factory.createDataSource()
                val spec = DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(0L)
                    .setLength(byteCount)
                    .build()
                val writer = CacheWriter(ds, spec, null, null)
                writer.cache()
            }
        }
        if (isVideoWarm) {
            videoPrewarmJob?.cancel()
            videoPrewarmJob = job
        }
    }

    private fun prefetchNext() {
        val list = _queue.value
        if (list.isEmpty()) return
        val nextIdx = when {
            _currentIndex.value + 1 in list.indices -> _currentIndex.value + 1
            _repeatMode.value == RepeatMode.ALL -> 0
            else -> return
        }
        val nextTrack = list[nextIdx]
        if (DownloadManager.localUriFor(nextTrack.id) != null) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            delay(450L)
            val prefs = LocalStore.appPrefs.value
            val nextStream = StreamResolver.resolve(
                nextTrack.id,
                prefs.audioQuality,
                forceRefresh = false,
                videoQualityPref = prefs.videoQuality
            ) ?: return@launch

            if (!nextStream.isHls && DownloadManager.localUriFor(nextTrack.id) == null) {
                val factory = cacheDataSourceFactory ?: return@launch
                activeUserAgent = nextStream.userAgent
                runCatching {
                    val ds = factory.createDataSource()
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse(nextStream.url))
                        .setPosition(0L)
                        .setLength(3L * 1024L * 1024L)
                        .build()
                    CacheWriter(ds, spec, null, null).cache()
                }
                val vUrl = nextStream.videoUrl
                if (!vUrl.isNullOrBlank() && !vUrl.contains(".m3u8")) {
                    runCatching {
                        val ds = factory.createDataSource()
                        val spec = DataSpec.Builder()
                            .setUri(Uri.parse(vUrl))
                            .setPosition(0L)
                            .setLength(768L * 1024L)
                            .build()
                        CacheWriter(ds, spec, null, null).cache()
                    }
                }
            }
        }
    }

    private fun fetchLyricsAsync(track: Track) {
        _lyricsSources.value = emptyList()
        _selectedLyricsIndex.value = 0
        _lyricsLoading.value = true
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val sources = runCatching { LyricsRepository.fetchAll(track) }.getOrDefault(emptyList())
            if (_currentTrack.value?.id == track.id) {
                _lyricsSources.value = sources
                _selectedLyricsIndex.value = 0
                _lyricsLoading.value = false
            }
        }
    }

    private fun extractCoverPalette(track: Track) {
        val ctx = appContext ?: return
        colorJob?.cancel()
        colorJob = scope.launch(Dispatchers.IO) {
            val req = ImageRequest.Builder(ctx)
                .data(track.bestThumbUrl(300))
                .allowHardware(false)
                .size(64, 64)
                .build()
            val result = runCatching { ctx.imageLoader.execute(req) }.getOrNull()
            val bmp = (result as? SuccessResult)?.drawable?.toBitmap() ?: return@launch
            val extracted = quantizePalette(bmp)
            withContext(Dispatchers.Main.immediate) {
                if (_currentTrack.value?.id == track.id) {
                    _dominantColor.value = extracted.first()
                    _paletteColors.value = extracted
                }
            }
        }
    }

    private fun quantizePalette(bmp: android.graphics.Bitmap): List<Color> {
        val w = bmp.width
        val h = bmp.height
        val buckets = mutableMapOf<Int, Int>()
        val stepX = max(1, w / 16)
        val stepY = max(1, h / 16)
        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val px = bmp.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                if (luma < 22f || luma > 240f) continue
                val key = ((r / 32) shl 10) or ((g / 32) shl 5) or (b / 32)
                buckets[key] = (buckets[key] ?: 0) + 1
            }
        }
        val sorted = buckets.entries.sortedByDescending { it.value }.take(4).map { (key, _) ->
            val r = (((key shr 10) and 0x1F) * 32 + 16).coerceIn(0, 255)
            val g = (((key shr 5) and 0x1F) * 32 + 16).coerceIn(0, 255)
            val b = ((key and 0x1F) * 32 + 16).coerceIn(0, 255)
            // Boost saturation slightly so dark backgrounds look rich like Kawarp
            val hsv = FloatArray(3)
            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            hsv[1] = min(1f, hsv[1] * 1.35f)
            hsv[2] = hsv[2].coerceIn(0.32f, 0.85f)
            Color(android.graphics.Color.HSVToColor(hsv))
        }
        return if (sorted.size >= 3) sorted else listOf(
            sorted.firstOrNull() ?: Color(0xFFFF3048),
            Color(0xFF28193D),
            Color(0xFF152542)
        )
    }
}
