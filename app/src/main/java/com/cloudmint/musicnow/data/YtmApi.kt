package com.cloudmint.musicnow.data

import android.content.Context
import android.content.SharedPreferences
import com.cloudmint.musicnow.model.ArtistLink
import com.cloudmint.musicnow.model.ArtistMoreTarget
import com.cloudmint.musicnow.model.ArtistPage
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.CollectionPage
import com.cloudmint.musicnow.model.ExploreData
import com.cloudmint.musicnow.model.HomeFeed
import com.cloudmint.musicnow.model.MoodChip
import com.cloudmint.musicnow.model.MoodGroup
import com.cloudmint.musicnow.model.MoodItem
import com.cloudmint.musicnow.model.MoodPageData
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.SearchResults
import com.cloudmint.musicnow.model.SearchSuggestion
import com.cloudmint.musicnow.model.Shelf
import com.cloudmint.musicnow.model.ShelfContent
import com.cloudmint.musicnow.model.Thumb
import com.cloudmint.musicnow.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Kotlin port of ytm-rs InnerTube WEB_REMIX transport (`ytmapi.rs`) and page parsers (`ytm.rs`).
 */
object YtmApi {

    private const val ORIGIN = "https://music.youtube.com"
    private const val FALLBACK_VERSION = "1.20261006.10.00"
    private const val CONSENT_COOKIE = "SOCS=CAISAiAD"
    const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val webMutex = Mutex()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var authStore: GoogleAuthStore? = null

    @Volatile
    private var cachedVersion: String = FALLBACK_VERSION

    @Volatile
    var cachedVisitorData: String = ""
        private set

    @Volatile
    private var cachedAtMs: Long = 0L

    @Volatile
    private var lastFailedAtMs: Long = 0L

    @Volatile
    var languageCode: String = "en"

    @Volatile
    var countryCode: String = "US"

    fun init(context: Context, googleAuthStore: GoogleAuthStore? = null) {
        val sp = context.getSharedPreferences("ytm_api_cache", Context.MODE_PRIVATE)
        prefs = sp
        if (googleAuthStore != null) {
            authStore = googleAuthStore
        } else if (authStore == null) {
            authStore = GoogleAuthStore(context.applicationContext)
        }
        cachedVersion = sp.getString("version", FALLBACK_VERSION) ?: FALLBACK_VERSION
        cachedVisitorData = sp.getString("visitor_data", "") ?: ""
        cachedAtMs = sp.getLong("cached_at", 0L)
        val sysCountry = Locale.getDefault().country
        if (sysCountry.length == 2) {
            countryCode = sp.getString("country_code", sysCountry) ?: sysCountry
        } else {
            countryCode = sp.getString("country_code", "US") ?: "US"
        }
        languageCode = sp.getString("language_code", "en") ?: "en"
    }

    fun setRegion(hl: String, gl: String) {
        languageCode = hl
        countryCode = gl
        prefs?.edit()?.putString("language_code", hl)?.putString("country_code", gl)?.apply()
    }

    suspend fun ensureVisitorData(forceFresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val stale = forceFresh || cachedVisitorData.isBlank() || (now - cachedAtMs > 24L * 3600_000L)
        val backingOff = !forceFresh && (now - lastFailedAtMs < 30_000L)
        if (!stale || backingOff) {
            return@withContext cachedVisitorData.ifBlank { "Cgt4eXo%3D" }
        }
        webMutex.withLock {
            val nowInner = System.currentTimeMillis()
            val stillStale = forceFresh || cachedVisitorData.isBlank() || (nowInner - cachedAtMs > 24L * 3600_000L)
            if (!stillStale) return@withLock cachedVisitorData
            try {
                val req = Request.Builder()
                    .url(ORIGIN)
                    .header("User-Agent", WEB_UA)
                    .header("Cookie", CONSENT_COOKIE)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastFailedAtMs = System.currentTimeMillis()
                        return@withLock cachedVisitorData.ifBlank { "Cgt4eXo%3D" }
                    }
                    val setCookies = resp.headers("set-cookie")
                    val cookieVisitor = setCookies.firstNotNullOfOrNull { header ->
                        if (header.startsWith("__Secure-YEC=")) {
                            header.substringAfter("__Secure-YEC=").substringBefore(";").takeIf { it.isNotBlank() }
                        } else null
                    }
                    val html = resp.body?.string().orEmpty()
                    val visitor = cookieVisitor
                        ?: extractBetween(html, "\"VISITOR_DATA\":\"", "\"")
                        ?: cachedVisitorData.ifBlank { "Cgt4eXo%3D" }
                    val version = extractBetween(html, "\"INNERTUBE_CLIENT_VERSION\":\"", "\"")
                        ?: extractBetween(html, "\"INNERTUBE_CONTEXT_CLIENT_VERSION\":\"", "\"")
                        ?: FALLBACK_VERSION

                    cachedVisitorData = visitor
                    cachedVersion = version
                    cachedAtMs = System.currentTimeMillis()
                    prefs?.edit()
                        ?.putString("visitor_data", visitor)
                        ?.putString("version", version)
                        ?.putLong("cached_at", cachedAtMs)
                        ?.apply()
                }
            } catch (_: Exception) {
                lastFailedAtMs = System.currentTimeMillis()
            }
            cachedVisitorData.ifBlank { "Cgt4eXo%3D" }
        }
    }

    private fun extractBetween(source: String, start: String, end: String): String? {
        val i = source.indexOf(start)
        if (i == -1) return null
        val s = i + start.length
        val j = source.indexOf(end, s)
        return if (j == -1) null else source.substring(s, j)
    }

    suspend fun call(
        endpoint: String,
        body: JSONObject,
        hlOverride: String? = null,
        sessionOverride: GoogleSession? = null,
        useAuth: Boolean = true,
    ): JSONObject = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        val waits = longArrayOf(0L, 450L, 1200L)
        for ((attempt, waitMs) in waits.withIndex()) {
            if (waitMs > 0) delay(waitMs)
            val visitor = ensureVisitorData(forceFresh = attempt == waits.lastIndex)
            val activeSession = if (useAuth) (sessionOverride ?: authStore?.currentSession)?.takeIf { it.isSignedIn } else null
            try {
                val res = callOnce(
                    endpoint = endpoint,
                    body = body,
                    visitorData = visitor,
                    hl = hlOverride ?: languageCode,
                    session = activeSession,
                )
                return@withContext res
            } catch (e: ApiHttpException) {
                lastError = e
                if (e.code == 400 && attempt < waits.lastIndex) {
                    ensureVisitorData(forceFresh = true)
                    continue
                }
                if (e.code !in listOf(403, 429, 500, 502, 503)) throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("YouTube Music request failed")
    }

    private fun callOnce(
        endpoint: String,
        body: JSONObject,
        visitorData: String,
        hl: String,
        session: GoogleSession? = null,
    ): JSONObject {
        val tz = TimeZone.getDefault()
        val effectiveVisitor = session?.visitorData?.takeIf { it.isNotBlank() } ?: visitorData
        val payload = JSONObject(body.toString()).apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", cachedVersion)
                    put("platform", "DESKTOP")
                    put("originalUrl", ORIGIN)
                    put("visitorData", effectiveVisitor)
                    put("hl", hl)
                    put("gl", countryCode)
                    put("timeZone", tz.id)
                    put("utcOffsetMinutes", tz.rawOffset / 60_000)
                })
                put("request", JSONObject().put("useSsl", true))
                put("user", JSONObject().apply {
                    put("lockedSafetyMode", false)
                    if (session != null) {
                        session.sessionIndex.toIntOrNull()?.let { put("sessionIndex", it) }
                    }
                })
            })
        }

        val reqBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val reqBuilder = Request.Builder()
            .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .header("User-Agent", WEB_UA)
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", cachedVersion)
            .header("X-Goog-Visitor-Id", effectiveVisitor)
            .post(reqBody)

        if (session != null) {
            reqBuilder.header("Cookie", "$CONSENT_COOKIE; ${session.cookieHeader()}")
            session.sapisidAuthorization(ORIGIN)?.let { reqBuilder.header("Authorization", it) }
            reqBuilder.header("X-Goog-AuthUser", session.sessionIndex.ifBlank { "0" })
            session.pageId?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("X-Goog-PageId", it) }
        } else {
            reqBuilder.header("Cookie", CONSENT_COOKIE)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (session != null) {
                val setCookies = resp.headers("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    authStore?.updateCookiesFromHeaders(setCookies)
                }
            }
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ApiHttpException(resp.code, text.take(200))
            }
            return JSONObject(text.ifBlank { "{}" })
        }
    }

    class ApiHttpException(val code: Int, message: String) : Exception("HTTP $code: $message")

    // ------------------------------------------------------------------ Home

    suspend fun fetchHome(params: String? = null): HomeFeed = withContext(Dispatchers.IO) {
        val body = JSONObject().put("browseId", "FEmusic_home")
        if (!params.isNullOrBlank()) body.put("params", params)
        parseHome(call("browse", body))
    }

    suspend fun fetchHomeMore(token: String): HomeFeed = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("continuation", token))
        val sec = v.optJSONObject("continuationContents")?.optJSONObject("sectionListContinuation")
        HomeFeed(
            chips = emptyList(),
            shelves = parseShelves(sec?.optJSONArray("contents")),
            continuation = parseContinuation(sec)
        )
    }

    private fun parseHome(v: JSONObject): HomeFeed {
        val currentSession = authStore?.currentSession
        if (currentSession?.isSignedIn == true && currentSession.accountAvatarUrl.isNullOrBlank()) {
            val topbarBtn = findJsonObject(v, "topbarMenuButtonRenderer")
            val topbarAvatar = bestThumbUrlFromList(parseThumbsObj(topbarBtn?.optJSONObject("avatar")))
            if (!topbarAvatar.isNullOrBlank()) {
                authStore?.saveSession(currentSession.copy(accountAvatarUrl = topbarAvatar))
            }
        }
        val sec = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")

        val chipArray = sec?.optJSONObject("header")
            ?.optJSONObject("chipCloudRenderer")
            ?.optJSONArray("chips")
        val chips = mutableListOf<MoodChip>()
        if (chipArray != null) {
            for (i in 0 until chipArray.length()) {
                val c = chipArray.optJSONObject(i)?.optJSONObject("chipCloudChipRenderer") ?: continue
                val title = readText(c.optJSONObject("text")) ?: continue
                val selected = c.optBoolean("isSelected", false)
                val nav = if (selected) c.optJSONObject("onDeselectedCommand") else c.optJSONObject("navigationEndpoint")
                val params = nav?.optJSONObject("browseEndpoint")?.optString("params")?.takeIf { it.isNotBlank() }
                if (title.equals("Podcasts", ignoreCase = true)) continue
                chips.add(MoodChip(title, params, selected))
            }
        }
        return HomeFeed(
            chips = chips,
            shelves = parseShelves(sec?.optJSONArray("contents")),
            continuation = parseContinuation(sec)
        )
    }

    // ------------------------------------------------------------------ Explore

    suspend fun fetchExplore(): ExploreData = coroutineScope {
        val newReleasesDef = async(Dispatchers.IO) { runCatching { fetchNewAlbums() }.getOrDefault(emptyList()) }
        val chartsDef = async(Dispatchers.IO) { runCatching { fetchCharts() }.getOrDefault(Pair(emptyList(), emptyList())) }
        val moodsDef = async(Dispatchers.IO) { runCatching { fetchMoods() }.getOrDefault(emptyList()) }
        val (topSongs, chartPlaylists) = chartsDef.await()
        ExploreData(
            newReleases = newReleasesDef.await(),
            topSongs = topSongs,
            charts = chartPlaylists,
            moodGroups = moodsDef.await()
        )
    }

    private suspend fun fetchNewAlbums(): List<MusicCard> {
        val v = call("browse", JSONObject().put("browseId", "FEmusic_new_releases_albums"))
        val sections = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
        return parseGridCards(sections)
    }

    private suspend fun fetchCharts(): Pair<List<Track>, List<MusicCard>> {
        val body = JSONObject().apply {
            put("browseId", "FEmusic_charts")
            put("params", "sgYPRkVtdXNpY19leHBsb3Jl")
            put("formData", JSONObject().put("selectedValues", JSONArray().put(countryCode)))
        }
        val v = call("browse", body)
        val sections = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return Pair(emptyList(), emptyList())

        val top = mutableListOf<Track>()
        val playlists = mutableListOf<MusicCard>()
        for (i in 0 until sections.length()) {
            val carousel = sections.optJSONObject(i)?.optJSONObject("musicCarouselShelfRenderer") ?: continue
            val items = carousel.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j) ?: continue
                if (isVideo(item)) continue
                val two = item.optJSONObject("musicTwoRowItemRenderer")
                if (two != null) {
                    val card = parseTwoRowCard(two)
                    if (card != null && card.target is BrowseTarget.Playlist) {
                        playlists.add(card)
                    }
                    continue
                }
                val row = item.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                if (parseListCard(row) == null && top.size < 40) {
                    parseListItem(row)?.let { top.add(it) }
                }
            }
        }
        return Pair(top, playlists)
    }

    private suspend fun fetchMoods(): List<MoodGroup> {
        val v = call("browse", JSONObject().put("browseId", "FEmusic_moods_and_genres"))
        val sections = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()

        val groups = mutableListOf<MoodGroup>()
        for (i in 0 until sections.length()) {
            val grid = sections.optJSONObject(i)?.optJSONObject("gridRenderer") ?: continue
            val title = readText(grid.optJSONObject("header")?.optJSONObject("gridHeaderRenderer")?.optJSONObject("title"))
                ?: continue
            val items = grid.optJSONArray("items") ?: continue
            val moods = mutableListOf<MoodItem>()
            for (j in 0 until items.length()) {
                val btn = items.optJSONObject(j)?.optJSONObject("musicNavigationButtonRenderer") ?: continue
                val mTitle = readText(btn.optJSONObject("buttonText")) ?: continue
                val params = btn.optJSONObject("clickCommand")?.optJSONObject("browseEndpoint")?.optString("params")
                    ?.takeIf { it.isNotBlank() } ?: continue
                val stripeColor = btn.optJSONObject("solid")?.optLong("leftStripeColor", 0xFFFF3048L) ?: 0xFFFF3048L
                moods.add(MoodItem(mTitle, params, stripeColor))
            }
            if (moods.isNotEmpty()) groups.add(MoodGroup(title, moods))
        }
        return groups
    }

    suspend fun fetchMoodPage(params: String): MoodPageData = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("browseId", "FEmusic_moods_and_genres_category")
            put("params", params)
        }
        val v = call("browse", body)
        val sec = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
        val title = readText(v.optJSONObject("header")?.optJSONObject("musicHeaderRenderer")?.optJSONObject("title"))
            .orEmpty()
        MoodPageData(params = params, title = title, shelves = parseShelves(sec?.optJSONArray("contents")))
    }

    // ------------------------------------------------------------------ Search

    suspend fun fetchSuggestions(input: String): Pair<List<SearchSuggestion>, List<MusicCard>> = withContext(Dispatchers.IO) {
        val v = call("music/get_search_suggestions", JSONObject().put("input", input))
        val contents = v.optJSONArray("contents") ?: return@withContext Pair(emptyList(), emptyList())

        val suggestions = mutableListOf<SearchSuggestion>()
        val s0 = contents.optJSONObject(0)
            ?.optJSONObject("searchSuggestionsSectionRenderer")
            ?.optJSONArray("contents")
        if (s0 != null) {
            for (i in 0 until s0.length()) {
                val item = s0.optJSONObject(i) ?: continue
                val r = item.optJSONObject("searchSuggestionRenderer") ?: item.optJSONObject("historySuggestionRenderer") ?: continue
                readText(r.optJSONObject("suggestion"))?.let { suggestions.add(SearchSuggestion(it)) }
            }
        }

        val hits = mutableListOf<MusicCard>()
        val s1 = contents.optJSONObject(1)
            ?.optJSONObject("searchSuggestionsSectionRenderer")
            ?.optJSONArray("contents")
        if (s1 != null) {
            for (i in 0 until s1.length()) {
                val r = s1.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val card = parseListCard(r) ?: parseListItem(r)?.let { track ->
                    MusicCard(
                        title = track.title,
                        subtitle = "Song • ${track.artistLine()}",
                        thumbs = track.thumbs,
                        target = BrowseTarget.Song(track),
                        isRound = false,
                        links = track.artists
                    )
                }
                if (card != null) hits.add(card)
            }
        }
        Pair(suggestions, hits)
    }

    private enum class SearchFilter(val params: String) {
        SONGS("EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
        ALBUMS("EgWKAQIYAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
        ARTISTS("EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
        PLAYLISTS("EgeKAQQoADgBahIQAxAEEAkQDhAKEAUQERAQEBU%3D"),
        COMMUNITY("EgeKAQQoAEABahIQAxAEEAkQDhAKEAUQERAQEBU%3D"),
        VIDEOS("EgWKAQIQAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D")
    }

    suspend fun searchAll(query: String): SearchResults = coroutineScope {
        val songsD = async(Dispatchers.IO) { runCatching { searchTracks(query, SearchFilter.SONGS) }.getOrDefault(emptyList()) }
        val videosD = async(Dispatchers.IO) { runCatching { searchTracks(query, SearchFilter.VIDEOS) }.getOrDefault(emptyList()) }
        val albumsD = async(Dispatchers.IO) { runCatching { searchCards(query, SearchFilter.ALBUMS) }.getOrDefault(emptyList()) }
        val artistsD = async(Dispatchers.IO) { runCatching { searchCards(query, SearchFilter.ARTISTS) }.getOrDefault(emptyList()) }
        val playlistsD = async(Dispatchers.IO) { runCatching { searchCards(query, SearchFilter.PLAYLISTS) }.getOrDefault(emptyList()) }
        val communityD = async(Dispatchers.IO) { runCatching { searchCards(query, SearchFilter.COMMUNITY) }.getOrDefault(emptyList()) }

        var res = SearchResults(
            query = query,
            songs = songsD.await(),
            videos = videosD.await(),
            albums = albumsD.await(),
            artists = artistsD.await(),
            playlists = playlistsD.await(),
            communityPlaylists = communityD.await()
        )
        if (res.isEmpty) {
            res = runCatching { searchUnfilteredFallback(query) }.getOrDefault(res)
        }
        res
    }

    private suspend fun searchUnfilteredFallback(query: String): SearchResults {
        val v = runCatching { call("search", JSONObject().put("query", query)) }.getOrDefault(JSONObject())

        val songs = mutableListOf<Track>()
        val videos = mutableListOf<Track>()
        val albums = mutableListOf<MusicCard>()
        val artists = mutableListOf<MusicCard>()
        val playlists = mutableListOf<MusicCard>()

        val rows = mutableListOf<JSONObject>()
        collectJsonObjects(v, "musicResponsiveListItemRenderer", rows)
        for (row in rows) {
            val card = parseListCard(row)
            if (card != null) {
                when (card.target) {
                    is BrowseTarget.Album -> albums.add(card)
                    is BrowseTarget.Artist -> artists.add(card)
                    is BrowseTarget.Playlist -> playlists.add(card)
                    is BrowseTarget.Song -> Unit
                }
            } else {
                val track = parseListItem(row) ?: continue
                if (track.isVideo && !track.isMusicVideo) videos.add(track) else songs.add(track)
            }
        }
        return SearchResults(
            query = query,
            songs = songs.distinctBy { it.id },
            videos = videos.distinctBy { it.id },
            albums = albums.distinctBy { it.target },
            artists = artists.distinctBy { it.target },
            playlists = playlists.distinctBy { it.target },
            communityPlaylists = emptyList(),
        )
    }

    private suspend fun searchTracks(query: String, filter: SearchFilter): List<Track> {
        val rows = searchRows(query, filter)
        return rows.mapNotNull { parseListItem(it.optJSONObject("musicResponsiveListItemRenderer") ?: return@mapNotNull null) }
    }

    private suspend fun searchCards(query: String, filter: SearchFilter): List<MusicCard> {
        val rows = searchRows(query, filter)
        return rows.mapNotNull { parseListCard(it.optJSONObject("musicResponsiveListItemRenderer") ?: return@mapNotNull null) }
    }

    private suspend fun searchRows(query: String, filter: SearchFilter): List<JSONObject> {
        val v = call("search", JSONObject().put("query", query).put("params", filter.params))
        val sections = v.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()
        val out = mutableListOf<JSONObject>()
        for (i in 0 until sections.length()) {
            val contents = sections.optJSONObject(i)?.optJSONObject("musicShelfRenderer")?.optJSONArray("contents") ?: continue
            for (j in 0 until contents.length()) {
                contents.optJSONObject(j)?.let { out.add(it) }
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Collections & Artists

    suspend fun fetchAlbum(id: String): CollectionPage = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("browseId", id))
        val two = v.optJSONObject("contents")?.optJSONObject("twoColumnBrowseResultsRenderer")
        val h = findCollectionHeader(two) ?: throw IllegalStateException("Empty album")
        val title = readText(h.optJSONObject("title")) ?: "Album"
        val words = readRuns(h.optJSONObject("subtitle")).mapNotNull { it.optString("text").takeIf { t -> t.isNotBlank() && t.trim() != "•" } }
        val kind = words.firstOrNull() ?: "Album"
        val year = words.lastOrNull { isYear(it) }
        val artists = parseHeaderLinks(h.optJSONObject("straplineTextOne"))
        val artistNames = artists.joinToString(", ") { it.name }
        val subtitle = listOfNotNull(kind, artistNames.takeIf { it.isNotBlank() }, year).joinToString(" • ")
        val thumbs = parseThumbs(h.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer"))
        val albumLink = ArtistLink(title, id)
        val shelfContents = two?.optJSONObject("secondaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
        val tracks = mutableListOf<Track>()
        if (shelfContents != null) {
            for (i in 0 until shelfContents.length()) {
                val items = shelfContents.optJSONObject(i)?.optJSONObject("musicShelfRenderer")?.optJSONArray("contents") ?: continue
                for (j in 0 until items.length()) {
                    val r = items.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    val t = parseListItem(r) ?: continue
                    tracks.add(
                        t.copy(
                            thumbs = t.thumbs.ifEmpty { thumbs },
                            artists = t.artists.ifEmpty { artists },
                            album = t.album ?: albumLink
                        )
                    )
                }
            }
        }
        val desc = readText(h.optJSONObject("description")?.optJSONObject("musicDescriptionShelfRenderer")?.optJSONObject("description"))
        CollectionPage(
            id = id,
            isAlbum = true,
            title = title,
            subtitle = subtitle,
            artists = artists,
            description = desc,
            thumbs = thumbs,
            tracks = tracks
        )
    }

    suspend fun fetchPlaylist(id: String): CollectionPage = withContext(Dispatchers.IO) {
        val browseId = if (id.startsWith("VL") || id.startsWith("MPSP")) id else "VL$id"
        val v = call("browse", JSONObject().put("browseId", browseId))
        val two = v.optJSONObject("contents")?.optJSONObject("twoColumnBrowseResultsRenderer")
        val h = findCollectionHeader(two) ?: throw IllegalStateException("Empty playlist")
        val title = readText(h.optJSONObject("title")) ?: "Playlist"
        val face = h.optJSONObject("facepile")?.optJSONObject("avatarStackViewModel")
        val faceOwner = face?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() }?.let { name ->
            val ownerId = face.optJSONObject("rendererContext")
                ?.optJSONObject("commandContext")
                ?.optJSONObject("onTap")
                ?.optJSONObject("innertubeCommand")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                ?.takeIf { it.isNotBlank() }
            ArtistLink(name, ownerId)
        }
        val owners = listOfNotNull(faceOwner) + parseHeaderLinks(h.optJSONObject("straplineTextOne"))
        val subtitle = owners.firstOrNull()?.name.orEmpty()
        val thumbObj = h.optJSONObject("thumbnail")
        val thumbRenderer = thumbObj?.optJSONObject("musicThumbnailRenderer")
            ?: thumbObj?.optJSONObject("croppedSquareThumbnailRenderer")
        val thumbs = parseThumbs(thumbRenderer)

        val secItem = two?.optJSONObject("secondaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")?.optJSONObject(0)
        val shelf = secItem?.optJSONObject("musicPlaylistShelfRenderer") ?: secItem?.optJSONObject("musicShelfRenderer")
        val items = shelf?.optJSONArray("contents")
        val tracks = mutableListOf<Track>()
        if (items != null) {
            for (i in 0 until items.length()) {
                val r = items.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                parseListItem(r)?.let { tracks.add(it) }
            }
        }
        val cont = parseItemToken(items) ?: parseContinuation(shelf)
        val desc = readText(h.optJSONObject("description")?.optJSONObject("musicDescriptionShelfRenderer")?.optJSONObject("description"))
        CollectionPage(
            id = id,
            isAlbum = false,
            title = title,
            subtitle = subtitle,
            artists = owners.filter { it.id != null },
            description = desc,
            thumbs = thumbs,
            tracks = tracks,
            continuation = cont
        )
    }

    suspend fun fetchPlaylistMore(token: String): Pair<List<Track>, String?> = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("continuation", token))
        val appended = v.optJSONArray("onResponseReceivedActions")
            ?.optJSONObject(0)
            ?.optJSONObject("appendContinuationItemsAction")
            ?.optJSONArray("continuationItems")
        if (appended != null) {
            val tracks = (0 until appended.length()).mapNotNull { i ->
                appended.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer")?.let { parseListItem(it) }
            }
            return@withContext Pair(tracks, parseItemToken(appended))
        }
        val cont = v.optJSONObject("continuationContents")
        val shelf = cont?.optJSONObject("musicPlaylistShelfContinuation") ?: cont?.optJSONObject("musicShelfContinuation")
        val items = shelf?.optJSONArray("contents")
        val tracks = mutableListOf<Track>()
        if (items != null) {
            for (i in 0 until items.length()) {
                items.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer")?.let { parseListItem(it) }?.let { tracks.add(it) }
            }
        }
        Pair(tracks, parseItemToken(items) ?: parseContinuation(shelf))
    }

    suspend fun fetchArtist(id: String): ArtistPage = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("browseId", id))
        val headerObj = v.optJSONObject("header")
        val h = headerObj?.optJSONObject("musicImmersiveHeaderRenderer")
            ?: headerObj?.optJSONObject("musicVisualHeaderRenderer")
            ?: throw IllegalStateException("Empty artist page")
        val name = readText(h.optJSONObject("title")) ?: "Artist"
        val subBtn = h.optJSONObject("subscriptionButton")?.optJSONObject("subscribeButtonRenderer")
        val subscribers = readText(subBtn?.optJSONObject("subscriberCountText"))
            ?: readText(subBtn?.optJSONObject("shortSubscriberCountText"))
        val banner = parseThumbs(h.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer"))
        var description = readText(h.optJSONObject("description"))

        val sections = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")

        val topSongs = mutableListOf<Track>()
        var topPlaylistId: String? = null
        val albums = mutableListOf<MusicCard>()
        val videos = mutableListOf<MusicCard>()
        val playlists = mutableListOf<MusicCard>()
        val similar = mutableListOf<MusicCard>()
        var albumsMoreTarget: ArtistMoreTarget? = null
        var videosMoreTarget: ArtistMoreTarget? = null
        var playlistsMoreTarget: ArtistMoreTarget? = null
        var similarMoreTarget: ArtistMoreTarget? = null
        val meLink = ArtistLink(name, id)

        fun parseMoreTarget(headerObj: JSONObject?): ArtistMoreTarget? {
            val be = headerObj?.optJSONObject("moreContentButton")
                ?.optJSONObject("buttonRenderer")
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?: headerObj?.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                ?: return null
            val bid = be.optString("browseId").takeIf { it.isNotBlank() } ?: return null
            val params = be.optString("params").takeIf { it.isNotBlank() }
            return ArtistMoreTarget(browseId = bid, params = params)
        }

        if (sections != null) {
            for (i in 0 until sections.length()) {
                val sec = sections.optJSONObject(i) ?: continue
                val shelf = sec.optJSONObject("musicShelfRenderer")
                if (shelf != null && topSongs.isEmpty()) {
                    val items = shelf.optJSONArray("contents")
                    if (items != null) {
                        for (j in 0 until items.length()) {
                            items.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer")?.let { parseListItem(it) }
                                ?.let { topSongs.add(it) }
                        }
                    }
                    val ep = shelf.optJSONObject("bottomEndpoint")
                        ?: shelf.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")
                    topPlaylistId = ep?.optJSONObject("browseEndpoint")?.optString("browseId")
                        ?.removePrefix("VL")?.takeIf { it.isNotBlank() }
                    continue
                }
                if (description == null) {
                    description = readText(sec.optJSONObject("musicDescriptionShelfRenderer")?.optJSONObject("description"))
                }
                val carousel = sec.optJSONObject("musicCarouselShelfRenderer") ?: continue
                val cHeader = carousel.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                val cTitle = readText(cHeader?.optJSONObject("title")).orEmpty()
                val moreTarget = parseMoreTarget(cHeader)
                val kindFallback = if (cTitle.startsWith("Single", ignoreCase = true)) "Single" else "Album"
                val items = carousel.optJSONArray("contents") ?: continue
                var addedAlbums = false
                var addedPlaylists = false
                var addedSimilar = false
                var addedVideos = false
                for (j in 0 until items.length()) {
                    val card = parseTwoRowCard(items.optJSONObject(j)?.optJSONObject("musicTwoRowItemRenderer") ?: continue) ?: continue
                    when (card.target) {
                        is BrowseTarget.Album -> {
                            val parts = card.subtitle.split(" • ", limit = 2)
                            val sub = if (parts.size == 2) "${parts[0]} • $name • ${parts[1]}" else "$kindFallback • $name • ${card.subtitle}"
                            albums.add(card.copy(subtitle = sub.trim(' ', '•'), links = card.links.ifEmpty { listOf(meLink) }))
                            addedAlbums = true
                        }
                        is BrowseTarget.Playlist -> {
                            playlists.add(card)
                            addedPlaylists = true
                        }
                        is BrowseTarget.Artist -> {
                            similar.add(card)
                            addedSimilar = true
                        }
                        is BrowseTarget.Song -> {
                            videos.add(card)
                            addedVideos = true
                        }
                    }
                }
                if (moreTarget != null) {
                    if (addedAlbums && albumsMoreTarget == null) albumsMoreTarget = moreTarget
                    if (addedVideos && videosMoreTarget == null) videosMoreTarget = moreTarget
                    if (addedPlaylists && playlistsMoreTarget == null) playlistsMoreTarget = moreTarget
                    if (addedSimilar && similarMoreTarget == null) similarMoreTarget = moreTarget
                }
            }
        }

        ArtistPage(
            id = id,
            name = name,
            banner = banner,
            subscribers = subscribers,
            description = description,
            topSongs = topSongs,
            topPlaylistId = topPlaylistId,
            albums = albums,
            videos = videos,
            playlists = playlists,
            similar = similar,
            albumsMoreTarget = albumsMoreTarget,
            videosMoreTarget = videosMoreTarget,
            playlistsMoreTarget = playlistsMoreTarget,
            similarMoreTarget = similarMoreTarget
        )
    }

    suspend fun fetchArtistSectionCards(
        target: ArtistMoreTarget,
        fallbackCards: List<MusicCard> = emptyList()
    ): List<MusicCard> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("browseId", target.browseId)
        target.params?.takeIf { it.isNotBlank() }?.let { body.put("params", it) }
        val v = call("browse", body)
        val parsed = parseLibraryCardsResponse(v)
        parsed.ifEmpty { fallbackCards }
    }

    data class SyncedAccountLibrary(
        val likedTracks: List<Track> = emptyList(),
        val playlists: List<MusicCard> = emptyList(),
        val albums: List<MusicCard> = emptyList(),
        val artists: List<MusicCard> = emptyList(),
        val history: List<Track> = emptyList(),
    )

    // ------------------------------------------------------------------ Account & Library

    suspend fun inspectSessionFromCookies(rawCookies: Map<String, String>): GoogleSession =
        withContext(Dispatchers.IO) {
            val cleaned = rawCookies.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
            val probeSession = GoogleSession(cookies = cleaned)
            require(probeSession.isSignedIn) { "Sign-in cookies incomplete (missing SAPISID)." }

            val req = Request.Builder()
                .url("$YT_WWW_ORIGIN/results?search_query=")
                .header("User-Agent", WEB_UA)
                .header("Cookie", "$CONSENT_COOKIE; ${probeSession.cookieHeader()}")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            var datasyncPageId: String? = null
            var sessionIndex = "0"
            var visitorData: String? = null

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiHttpException(resp.code, "Could not verify Google session")
                }
                val html = resp.body?.string().orEmpty()
                if (!html.contains("\"USER_SESSION_ID\":\"")) {
                    throw IllegalStateException("Google session not signed in yet.")
                }
                val datasyncId = extractBetween(html, "\"datasyncId\":\"", "\"")
                if (!datasyncId.isNullOrBlank()) {
                    val split = datasyncId.split("||", limit = 2)
                    datasyncPageId = split.firstOrNull()?.takeIf { it.isNotBlank() }
                }
                sessionIndex = extractBetween(html, "\"SESSION_INDEX\":\"", "\"")
                    ?.takeIf { it.isNotBlank() } ?: "0"
                visitorData = extractBetween(html, "\"VISITOR_DATA\":\"", "\"")
                    ?.takeIf { it.isNotBlank() }
            }

            val baseSession = probeSession.copy(
                sessionIndex = sessionIndex,
                pageId = datasyncPageId,
                visitorData = visitorData,
            )

            fetchAccountProfileAndChannels(baseSession)
        }

    suspend fun fetchAccountProfileAndChannels(session: GoogleSession): GoogleSession =
        withContext(Dispatchers.IO) {
            var updated = session

            val menuJson = runCatching {
                call(
                    endpoint = "account/account_menu",
                    body = JSONObject()
                        .put("deviceTheme", "DEVICE_THEME_SELECTED")
                        .put("userInterfaceTheme", "USER_INTERFACE_THEME_DARK"),
                    sessionOverride = updated,
                )
            }.getOrNull()

            if (menuJson != null) {
                if (isLoggedOutResponse(menuJson)) {
                    throw IllegalStateException("YouTube Music session logged out.")
                }
                val header = findJsonObject(menuJson, "activeAccountHeaderRenderer")
                    ?: findJsonObject(menuJson, "googleAccountHeaderRenderer")
                if (header != null) {
                    val name = readText(header.optJSONObject("accountName")).orEmpty()
                    val email = readText(header.optJSONObject("email")).orEmpty()
                    val handle = readText(header.optJSONObject("channelHandle")).orEmpty()
                    val avatars = parseThumbsObj(header.optJSONObject("accountPhoto"))
                    val bestAvatar = bestThumbUrlFromList(avatars)
                    updated = updated.copy(
                        accountName = name.ifBlank { updated.accountName },
                        accountEmail = email.ifBlank { updated.accountEmail },
                        accountHandle = handle.ifBlank { updated.accountHandle },
                        accountAvatarUrl = bestAvatar ?: updated.accountAvatarUrl,
                    )
                }
            }

            val channels = runCatching {
                val listJson = call(
                    endpoint = "account/accounts_list",
                    body = JSONObject(),
                    sessionOverride = updated,
                )
                parseAccountChannels(listJson)
            }.getOrDefault(emptyList())

            val selectedChannel = channels.firstOrNull { it.selected }
                ?: channels.firstOrNull { !it.avatarUrl.isNullOrBlank() }
            if (selectedChannel != null) {
                val chEmail = selectedChannel.handle.takeIf { it.contains("@") && it.contains(".") }.orEmpty()
                val chHandle = if (chEmail.isEmpty()) selectedChannel.handle else ""
                updated = updated.copy(
                    accountName = selectedChannel.name.ifBlank { updated.accountName },
                    accountEmail = updated.accountEmail.ifBlank { chEmail },
                    accountHandle = chHandle.ifBlank { updated.accountHandle },
                    accountAvatarUrl = selectedChannel.avatarUrl ?: updated.accountAvatarUrl,
                    pageId = selectedChannel.pageId.takeIf { it.isNotBlank() } ?: updated.pageId,
                    sessionIndex = selectedChannel.sessionIndex?.takeIf { it.isNotBlank() } ?: updated.sessionIndex,
                )
            }

            if (updated.accountAvatarUrl.isNullOrBlank() ||
                updated.accountName.isBlank() ||
                updated.accountEmail.isBlank()
            ) {
                runCatching { fetchWebAccountHeaderFallback(updated) }.getOrNull()?.let { fb ->
                    updated = updated.copy(
                        accountName = updated.accountName.ifBlank { fb.name },
                        accountEmail = updated.accountEmail.ifBlank { fb.email },
                        accountHandle = updated.accountHandle.ifBlank { fb.handle },
                        accountAvatarUrl = updated.accountAvatarUrl ?: fb.avatarUrl,
                    )
                }
            }

            val premium = runCatching { checkIsPremium(updated) }.getOrDefault(updated.isPremium)
            updated.copy(channels = channels, isPremium = premium)
        }

    private data class WebAccountHeader(
        val name: String,
        val email: String,
        val handle: String,
        val avatarUrl: String?,
    )

    private fun fetchWebAccountHeaderFallback(session: GoogleSession): WebAccountHeader? {
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260708.00.00")
                    put("hl", languageCode)
                    put("gl", countryCode)
                })
                put("user", JSONObject().put("lockedSafetyMode", false))
            })
        }
        val reqBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder()
            .url("$YT_WWW_ORIGIN/youtubei/v1/account/account_menu?prettyPrint=false")
            .header("User-Agent", WEB_UA)
            .header("Origin", YT_WWW_ORIGIN)
            .header("Referer", "$YT_WWW_ORIGIN/")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", "2.20260708.00.00")
            .header("Cookie", "$CONSENT_COOKIE; ${session.cookieHeader()}")
            .header("X-Goog-AuthUser", session.sessionIndex.ifBlank { "0" })
            .post(reqBody)
        session.sapisidAuthorization(YT_WWW_ORIGIN)?.let { builder.header("Authorization", it) }
        session.pageId?.takeIf { it.isNotBlank() }?.let { builder.header("X-Goog-PageId", it) }

        return httpClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            val header = findJsonObject(json, "activeAccountHeaderRenderer")
                ?: findJsonObject(json, "googleAccountHeaderRenderer")
                ?: return@use null
            val name = readText(header.optJSONObject("accountName")).orEmpty()
            val email = readText(header.optJSONObject("email")).orEmpty()
            val handle = readText(header.optJSONObject("channelHandle")).orEmpty()
            val avatar = bestThumbUrlFromList(parseThumbsObj(header.optJSONObject("accountPhoto")))
            WebAccountHeader(name = name, email = email, handle = handle, avatarUrl = avatar)
        }
    }

    private fun checkIsPremium(session: GoogleSession): Boolean {
        val payload = JSONObject().apply {
            put("browseId", "FEwhat_to_watch")
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260708.00.00")
                    put("hl", languageCode)
                    put("gl", countryCode)
                })
                put("user", JSONObject().put("lockedSafetyMode", false))
            })
        }
        val reqBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder()
            .url("$YT_WWW_ORIGIN/youtubei/v1/browse?prettyPrint=false")
            .header("User-Agent", WEB_UA)
            .header("Origin", YT_WWW_ORIGIN)
            .header("Referer", "$YT_WWW_ORIGIN/")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", "2.20260708.00.00")
            .header("Cookie", "$CONSENT_COOKIE; ${session.cookieHeader()}")
            .header("X-Goog-AuthUser", session.sessionIndex.ifBlank { "0" })
            .post(reqBody)
        session.sapisidAuthorization(YT_WWW_ORIGIN)?.let { builder.header("Authorization", it) }
        session.pageId?.takeIf { it.isNotBlank() }?.let { builder.header("X-Goog-PageId", it) }

        return httpClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use false
            val text = resp.body?.string().orEmpty()
            val topbarText = extractBetween(text, "\"desktopTopbarRenderer\"", "\"trackingParams\"") ?: text
            topbarText.contains("YOUTUBE_PREMIUM_LOGO") ||
                topbarText.contains("Premium", ignoreCase = false) && topbarText.contains("iconType\":\"YOUTUBE_PREMIUM")
        }
    }

    private fun parseAccountChannels(root: JSONObject): List<YtChannel> {
        val items = mutableListOf<JSONObject>()
        collectJsonObjects(root, "accountItemRenderer", items)
        collectJsonObjects(root, "accountItem", items)
        val out = mutableListOf<YtChannel>()
        val seen = HashSet<String>()
        for (item in items) {
            val name = readText(item.optJSONObject("accountName")) ?: continue
            val handle = readText(item.optJSONObject("channelHandle"))
                ?: readText(item.optJSONObject("accountByline"))
                ?: ""
            val avatar = bestThumbUrlFromList(parseThumbsObj(item.optJSONObject("accountPhoto")))
            val selected = item.optBoolean("isSelected", false)

            var pageId = ""
            var datasyncId = ""
            var sessionIdx: String? = null
            val tokens = item.optJSONObject("serviceEndpoint")
                ?.optJSONObject("selectActiveIdentityEndpoint")
                ?.optJSONArray("supportedTokens")
            if (tokens != null) {
                for (i in 0 until tokens.length()) {
                    val tok = tokens.optJSONObject(i) ?: continue
                    tok.optJSONObject("datasyncIdToken")?.optString("datasyncIdToken")
                        ?.takeIf { it.isNotBlank() }?.let { ds ->
                            datasyncId = ds
                            val p = ds.substringBefore("||").trim()
                            if (p.isNotBlank()) pageId = p
                        }
                    tok.optJSONObject("pageIdToken")?.optString("pageId")
                        ?.takeIf { it.isNotBlank() }?.let { pageId = it }
                    tok.optJSONObject("accountSigninToken")?.optString("signinUrl")
                        ?.let { url ->
                            Regex("authuser=(\\d+)").find(url)?.groupValues?.getOrNull(1)?.let { sessionIdx = it }
                        }
                }
            }
            val dedupKey = "$name|$pageId|$handle"
            if (seen.add(dedupKey)) {
                out.add(
                    YtChannel(
                        name = name,
                        handle = handle,
                        avatarUrl = avatar,
                        pageId = pageId,
                        datasyncId = datasyncId,
                        sessionIndex = sessionIdx,
                        selected = selected,
                    ),
                )
            }
        }
        return out
    }

    suspend fun fetchLibraryLikedSongs(): List<Track> = withContext(Dispatchers.IO) {
        val fromPlaylist = runCatching { fetchPlaylist("VLLM").tracks }.getOrDefault(emptyList())
        if (fromPlaylist.isNotEmpty()) return@withContext fromPlaylist
        val v = call("browse", JSONObject().put("browseId", "FEmusic_liked_videos"))
        parseLibraryTracksResponse(v)
    }

    suspend fun fetchLibraryPlaylists(): List<MusicCard> = withContext(Dispatchers.IO) {
        val contToken = "4qmFsgIrEhdGRW11c2ljX2xpa2VkX3BsYXlsaXN0cxoQZ2dNR0tnUUlBQkFCb0FZQg=="
        val v = runCatching {
            call("browse", JSONObject().put("continuation", contToken))
        }.getOrElse {
            call("browse", JSONObject().put("browseId", "FEmusic_liked_playlists"))
        }
        parseLibraryCardsResponse(v).filter { card ->
            val pid = (card.target as? BrowseTarget.Playlist)?.id
            pid != "LM" && pid != "VLLM"
        }
    }

    suspend fun fetchLibraryAlbums(): List<MusicCard> = withContext(Dispatchers.IO) {
        val contToken = "4qmFsgIoEhRGRW11c2ljX2xpa2VkX2FsYnVtcxoQZ2dNR0tnUUlBQkFCb0FZQg=="
        val v = runCatching {
            call("browse", JSONObject().put("continuation", contToken))
        }.getOrElse {
            call("browse", JSONObject().put("browseId", "FEmusic_liked_albums"))
        }
        parseLibraryCardsResponse(v)
    }

    suspend fun fetchLibraryArtists(): List<MusicCard> = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("browseId", "FEmusic_library_corpus_artists"))
        parseLibraryCardsResponse(v)
    }

    suspend fun fetchLibraryHistory(): List<Track> = withContext(Dispatchers.IO) {
        val v = call("browse", JSONObject().put("browseId", "FEmusic_history"))
        parseLibraryTracksResponse(v)
    }

    suspend fun fetchSyncedAccountLibrary(): SyncedAccountLibrary = coroutineScope {
        val likedDef = async { runCatching { fetchLibraryLikedSongs() }.getOrDefault(emptyList()) }
        val playlistsDef = async { runCatching { fetchLibraryPlaylists() }.getOrDefault(emptyList()) }
        val albumsDef = async { runCatching { fetchLibraryAlbums() }.getOrDefault(emptyList()) }
        val artistsDef = async { runCatching { fetchLibraryArtists() }.getOrDefault(emptyList()) }
        val historyDef = async { runCatching { fetchLibraryHistory() }.getOrDefault(emptyList()) }
        SyncedAccountLibrary(
            likedTracks = likedDef.await(),
            playlists = playlistsDef.await(),
            albums = albumsDef.await(),
            artists = artistsDef.await(),
            history = historyDef.await(),
        )
    }

    suspend fun setLikeRemote(videoId: String, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (authStore?.currentSession?.isSignedIn != true) return@withContext false
        runCatching {
            val endpoint = if (like) "like/like" else "like/removelike"
            call(endpoint, JSONObject().put("target", JSONObject().put("videoId", videoId)))
            true
        }.getOrDefault(false)
    }

    suspend fun savePlaylistRemote(playlistId: String, save: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (authStore?.currentSession?.isSignedIn != true) return@withContext false
        runCatching {
            val endpoint = if (save) "like/like" else "like/removelike"
            val cleanId = playlistId.removePrefix("VL")
            call(endpoint, JSONObject().put("target", JSONObject().put("playlistId", cleanId)))
            true
        }.getOrDefault(false)
    }

    suspend fun subscribeArtistRemote(channelId: String, subscribe: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (authStore?.currentSession?.isSignedIn != true) return@withContext false
        runCatching {
            val endpoint = if (subscribe) "subscription/subscribe" else "subscription/unsubscribe"
            call(endpoint, JSONObject().put("channelIds", JSONArray().put(channelId)))
            true
        }.getOrDefault(false)
    }

    private fun parseLibraryTracksResponse(v: JSONObject): List<Track> {
        val out = mutableListOf<Track>()
        val seen = HashSet<String>()
        val rows = mutableListOf<JSONObject>()
        collectJsonObjects(v, "musicResponsiveListItemRenderer", rows)
        for (row in rows) {
            val track = parseListItem(row) ?: continue
            if (seen.add(track.id)) out.add(track)
        }
        return out
    }

    private fun parseLibraryCardsResponse(v: JSONObject): List<MusicCard> {
        val out = mutableListOf<MusicCard>()
        val seen = HashSet<String>()
        val twoRows = mutableListOf<JSONObject>()
        collectJsonObjects(v, "musicTwoRowItemRenderer", twoRows)
        for (item in twoRows) {
            val card = parseTwoRowCard(item) ?: continue
            val key = "${card.title}|${card.target}"
            if (seen.add(key)) out.add(card)
        }
        val listRows = mutableListOf<JSONObject>()
        collectJsonObjects(v, "musicResponsiveListItemRenderer", listRows)
        for (row in listRows) {
            val card = parseListCard(row) ?: continue
            val key = "${card.title}|${card.target}"
            if (seen.add(key)) out.add(card)
        }
        return out
    }

    private fun isLoggedOutResponse(v: JSONObject): Boolean {
        val services = v.optJSONObject("responseContext")?.optJSONArray("serviceTrackingParams") ?: return false
        for (i in 0 until services.length()) {
            val params = services.optJSONObject(i)?.optJSONArray("params") ?: continue
            for (j in 0 until params.length()) {
                val p = params.optJSONObject(j) ?: continue
                if (p.optString("key") == "logged_in" && p.optString("value") == "0") return true
            }
        }
        return false
    }

    private fun findJsonObject(root: Any?, key: String): JSONObject? {
        when (root) {
            is JSONObject -> {
                root.optJSONObject(key)?.let { return it }
                val keys = root.keys()
                while (keys.hasNext()) {
                    findJsonObject(root.opt(keys.next()), key)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until root.length()) {
                    findJsonObject(root.opt(i), key)?.let { return it }
                }
            }
        }
        return null
    }

    private fun collectJsonObjects(root: Any?, key: String, out: MutableList<JSONObject>) {
        when (root) {
            is JSONObject -> {
                root.optJSONObject(key)?.let { out.add(it) }
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != key) collectJsonObjects(root.opt(k), key, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until root.length()) {
                    collectJsonObjects(root.opt(i), key, out)
                }
            }
        }
    }

    private fun normalizeThumbUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private fun bestThumbUrlFromList(list: List<Thumb>): String? {
        if (list.isEmpty()) return null
        val maxSized = list.maxByOrNull { it.width * it.height }
        return if (maxSized != null && maxSized.width * maxSized.height > 0) {
            maxSized.url
        } else {
            list.last().url
        }
    }

    private fun parseThumbsObj(thumbContainer: JSONObject?): List<Thumb> {
        val arr = thumbContainer?.optJSONArray("thumbnails") ?: return emptyList()
        val out = mutableListOf<Thumb>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val url = t.optString("url").takeIf { it.isNotBlank() }?.let(::normalizeThumbUrl) ?: continue
            out.add(Thumb(url, t.optInt("width", 0), t.optInt("height", 0)))
        }
        return out
    }

    // ------------------------------------------------------------------ Radio & Lyrics

    suspend fun fetchRadio(videoId: String, limit: Int = 25): List<Track> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("playlistId", "RDAMVM$videoId")
            put("params", "wAEB8gECeAE%3D")
            put("enablePersistentPlaylistPanel", true)
            put("isAudioOnly", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val v = call("next", body)
        val panel = v.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicQueueRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("playlistPanelRenderer")
        val items = mutableListOf<Pair<Track, Boolean>>()
        val arr = panel?.optJSONArray("contents")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val wrapped = entry.optJSONObject("playlistPanelVideoWrapperRenderer")
                    ?.optJSONObject("primaryRenderer")
                    ?.optJSONObject("playlistPanelVideoRenderer")
                val r = wrapped ?: entry.optJSONObject("playlistPanelVideoRenderer") ?: continue
                val t = parsePanelItem(r) ?: continue
                items.add(t to t.isVideo)
            }
        }
        val hasSongs = items.any { !it.second }
        val filtered = items.filter { !hasSongs || !it.second }.map { it.first }
        filtered.take(limit)
    }

    suspend fun fetchYoutubePlainLyrics(videoId: String): String? = withContext(Dispatchers.IO) {
        val watch = call("next", JSONObject().put("videoId", videoId))
        val tabs = watch.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs") ?: return@withContext null
        var browseId: String? = null
        for (i in 0 until tabs.length()) {
            val id = tabs.optJSONObject(i)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("endpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
            if (id != null && id.startsWith("MPLY")) {
                browseId = id
                break
            }
        }
        if (browseId == null) return@withContext null
        val page = call("browse", JSONObject().put("browseId", browseId))
        val contents = page.optJSONObject("contents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return@withContext null
        val sb = StringBuilder()
        for (i in 0 until contents.length()) {
            val runs = contents.optJSONObject(i)
                ?.optJSONObject("musicDescriptionShelfRenderer")
                ?.optJSONObject("description")
                ?.optJSONArray("runs") ?: continue
            for (j in 0 until runs.length()) {
                sb.append(runs.optJSONObject(j)?.optString("text").orEmpty())
            }
        }
        sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    // ------------------------------------------------------------------ Parsers

    private fun parseContinuation(obj: JSONObject?): String? {
        return obj?.optJSONArray("continuations")
            ?.optJSONObject(0)
            ?.optJSONObject("nextContinuationData")
            ?.optString("continuation")
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseItemToken(items: JSONArray?): String? {
        if (items == null) return null
        for (i in 0 until items.length()) {
            val token = items.optJSONObject(i)
                ?.optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token")
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun parseShelves(contents: JSONArray?): List<Shelf> {
        if (contents == null) return emptyList()
        val out = mutableListOf<Shelf>()
        for (i in 0 until contents.length()) {
            val s = contents.optJSONObject(i) ?: continue
            parseShelf(s)?.let { out.add(it) }
        }
        return out
    }

    private fun parseShelf(s: JSONObject): Shelf? {
        val r = s.optJSONObject("musicCarouselShelfRenderer") ?: return null
        val h = r.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer") ?: return null
        val title = readText(h.optJSONObject("title")) ?: return null
        val strapline = readText(h.optJSONObject("strapline"))
        val strapThumb = parseThumbs(h.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")).firstOrNull()?.url
        val arr = r.optJSONArray("contents") ?: return null
        val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { !isVideo(it) }

        val hasListItems = items.any { it.has("musicResponsiveListItemRenderer") }
        val content: ShelfContent = if (hasListItems) {
            val tracks = items.mapNotNull { it.optJSONObject("musicResponsiveListItemRenderer")?.let { rItem -> parseListItem(rItem) } }
            if (tracks.isEmpty()) return null
            val rows = r.optString("numItemsPerColumn", "4").toIntOrNull() ?: 4
            ShelfContent.Songs(tracks, rows.coerceIn(1, 5))
        } else {
            val cards = items.mapNotNull { it.optJSONObject("musicTwoRowItemRenderer")?.let { two -> parseTwoRowCard(two) } }
            if (cards.isEmpty()) return null
            ShelfContent.Cards(cards)
        }
        return Shelf(title, strapline, strapThumb, content)
    }

    private fun parseGridCards(sections: JSONArray?): List<MusicCard> {
        if (sections == null) return emptyList()
        val out = mutableListOf<MusicCard>()
        for (i in 0 until sections.length()) {
            val items = sections.optJSONObject(i)?.optJSONObject("gridRenderer")?.optJSONArray("items") ?: continue
            for (j in 0 until items.length()) {
                items.optJSONObject(j)?.optJSONObject("musicTwoRowItemRenderer")?.let { parseTwoRowCard(it) }?.let { out.add(it) }
            }
        }
        return out
    }

    private fun parseTwoRowCard(r: JSONObject): MusicCard? {
        val title = readText(r.optJSONObject("title")) ?: return null
        val subtitle = readText(r.optJSONObject("subtitle")).orEmpty()
        val thumbs = parseThumbs(r.optJSONObject("thumbnailRenderer")?.optJSONObject("musicThumbnailRenderer"))
        val nav = r.optJSONObject("navigationEndpoint") ?: return null
        val links = parseArtistLinks(r.optJSONObject("subtitle"))

        val videoId = nav.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
        val target = when {
            videoId != null -> BrowseTarget.Song(
                Track(
                    id = videoId,
                    title = title,
                    artists = links,
                    thumbs = thumbs,
                    isMusicVideo = isMusicVideo(nav),
                    isVideo = hasVideoType(nav),
                    explicit = isExplicit(r.optJSONArray("subtitleBadges"))
                )
            )
            nav.optJSONObject("watchPlaylistEndpoint")?.optString("playlistId")?.isNotBlank() == true ->
                BrowseTarget.Playlist(nav.getJSONObject("watchPlaylistEndpoint").getString("playlistId"))
            else -> parseBrowseTarget(nav) ?: return null
        }

        return MusicCard(
            title = title,
            subtitle = subtitle,
            thumbs = thumbs,
            target = target,
            isRound = target is BrowseTarget.Artist,
            links = links
        )
    }

    private fun parseBrowseTarget(nav: JSONObject?): BrowseTarget? {
        val be = nav?.optJSONObject("browseEndpoint") ?: return null
        val id = be.optString("browseId").takeIf { it.isNotBlank() } ?: return null
        val pageType = be.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType") ?: return null
        return when (pageType) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> BrowseTarget.Album(id)
            "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> BrowseTarget.Artist(id)
            "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" -> BrowseTarget.Artist(id.removePrefix("MPLA"))
            "MUSIC_PAGE_TYPE_PLAYLIST" -> BrowseTarget.Playlist(id.removePrefix("VL"))
            else -> null
        }
    }

    private fun parseListCard(r: JSONObject): MusicCard? {
        val target = parseBrowseTarget(r.optJSONObject("navigationEndpoint")) ?: return null
        val cols = r.optJSONArray("flexColumns") ?: return null
        fun colText(idx: Int) = cols.optJSONObject(idx)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val title = readText(colText(0)) ?: return null
        val detail = colText(1)
        val line = readRuns(detail).joinToString("") { it.optString("text") }
        val parts = line.split(" • ").filter { it.isNotBlank() }.toMutableList()
        val firstRunUnlinked = readRuns(detail).firstOrNull()?.optJSONObject("navigationEndpoint") == null
        if (target is BrowseTarget.Artist && parts.size >= 2 && firstRunUnlinked) {
            parts.removeAt(0)
        }
        val subtitle = when (target) {
            is BrowseTarget.Playlist -> (listOf("Playlist") + parts.filter { it != "Playlist" }).joinToString(" • ")
            is BrowseTarget.Artist -> if (parts.isEmpty()) "Artist" else parts.joinToString(" • ")
            else -> parts.joinToString(" • ")
        }
        return MusicCard(
            title = title,
            subtitle = subtitle,
            thumbs = parseThumbs(r.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")),
            target = target,
            isRound = target is BrowseTarget.Artist,
            links = parseArtistLinks(detail)
        )
    }

    private fun parseListItem(r: JSONObject): Track? {
        val cols = r.optJSONArray("flexColumns") ?: return null
        fun colText(idx: Int) = cols.optJSONObject(idx)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val title = readText(colText(0)) ?: return null
        val videoId = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: readRuns(colText(0)).firstNotNullOfOrNull {
                it.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { v -> v.isNotBlank() }
            }
            ?: r.optJSONObject("overlay")
                ?.optJSONObject("musicItemRenderer")
                ?.optJSONObject("button")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null

        val artists = mutableListOf<ArtistLink>()
        var album: ArtistLink? = null
        var durationSec: Int? = null
        var plays: String? = null
        var inArtists = true

        val overlayNav = r.optJSONObject("overlay")
        val col0Obj = cols.optJSONObject(0)
        val isMv = isMusicVideo(overlayNav) || isMusicVideo(col0Obj)
        val isVid = hasVideoType(overlayNav) || hasVideoType(col0Obj)

        for (c in 1 until cols.length()) {
            val runs = readRuns(colText(c))
            for ((i, run) in runs.withIndex()) {
                val text = run.optString("text")
                val pt = runPageType(run)
                val bid = runBrowseId(run)
                if (c == 1 && inArtists) {
                    val trimmed = text.trim()
                    when {
                        trimmed == "•" -> {
                            inArtists = false
                        }
                        joinsNames(runs, i) -> Unit
                        i == 0 && (trimmed == "Song" || trimmed == "Video" || trimmed == "Episode") -> Unit
                        (pt == null || pt == "MUSIC_PAGE_TYPE_ARTIST" || pt == "MUSIC_PAGE_TYPE_USER_CHANNEL") &&
                            !looksLikeDuration(text) && !text.endsWith(" plays") -> {
                            if (trimmed.isNotEmpty()) artists.add(ArtistLink(text, bid))
                        }
                    }
                    if (inArtists) continue
                }
                when {
                    (pt == "MUSIC_PAGE_TYPE_ARTIST" || pt == "MUSIC_PAGE_TYPE_USER_CHANNEL") && artists.none { it.name == text } ->
                        artists.add(ArtistLink(text, bid))
                    pt == "MUSIC_PAGE_TYPE_ALBUM" ->
                        album = ArtistLink(text, bid)
                    durationSec == null && looksLikeDuration(text) ->
                        durationSec = parseDuration(text)
                    text.endsWith(" plays") ->
                        plays = text.removeSuffix(" plays").trim()
                }
            }
            inArtists = false
        }

        val fixedDur = r.optJSONArray("fixedColumns")
            ?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
            ?.optJSONObject(0)
            ?.optString("text")
            ?.let(::parseDuration)
        if (fixedDur != null) durationSec = fixedDur

        val trackNr = readText(r.optJSONObject("index"))?.toIntOrNull()
        return Track(
            id = videoId,
            title = title,
            artists = artists,
            album = album,
            durationSec = durationSec,
            thumbs = parseThumbs(r.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")),
            trackNr = trackNr,
            plays = plays,
            isMusicVideo = isMv,
            isVideo = isVid,
            explicit = isExplicit(r.optJSONArray("badges"))
        )
    }

    private fun parsePanelItem(r: JSONObject): Track? {
        val id = r.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(r.optJSONObject("title")) ?: return null
        val byline = r.optJSONObject("longBylineText")
        val artists = parseArtistLinks(byline).toMutableList()
        if (artists.isEmpty()) {
            readRuns(byline).firstOrNull()?.optString("text")?.takeIf { it.isNotBlank() }?.let {
                artists.add(ArtistLink(it, null))
            }
        }
        val albumRun = readRuns(byline).firstOrNull { runPageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }
        val album = albumRun?.let { ArtistLink(it.optString("text"), runBrowseId(it)) }
        val nav = r.optJSONObject("navigationEndpoint")
        return Track(
            id = id,
            title = title,
            artists = artists,
            album = album,
            durationSec = readText(r.optJSONObject("lengthText"))?.let(::parseDuration),
            thumbs = parseThumbs(r),
            isMusicVideo = isMusicVideo(nav),
            isVideo = hasVideoType(nav),
            explicit = isExplicit(r.optJSONArray("badges"))
        )
    }

    // ------------------------------------------------------------------ JSON Helpers

    private fun findCollectionHeader(two: JSONObject?): JSONObject? {
        val c = two?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")?.optJSONObject(0) ?: return null
        return c.optJSONObject("musicResponsiveHeaderRenderer")
            ?: c.optJSONObject("musicEditablePlaylistDetailHeaderRenderer")
                ?.optJSONObject("header")
                ?.optJSONObject("musicResponsiveHeaderRenderer")
    }

    private fun parseHeaderLinks(v: JSONObject?): List<ArtistLink> {
        val runs = readRuns(v)
        return runs.mapIndexedNotNull { idx, run ->
            if (joinsNames(runs, idx)) return@mapIndexedNotNull null
            val name = run.optString("text").trim().takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            ArtistLink(name, runBrowseId(run))
        }
    }

    private fun parseArtistLinks(v: JSONObject?): List<ArtistLink> {
        return readRuns(v).filter {
            val pt = runPageType(it)
            pt == "MUSIC_PAGE_TYPE_ARTIST" || pt == "MUSIC_PAGE_TYPE_USER_CHANNEL"
        }.map { ArtistLink(it.optString("text"), runBrowseId(it)) }
    }

    private fun joinsNames(runs: List<JSONObject>, i: Int): Boolean {
        fun linked(j: Int) = j in runs.indices && runs[j].optJSONObject("navigationEndpoint") != null
        val text = runs[i].optString("text")
        if (linked(i)) return false
        return text.none { it.isLetterOrDigit() } || (i > 0 && linked(i - 1) && linked(i + 1))
    }

    private fun runBrowseId(run: JSONObject): String? {
        return run.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.isNotBlank() }
    }

    private fun runPageType(run: JSONObject): String? {
        return run.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType")
            ?.takeIf { it.isNotBlank() }
    }

    private fun readRuns(v: JSONObject?): List<JSONObject> {
        val arr = v?.optJSONArray("runs") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun readText(v: JSONObject?): String? {
        val runs = readRuns(v)
        if (runs.isNotEmpty()) {
            val s = runs.joinToString("") { it.optString("text") }
            return s.takeIf { it.isNotEmpty() }
        }
        return v?.optString("simpleText")?.takeIf { it.isNotEmpty() }
    }

    private fun parseThumbs(renderer: JSONObject?): List<Thumb> {
        val arr = renderer?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return emptyList()
        val out = mutableListOf<Thumb>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val url = t.optString("url").takeIf { it.isNotBlank() }?.let(::normalizeThumbUrl) ?: continue
            out.add(Thumb(url, t.optInt("width", 0), t.optInt("height", 0)))
        }
        return out
    }

    private fun isExplicit(badges: JSONArray?): Boolean {
        if (badges == null) return false
        for (i in 0 until badges.length()) {
            val iconType = badges.optJSONObject(i)
                ?.optJSONObject("musicInlineBadgeRenderer")
                ?.optJSONObject("icon")
                ?.optString("iconType")
            if (iconType == "MUSIC_EXPLICIT_BADGE") return true
        }
        return false
    }

    private fun isVideo(item: JSONObject): Boolean {
        val two = item.optJSONObject("musicTwoRowItemRenderer")
        val row = item.optJSONObject("musicResponsiveListItemRenderer")
        return hasVideoType(two?.optJSONObject("navigationEndpoint")) ||
            hasVideoType(row?.optJSONObject("overlay")) ||
            hasVideoType(row?.optJSONArray("flexColumns")?.optJSONObject(0)) ||
            hasVideoType(item.optJSONObject("navigationEndpoint"))
    }

    private fun hasVideoType(obj: JSONObject?): Boolean {
        val vt = findVideoType(obj) ?: return false
        return vt == "MUSIC_VIDEO_TYPE_OMV" || vt == "MUSIC_VIDEO_TYPE_UGC" || vt == "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC"
    }

    private fun isMusicVideo(obj: JSONObject?): Boolean = findVideoType(obj) == "MUSIC_VIDEO_TYPE_OMV"

    private fun findVideoType(obj: JSONObject?): String? {
        if (obj == null) return null
        if (obj.has("musicVideoType")) return obj.optString("musicVideoType")
        val keys = obj.keys()
        while (keys.hasNext()) {
            val child = obj.opt(keys.next())
            when (child) {
                is JSONObject -> findVideoType(child)?.let { return it }
                is JSONArray -> {
                    for (i in 0 until child.length()) {
                        child.optJSONObject(i)?.let { findVideoType(it)?.let { res -> return res } }
                    }
                }
            }
        }
        return null
    }

    private fun looksLikeDuration(s: String): Boolean {
        return s.contains(':') && s.split(':').all { part -> part.isNotEmpty() && part.all { it.isDigit() } }
    }

    private fun parseDuration(s: String): Int? {
        var acc = 0
        val parts = s.split(':')
        if (parts.size < 2) return null
        for (p in parts) {
            val n = p.trim().toIntOrNull() ?: return null
            acc = acc * 60 + n
        }
        return acc
    }

    private fun isYear(s: String): Boolean {
        return s.length == 4 && s.all { it.isDigit() }
    }
}
