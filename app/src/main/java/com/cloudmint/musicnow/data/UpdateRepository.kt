package com.cloudmint.musicnow.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SavedReleaseCheck(val checkedAt: Long, val release: GitHubRelease)

interface ReleaseCheckCache {
    fun read(): SavedReleaseCheck?
    fun save(value: SavedReleaseCheck)
}

sealed interface UpdateCheck {
    data class Newer(val release: GitHubRelease) : UpdateCheck
    data object Current : UpdateCheck
    data object Failed : UpdateCheck
}

class UpdateRepository(
    private val installedVersion: String?,
    private val cache: ReleaseCheckCache,
    private val fetch: suspend () -> GitHubRelease,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var inFlight: Deferred<UpdateCheck>? = null

    fun cachedNewer(): GitHubRelease? = cache.read()?.release?.let { validatedNewerRelease(it, installedVersion) }

    suspend fun check(manual: Boolean = false): UpdateCheck {
        val pending = synchronized(lock) {
            inFlight?.takeIf { it.isActive } ?: run {
                val saved = cache.read()
                if (!manual && saved != null && now() >= saved.checkedAt && now() - saved.checkedAt < DAY_MS && isValidRelease(saved.release)) {
                    return@synchronized null
                }
                scope.async {
                    try {
                        val release = fetch()
                        if (!isValidRelease(release)) throw IOException("Invalid release")
                        cache.save(SavedReleaseCheck(now(), release))
                        resultFor(release)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        UpdateCheck.Failed
                    }
                }.also { inFlight = it }
            }
        }
        val result = pending?.await() ?: cache.read()?.release?.let(::resultFor) ?: UpdateCheck.Failed
        return if (result == UpdateCheck.Failed && !manual) cachedNewer()?.let(UpdateCheck::Newer) ?: result else result
    }

    private fun resultFor(release: GitHubRelease): UpdateCheck =
        validatedNewerRelease(release, installedVersion)?.let(UpdateCheck::Newer) ?: UpdateCheck.Current

    companion object {
        private const val DAY_MS = 24L * 60L * 60L * 1000L

        fun create(context: Context): UpdateRepository {
            val prefs = context.applicationContext.getSharedPreferences("release_checks", Context.MODE_PRIVATE)
            val cache = object : ReleaseCheckCache {
                override fun read(): SavedReleaseCheck? {
                    val checked = prefs.getLong("checked_at", -1L).takeIf { it >= 0 } ?: return null
                    val tag = prefs.getString("tag", null) ?: return null
                    val page = prefs.getString("page", null) ?: return null
                    val asset = prefs.getString("asset", null) ?: return null
                    val release = GitHubRelease(tag, page, asset, false, false)
                    return release.takeIf(::isValidRelease)?.let { SavedReleaseCheck(checked, it) }
                }

                override fun save(value: SavedReleaseCheck) {
                    prefs.edit().putLong("checked_at", value.checkedAt)
                        .putString("tag", value.release.tag)
                        .putString("page", value.release.pageUrl)
                        .putString("asset", value.release.assetName).commit()
                }
            }
            val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build()
            return UpdateRepository(BuildVersion.name(context), cache, fetch = {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("https://api.github.com/repos/muuo404/Music-Now/releases/latest")
                        .header("User-Agent", "MusicNow-Android")
                        .header("Accept", "application/vnd.github+json").build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("GitHub HTTP ${response.code}")
                        val body = response.body?.string() ?: throw IOException("Empty release response")
                        val json = JSONObject(body)
                        val assets = json.getJSONArray("assets")
                        val tag = json.getString("tag_name")
                        val expected = "music-now-$tag.apk"
                        val found = (0 until assets.length()).any { assets.getJSONObject(it).getString("name") == expected }
                        GitHubRelease(tag, json.getString("html_url"), if (found) expected else "",
                            json.getBoolean("draft"), json.getBoolean("prerelease"))
                    }
                }
            })
        }
    }
}

internal object BuildVersion {
    fun name(context: Context): String? = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    fun code(context: Context): Int = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
}
