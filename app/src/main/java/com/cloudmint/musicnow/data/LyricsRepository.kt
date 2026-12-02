package com.cloudmint.musicnow.data

import android.util.Xml
import com.cloudmint.musicnow.model.LyricLine
import com.cloudmint.musicnow.model.LyricPart
import com.cloudmint.musicnow.model.LyricProvider
import com.cloudmint.musicnow.model.LyricSyncType
import com.cloudmint.musicnow.model.LyricsData
import com.cloudmint.musicnow.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Multi-source lyrics engine ported from ytm-rs (`lyrics.rs`):
 * - Unison (`unison.betterlyrics.org`): TTML syllable/word-synced, rich LRC, synced, plain
 * - LRCLib (`lrclib.net`): synced LRC & plain
 * - YouTube Music (`MPLY...` Lyrics tab): plain fallback
 */
object LyricsRepository {

    private const val UNISON_API = "https://unison.betterlyrics.org/lyrics"
    private const val LRCLIB_SEARCH = "https://lrclib.net/api/search"
    private const val INSTRUMENTAL_GAP_MS = 5000

    private val cache = ConcurrentHashMap<String, List<LyricsData>>()

    suspend fun fetchAll(track: Track): List<LyricsData> = withContext(Dispatchers.IO) {
        cache[track.id]?.let { return@withContext it }

        val (bareTitle, mainArtist) = cleanNamesForLookup(track)
        val durationSec = track.durationSec ?: 0

        val results = coroutineScope {
            val unisonD = async { runCatching { fetchUnison(track, bareTitle, mainArtist, durationSec) }.getOrDefault(emptyList()) }
            val lrcLibD = async { runCatching { fetchLrcLib(bareTitle, mainArtist, durationSec) }.getOrDefault(emptyList()) }
            val ytD = async { runCatching { fetchYoutubeLyrics(track.id) }.getOrNull() }
            val list = mutableListOf<LyricsData>()
            list.addAll(unisonD.await())
            list.addAll(lrcLibD.await())
            ytD.await()?.let { list.add(it) }
            list
        }

        val sorted = results.sortedBy { it.provider.ordinal }
        if (sorted.isNotEmpty()) {
            cache[track.id] = sorted
        }
        sorted
    }

    private fun fetchUnison(
        track: Track,
        bareTitle: String,
        mainArtist: String,
        durationSec: Int
    ): List<LyricsData> {
        val urlBuilder = UNISON_API.toHttpUrl().newBuilder()
            .addQueryParameter("v", track.id)
            .addQueryParameter("song", bareTitle.ifBlank { track.title })
            .addQueryParameter("artist", mainArtist.ifBlank { track.artistLine() })
            .addQueryParameter("duration", durationSec.toString())
        track.album?.name?.takeIf { it.isNotBlank() }?.let {
            urlBuilder.addQueryParameter("album", it)
        }
        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "MusicNow/1.0 (ytm-rs Android)")
            .build()

        YtmApi.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body.ifBlank { "{}" })
            val data = json.optJSONObject("data") ?: return emptyList()
            val format = data.optString("format")
            val text = data.optString("lyrics").takeIf { it.isNotBlank() } ?: return emptyList()
            val durMs = durationSec * 1000
            val submitter = data.optJSONObject("submitter")?.optString("displayName")?.takeIf { it.isNotBlank() }
            val credit = if (submitter != null) "Unison • $submitter" else "Unison"

            return when (format) {
                "ttml" -> {
                    val (lines, hasWord) = parseTtml(text, durMs)
                    if (lines.isEmpty()) emptyList() else listOf(
                        LyricsData(
                            lines = lines,
                            sync = if (hasWord) LyricSyncType.WORD else LyricSyncType.LINE,
                            provider = if (hasWord) LyricProvider.UNISON_RICH else LyricProvider.UNISON_SYNCED,
                            creditName = credit
                        )
                    )
                }
                "lrc" -> {
                    val isRich = data.optString("syncType") == "richsync"
                    val lines = parseLrc(text, durMs)
                    if (lines.isEmpty()) emptyList() else listOf(
                        LyricsData(
                            lines = lines,
                            sync = if (lines.any { it.parts.any { p -> p.durationMs > 0 } }) LyricSyncType.WORD else LyricSyncType.LINE,
                            provider = if (isRich) LyricProvider.UNISON_WORD else LyricProvider.UNISON_SYNCED,
                            creditName = credit
                        )
                    )
                }
                "plain" -> {
                    val lines = parsePlain(text)
                    if (lines.isEmpty()) emptyList() else listOf(
                        LyricsData(lines = lines, sync = LyricSyncType.NONE, provider = LyricProvider.UNISON_PLAIN, creditName = credit)
                    )
                }
                else -> emptyList()
            }
        }
    }

    private fun fetchLrcLib(bareTitle: String, mainArtist: String, durationSec: Int): List<LyricsData> {
        if (bareTitle.isBlank() || mainArtist.isBlank()) return emptyList()
        val url = LRCLIB_SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("track_name", bareTitle)
            .addQueryParameter("artist_name", mainArtist)
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "MusicNow/1.0 (https://github.com/grapedjuice/ytm-rs)")
            .build()

        YtmApi.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val arr = JSONArray(resp.body?.string().orEmpty().ifBlank { "[]" })
            val durMs = durationSec * 1000
            var best: JSONObject? = null
            var bestScore = Int.MAX_VALUE
            for (i in 0 until arr.length()) {
                val hit = arr.optJSONObject(i) ?: continue
                if (hit.optBoolean("instrumental", false)) continue
                val hitDurMs = (hit.optDouble("duration", 0.0) * 1000).toInt()
                val diff = if (durMs > 0 && hitDurMs > 0) abs(hitDurMs - durMs) else 0
                if (durMs > 0 && hitDurMs > 0 && diff > 5000) continue
                val hasSynced = hit.optString("syncedLyrics").isNotBlank()
                val score = (if (hasSynced) 0 else 10_000) + diff
                if (score < bestScore) {
                    bestScore = score
                    best = hit
                }
            }
            if (best == null) return emptyList()
            val out = mutableListOf<LyricsData>()
            best.optString("syncedLyrics").takeIf { it.isNotBlank() }?.let { synced ->
                val lines = parseLrc(synced, durMs)
                if (lines.isNotEmpty()) {
                    val hasWord = lines.any { l -> l.parts.any { it.durationMs > 0 } }
                    out.add(
                        LyricsData(
                            lines = lines,
                            sync = if (hasWord) LyricSyncType.WORD else LyricSyncType.LINE,
                            provider = LyricProvider.LRCLIB_SYNCED,
                            creditName = "LRCLib"
                        )
                    )
                }
            }
            if (out.isEmpty()) {
                best.optString("plainLyrics").takeIf { it.isNotBlank() }?.let { plain ->
                    val lines = parsePlain(plain)
                    if (lines.isNotEmpty()) {
                        out.add(LyricsData(lines = lines, sync = LyricSyncType.NONE, provider = LyricProvider.LRCLIB_PLAIN, creditName = "LRCLib"))
                    }
                }
            }
            return out
        }
    }

    private suspend fun fetchYoutubeLyrics(videoId: String): LyricsData? {
        val plain = YtmApi.fetchYoutubePlainLyrics(videoId) ?: return null
        val lines = parsePlain(plain)
        return if (lines.isEmpty()) null else LyricsData(
            lines = lines,
            sync = LyricSyncType.NONE,
            provider = LyricProvider.YOUTUBE_PLAIN,
            creditName = "YouTube Music"
        )
    }

    // ------------------------------------------------------------------ Parsers

    private fun parsePlain(text: String): List<LyricLine> {
        return text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(startMs = 0, durationMs = 0, text = it) }
    }

    private val lineStampRegex = Regex("""^((?:\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\]\s*)+)(.*)$""")
    private val singleStampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val wordTagRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>([^<]*)""")

    private fun parseTimeMs(min: String, sec: String, frac: String?): Int {
        val m = min.toIntOrNull() ?: 0
        val s = sec.toIntOrNull() ?: 0
        val ms = when {
            frac.isNullOrEmpty() -> 0
            frac.length == 1 -> frac.toInt() * 100
            frac.length == 2 -> frac.toInt() * 10
            else -> frac.take(3).toInt()
        }
        return (m * 60 + s) * 1000 + ms
    }

    fun parseLrc(lrcText: String, totalDurationMs: Int): List<LyricLine> {
        data class RawEntry(val startMs: Int, val text: String, val parts: List<LyricPart>)
        val entries = mutableListOf<RawEntry>()
        for (line in lrcText.lines()) {
            val m = lineStampRegex.find(line.trim()) ?: continue
            val stampsBlock = m.groupValues[1]
            val body = m.groupValues[2].trim()
            val timestamps = singleStampRegex.findAll(stampsBlock).map {
                parseTimeMs(it.groupValues[1], it.groupValues[2], it.groupValues[3])
            }.toList()

            val parts = mutableListOf<LyricPart>()
            val wordMatches = wordTagRegex.findAll(body).toList()
            val cleanText = if (wordMatches.isNotEmpty()) {
                val sb = StringBuilder()
                val firstStart = wordMatches.first().range.first
                if (firstStart > 0) {
                    val prefix = body.substring(0, firstStart)
                    val prefixTime = timestamps.firstOrNull() ?: 0
                    val firstWordTime = parseTimeMs(
                        wordMatches.first().groupValues[1],
                        wordMatches.first().groupValues[2],
                        wordMatches.first().groupValues[3]
                    )
                    parts.add(LyricPart(startMs = prefixTime, durationMs = (firstWordTime - prefixTime).coerceAtLeast(80), text = prefix))
                    sb.append(prefix)
                }
                for (i in wordMatches.indices) {
                    val wm = wordMatches[i]
                    val start = parseTimeMs(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3])
                    val txt = wm.groupValues[4]
                    val nextStart = wordMatches.getOrNull(i + 1)?.let {
                        parseTimeMs(it.groupValues[1], it.groupValues[2], it.groupValues[3])
                    } ?: (start + 400)
                    if (txt.isNotEmpty()) {
                        parts.add(LyricPart(startMs = start, durationMs = (nextStart - start).coerceAtLeast(80), text = txt))
                        sb.append(txt)
                    }
                }
                sb.toString().trim()
            } else {
                body
            }

            for (ts in timestamps) {
                entries.add(RawEntry(ts, cleanText, parts))
            }
        }
        entries.sortBy { it.startMs }
        val raw = mutableListOf<LyricLine>()
        for (i in entries.indices) {
            val cur = entries[i]
            if (cur.text.isEmpty()) continue
            val next = entries.getOrNull(i + 1)
            val dur = if (next != null && next.text.isEmpty()) {
                (next.startMs - cur.startMs).coerceAtLeast(500)
            } else {
                -1
            }
            raw.add(LyricLine(startMs = cur.startMs, durationMs = dur, text = cur.text, parts = cur.parts))
        }
        return insertInstrumentals(raw, totalDurationMs)
    }

    fun parseTtml(ttml: String, totalDurationMs: Int): Pair<List<LyricLine>, Boolean> {
        val raw = mutableListOf<LyricLine>()
        var hasWordTiming = false
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(ttml))

            var inP = false
            var pStart = 0
            var pEnd = 0
            var pAgent: String? = null
            val lineText = StringBuilder()
            val parts = mutableListOf<LyricPart>()

            var spanDepth = 0
            var spanStart = 0
            var spanEnd = 0
            var spanIsBg = false
            val spanText = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name?.substringAfter(':')
                        when (name) {
                            "p" -> {
                                inP = true
                                pStart = parseTtmlTime(parser.getAttributeValue(null, "begin")) ?: 0
                                pEnd = parseTtmlTime(parser.getAttributeValue(null, "end")) ?: -1
                                pAgent = parser.getAttributeValue(null, "ttm:agent")
                                    ?: parser.getAttributeValue(null, "agent")
                                lineText.clear()
                                parts.clear()
                            }
                            "span" -> if (inP) {
                                spanDepth++
                                if (spanDepth == 1) {
                                    spanStart = parseTtmlTime(parser.getAttributeValue(null, "begin")) ?: pStart
                                    spanEnd = parseTtmlTime(parser.getAttributeValue(null, "end")) ?: spanStart
                                    val role = parser.getAttributeValue(null, "ttm:role") ?: parser.getAttributeValue(null, "role")
                                    spanIsBg = role == "x-bg"
                                    spanText.clear()
                                }
                            }
                            "br" -> if (inP) {
                                lineText.append(' ')
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val txt = parser.text.orEmpty()
                        if (inP && txt.isNotEmpty()) {
                            if (spanDepth > 0) {
                                spanText.append(txt)
                            } else {
                                lineText.append(txt)
                                // Preserve spaces or punctuation sitting between <span> tags inside word parts
                                val lastIdx = parts.lastIndex
                                if (lastIdx >= 0) {
                                    val prev = parts[lastIdx]
                                    parts[lastIdx] = prev.copy(text = prev.text + txt)
                                } else if (txt.isNotBlank()) {
                                    parts.add(LyricPart(pStart, 0, txt))
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name?.substringAfter(':')
                        when (name) {
                            "span" -> if (inP && spanDepth > 0) {
                                if (spanDepth == 1) {
                                    val txt = spanText.toString()
                                    if (txt.isNotEmpty()) {
                                        val dur = (spanEnd - spanStart).coerceAtLeast(0)
                                        if (dur > 0) hasWordTiming = true
                                        parts.add(LyricPart(spanStart, dur, txt, spanIsBg))
                                        lineText.append(txt)
                                    }
                                }
                                spanDepth--
                            }
                            "p" -> if (inP) {
                                val full = lineText.toString().replace(Regex("\\s+"), " ").trim()
                                if (full.isNotEmpty()) {
                                    val dur = if (pEnd > pStart) pEnd - pStart else -1
                                    raw.add(
                                        LyricLine(
                                            startMs = pStart,
                                            durationMs = dur,
                                            text = full,
                                            parts = parts.toList(),
                                            agent = pAgent
                                        )
                                    )
                                }
                                inP = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            return Pair(emptyList(), false)
        }
        raw.sortBy { it.startMs }
        return Pair(insertInstrumentals(raw, totalDurationMs), hasWordTiming)
    }

    private fun parseTtmlTime(raw: String?): Int? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (s.endsWith("s")) {
            val sec = s.removeSuffix("s").toDoubleOrNull() ?: return null
            return (sec * 1000.0).toInt()
        }
        val parts = s.split(':')
        return when (parts.size) {
            3 -> {
                val h = parts[0].toDoubleOrNull() ?: 0.0
                val m = parts[1].toDoubleOrNull() ?: 0.0
                val sec = parts[2].toDoubleOrNull() ?: 0.0
                ((h * 3600 + m * 60 + sec) * 1000).toInt()
            }
            2 -> {
                val m = parts[0].toDoubleOrNull() ?: 0.0
                val sec = parts[1].toDoubleOrNull() ?: 0.0
                ((m * 60 + sec) * 1000).toInt()
            }
            1 -> parts[0].toDoubleOrNull()?.times(1000)?.toInt()
            else -> null
        }
    }

    private fun insertInstrumentals(lines: List<LyricLine>, totalDurationMs: Int): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val songMs = maxOf(totalDurationMs, lines.maxOf { it.startMs + it.durationMs.coerceAtLeast(3000) })
        val normalized = lines.mapIndexed { idx, line ->
            if (line.durationMs < 0) {
                val nextStart = lines.getOrNull(idx + 1)?.startMs ?: songMs
                line.copy(durationMs = (nextStart - line.startMs).coerceAtLeast(1000))
            } else line
        }
        val out = mutableListOf<LyricLine>()
        if (normalized.first().startMs > INSTRUMENTAL_GAP_MS) {
            out.add(LyricLine(startMs = 0, durationMs = normalized.first().startMs, text = "", isInstrumental = true))
        }
        for (i in normalized.indices) {
            val cur = normalized[i]
            out.add(cur)
            val next = normalized.getOrNull(i + 1)
            if (next != null) {
                val gap = next.startMs - cur.endMs
                if (gap > INSTRUMENTAL_GAP_MS) {
                    out.add(LyricLine(startMs = cur.endMs, durationMs = gap, text = "", isInstrumental = true))
                }
            }
        }
        return out
    }

    private fun cleanNamesForLookup(track: Track): Pair<String, String> {
        var title = track.title
            .replace(Regex("""\s*\((?:official|lyric|lyrics|audio|video|visualizer|hd|4k)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:official|lyric|lyrics|audio|video|visualizer|hd|4k)[^\]]*\]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\((?:feat\.|ft\.|featuring)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .trim()
        val artist = track.artists.firstOrNull()?.name.orEmpty()
        if (artist.isNotEmpty() && title.startsWith("$artist - ", ignoreCase = true)) {
            title = title.substring(artist.length + 3).trim()
        }
        return Pair(title.ifBlank { track.title }, artist)
    }
}
