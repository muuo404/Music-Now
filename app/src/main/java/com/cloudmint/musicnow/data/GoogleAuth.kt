package com.cloudmint.musicnow.data

import android.content.Context
import android.webkit.CookieManager
import androidx.compose.runtime.Immutable
import java.security.MessageDigest
import java.util.LinkedHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class YtChannel(
    val name: String,
    val handle: String = "",
    val avatarUrl: String? = null,
    val pageId: String = "",
    val datasyncId: String = "",
    val sessionIndex: String? = null,
    val selected: Boolean = false,
)

@Immutable
data class GoogleSession(
    val cookies: Map<String, String>,
    val sessionIndex: String = "0",
    val pageId: String? = null,
    val visitorData: String? = null,
    val accountName: String = "",
    val accountEmail: String = "",
    val accountHandle: String = "",
    val accountAvatarUrl: String? = null,
    val isPremium: Boolean = false,
    val channels: List<YtChannel> = emptyList(),
) {
    val isSignedIn: Boolean
        get() = !sapisidToken(cookies).isNullOrBlank()

    fun cookieHeader(): String = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    fun sapisidAuthorization(
        origin: String = YTM_ORIGIN,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
    ): String? = computeSapisidHashHeader(cookies = cookies, origin = origin, timestampSec = timestampSec)
}

const val YTM_ORIGIN = "https://music.youtube.com"
const val YT_WWW_ORIGIN = "https://www.youtube.com"
const val YTM_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F"

internal fun sapisidToken(cookies: Map<String, String>): String? =
    cookies["SAPISID"]?.takeIf { it.isNotBlank() }
        ?: cookies["__Secure-3PAPISID"]?.takeIf { it.isNotBlank() }
        ?: cookies["__Secure-1PAPISID"]?.takeIf { it.isNotBlank() }

fun parseCookieHeader(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    val map = LinkedHashMap<String, String>()
    raw.split(';').forEach { part ->
        val idx = part.indexOf('=')
        if (idx > 0) {
            val key = part.substring(0, idx).trim()
            val value = part.substring(idx + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                map[key] = value
            }
        }
    }
    return map
}

fun mergeCookieMaps(base: Map<String, String>, incoming: Map<String, String>): Map<String, String> {
    val out = LinkedHashMap(base)
    incoming.forEach { (k, v) ->
        if (k.isNotBlank() && v.isNotBlank()) out[k] = v
    }
    return out
}

/**
 * Updates a cookie map from HTTP `Set-Cookie` headers matching `youtube.com` cookies
 * (mirroring `ytm-rs`'s `Session::updated`). Returns the updated map and whether any cookie changed.
 */
fun applySetCookieHeaders(
    cookies: Map<String, String>,
    setCookieHeaders: List<String>,
): Pair<Map<String, String>, Boolean> {
    if (setCookieHeaders.isEmpty()) return cookies to false
    val out = LinkedHashMap(cookies)
    var changed = false

    for (header in setCookieHeaders) {
        val parts = header.split(';')
        val first = parts.firstOrNull()?.trim().orEmpty()
        val eqIdx = first.indexOf('=')
        if (eqIdx <= 0) continue

        val name = first.substring(0, eqIdx).trim()
        val value = first.substring(eqIdx + 1).trim()
        if (name.isEmpty()) continue

        var domainOk = true
        var deleted = value.isEmpty() || value.equals("deleted", ignoreCase = true)

        for (i in 1 until parts.size) {
            val attr = parts[i].trim()
            val aEq = attr.indexOf('=')
            val attrKey = if (aEq > 0) attr.substring(0, aEq).trim() else attr
            val attrVal = if (aEq > 0) attr.substring(aEq + 1).trim() else ""
            if (attrKey.equals("Domain", ignoreCase = true)) {
                val normalized = attrVal.lowercase().trimStart('.')
                domainOk = normalized.isEmpty() || normalized.endsWith("youtube.com")
            } else if (attrKey.equals("Max-Age", ignoreCase = true) && attrVal == "0") {
                deleted = true
            }
        }
        if (!domainOk) continue

        if (deleted) {
            if (out.remove(name) != null) changed = true
        } else if (out[name] != value) {
            out[name] = value
            changed = true
        }
    }
    return out to changed
}

/**
 * Generates Google's `SAPISIDHASH` / `SAPISID1PHASH` / `SAPISID3PHASH` Authorization header
 * matching `ytm-rs/src/webmusic.rs`.
 */
fun computeSapisidHashHeader(
    cookies: Map<String, String>,
    origin: String = YTM_ORIGIN,
    timestampSec: Long = System.currentTimeMillis() / 1000L,
): String? {
    val sapisid = sapisidToken(cookies)
    val parts = mutableListOf<String>()

    fun appendScheme(scheme: String, cookieVal: String?) {
        if (!cookieVal.isNullOrBlank()) {
            val digest = sha1Hex("$timestampSec $cookieVal $origin")
            parts.add("$scheme ${timestampSec}_$digest")
        }
    }

    appendScheme("SAPISIDHASH", cookies["SAPISID"] ?: sapisid)
    appendScheme("SAPISID1PHASH", cookies["__Secure-1PAPISID"] ?: cookies["SAPISID"])
    appendScheme("SAPISID3PHASH", cookies["__Secure-3PAPISID"] ?: cookies["SAPISID"])

    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
}

internal fun sha1Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}

class GoogleAuthStore(context: Context) {
    private val prefs = context.getSharedPreferences("musicnow_auth", Context.MODE_PRIVATE)
    private val _sessionFlow = MutableStateFlow(loadPersistedSession())
    val sessionFlow: StateFlow<GoogleSession?> = _sessionFlow.asStateFlow()

    val currentSession: GoogleSession?
        get() = _sessionFlow.value

    fun saveSession(session: GoogleSession?) {
        _sessionFlow.value = session
        if (session == null || !session.isSignedIn) {
            prefs.edit().remove(KEY_SESSION_JSON).apply()
            return
        }
        val obj = JSONObject().apply {
            val cObj = JSONObject()
            session.cookies.forEach { (k, v) -> cObj.put(k, v) }
            put("cookies", cObj)
            put("sessionIndex", session.sessionIndex)
            put("pageId", session.pageId ?: "")
            put("visitorData", session.visitorData ?: "")
            put("accountName", session.accountName)
            put("accountEmail", session.accountEmail)
            put("accountHandle", session.accountHandle)
            put("accountAvatarUrl", session.accountAvatarUrl ?: "")
            put("isPremium", session.isPremium)
            val chArr = JSONArray()
            session.channels.forEach { ch ->
                chArr.put(
                    JSONObject().apply {
                        put("name", ch.name)
                        put("handle", ch.handle)
                        put("avatarUrl", ch.avatarUrl ?: "")
                        put("pageId", ch.pageId)
                        put("datasyncId", ch.datasyncId)
                        put("sessionIndex", ch.sessionIndex ?: "")
                        put("selected", ch.selected)
                    },
                )
            }
            put("channels", chArr)
        }
        prefs.edit().putString(KEY_SESSION_JSON, obj.toString()).apply()
    }

    fun updateCookiesFromHeaders(setCookieHeaders: List<String>) {
        val current = _sessionFlow.value ?: return
        val (updated, changed) = applySetCookieHeaders(current.cookies, setCookieHeaders)
        if (changed) {
            saveSession(current.copy(cookies = updated))
        }
    }

    fun switchChannel(channel: YtChannel) {
        val current = _sessionFlow.value ?: return
        val updatedChannels = current.channels.map {
            it.copy(selected = it.pageId == channel.pageId && it.name == channel.name)
        }
        saveSession(
            current.copy(
                pageId = channel.pageId.takeIf { it.isNotBlank() },
                sessionIndex = channel.sessionIndex?.takeIf { it.isNotBlank() } ?: current.sessionIndex,
                accountName = channel.name.ifBlank { current.accountName },
                accountHandle = channel.handle,
                accountAvatarUrl = channel.avatarUrl ?: current.accountAvatarUrl,
                channels = updatedChannels,
            ),
        )
    }

    fun signOut() {
        saveSession(null)
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    private fun loadPersistedSession(): GoogleSession? {
        val raw = prefs.getString(KEY_SESSION_JSON, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val cObj = obj.optJSONObject("cookies") ?: return null
            val cookies = LinkedHashMap<String, String>()
            val keys = cObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = cObj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) cookies[k] = v
            }
            val chArr = obj.optJSONArray("channels") ?: JSONArray()
            val channels = (0 until chArr.length()).mapNotNull { idx ->
                val item = chArr.optJSONObject(idx) ?: return@mapNotNull null
                YtChannel(
                    name = item.optString("name"),
                    handle = item.optString("handle"),
                    avatarUrl = item.optString("avatarUrl").takeIf { it.isNotBlank() },
                    pageId = item.optString("pageId"),
                    datasyncId = item.optString("datasyncId"),
                    sessionIndex = item.optString("sessionIndex").takeIf { it.isNotBlank() },
                    selected = item.optBoolean("selected", false),
                )
            }
            GoogleSession(
                cookies = cookies,
                sessionIndex = obj.optString("sessionIndex", "0"),
                pageId = obj.optString("pageId").takeIf { it.isNotBlank() },
                visitorData = obj.optString("visitorData").takeIf { it.isNotBlank() },
                accountName = obj.optString("accountName"),
                accountEmail = obj.optString("accountEmail"),
                accountHandle = obj.optString("accountHandle"),
                accountAvatarUrl = obj.optString("accountAvatarUrl").takeIf { it.isNotBlank() },
                isPremium = obj.optBoolean("isPremium", false),
                channels = channels,
            ).takeIf { it.isSignedIn }
        }.getOrNull()
    }

    private companion object {
        const val KEY_SESSION_JSON = "session_v1"
    }
}
