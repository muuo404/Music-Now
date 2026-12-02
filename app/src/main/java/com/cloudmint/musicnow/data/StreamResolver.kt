package com.cloudmint.musicnow.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.cloudmint.musicnow.model.AudioQualityPref
import com.cloudmint.musicnow.model.VideoQualityPref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

internal enum class NetworkTier {
    FAST_UNMETERED,
    MODERATE_METERED,
    CONSTRAINED
}

data class ResolvedStream(
    val videoId: String,
    val url: String,
    val fallbackHlsUrl: String? = null,
    val videoUrl: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val userAgent: String,
    val isHls: Boolean,
    val durationMs: Long,
    val loudnessDb: Float?,
    val codecLabel: String,
    val bitrateKbps: Int,
    val isAutoQuality: Boolean = false,
    val resolvedAtMs: Long = System.currentTimeMillis()
)

/**
 * Resolves playable audio streams using ytm-rs InnerTube client strategies:
 * 1. VISIONOS (plain adaptiveFormats Opus 251 / AAC 140 + HLS 234 manifest)
 * 2. ANDROID_VR (reliable Android fallback without PO token)
 * 3. IOS (AAC + HLS fallback)
 */
object StreamResolver {

    const val VISIONOS_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private const val ANDROID_VR_VERSION = "1.73.21"
    private const val ANDROID_VR_UA =
        "com.google.android.apps.youtube.vr.pico/$ANDROID_VR_VERSION (Linux; U; Android 10; A8110 Build/QKQ1) gzip"
    private const val IOS_VERSION = "20.10.4"
    private const val IOS_UA =
        "com.google.ios.youtube/$IOS_VERSION (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    private const val CACHE_TTL_MS = 3L * 3600_000L // YouTube stream URLs expire ~6h
    private val cache = ConcurrentHashMap<String, ResolvedStream>()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    internal fun classifyNetworkTier(isUnmetered: Boolean, downstreamKbps: Int): NetworkTier = when {
        downstreamKbps in 1..699 -> NetworkTier.CONSTRAINED
        isUnmetered -> NetworkTier.FAST_UNMETERED
        else -> NetworkTier.MODERATE_METERED
    }

    internal fun preferredItagsFor(audioPref: AudioQualityPref, tier: NetworkTier): List<Int> = when (audioPref) {
        AudioQualityPref.AUTO -> when (tier) {
            NetworkTier.FAST_UNMETERED -> listOf(251, 774, 141, 140, 250, 249, 139)
            NetworkTier.MODERATE_METERED -> listOf(250, 140, 251, 249, 139)
            NetworkTier.CONSTRAINED -> listOf(249, 139, 250, 140)
        }
        AudioQualityPref.BEST_OPUS -> listOf(251, 774, 141, 140, 250, 249, 139)
        AudioQualityPref.AAC_HIGH -> listOf(141, 140, 251, 139)
        AudioQualityPref.DATA_SAVER -> listOf(249, 139, 250, 140)
    }

    internal fun maxVideoHeightFor(videoPref: VideoQualityPref, tier: NetworkTier): Int = when (videoPref) {
        VideoQualityPref.AUTO -> when (tier) {
            NetworkTier.FAST_UNMETERED -> 720
            NetworkTier.MODERATE_METERED -> 480
            NetworkTier.CONSTRAINED -> 360
        }
        else -> videoPref.maxHeight
    }

    private fun detectNetworkTier(): NetworkTier {
        val ctx = appContext ?: return NetworkTier.FAST_UNMETERED
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkTier.FAST_UNMETERED
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetworkTier.FAST_UNMETERED
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val downstreamKbps = caps.linkDownstreamBandwidthKbps
        return classifyNetworkTier(unmetered, downstreamKbps)
    }

    fun invalidate(videoId: String) {
        cache.keys.filter { it.startsWith("$videoId:") || it == videoId }.forEach { cache.remove(it) }
    }

    fun clearCache() {
        cache.clear()
    }

    suspend fun resolve(
        videoId: String,
        qualityPref: AudioQualityPref = AudioQualityPref.AUTO,
        forceRefresh: Boolean = false,
        videoQualityPref: VideoQualityPref = LocalStore.appPrefs.value.videoQuality
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val tier = detectNetworkTier()
        val cacheKey = "$videoId:${tier.name}:${qualityPref.name}:${videoQualityPref.name}"
        if (!forceRefresh) {
            cache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.resolvedAtMs < CACHE_TTL_MS) {
                    return@withContext cached
                }
            }
        }

        val visitor = YtmApi.ensureVisitorData()

        // 1. Try VISIONOS (ytm-rs primary)
        val visionRes = runCatching { resolveVisionOs(videoId, visitor, qualityPref, videoQualityPref, tier) }.getOrNull()
        if (visionRes != null) {
            cache[cacheKey] = visionRes
            return@withContext visionRes
        }

        // 2. Try ANDROID_VR (no PO token required)
        val vrRes = runCatching { resolveAndroidVr(videoId, visitor, qualityPref, videoQualityPref, tier) }.getOrNull()
        if (vrRes != null) {
            cache[cacheKey] = vrRes
            return@withContext vrRes
        }

        // 3. Try IOS
        val iosRes = runCatching { resolveIos(videoId, visitor, qualityPref, videoQualityPref, tier) }.getOrNull()
        if (iosRes != null) {
            cache[cacheKey] = iosRes
            return@withContext iosRes
        }

        null
    }

    /**
     * Resolves a direct progressive audio stream (non-HLS) suitable for downloading to disk.
     */
    suspend fun resolveForDownload(
        videoId: String,
        qualityPref: AudioQualityPref = AudioQualityPref.AUTO
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val tier = detectNetworkTier()
        val videoPref = LocalStore.appPrefs.value.videoQuality
        val primary = resolve(videoId, qualityPref, forceRefresh = false, videoQualityPref = videoPref)
        if (primary != null && !primary.isHls) return@withContext primary

        val visitor = YtmApi.ensureVisitorData()
        val candidates = listOf(
            runCatching { resolveVisionOs(videoId, visitor, qualityPref, videoPref, tier) }.getOrNull(),
            runCatching { resolveAndroidVr(videoId, visitor, qualityPref, videoPref, tier) }.getOrNull(),
            runCatching { resolveIos(videoId, visitor, qualityPref, videoPref, tier) }.getOrNull(),
        )
        candidates.firstOrNull { it != null && !it.isHls }
    }

    private fun resolveVisionOs(
        videoId: String,
        visitorData: String,
        qualityPref: AudioQualityPref,
        videoPref: VideoQualityPref,
        tier: NetworkTier
    ): ResolvedStream? {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "VISIONOS")
                    put("clientVersion", "1.02")
                    put("deviceMake", "Apple")
                    put("deviceModel", "RealityDevice17,1")
                    put("userAgent", VISIONOS_UA)
                    put("osName", "visionOS")
                    put("osVersion", "26.5.23O471")
                    put("hl", "en")
                    put("gl", YtmApi.countryCode)
                    put("visitorData", visitorData)
                })
            })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", VISIONOS_UA)
            .header("X-YouTube-Client-Name", "101")
            .header("X-YouTube-Client-Version", "1.02")
            .header("X-Goog-Visitor-Id", visitorData)
            .header("Origin", "https://www.youtube.com")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return executePlayerRequest(req, videoId, VISIONOS_UA, qualityPref, videoPref, tier)
    }

    private fun resolveAndroidVr(
        videoId: String,
        visitorData: String,
        qualityPref: AudioQualityPref,
        videoPref: VideoQualityPref,
        tier: NetworkTier
    ): ResolvedStream? {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "ANDROID_VR")
                    put("clientVersion", ANDROID_VR_VERSION)
                    put("deviceMake", "Pico")
                    put("deviceModel", "A8110")
                    put("osName", "Android")
                    put("osVersion", "10")
                    put("androidSdkVersion", 29)
                    put("hl", "en")
                    put("gl", YtmApi.countryCode)
                    put("visitorData", visitorData)
                })
            })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val req = Request.Builder()
            .url("https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", ANDROID_VR_UA)
            .header("X-YouTube-Client-Name", "28")
            .header("X-YouTube-Client-Version", ANDROID_VR_VERSION)
            .header("X-Goog-Visitor-Id", visitorData)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return executePlayerRequest(req, videoId, ANDROID_VR_UA, qualityPref, videoPref, tier)
    }

    private fun resolveIos(
        videoId: String,
        visitorData: String,
        qualityPref: AudioQualityPref,
        videoPref: VideoQualityPref,
        tier: NetworkTier
    ): ResolvedStream? {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "IOS")
                    put("clientVersion", IOS_VERSION)
                    put("deviceMake", "Apple")
                    put("deviceModel", "iPhone16,2")
                    put("userAgent", IOS_UA)
                    put("osName", "iOS")
                    put("osVersion", "18.3.2.22D82")
                    put("hl", "en")
                    put("gl", YtmApi.countryCode)
                    put("visitorData", visitorData)
                })
            })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val req = Request.Builder()
            .url("https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", IOS_UA)
            .header("X-YouTube-Client-Name", "5")
            .header("X-YouTube-Client-Version", IOS_VERSION)
            .header("X-Goog-Visitor-Id", visitorData)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return executePlayerRequest(req, videoId, IOS_UA, qualityPref, videoPref, tier)
    }

    private fun executePlayerRequest(
        req: Request,
        videoId: String,
        ua: String,
        qualityPref: AudioQualityPref,
        videoPref: VideoQualityPref,
        tier: NetworkTier
    ): ResolvedStream? {
        YtmApi.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val text = resp.body?.string().orEmpty()
            val json = JSONObject(text.ifBlank { "{}" })
            val playability = json.optJSONObject("playabilityStatus")
            if (playability?.optString("status") != "OK") return null

            val streamingData = json.optJSONObject("streamingData") ?: return null
            val hlsManifest = streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() }
            val adaptiveFormats = streamingData.optJSONArray("adaptiveFormats")

            // Pick best adaptive H.264 MP4 video stream up to configured cap (preferring 30fps like ytm-rs)
            val maxVideoH = maxVideoHeightFor(videoPref, tier)
            var pickedVideoUrl: String? = null
            var pickedVideoW = 0
            var pickedVideoH = 0
            var pickedVideoScore = -1L
            if (adaptiveFormats != null) {
                for (i in 0 until adaptiveFormats.length()) {
                    val fmt = adaptiveFormats.optJSONObject(i) ?: continue
                    val vUrl = fmt.optString("url")
                    val mime = fmt.optString("mimeType")
                    val height = fmt.optInt("height", 0)
                    val width = fmt.optInt("width", 0)
                    val fps = fmt.optInt("fps", 30)
                    if (vUrl.isNotBlank() && mime.startsWith("video/mp4") && mime.contains("avc1") && height in 240..maxVideoH) {
                        val score = height * 100L - fps.toLong()
                        if (score > pickedVideoScore) {
                            pickedVideoScore = score
                            pickedVideoUrl = vUrl
                            pickedVideoW = width
                            pickedVideoH = height
                        }
                    }
                }
            }

            val preferredItags = preferredItagsFor(qualityPref, tier)

            if (adaptiveFormats != null) {
                val formatMap = HashMap<Int, JSONObject>()
                val audioCandidates = mutableListOf<JSONObject>()
                for (i in 0 until adaptiveFormats.length()) {
                    val fmt = adaptiveFormats.optJSONObject(i) ?: continue
                    val url = fmt.optString("url")
                    val mime = fmt.optString("mimeType")
                    if (url.isNotBlank() && mime.startsWith("audio/")) {
                        formatMap[fmt.optInt("itag", 0)] = fmt
                        audioCandidates.add(fmt)
                    }
                }
                val chosen = preferredItags.firstNotNullOfOrNull { formatMap[it] }
                    ?: if (qualityPref == AudioQualityPref.DATA_SAVER || (qualityPref == AudioQualityPref.AUTO && tier == NetworkTier.CONSTRAINED)) {
                        audioCandidates.minByOrNull { it.optInt("averageBitrate", it.optInt("bitrate", Int.MAX_VALUE)) }
                    } else {
                        audioCandidates.maxByOrNull { it.optInt("averageBitrate", it.optInt("bitrate", 0)) }
                    }
                if (chosen != null) {
                    val itag = chosen.optInt("itag", 0)
                    val bitrateKbps = (chosen.optInt("averageBitrate", chosen.optInt("bitrate", 128000))) / 1000
                    val durationMs = chosen.optString("approxDurationMs").toLongOrNull()
                        ?: (json.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull()?.times(1000L) ?: 0L)
                    val loudness = extractLoudnessDb(json, chosen)
                    val codec = if (chosen.optString("mimeType").contains("opus") || itag in listOf(249, 250, 251, 774)) {
                        "Opus"
                    } else {
                        "AAC"
                    }
                    return ResolvedStream(
                        videoId = videoId,
                        url = chosen.getString("url"),
                        fallbackHlsUrl = hlsManifest,
                        videoUrl = pickedVideoUrl ?: hlsManifest,
                        videoWidth = pickedVideoW,
                        videoHeight = pickedVideoH,
                        userAgent = ua,
                        isHls = false,
                        durationMs = durationMs,
                        loudnessDb = loudness,
                        codecLabel = codec,
                        bitrateKbps = bitrateKbps,
                        isAutoQuality = qualityPref == AudioQualityPref.AUTO
                    )
                }
            }

            if (hlsManifest != null) {
                val durationMs = json.optJSONObject("videoDetails")
                    ?.optString("lengthSeconds")
                    ?.toLongOrNull()
                    ?.times(1000L) ?: 0L
                return ResolvedStream(
                    videoId = videoId,
                    url = hlsManifest,
                    fallbackHlsUrl = null,
                    videoUrl = pickedVideoUrl ?: hlsManifest,
                    videoWidth = pickedVideoW,
                    videoHeight = pickedVideoH,
                    userAgent = ua,
                    isHls = true,
                    durationMs = durationMs,
                    loudnessDb = extractLoudnessDb(json, null),
                    codecLabel = "HLS AAC",
                    bitrateKbps = 128,
                    isAutoQuality = qualityPref == AudioQualityPref.AUTO
                )
            }
            return null
        }
    }

    private fun extractLoudnessDb(resp: JSONObject, format: JSONObject?): Float? {
        if (format != null && format.has("loudnessDb")) {
            return format.optDouble("loudnessDb").toFloat()
        }
        val audioCfg = resp.optJSONObject("playerConfig")?.optJSONObject("audioConfig") ?: return null
        val track = if (audioCfg.has("trackAbsoluteLoudnessLkfs")) {
            audioCfg.optDouble("trackAbsoluteLoudnessLkfs")
        } else if (audioCfg.has("perceptualLoudnessDb")) {
            audioCfg.optDouble("perceptualLoudnessDb")
        } else return null
        val target = audioCfg.optDouble("loudnessTargetLkfs", -14.0)
        return (track - target).toFloat()
    }
}
