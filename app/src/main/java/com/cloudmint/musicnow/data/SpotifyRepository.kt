package com.cloudmint.musicnow.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.webkit.CookieManager
import androidx.compose.runtime.Immutable
import com.cloudmint.musicnow.model.Track
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

sealed interface SpotifySource {
    data object Liked : SpotifySource
    data class Playlist(val id: String) : SpotifySource

    val key: String
        get() = when (this) {
            Liked -> "liked"
            is Playlist -> id
        }
}

@Immutable
data class SpotifyPlaylistEntry(
    val source: SpotifySource,
    val name: String,
    val owner: String = "",
    val count: Int? = null,
    val artUrl: String? = null,
)

@Immutable
data class SpotifyTrackItem(
    val name: String,
    val artists: List<String>,
    val artUrl: String? = null,
    val durationSec: Int? = null,
) {
    fun artistLine(): String = artists.joinToString(", ")
}

@Immutable
data class SpotifySession(
    val spDc: String,
    val accountName: String = "",
    val playlists: List<SpotifyPlaylistEntry> = emptyList(),
)

data class SpotifyImportResult(
    val title: String,
    val matchedCount: Int,
    val totalCount: Int,
    val createdPlaylistId: String? = null,
)

const val SPOTIFY_LOGIN_URL =
    "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
const val SPOTIFY_OPEN_ORIGIN = "https://open.spotify.com"

private const val SPOTIFY_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
private const val SPOTIFY_SECRETS_URL =
    "https://code.thetadev.de/ThetaDev/spotify-secrets/raw/branch/main/secrets/secretDict.json"
private const val SPOTIFY_CDN = "https://open.spotifycdn.com/cdn/build/web-player/"
private val SPOTIFY_OPERATIONS = listOf("fetchPlaylist", "fetchLibraryTracks", "libraryV3", "profileAttributes")
internal val SPOTIFY_FALLBACK_SECRET: Pair<Int, ByteArray> =
    61 to byteArrayOf(44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78)

/**
 * Parses a Spotify playlist URL (`open.spotify.com/playlist/...`), Liked Songs URL,
 * `spotify:playlist:...` URI, or bare 22-character playlist ID.
 */
fun parseSpotifySource(link: String): SpotifySource? {
    val raw = link.trim()
    if (raw.isEmpty()) return null
    if (raw.endsWith("/collection/tracks")) return SpotifySource.Liked

    val id = when {
        raw.startsWith("spotify:playlist:") -> raw.removePrefix("spotify:playlist:")
        raw.contains("://") -> {
            val afterScheme = raw.substringAfter("://")
            val host = afterScheme.substringBefore("/").lowercase()
            if (host != "open.spotify.com" && host != "www.open.spotify.com") return null
            val path = afterScheme.substringAfter("/", "").substringBefore("?").substringBefore("#")
            val parts = path.split('/').filter { it.isNotEmpty() && !it.startsWith("intl-") }
            if (parts.size == 2 && parts[0] == "playlist") parts[1] else return null
        }
        else -> raw
    }
    return if (id.length == 22 && id.all { it.isLetterOrDigit() }) SpotifySource.Playlist(id) else null
}

/**
 * RFC 6238 HMAC-SHA1 TOTP over Spotify's obfuscated web-player secret (`ytm-rs/src/transfer/spotify.rs`).
 */
internal fun computeSpotifyTotp(secret: ByteArray, unixSec: Long): String {
    val keyStr = buildString {
        secret.forEachIndexed { i, b ->
            val xored = (b.toInt() and 0xFF) xor ((i % 33) + 9)
            append(xored)
        }
    }
    val step = unixSec / 30L
    val counter = ByteArray(8)
    var v = step
    for (i in 7 downTo 0) {
        counter[i] = (v and 0xFFL).toByte()
        v = v ushr 8
    }
    val mac = Mac.getInstance("HmacSHA1").apply {
        init(SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "HmacSHA1"))
    }
    val hash = mac.doFinal(counter)
    val offset = hash[19].toInt() and 0x0F
    val code = ((hash[offset].toInt() and 0x7F) shl 24) or
        ((hash[offset + 1].toInt() and 0xFF) shl 16) or
        ((hash[offset + 2].toInt() and 0xFF) shl 8) or
        (hash[offset + 3].toInt() and 0xFF)
    return "%06d".format(code % 1_000_000)
}

internal fun extractSpotifyQueryHash(js: String, operation: String): String? {
    val marker = "\"$operation\",\"query\",\""
    val idx = js.indexOf(marker)
    if (idx == -1) return null
    val start = idx + marker.length
    val end = js.indexOf('"', start)
    if (end == -1) return null
    val hash = js.substring(start, end)
    return hash.takeIf { it.length == 64 && it.all { ch -> ch.isDigit() || ch in 'a'..'f' || ch in 'A'..'F' } }
}

class SpotifyAuthStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("musicnow_spotify", Context.MODE_PRIVATE)
    private val _sessionFlow = MutableStateFlow(loadPersisted())
    val sessionFlow: StateFlow<SpotifySession?> = _sessionFlow.asStateFlow()

    val currentSession: SpotifySession?
        get() = _sessionFlow.value

    fun saveSession(session: SpotifySession?) {
        _sessionFlow.value = session
        if (session == null || session.spDc.isBlank()) {
            prefs.edit().remove(KEY_SESSION).apply()
            return
        }
        val obj = JSONObject().apply {
            put("spDc", session.spDc)
            put("accountName", session.accountName)
            val arr = JSONArray()
            session.playlists.forEach { pl ->
                arr.put(
                    JSONObject().apply {
                        put("kind", if (pl.source is SpotifySource.Liked) "liked" else "playlist")
                        put("id", (pl.source as? SpotifySource.Playlist)?.id ?: "")
                        put("name", pl.name)
                        put("owner", pl.owner)
                        put("count", pl.count ?: -1)
                        put("artUrl", pl.artUrl ?: "")
                    },
                )
            }
            put("playlists", arr)
        }
        prefs.edit().putString(KEY_SESSION, obj.toString()).apply()
    }

    fun loadCachedHashes(bundleUrl: String): Map<String, String>? {
        val raw = prefs.getString(KEY_HASHES, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            if (obj.optString("bundle") != bundleUrl) return null
            val opsObj = obj.optJSONObject("ops") ?: return null
            val map = TreeMap<String, String>()
            val keys = opsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = opsObj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) map[k] = v
            }
            map.takeIf { it.containsKey("fetchPlaylist") }
        }.getOrNull()
    }

    fun saveCachedHashes(bundleUrl: String, hashes: Map<String, String>) {
        val obj = JSONObject().apply {
            put("bundle", bundleUrl)
            put("ops", JSONObject().apply { hashes.forEach { (k, v) -> put(k, v) } })
        }
        prefs.edit().putString(KEY_HASHES, obj.toString()).apply()
    }

    fun unlink() {
        saveSession(null)
        runCatching {
            CookieManager.getInstance().removeSessionCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    private fun loadPersisted(): SpotifySession? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val spDc = obj.optString("spDc").takeIf { it.isNotBlank() } ?: return null
            val arr = obj.optJSONArray("playlists") ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                val kind = item.optString("kind")
                val source = if (kind == "liked") {
                    SpotifySource.Liked
                } else {
                    val pid = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    SpotifySource.Playlist(pid)
                }
                SpotifyPlaylistEntry(
                    source = source,
                    name = item.optString("name"),
                    owner = item.optString("owner"),
                    count = item.optInt("count", -1).takeIf { it >= 0 },
                    artUrl = item.optString("artUrl").takeIf { it.isNotBlank() },
                )
            }
            SpotifySession(
                spDc = spDc,
                accountName = obj.optString("accountName"),
                playlists = list,
            )
        }.getOrNull()
    }

    private companion object {
        const val KEY_SESSION = "spotify_session_v1"
        const val KEY_HASHES = "spotify_hashes_v1"
    }
}

object SpotifyRepository {

    @Volatile
    var authStore: SpotifyAuthStore? = null

    fun init(context: Context) {
        if (authStore == null) {
            authStore = SpotifyAuthStore(context.applicationContext)
        }
    }

    private class ClientSession(
        val accessToken: String,
        val clientToken: String,
        val clientVersion: String,
        val hashes: Map<String, String>,
    ) {
        suspend fun query(operation: String, variables: JSONObject): JSONObject = withContext(Dispatchers.IO) {
            val hash = hashes[operation] ?: error("Missing Spotify query hash for $operation")
            val extensions = JSONObject().put(
                "persistedQuery",
                JSONObject().put("version", 1).put("sha256Hash", hash),
            )
            val url = "https://api-partner.spotify.com/pathfinder/v1/query".toHttpUrl().newBuilder()
                .addQueryParameter("operationName", operation)
                .addQueryParameter("variables", variables.toString())
                .addQueryParameter("extensions", extensions.toString())
                .build()

            var lastErr: Exception? = null
            for (attempt in 0 until 3) {
                if (attempt > 0) delay(500L * attempt)
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", SPOTIFY_UA)
                    .header("Authorization", "Bearer $accessToken")
                    .header("Client-Token", clientToken)
                    .header("Spotify-App-Version", clientVersion)
                    .header("Accept-Language", "en")
                    .post("".toRequestBody("application/json".toMediaType()))
                    .build()
                try {
                    YtmApi.httpClient.newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            return@withContext JSONObject(text.ifBlank { "{}" })
                        }
                        if (resp.code != 429 && resp.code < 500) {
                            error("Spotify $operation HTTP ${resp.code}")
                        }
                        lastErr = IllegalStateException("Spotify $operation HTTP ${resp.code}")
                    }
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            throw lastErr ?: IllegalStateException("Spotify query $operation failed")
        }
    }

    suspend fun connectAndLoadAccount(spDc: String): SpotifySession = withContext(Dispatchers.IO) {
        val client = connectWebPlayer(spDc.trim())
        val profileJson = runCatching { client.query("profileAttributes", JSONObject()) }.getOrNull()
        val name = profileJson?.optJSONObject("data")
            ?.optJSONObject("me")
            ?.optJSONObject("profile")
            ?.optString("name")
            ?.takeIf { it.isNotBlank() }
            ?: "Spotify User"

        val entries = mutableListOf<SpotifyPlaylistEntry>()
        val libResult = runCatching { fetchLibraryEntries(client) }.getOrNull()
        if (!libResult.isNullOrEmpty()) {
            entries.addAll(libResult)
        } else {
            entries.addAll(runCatching { fetchWebApiPlaylists(client.accessToken) }.getOrDefault(emptyList()))
        }

        if (entries.none { it.source is SpotifySource.Liked }) {
            val likedCount = runCatching {
                val res = client.query(
                    "fetchLibraryTracks",
                    JSONObject().put("offset", 0).put("limit", 1),
                )
                res.optJSONObject("data")?.optJSONObject("me")?.optJSONObject("library")
                    ?.optJSONObject("tracks")?.optInt("totalCount", -1)?.takeIf { it >= 0 }
            }.getOrNull()
            entries.add(
                0,
                SpotifyPlaylistEntry(
                    source = SpotifySource.Liked,
                    name = "Liked Songs",
                    owner = name,
                    count = likedCount,
                ),
            )
        }

        SpotifySession(
            spDc = spDc.trim(),
            accountName = name,
            playlists = entries,
        )
    }

    suspend fun importSourceToMusicNow(
        source: SpotifySource,
        titleHint: String? = null,
        onProgress: (stage: String, done: Int, total: Int) -> Unit,
    ): SpotifyImportResult = withContext(Dispatchers.IO) {
        val spDc = authStore?.currentSession?.spDc
        onProgress("Connecting to Spotify…", 0, 0)
        val client = connectWebPlayer(spDc)

        onProgress("Reading Spotify tracks…", 0, 0)
        val (resolvedName, spTracks) = when (source) {
            is SpotifySource.Liked -> {
                if (spDc.isNullOrBlank()) error("Link your Spotify account to import Liked Songs.")
                val list = fetchLikedTracks(client) { d, t -> onProgress("Reading Liked Songs…", d, t) }
                "Liked Songs" to list
            }
            is SpotifySource.Playlist -> {
                fetchPlaylistTracks(client, source.id) { d, t -> onProgress("Reading playlist…", d, t) }
            }
        }
        val finalName = titleHint?.takeIf { it.isNotBlank() } ?: resolvedName
        if (spTracks.isEmpty()) error("No songs found in \"$finalName\"")

        val sem = Semaphore(4)
        var doneCount = 0
        val lock = Any()
        onProgress("Matching songs on YouTube Music…", 0, spTracks.size)

        val matchedTracks = coroutineScope {
            spTracks.map { sp ->
                async {
                    sem.withPermit {
                        val found = matchOnYouTubeMusic(sp)
                        synchronized(lock) {
                            doneCount++
                            onProgress("Matching songs ($doneCount/${spTracks.size})…", doneCount, spTracks.size)
                        }
                        found
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.id }
        }

        if (matchedTracks.isEmpty()) {
            error("Could not match any songs from \"$finalName\" on YouTube Music.")
        }

        var createdPlaylistId: String? = null
        if (source is SpotifySource.Liked) {
            onProgress("Saving to Liked Songs…", matchedTracks.size, spTracks.size)
            val existingIds = LocalStore.likedIds.value
            matchedTracks.asReversed().forEach { tr ->
                if (tr.id !in existingIds) {
                    LocalStore.toggleLike(tr, syncRemote = true)
                }
            }
        } else {
            onProgress("Creating playlist \"$finalName\"…", matchedTracks.size, spTracks.size)
            val created = LocalStore.createPlaylist(finalName, matchedTracks.first())
            matchedTracks.drop(1).forEach { LocalStore.addTrackToPlaylist(created.id, it) }
            createdPlaylistId = created.id
        }

        SpotifyImportResult(
            title = finalName,
            matchedCount = matchedTracks.size,
            totalCount = spTracks.size,
            createdPlaylistId = createdPlaylistId,
        )
    }

    private suspend fun matchOnYouTubeMusic(sp: SpotifyTrackItem): Track? {
        val query = "${sp.name} ${sp.artists.firstOrNull().orEmpty()}".trim()
        if (query.isEmpty()) return null
        val res = runCatching { YtmApi.searchAll(query) }.getOrNull() ?: return null
        val songs = res.songs
        if (songs.isEmpty()) return res.videos.firstOrNull()

        val targetSec = sp.durationSec
        return if (targetSec != null && targetSec > 0) {
            songs.firstOrNull { tr ->
                val d = tr.durationSec ?: return@firstOrNull false
                kotlin.math.abs(d - targetSec) <= 8
            } ?: songs.first()
        } else {
            songs.first()
        }
    }

    private suspend fun fetchLibraryEntries(client: ClientSession): List<SpotifyPlaylistEntry> {
        val first = client.query(
            "libraryV3",
            JSONObject()
                .put("filters", JSONArray().put("Playlists"))
                .put("order", JSONObject.NULL)
                .put("textFilter", JSONObject.NULL)
                .put("features", JSONArray().put("LIKED_SONGS"))
                .put("limit", 50)
                .put("offset", 0)
                .put("flatten", true)
                .put("folderUri", JSONObject.NULL)
                .put("includeFoldersWhenFlattening", true),
        )
        val lib = first.optJSONObject("data")?.optJSONObject("me")?.optJSONObject("libraryV3")
            ?: error("Spotify library unavailable")
        val arr = lib.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<SpotifyPlaylistEntry>()
        for (i in 0 until arr.length()) {
            val itemObj = arr.optJSONObject(i)?.optJSONObject("item") ?: continue
            val data = itemObj.optJSONObject("data") ?: itemObj
            when (data.optString("__typename")) {
                "PseudoPlaylist" -> {
                    val uri = data.optString("uri")
                    if (uri.endsWith(":collection") || data.optString("name") == "Liked Songs") {
                        out.add(
                            SpotifyPlaylistEntry(
                                source = SpotifySource.Liked,
                                name = "Liked Songs",
                                count = data.optInt("count", -1).takeIf { it >= 0 },
                            ),
                        )
                    }
                }
                "Playlist" -> {
                    val uri = data.optString("uri")
                    val id = uri.removePrefix("spotify:playlist:").takeIf { it != uri && it.isNotBlank() } ?: continue
                    val name = data.optString("name").trim().ifBlank { continue }
                    val owner = data.optJSONObject("ownerV2")?.optJSONObject("data")?.optString("name").orEmpty()
                    val art = pickSmallestArt(
                        data.optJSONObject("images")?.optJSONArray("items")?.optJSONObject(0)?.optJSONArray("sources"),
                    )
                    out.add(
                        SpotifyPlaylistEntry(
                            source = SpotifySource.Playlist(id),
                            name = name,
                            owner = owner,
                            artUrl = art,
                        ),
                    )
                }
            }
        }
        return out
    }

    private fun fetchWebApiPlaylists(accessToken: String): List<SpotifyPlaylistEntry> {
        val out = mutableListOf<SpotifyPlaylistEntry>()
        var url: String? = "https://api.spotify.com/v1/me/playlists?limit=50"
        while (url != null) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", SPOTIFY_UA)
                .header("Authorization", "Bearer $accessToken")
                .build()
            url = YtmApi.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return out
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                val items = json.optJSONArray("items") ?: JSONArray()
                for (i in 0 until items.length()) {
                    val p = items.optJSONObject(i) ?: continue
                    val id = p.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = p.optString("name").trim().ifBlank { continue }
                    val owner = p.optJSONObject("owner")?.optString("display_name").orEmpty()
                    val count = p.optJSONObject("tracks")?.optInt("total", -1)?.takeIf { it >= 0 }
                    val art = p.optJSONArray("images")?.let { imgs ->
                        if (imgs.length() > 0) imgs.optJSONObject(imgs.length() - 1)?.optString("url") else null
                    }
                    out.add(
                        SpotifyPlaylistEntry(
                            source = SpotifySource.Playlist(id),
                            name = name,
                            owner = owner,
                            count = count,
                            artUrl = art,
                        ),
                    )
                }
                json.optString("next").takeIf { it.isNotBlank() && it != "null" }
            }
        }
        return out
    }

    private suspend fun fetchLikedTracks(
        client: ClientSession,
        onProgress: (Int, Int) -> Unit,
    ): List<SpotifyTrackItem> {
        val out = mutableListOf<SpotifyTrackItem>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (offset < total) {
            val body = client.query("fetchLibraryTracks", JSONObject().put("offset", offset).put("limit", 50))
            val tracks = body.optJSONObject("data")?.optJSONObject("me")
                ?.optJSONObject("library")?.optJSONObject("tracks") ?: break
            if (total == Int.MAX_VALUE) {
                total = tracks.optInt("totalCount", 0)
            }
            val arr = tracks.optJSONArray("items") ?: break
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                parseSpotifyTrack(arr.optJSONObject(i))?.let { out.add(it) }
            }
            offset += arr.length()
            onProgress(out.size, total.coerceAtLeast(out.size))
            if (out.size >= 500) break // keep import crisp on mobile
        }
        return out
    }

    private suspend fun fetchPlaylistTracks(
        client: ClientSession,
        playlistId: String,
        onProgress: (Int, Int) -> Unit,
    ): Pair<String, List<SpotifyTrackItem>> {
        val out = mutableListOf<SpotifyTrackItem>()
        var offset = 0
        var total = Int.MAX_VALUE
        var name = "Spotify Playlist"
        while (offset < total) {
            val vars = JSONObject()
                .put("uri", "spotify:playlist:$playlistId")
                .put("offset", offset)
                .put("limit", 100)
                .put("enableWatchFeedEntrypoint", false)
            val body = client.query("fetchPlaylist", vars)
            val pl = body.optJSONObject("data")?.optJSONObject("playlistV2") ?: break
            if (pl.optString("__typename") == "NotFound") error("Spotify playlist not found or private.")
            if (offset == 0) {
                name = pl.optString("name").trim().ifBlank { name }
            }
            val content = pl.optJSONObject("content") ?: break
            if (total == Int.MAX_VALUE) {
                total = content.optInt("totalCount", 0)
            }
            val arr = content.optJSONArray("items") ?: break
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                parseSpotifyTrack(arr.optJSONObject(i))?.let { out.add(it) }
            }
            offset += arr.length()
            onProgress(out.size, total.coerceAtLeast(out.size))
            if (out.size >= 500) break
        }
        return name to out
    }

    private fun parseSpotifyTrack(raw: JSONObject?): SpotifyTrackItem? {
        raw ?: return null
        var node = raw.optJSONObject("itemV2") ?: raw.optJSONObject("item") ?: raw.optJSONObject("track") ?: raw
        node.optJSONObject("data")?.let { node = it }
        val name = node.optString("name").trim()
        if (name.isEmpty()) return null
        if (node.optString("__typename") == "LocalTrack") {
            val artists = node.optString("artistName").split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            return SpotifyTrackItem(name = name, artists = artists.ifEmpty { listOf("Unknown") })
        }
        val artistsArr = node.optJSONObject("artists")?.optJSONArray("items") ?: node.optJSONArray("artists") ?: return null
        val artists = (0 until artistsArr.length()).mapNotNull { idx ->
            val a = artistsArr.optJSONObject(idx) ?: return@mapNotNull null
            (a.optJSONObject("profile")?.optString("name") ?: a.optString("name")).trim().takeIf { it.isNotEmpty() }
        }
        if (artists.isEmpty()) return null
        val art = pickSmallestArt(
            node.optJSONObject("albumOfTrack")?.optJSONObject("coverArt")?.optJSONArray("sources"),
        )
        val ms = node.optJSONObject("trackDuration")?.optLong("totalMilliseconds", -1L)?.takeIf { it > 0 }
            ?: node.optJSONObject("duration")?.optLong("totalMilliseconds", -1L)?.takeIf { it > 0 }
            ?: node.optLong("duration_ms", -1L).takeIf { it > 0 }
        val sec = ms?.let { ((it + 500L) / 1000L).toInt() }
        return SpotifyTrackItem(name = name, artists = artists, artUrl = art, durationSec = sec)
    }

    private fun pickSmallestArt(sources: JSONArray?): String? {
        if (sources == null || sources.length() == 0) return null
        var best: String? = null
        var bestW = Int.MAX_VALUE
        for (i in 0 until sources.length()) {
            val s = sources.optJSONObject(i) ?: continue
            val w = s.optInt("width", 0)
            val u = s.optString("url").takeIf { it.isNotBlank() } ?: continue
            if (w >= 60 && w < bestW) {
                bestW = w
                best = u
            }
        }
        return best ?: sources.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private fun connectWebPlayer(spDc: String?): ClientSession {
        val openReq = Request.Builder()
            .url(SPOTIFY_OPEN_ORIGIN)
            .header("User-Agent", SPOTIFY_UA)
            .build()
        var deviceId = ""
        val html = YtmApi.httpClient.newCall(openReq).execute().use { resp ->
            if (!resp.isSuccessful) error("Failed to reach open.spotify.com (${resp.code})")
            deviceId = resp.headers("Set-Cookie").firstNotNullOfOrNull { h ->
                if (h.startsWith("sp_t=")) h.substringAfter("sp_t=").substringBefore(";").takeIf { it.isNotBlank() } else null
            }.orEmpty()
            resp.body?.string().orEmpty()
        }

        val cfgB64 = extractBetween(html, "<script id=\"appServerConfig\" type=\"text/plain\">", "</script>")
            ?: error("Spotify config missing")
        val cfgJson = JSONObject(String(Base64.decode(cfgB64.trim(), Base64.DEFAULT), Charsets.UTF_8))
        val clientVersion = cfgJson.optString("clientVersion").takeIf { it.isNotBlank() }
            ?: error("Spotify clientVersion missing")

        val bundleUrl = findWebPlayerBundleUrl(html) ?: error("Spotify web-player bundle not found")
        val hashes = loadOrScanQueryHashes(bundleUrl)

        val (version, secret) = fetchTotpSecret()
        val totp = computeSpotifyTotp(secret, System.currentTimeMillis() / 1000L)
        val cookieHeader = buildString {
            append("sp_t=$deviceId")
            if (!spDc.isNullOrBlank()) append("; sp_dc=$spDc")
        }
        val tokUrl = "https://open.spotify.com/api/token".toHttpUrl().newBuilder()
            .addQueryParameter("reason", "init")
            .addQueryParameter("productType", "web-player")
            .addQueryParameter("totp", totp)
            .addQueryParameter("totpServer", totp)
            .addQueryParameter("totpVer", version.toString())
            .build()
        val tokReq = Request.Builder()
            .url(tokUrl)
            .header("User-Agent", SPOTIFY_UA)
            .header("Cookie", cookieHeader)
            .build()
        val (accessToken, clientId) = YtmApi.httpClient.newCall(tokReq).execute().use { resp ->
            if (!resp.isSuccessful) error("Spotify token error (${resp.code})")
            val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!spDc.isNullOrBlank() && j.optBoolean("isAnonymous", true)) {
                error("Spotify session expired or invalid. Please sign in again.")
            }
            val at = j.optString("accessToken").takeIf { it.isNotBlank() } ?: error("No Spotify accessToken")
            val cid = j.optString("clientId").takeIf { it.isNotBlank() } ?: error("No Spotify clientId")
            at to cid
        }

        val ctPayload = JSONObject().put(
            "client_data",
            JSONObject()
                .put("client_version", clientVersion)
                .put("client_id", clientId)
                .put(
                    "js_sdk_data",
                    JSONObject()
                        .put("device_brand", "unknown")
                        .put("device_model", "unknown")
                        .put("os", "windows")
                        .put("os_version", "NT 10.0")
                        .put("device_id", deviceId)
                        .put("device_type", "computer"),
                ),
        )
        val ctReq = Request.Builder()
            .url("https://clienttoken.spotify.com/v1/clienttoken")
            .header("User-Agent", SPOTIFY_UA)
            .header("Accept", "application/json")
            .post(ctPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val clientToken = YtmApi.httpClient.newCall(ctReq).execute().use { resp ->
            if (!resp.isSuccessful) error("Spotify client token failed (${resp.code})")
            val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            j.optJSONObject("granted_token")?.optString("token")?.takeIf { it.isNotBlank() }
                ?: error("Spotify client token missing")
        }

        return ClientSession(
            accessToken = accessToken,
            clientToken = clientToken,
            clientVersion = clientVersion,
            hashes = hashes,
        )
    }

    private fun fetchTotpSecret(): Pair<Int, ByteArray> {
        return runCatching {
            val req = Request.Builder()
                .url(SPOTIFY_SECRETS_URL)
                .header("User-Agent", SPOTIFY_UA)
                .build()
            YtmApi.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching SPOTIFY_FALLBACK_SECRET
                val obj = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                var maxVer = -1
                var bestArr: JSONArray? = null
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = k.toIntOrNull() ?: continue
                    val arr = obj.optJSONArray(k) ?: continue
                    if (v > maxVer) {
                        maxVer = v
                        bestArr = arr
                    }
                }
                if (maxVer >= 0 && bestArr != null) {
                    val bytes = ByteArray(bestArr.length()) { idx -> bestArr.getInt(idx).toByte() }
                    maxVer to bytes
                } else SPOTIFY_FALLBACK_SECRET
            }
        }.getOrDefault(SPOTIFY_FALLBACK_SECRET)
    }

    private fun loadOrScanQueryHashes(bundleUrl: String): Map<String, String> {
        authStore?.loadCachedHashes(bundleUrl)?.let { return it }

        val js = YtmApi.httpClient.newCall(
            Request.Builder().url(bundleUrl).header("User-Agent", SPOTIFY_UA).build(),
        ).execute().use { resp ->
            if (!resp.isSuccessful) error("Could not download Spotify bundle")
            resp.body?.string().orEmpty()
        }

        val ops = TreeMap<String, String>()
        fun scan(text: String) {
            for (op in SPOTIFY_OPERATIONS) {
                if (!ops.containsKey(op)) {
                    extractSpotifyQueryHash(text, op)?.let { ops[op] = it }
                }
            }
        }
        scan(js)

        if (ops.size < SPOTIFY_OPERATIONS.size) {
            val chunkUrls = extractChunkUrls(js)
            for (url in chunkUrls) {
                if (ops.size == SPOTIFY_OPERATIONS.size) break
                val chunkText = runCatching {
                    YtmApi.httpClient.newCall(Request.Builder().url(url).header("User-Agent", SPOTIFY_UA).build())
                        .execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
                }.getOrNull() ?: continue
                scan(chunkText)
            }
        }

        if (!ops.containsKey("fetchPlaylist")) {
            error("Could not extract Spotify persisted queries")
        }
        authStore?.saveCachedHashes(bundleUrl, ops)
        return ops
    }

    private fun extractChunkUrls(js: String): List<String> {
        val nameMaps = mutableListOf<List<Pair<String, String>>>()
        val hashMaps = mutableListOf<List<Pair<String, String>>>()
        var idx = js.indexOf('{')
        while (idx != -1) {
            val parsed = parseIdMap(js, idx)
            if (parsed != null) {
                val allHashes = parsed.all { (_, v) -> v.length == 8 && v.all { c -> c.isDigit() || c in 'a'..'f' || c in 'A'..'F' } }
                if (allHashes) hashMaps.add(parsed) else nameMaps.add(parsed)
            }
            idx = js.indexOf('{', idx + 1)
        }
        val urls = LinkedHashSet<String>()
        for (names in nameMaps) {
            for (hashes in hashMaps) {
                val hashLookup = hashes.toMap()
                for ((id, name) in names) {
                    val h = hashLookup[id] ?: continue
                    urls.add("$SPOTIFY_CDN$name.$h.js")
                }
            }
        }
        return urls.toList()
    }

    private fun parseIdMap(s: String, startBrace: Int): List<Pair<String, String>>? {
        val end = s.indexOf('}', startBrace + 1)
        if (end == -1 || end - startBrace > 6000) return null
        val body = s.substring(startBrace + 1, end)
        val entries = body.split(',')
        if (entries.size <= 1) return null
        val out = mutableListOf<Pair<String, String>>()
        for (entry in entries) {
            val colon = entry.indexOf(':')
            if (colon <= 0) return null
            val id = entry.substring(0, colon).trim()
            val rawVal = entry.substring(colon + 1).trim()
            if (id.isEmpty() || !id.all { it.isDigit() }) return null
            if (!rawVal.startsWith("\"") || !rawVal.endsWith("\"") || rawVal.length < 3) return null
            val value = rawVal.substring(1, rawVal.length - 1)
            if (value.isEmpty() || value.contains('"')) return null
            out.add(id to value)
        }
        return out
    }

    private fun findWebPlayerBundleUrl(html: String): String? {
        val regex = Regex("""<script[^>]+src="([^"]*web-player/web-player[^"]*\.js)"""")
        return regex.find(html)?.groupValues?.getOrNull(1)
    }

    private fun extractBetween(src: String, start: String, end: String): String? {
        val i = src.indexOf(start)
        if (i == -1) return null
        val s = i + start.length
        val j = src.indexOf(end, s)
        return if (j == -1) null else src.substring(s, j)
    }
}
