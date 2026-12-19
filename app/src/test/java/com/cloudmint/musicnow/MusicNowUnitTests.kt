package com.cloudmint.musicnow

import com.cloudmint.musicnow.data.LyricsRepository
import com.cloudmint.musicnow.data.NetworkTier
import com.cloudmint.musicnow.data.SPOTIFY_FALLBACK_SECRET
import com.cloudmint.musicnow.data.SpotifySource
import com.cloudmint.musicnow.data.StreamResolver
import com.cloudmint.musicnow.data.ResolvedStream
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.DownloadPhase
import com.cloudmint.musicnow.data.DownloadStatus
import com.cloudmint.musicnow.data.downloadableVideoUrl
import com.cloudmint.musicnow.data.applySetCookieHeaders
import com.cloudmint.musicnow.data.computeSapisidHashHeader
import com.cloudmint.musicnow.data.computeSpotifyTotp
import com.cloudmint.musicnow.data.extractSpotifyQueryHash
import com.cloudmint.musicnow.data.formatByteSize
import com.cloudmint.musicnow.data.mergeCookieMaps
import com.cloudmint.musicnow.data.parseCookieHeader
import com.cloudmint.musicnow.data.parseSpotifySource
import com.cloudmint.musicnow.data.sanitizedDownloadFileName
import com.cloudmint.musicnow.model.ArtistLink
import com.cloudmint.musicnow.model.AudioQualityPref
import com.cloudmint.musicnow.model.Thumb
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.model.VideoQualityPref
import com.cloudmint.musicnow.theme.ThemePresets
import com.cloudmint.musicnow.ui.components.rubberBandOffset
import com.cloudmint.musicnow.ui.screens.downloadsTileSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicNowUnitTests {

    @Test
    fun downloadsTile_prioritizesActiveTrackAndShowsFormatAndPendingCount() {
        val waiting = DownloadStatus(Track("waiting", "Queued song"), DownloadFormat.AUDIO_ONLY, DownloadPhase.QUEUED)
        val active = DownloadStatus(Track("active", "Current song"), DownloadFormat.VIDEO_WITH_AUDIO, DownloadPhase.VIDEO, 0.5f)
        assertEquals("Current song • Video with audio +1 more", downloadsTileSubtitle(listOf(waiting, active), 0, 0))
        assertEquals("Queued song • Audio only", downloadsTileSubtitle(listOf(waiting), 0, 0))
        assertEquals("Offline", downloadsTileSubtitle(emptyList(), 0, 0))
        assertEquals("2 • 1 KB", downloadsTileSubtitle(emptyList(), 2, 1024))
    }

    @Test
    fun downloadVideo_requiresProgressiveMp4_notHlsFallback() {
        val base = ResolvedStream("id", "https://host/audio", videoUrl = "https://host/master.m3u8",
            userAgent = "test", isHls = false, durationMs = 0, loudnessDb = null, codecLabel = "AAC", bitrateKbps = 128)
        assertNull(downloadableVideoUrl(base))
        assertNull(downloadableVideoUrl(base.copy(videoHeight = 720)))
        assertEquals("https://host/video", downloadableVideoUrl(base.copy(videoUrl = "https://host/video", videoHeight = 720)))
        assertEquals("Video with audio", DownloadFormat.VIDEO_WITH_AUDIO.label)
    }

    @Test
    fun thumb_sized_preserves_square_crop_and_updates_dimensions() {
        val artist = Thumb("https://yt3.ggpht.com/abc=w120-h120-p-l90-rj", 120, 120)
        assertEquals("https://yt3.ggpht.com/abc=w544-h544-p-l90-rj", artist.sized(544))

        val album = Thumb("https://lh3.googleusercontent.com/xyz=w120-h120-l90-rj", 120, 120)
        assertEquals("https://lh3.googleusercontent.com/xyz=w544-h544-l90-rj", album.sized(544))
    }

    @Test
    fun parseLrc_parses_synced_lines_and_inserts_instrumental_breaks() {
        val lrc = """
            [00:08.50]First line here
            [00:12.00]Second line here
            [00:15.50]
            [00:25.00]After instrumental gap
        """.trimIndent()
        val lines = LyricsRepository.parseLrc(lrc, 35_000)
        assertEquals(5, lines.size)
        assertTrue(lines[0].isInstrumental)
        assertEquals("First line here", lines[1].text)
        assertEquals(8500, lines[1].startMs)
        assertEquals("Second line here", lines[2].text)
        assertTrue(lines[3].isInstrumental)
        assertEquals("After instrumental gap", lines[4].text)
    }

    @Test
    fun parseLrc_parses_word_by_word_timestamps() {
        val wordLrc = "[00:10.00]<00:10.00>Hello <00:10.50>world"
        val lines = LyricsRepository.parseLrc(wordLrc, 20_000)
        val sung = lines.first { !it.isInstrumental }
        assertEquals("Hello world", sung.text)
        assertEquals(2, sung.parts.size)
        assertEquals("Hello ", sung.parts[0].text)
        assertEquals(500, sung.parts[0].durationMs)
        assertEquals("world", sung.parts[1].text)
    }

    @Test
    fun themePresets_contains_all_six_ytm_rs_presets() {
        assertEquals(6, ThemePresets.ALL.size)
        assertEquals("ytm-rs", ThemePresets.byId("unknown").id)
        assertEquals("apple-music", ThemePresets.byId("apple-music").id)
    }

    @Test
    fun googleAuth_sapisidhash_and_cookies_behave_like_ytm_rs() {
        val raw = parseCookieHeader("SAPISID=abc/123; __Secure-1PAPISID=p1_tok; HSID=h1")
        val merged = mergeCookieMaps(raw, mapOf("__Secure-3PAPISID" to "p3_tok"))
        assertEquals(4, merged.size)

        val auth = computeSapisidHashHeader(
            cookies = merged,
            origin = "https://music.youtube.com",
            timestampSec = 1_700_000_000L
        )
        assertNotNull(auth)
        assertTrue(auth!!.contains("SAPISIDHASH 1700000000_"))
        assertTrue(auth.contains("SAPISID1PHASH 1700000000_"))
        assertTrue(auth.contains("SAPISID3PHASH 1700000000_"))

        val (rotated, changed) = applySetCookieHeaders(
            merged,
            listOf(
                "SID=new_sid; Domain=.youtube.com; Path=/; Secure",
                "HSID=deleted; Domain=.youtube.com; Max-Age=0",
                "OTHER=skip; Domain=.google.com"
            )
        )
        assertTrue(changed)
        assertEquals("new_sid", rotated["SID"])
        assertFalse(rotated.containsKey("HSID"))
        assertFalse(rotated.containsKey("OTHER"))

        assertNull(computeSapisidHashHeader(emptyMap()))
    }

    @Test
    fun downloadHelpers_formatSizes_and_sanitizeFilenames() {
        assertEquals("512 B", formatByteSize(512))
        assertEquals("42 KB", formatByteSize(42 * 1024))
        assertEquals("3.5 MB", formatByteSize((3.5 * 1024 * 1024).toLong()))

        val track = Track(
            id = "vid_123",
            title = "Song: Live / Remastered?",
            artists = listOf(ArtistLink("Artist*Name", null))
        )
        assertEquals("Artist_Name - Song_ Live _ Remastered_.webm", sanitizedDownloadFileName(track, "webm"))
    }

    @Test
    fun parseLrc_preserves_leading_text_before_first_word_tag() {
        val wordLrc = "[00:10.00]Yeah <00:10.40>hello <00:11.00>world"
        val lines = LyricsRepository.parseLrc(wordLrc, 20_000)
        val sung = lines.first { !it.isInstrumental }
        assertEquals("Yeah hello world", sung.text)
        assertEquals(3, sung.parts.size)
        assertEquals("Yeah ", sung.parts[0].text)
        assertEquals(400, sung.parts[0].durationMs)
        assertEquals("hello ", sung.parts[1].text)
        assertEquals("world", sung.parts[2].text)
    }

    @Test
    fun spotifyHelpers_parseLinks_computeTotp_and_extractQueryHash() {
        assertEquals(
            SpotifySource.Playlist("37i9dQZF1DXcBWIGoYBM5M"),
            parseSpotifySource("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc")
        )
        assertEquals(
            SpotifySource.Playlist("37i9dQZF1DXcBWIGoYBM5M"),
            parseSpotifySource("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        )
        assertEquals(
            SpotifySource.Liked,
            parseSpotifySource("https://open.spotify.com/collection/tracks")
        )
        assertNull(parseSpotifySource("https://example.com/playlist/123"))

        assertEquals(
            "371599",
            computeSpotifyTotp(SPOTIFY_FALLBACK_SECRET.second, 1_699_999_980L)
        )

        val fakeJs = """var q=["fetchPlaylist","query","0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"];"""
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            extractSpotifyQueryHash(fakeJs, "fetchPlaylist")
        )
        assertNull(extractSpotifyQueryHash(fakeJs, "missingOp"))
    }

    @Test
    fun streamQuality_autoAdaptsToNetwork_and_rubberBandBounds() {
        assertEquals(NetworkTier.FAST_UNMETERED, StreamResolver.classifyNetworkTier(isUnmetered = true, downstreamKbps = 20_000))
        assertEquals(NetworkTier.MODERATE_METERED, StreamResolver.classifyNetworkTier(isUnmetered = false, downstreamKbps = 5_000))
        assertEquals(NetworkTier.CONSTRAINED, StreamResolver.classifyNetworkTier(isUnmetered = false, downstreamKbps = 450))

        assertEquals(251, StreamResolver.preferredItagsFor(AudioQualityPref.AUTO, NetworkTier.FAST_UNMETERED).first())
        assertEquals(250, StreamResolver.preferredItagsFor(AudioQualityPref.AUTO, NetworkTier.MODERATE_METERED).first())
        assertEquals(249, StreamResolver.preferredItagsFor(AudioQualityPref.AUTO, NetworkTier.CONSTRAINED).first())

        assertEquals(720, StreamResolver.maxVideoHeightFor(VideoQualityPref.AUTO, NetworkTier.FAST_UNMETERED))
        assertEquals(480, StreamResolver.maxVideoHeightFor(VideoQualityPref.AUTO, NetworkTier.MODERATE_METERED))
        assertEquals(1080, StreamResolver.maxVideoHeightFor(VideoQualityPref.HD_1080, NetworkTier.CONSTRAINED))

        val rSmall = rubberBandOffset(50f, 100f)
        val rLarge = rubberBandOffset(1000f, 100f)
        assertTrue(rSmall > 0f && rSmall < rLarge && rLarge < 100f)
        assertEquals(-rSmall, rubberBandOffset(-50f, 100f), 0.001f)
    }
}
