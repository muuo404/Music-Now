package com.cloudmint.musicnow.model

import androidx.compose.runtime.Immutable

@Immutable
data class Thumb(
    val url: String,
    val width: Int = 0,
    val height: Int = 0
) {
    fun sized(px: Int): String {
        if ((url.contains("googleusercontent.com") || url.contains("ggpht.com"))) {
            val eqIdx = url.lastIndexOf('=')
            if (eqIdx != -1) {
                val opts = url.substring(eqIdx + 1)
                val crop = isSquareCrop(opts)
                return "${url.substring(0, eqIdx)}=w$px-h$px${if (crop) "-p" else ""}-l90-rj"
            }
        }
        return url
    }

    private fun isSquareCrop(opts: String): Boolean {
        val parts = opts.split('-')
        if (!parts.any { it == "p" || it == "c" }) return false
        if (parts.any { it.startsWith("s") && it.drop(1).toIntOrNull() != null }) return true
        val w = parts.firstNotNullOfOrNull { if (it.startsWith("w")) it.drop(1).toIntOrNull() else null }
        val h = parts.firstNotNullOfOrNull { if (it.startsWith("h")) it.drop(1).toIntOrNull() else null }
        return w != null && h != null && w == h
    }
}

@Immutable
data class ArtistLink(
    val name: String,
    val id: String? = null
)

@Immutable
data class Track(
    val id: String,
    val title: String,
    val artists: List<ArtistLink> = emptyList(),
    val album: ArtistLink? = null,
    val durationSec: Int? = null,
    val thumbs: List<Thumb> = emptyList(),
    val trackNr: Int? = null,
    val plays: String? = null,
    val isMusicVideo: Boolean = false,
    val isVideo: Boolean = false,
    val explicit: Boolean = false
) {
    fun artistLine(): String = artists.joinToString(", ") { it.name }.ifBlank { "YouTube Music" }

    fun bestThumbUrl(minPx: Int = 544): String {
        val picked = thumbs.filter { it.width >= minPx }.minByOrNull { it.width }
            ?: thumbs.maxByOrNull { it.width }
        return picked?.sized(minPx) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    fun hiResThumbUrl(): String = bestThumbUrl(720)

    fun durationFormatted(): String {
        val sec = durationSec ?: return ""
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}

sealed interface BrowseTarget {
    data class Song(val track: Track) : BrowseTarget
    data class Album(val id: String) : BrowseTarget
    data class Playlist(val id: String) : BrowseTarget
    data class Artist(val id: String) : BrowseTarget
}

@Immutable
data class MusicCard(
    val title: String,
    val subtitle: String,
    val thumbs: List<Thumb>,
    val target: BrowseTarget,
    val isRound: Boolean = false,
    val links: List<ArtistLink> = emptyList()
) {
    fun bestThumbUrl(minPx: Int = 544): String {
        val picked = thumbs.filter { it.width >= minPx }.minByOrNull { it.width }
            ?: thumbs.maxByOrNull { it.width }
        return picked?.sized(minPx) ?: when (target) {
            is BrowseTarget.Song -> target.track.bestThumbUrl(minPx)
            else -> ""
        }
    }
}

sealed interface ShelfContent {
    data class Cards(val items: List<MusicCard>) : ShelfContent
    data class Songs(val tracks: List<Track>, val rows: Int = 4) : ShelfContent
}

@Immutable
data class Shelf(
    val title: String,
    val strapline: String? = null,
    val strapThumb: String? = null,
    val content: ShelfContent
)

@Immutable
data class MoodChip(
    val title: String,
    val params: String?,
    val selected: Boolean
)

@Immutable
data class HomeFeed(
    val chips: List<MoodChip>,
    val shelves: List<Shelf>,
    val continuation: String?
)

@Immutable
data class MoodItem(
    val title: String,
    val params: String,
    val stripeColorArgb: Long
)

@Immutable
data class MoodGroup(
    val title: String,
    val moods: List<MoodItem>
)

@Immutable
data class ExploreData(
    val newReleases: List<MusicCard>,
    val topSongs: List<Track>,
    val charts: List<MusicCard>,
    val moodGroups: List<MoodGroup>
)

@Immutable
data class MoodPageData(
    val params: String,
    val title: String,
    val shelves: List<Shelf>
)

@Immutable
data class CollectionPage(
    val id: String,
    val isAlbum: Boolean,
    val title: String,
    val subtitle: String,
    val artists: List<ArtistLink>,
    val description: String?,
    val thumbs: List<Thumb>,
    val tracks: List<Track>,
    val continuation: String? = null
) {
    fun bestThumbUrl(minPx: Int = 544): String {
        val picked = thumbs.filter { it.width >= minPx }.minByOrNull { it.width }
            ?: thumbs.maxByOrNull { it.width }
        return picked?.sized(minPx) ?: tracks.firstOrNull()?.bestThumbUrl(minPx).orEmpty()
    }
}

@Immutable
data class ArtistMoreTarget(
    val browseId: String,
    val params: String? = null
)

@Immutable
data class ArtistPage(
    val id: String,
    val name: String,
    val banner: List<Thumb>,
    val subscribers: String?,
    val description: String?,
    val topSongs: List<Track>,
    val topPlaylistId: String?,
    val albums: List<MusicCard>,
    val videos: List<MusicCard>,
    val playlists: List<MusicCard>,
    val similar: List<MusicCard>,
    val albumsMoreTarget: ArtistMoreTarget? = null,
    val videosMoreTarget: ArtistMoreTarget? = null,
    val playlistsMoreTarget: ArtistMoreTarget? = null,
    val similarMoreTarget: ArtistMoreTarget? = null
) {
    fun bannerUrl(): String {
        val picked = banner.maxByOrNull { it.width }
        return picked?.url.orEmpty()
    }
}

@Immutable
data class SearchSuggestion(
    val text: String
)

@Immutable
data class SearchResults(
    val query: String,
    val songs: List<Track>,
    val videos: List<Track>,
    val albums: List<MusicCard>,
    val artists: List<MusicCard>,
    val playlists: List<MusicCard>,
    val communityPlaylists: List<MusicCard>
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && videos.isEmpty() && albums.isEmpty() &&
            artists.isEmpty() && playlists.isEmpty() && communityPlaylists.isEmpty()
}

@Immutable
data class UserPlaylist(
    val id: String,
    val title: String,
    val tracks: List<Track> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class AudioQualityPref(val label: String, val desc: String) {
    AUTO("Auto (Adaptive)", "High clarity on Wi-Fi, balanced data on mobile networks"),
    BEST_OPUS("High (Opus ~160 kbps)", "Best clarity & efficiency, matching ytm-rs"),
    AAC_HIGH("AAC High (128 kbps)", "Maximum compatibility M4A/AAC"),
    DATA_SAVER("Data Saver (~64 kbps)", "Lower bandwidth usage")
}

enum class VideoQualityPref(val label: String, val desc: String, val maxHeight: Int) {
    AUTO("Auto (Adaptive)", "720p on Wi-Fi, 480p on mobile data", 720),
    HD_1080("1080p HD", "Crisp Full HD music videos", 1080),
    HD_720("720p HD", "Balanced HD playback (recommended)", 720),
    SD_480("480p", "Lighter video streaming", 480),
    SD_360("360p Data Saver", "Minimal video bandwidth", 360)
}

