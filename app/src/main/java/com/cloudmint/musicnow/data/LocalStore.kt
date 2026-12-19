package com.cloudmint.musicnow.data

import android.content.Context
import android.content.SharedPreferences
import com.cloudmint.musicnow.model.ArtistLink
import com.cloudmint.musicnow.model.AudioQualityPref
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.Thumb
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.model.UserPlaylist
import com.cloudmint.musicnow.model.VideoQualityPref
import com.cloudmint.musicnow.theme.AccentMode
import com.cloudmint.musicnow.theme.AppFontFamily
import com.cloudmint.musicnow.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class AppPreferences(
    val themeId: String = "ytm-rs",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentMode: AccentMode = AccentMode.COVER,
    val customAccentArgb: Long = 0xFFFF3048L,
    val fontFamily: AppFontFamily = AppFontFamily.INTER,
    val animatedBg: Boolean = true,
    val bgBrightness: Float = 1.0f,
    val showVisualizer: Boolean = true,
    val audioQuality: AudioQualityPref = AudioQualityPref.AUTO,
    val videoQuality: VideoQualityPref = VideoQualityPref.AUTO,
    val askDownloadFormat: Boolean = true,
    val defaultDownloadFormat: DownloadFormat = DownloadFormat.AUDIO_ONLY,
    val wifiDownloadLimit: Int = 4,
    val mobileDownloadLimit: Int = 2,
    val karaokeWordSync: Boolean = true,
    val lyricOffsetMs: Int = 0
)

internal fun boundedDownloadLimit(value: Int): Int = value.coerceIn(1, 6)

/**
 * Persists likes, play history, saved albums/playlists, user playlists, and theme/app settings.
 */
object LocalStore {

    private lateinit var prefs: SharedPreferences
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _likedTracks = MutableStateFlow<List<Track>>(emptyList())
    val likedTracks: StateFlow<List<Track>> = _likedTracks.asStateFlow()

    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val history: StateFlow<List<Track>> = _history.asStateFlow()

    private val _savedCards = MutableStateFlow<List<MusicCard>>(emptyList())
    val savedCards: StateFlow<List<MusicCard>> = _savedCards.asStateFlow()

    private val _userPlaylists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val userPlaylists: StateFlow<List<UserPlaylist>> = _userPlaylists.asStateFlow()

    private val _appPrefs = MutableStateFlow(AppPreferences())
    val appPrefs: StateFlow<AppPreferences> = _appPrefs.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("musicnow_store", Context.MODE_PRIVATE)
        loadAll()
    }

    private fun loadAll() {
        val liked = parseTrackList(prefs.getString("liked_tracks", "[]") ?: "[]")
        _likedTracks.value = liked
        _likedIds.value = liked.map { it.id }.toSet()
        _history.value = parseTrackList(prefs.getString("history_tracks", "[]") ?: "[]")
        _savedCards.value = parseCardList(prefs.getString("saved_cards", "[]") ?: "[]")
        _userPlaylists.value = parsePlaylists(prefs.getString("user_playlists", "[]") ?: "[]")

        _appPrefs.value = AppPreferences(
            themeId = prefs.getString("theme_id", "ytm-rs") ?: "ytm-rs",
            themeMode = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", "DARK")!!) }.getOrDefault(ThemeMode.DARK),
            accentMode = runCatching { AccentMode.valueOf(prefs.getString("accent_mode", "COVER")!!) }.getOrDefault(AccentMode.COVER),
            customAccentArgb = prefs.getLong("custom_accent", 0xFFFF3048L),
            fontFamily = runCatching { AppFontFamily.valueOf(prefs.getString("font_family", "INTER")!!) }.getOrDefault(AppFontFamily.INTER),
            animatedBg = prefs.getBoolean("animated_bg", true),
            bgBrightness = prefs.getFloat("bg_brightness", 1.0f),
            showVisualizer = prefs.getBoolean("show_visualizer", true),
            audioQuality = runCatching { AudioQualityPref.valueOf(prefs.getString("audio_quality", "AUTO")!!) }.getOrDefault(AudioQualityPref.AUTO),
            videoQuality = runCatching { VideoQualityPref.valueOf(prefs.getString("video_quality", "AUTO")!!) }.getOrDefault(VideoQualityPref.AUTO),
            askDownloadFormat = prefs.getBoolean("ask_download_format", true),
            defaultDownloadFormat = runCatching { DownloadFormat.valueOf(prefs.getString("default_download_format", "AUDIO_ONLY")!!) }.getOrDefault(DownloadFormat.AUDIO_ONLY),
            wifiDownloadLimit = boundedDownloadLimit(prefs.getInt("wifi_download_limit", 4)),
            mobileDownloadLimit = boundedDownloadLimit(prefs.getInt("mobile_download_limit", 2)),
            karaokeWordSync = prefs.getBoolean("karaoke_word_sync", true),
            lyricOffsetMs = prefs.getInt("lyric_offset_ms", 0)
        )
    }

    fun updatePrefs(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(_appPrefs.value).let {
            it.copy(wifiDownloadLimit = boundedDownloadLimit(it.wifiDownloadLimit),
                mobileDownloadLimit = boundedDownloadLimit(it.mobileDownloadLimit))
        }
        _appPrefs.value = next
        prefs.edit()
            .putString("theme_id", next.themeId)
            .putString("theme_mode", next.themeMode.name)
            .putString("accent_mode", next.accentMode.name)
            .putLong("custom_accent", next.customAccentArgb)
            .putString("font_family", next.fontFamily.name)
            .putBoolean("animated_bg", next.animatedBg)
            .putFloat("bg_brightness", next.bgBrightness)
            .putBoolean("show_visualizer", next.showVisualizer)
            .putString("audio_quality", next.audioQuality.name)
            .putString("video_quality", next.videoQuality.name)
            .putBoolean("ask_download_format", next.askDownloadFormat)
            .putString("default_download_format", next.defaultDownloadFormat.name)
            .putInt("wifi_download_limit", next.wifiDownloadLimit)
            .putInt("mobile_download_limit", next.mobileDownloadLimit)
            .putBoolean("karaoke_word_sync", next.karaokeWordSync)
            .putInt("lyric_offset_ms", next.lyricOffsetMs)
            .apply()
    }

    fun toggleLike(track: Track, syncRemote: Boolean = true): Boolean {
        val cur = _likedTracks.value.toMutableList()
        val exists = cur.indexOfFirst { it.id == track.id }
        val likedNow = if (exists != -1) {
            cur.removeAt(exists)
            false
        } else {
            cur.add(0, track)
            true
        }
        _likedTracks.value = cur
        _likedIds.value = cur.map { it.id }.toSet()
        prefs.edit().putString("liked_tracks", serializeTrackList(cur)).apply()
        if (syncRemote && YtmApi.authStore?.currentSession?.isSignedIn == true) {
            syncScope.launch { YtmApi.setLikeRemote(track.id, likedNow) }
        }
        return likedNow
    }

    fun mergeRemoteLikedTracks(remote: List<Track>) {
        if (remote.isEmpty()) return
        val remoteIds = remote.mapTo(HashSet()) { it.id }
        val localOnly = _likedTracks.value.filterNot { it.id in remoteIds }
        val merged = remote + localOnly
        _likedTracks.value = merged
        _likedIds.value = merged.map { it.id }.toSet()
        prefs.edit().putString("liked_tracks", serializeTrackList(merged)).apply()
    }

    fun recordPlay(track: Track) {
        val cur = _history.value.toMutableList()
        cur.removeAll { it.id == track.id }
        cur.add(0, track)
        if (cur.size > 80) cur.subList(80, cur.size).clear()
        _history.value = cur
        prefs.edit().putString("history_tracks", serializeTrackList(cur)).apply()
    }

    fun isSaved(target: BrowseTarget): Boolean {
        return _savedCards.value.any { it.target == target }
    }

    fun toggleSavedCard(card: MusicCard, syncRemote: Boolean = true): Boolean {
        val cur = _savedCards.value.toMutableList()
        val idx = cur.indexOfFirst { it.target == card.target }
        val savedNow = if (idx != -1) {
            cur.removeAt(idx)
            false
        } else {
            cur.add(0, card)
            true
        }
        _savedCards.value = cur
        prefs.edit().putString("saved_cards", serializeCardList(cur)).apply()
        if (syncRemote && YtmApi.authStore?.currentSession?.isSignedIn == true) {
            val tgt = card.target
            if (tgt is BrowseTarget.Playlist) {
                syncScope.launch { YtmApi.savePlaylistRemote(tgt.id, savedNow) }
            }
        }
        return savedNow
    }

    fun createPlaylist(title: String, initialTrack: Track? = null): UserPlaylist {
        val pl = UserPlaylist(
            id = "local_${System.currentTimeMillis()}",
            title = title.trim().ifBlank { "My Playlist" },
            tracks = listOfNotNull(initialTrack)
        )
        val cur = listOf(pl) + _userPlaylists.value
        _userPlaylists.value = cur
        prefs.edit().putString("user_playlists", serializePlaylists(cur)).apply()
        return pl
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        val cur = _userPlaylists.value.map { pl ->
            if (pl.id == playlistId && pl.tracks.none { it.id == track.id }) {
                pl.copy(tracks = pl.tracks + track)
            } else pl
        }
        _userPlaylists.value = cur
        prefs.edit().putString("user_playlists", serializePlaylists(cur)).apply()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val cur = _userPlaylists.value.map { pl ->
            if (pl.id == playlistId) pl.copy(tracks = pl.tracks.filterNot { it.id == trackId }) else pl
        }
        _userPlaylists.value = cur
        prefs.edit().putString("user_playlists", serializePlaylists(cur)).apply()
    }

    fun deletePlaylist(playlistId: String) {
        val cur = _userPlaylists.value.filterNot { it.id == playlistId }
        _userPlaylists.value = cur
        prefs.edit().putString("user_playlists", serializePlaylists(cur)).apply()
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove("history_tracks").apply()
    }

    // ------------------------------------------------------------------ JSON codecs

    private fun serializeTrackList(list: List<Track>): String {
        val arr = JSONArray()
        list.forEach { arr.put(trackToJson(it)) }
        return arr.toString()
    }

    private fun parseTrackList(raw: String): List<Track> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { jsonToTrack(arr.optJSONObject(it)) }
    }

    internal fun trackToJson(t: Track): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("durationSec", t.durationSec ?: -1)
        put("explicit", t.explicit)
        put("isMusicVideo", t.isMusicVideo)
        put("isVideo", t.isVideo)
        put("artists", JSONArray().apply {
            t.artists.forEach { a ->
                put(JSONObject().put("name", a.name).put("id", a.id ?: ""))
            }
        })
        t.album?.let { alb ->
            put("album", JSONObject().put("name", alb.name).put("id", alb.id ?: ""))
        }
        put("thumbs", JSONArray().apply {
            t.thumbs.forEach { th ->
                put(JSONObject().put("url", th.url).put("w", th.width).put("h", th.height))
            }
        })
    }

    internal fun jsonToTrack(o: JSONObject?): Track? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val artistsArr = o.optJSONArray("artists")
        val artists = if (artistsArr != null) {
            (0 until artistsArr.length()).mapNotNull { i ->
                val a = artistsArr.optJSONObject(i) ?: return@mapNotNull null
                ArtistLink(a.optString("name"), a.optString("id").takeIf { it.isNotBlank() })
            }
        } else emptyList()
        val albObj = o.optJSONObject("album")
        val album = albObj?.let { ArtistLink(it.optString("name"), it.optString("id").takeIf { s -> s.isNotBlank() }) }
        val thumbsArr = o.optJSONArray("thumbs")
        val thumbs = if (thumbsArr != null) {
            (0 until thumbsArr.length()).mapNotNull { i ->
                val th = thumbsArr.optJSONObject(i) ?: return@mapNotNull null
                Thumb(th.optString("url"), th.optInt("w", 0), th.optInt("h", 0))
            }
        } else emptyList()
        val dur = o.optInt("durationSec", -1).takeIf { it >= 0 }
        return Track(
            id = id,
            title = o.optString("title"),
            artists = artists,
            album = album,
            durationSec = dur,
            thumbs = thumbs,
            explicit = o.optBoolean("explicit", false),
            isMusicVideo = o.optBoolean("isMusicVideo", false),
            isVideo = o.optBoolean("isVideo", false)
        )
    }

    private fun serializeCardList(list: List<MusicCard>): String {
        val arr = JSONArray()
        list.forEach { c ->
            val (kind, id) = when (val tgt = c.target) {
                is BrowseTarget.Album -> "album" to tgt.id
                is BrowseTarget.Playlist -> "playlist" to tgt.id
                is BrowseTarget.Artist -> "artist" to tgt.id
                is BrowseTarget.Song -> "song" to tgt.track.id
            }
            arr.put(JSONObject().apply {
                put("title", c.title)
                put("subtitle", c.subtitle)
                put("isRound", c.isRound)
                put("kind", kind)
                put("id", id)
                put("thumbs", JSONArray().apply {
                    c.thumbs.forEach { th -> put(JSONObject().put("url", th.url).put("w", th.width).put("h", th.height)) }
                })
            })
        }
        return arr.toString()
    }

    private fun parseCardList(raw: String): List<MusicCard> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val kind = o.optString("kind")
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val target = when (kind) {
                "album" -> BrowseTarget.Album(id)
                "playlist" -> BrowseTarget.Playlist(id)
                "artist" -> BrowseTarget.Artist(id)
                else -> return@mapNotNull null
            }
            val thumbsArr = o.optJSONArray("thumbs")
            val thumbs = if (thumbsArr != null) {
                (0 until thumbsArr.length()).mapNotNull { j ->
                    val th = thumbsArr.optJSONObject(j) ?: return@mapNotNull null
                    Thumb(th.optString("url"), th.optInt("w", 0), th.optInt("h", 0))
                }
            } else emptyList()
            MusicCard(o.optString("title"), o.optString("subtitle"), thumbs, target, o.optBoolean("isRound", false))
        }
    }

    private fun serializePlaylists(list: List<UserPlaylist>): String {
        val arr = JSONArray()
        list.forEach { pl ->
            arr.put(JSONObject().apply {
                put("id", pl.id)
                put("title", pl.title)
                put("created", pl.createdAtMs)
                put("tracks", JSONArray().apply { pl.tracks.forEach { put(trackToJson(it)) } })
            })
        }
        return arr.toString()
    }

    private fun parsePlaylists(raw: String): List<UserPlaylist> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val tracksArr = o.optJSONArray("tracks")
            val tracks = if (tracksArr != null) {
                (0 until tracksArr.length()).mapNotNull { j -> jsonToTrack(tracksArr.optJSONObject(j)) }
            } else emptyList()
            UserPlaylist(
                id = o.optString("id"),
                title = o.optString("title"),
                tracks = tracks,
                createdAtMs = o.optLong("created", 0L)
            )
        }
    }
}
