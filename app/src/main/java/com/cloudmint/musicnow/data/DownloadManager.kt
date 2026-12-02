package com.cloudmint.musicnow.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import com.cloudmint.musicnow.model.Track
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class DownloadedTrack(
    val track: Track,
    val filePath: String,
    val fileExtension: String,
    val sizeBytes: Long,
    val codecLabel: String,
    val bitrateKbps: Int,
    val downloadedAtMs: Long,
)

fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return "%.1f MB".format(mb)
    val gb = mb / 1024.0
    return "%.2f GB".format(gb)
}

fun sanitizedDownloadFileName(track: Track, ext: String): String {
    val artist = track.artistLine().ifBlank { "Unknown" }
    val raw = "$artist - ${track.title}".trim()
    val safe = raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_").trim().take(96).ifBlank { track.id }
    return "$safe.$ext"
}

/**
 * Manages offline audio downloads inside app storage (`files/downloads`) and optional export
 * to the device Music folder (`Music/MusicNow`) on Android 10+.
 */
object DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val concurrency = Semaphore(2)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private lateinit var prefs: SharedPreferences
    private lateinit var downloadsDir: File
    private lateinit var appContext: Context

    private val _downloads = MutableStateFlow<List<DownloadedTrack>>(emptyList())
    val downloads: StateFlow<List<DownloadedTrack>> = _downloads.asStateFlow()

    private val _downloadedIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedIds: StateFlow<Set<String>> = _downloadedIds.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val _downloadErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadErrors: StateFlow<Map<String, String>> = _downloadErrors.asStateFlow()

    private val stateLock = Any()

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("musicnow_downloads", Context.MODE_PRIVATE)
        downloadsDir = File(appContext.filesDir, "downloads").apply { mkdirs() }
        // Clean stale temp files left by an interrupted process
        downloadsDir.listFiles { _, name -> name.endsWith(".part") }?.forEach { it.delete() }
        loadPersisted()
    }

    fun isDownloaded(trackId: String): Boolean = trackId in _downloadedIds.value

    fun getDownloaded(trackId: String): DownloadedTrack? {
        val entry = _downloads.value.firstOrNull { it.track.id == trackId } ?: return null
        val f = File(entry.filePath)
        if (!f.exists() || f.length() <= 0L) {
            removeDownload(trackId)
            return null
        }
        return entry
    }

    fun localUriFor(trackId: String): Uri? {
        val entry = getDownloaded(trackId) ?: return null
        return Uri.fromFile(File(entry.filePath))
    }

    fun totalSizeBytes(): Long = _downloads.value.sumOf { it.sizeBytes }

    fun clearError(trackId: String) {
        synchronized(stateLock) {
            val next = _downloadErrors.value.toMutableMap()
            next.remove(trackId)
            _downloadErrors.value = next
        }
    }

    fun downloadTrack(track: Track) {
        if (!::downloadsDir.isInitialized) return
        if (isDownloaded(track.id) || activeJobs.containsKey(track.id)) return

        clearError(track.id)
        setProgress(track.id, 0f)

        val job = scope.launch {
            try {
                concurrency.withPermit {
                    performDownload(track)
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    setError(track.id, e.message ?: "Download failed")
                }
            } finally {
                activeJobs.remove(track.id)
                clearProgress(track.id)
            }
        }
        activeJobs[track.id] = job
    }

    fun downloadTracks(tracks: List<Track>) {
        tracks.forEach { t ->
            if (!isDownloaded(t.id) && !activeJobs.containsKey(t.id)) {
                downloadTrack(t)
            }
        }
    }

    fun cancelDownload(trackId: String) {
        activeJobs.remove(trackId)?.cancel()
        clearProgress(trackId)
        File(downloadsDir, "$trackId.part").delete()
    }

    fun removeDownload(trackId: String) {
        cancelDownload(trackId)
        synchronized(stateLock) {
            val removed = _downloads.value.firstOrNull { it.track.id == trackId }
            if (removed != null) {
                runCatching { File(removed.filePath).delete() }
            }
            val next = _downloads.value.filterNot { it.track.id == trackId }
            persistListLocked(next)
        }
    }

    fun clearAllDownloads() {
        activeJobs.keys.toList().forEach { cancelDownload(it) }
        synchronized(stateLock) {
            downloadsDir.listFiles()?.forEach { runCatching { it.delete() } }
            persistListLocked(emptyList())
        }
    }

    suspend fun saveCopyToDeviceMusic(trackId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val item = getDownloaded(trackId) ?: error("Track is not downloaded yet")
            val srcFile = File(item.filePath)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                error("Saving to shared Music folder requires Android 10 or newer")
            }
            val fileName = sanitizedDownloadFileName(item.track, item.fileExtension)
            val mimeType = if (item.fileExtension == "webm") "audio/webm" else "audio/mp4"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.TITLE, item.track.title)
                put(MediaStore.Audio.Media.ARTIST, item.track.artistLine())
                item.track.album?.name?.takeIf { it.isNotBlank() }?.let {
                    put(MediaStore.Audio.Media.ALBUM, it)
                }
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/MusicNow")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create audio entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    srcFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Could not open MediaStore stream")
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            "Saved to Music/MusicNow/$fileName"
        }
    }

    private suspend fun performDownload(track: Track) {
        val stream = StreamResolver.resolveForDownload(track.id, LocalStore.appPrefs.value.audioQuality)
            ?: error("No downloadable audio stream found")

        val ext = if (stream.codecLabel.contains("Opus", ignoreCase = true)) "webm" else "m4a"
        val partFile = File(downloadsDir, "${track.id}.part")
        val finalFile = File(downloadsDir, "${track.id}.$ext")
        partFile.delete()

        val req = Request.Builder()
            .url(stream.url)
            .header("User-Agent", stream.userAgent)
            .build()

        YtmApi.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} downloading audio")
            }
            val body = resp.body ?: error("Empty download body")
            val total = body.contentLength()
            var written = 0L
            var lastReported = -1f

            body.byteStream().use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        written += read
                        if (total > 0L) {
                            val frac = (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            if (frac - lastReported >= 0.02f || frac >= 0.99f) {
                                lastReported = frac
                                setProgress(track.id, frac)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (written <= 0L) {
                partFile.delete()
                error("Downloaded file was empty")
            }
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }

        val record = DownloadedTrack(
            track = track,
            filePath = finalFile.absolutePath,
            fileExtension = ext,
            sizeBytes = finalFile.length(),
            codecLabel = stream.codecLabel,
            bitrateKbps = stream.bitrateKbps,
            downloadedAtMs = System.currentTimeMillis(),
        )
        synchronized(stateLock) {
            val next = listOf(record) + _downloads.value.filterNot { it.track.id == track.id }
            persistListLocked(next)
        }
    }

    private fun setProgress(trackId: String, progress: Float) {
        synchronized(stateLock) {
            val next = _downloadProgress.value.toMutableMap()
            next[trackId] = progress
            _downloadProgress.value = next
        }
    }

    private fun clearProgress(trackId: String) {
        synchronized(stateLock) {
            val next = _downloadProgress.value.toMutableMap()
            next.remove(trackId)
            _downloadProgress.value = next
        }
    }

    private fun setError(trackId: String, message: String) {
        synchronized(stateLock) {
            val next = _downloadErrors.value.toMutableMap()
            next[trackId] = message
            _downloadErrors.value = next
        }
    }

    private fun loadPersisted() {
        val raw = prefs.getString(KEY_DOWNLOADS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
        val loaded = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val track = LocalStore.jsonToTrack(o.optJSONObject("track")) ?: return@mapNotNull null
            val filePath = o.optString("filePath").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val f = File(filePath)
            if (!f.exists() || f.length() <= 0L) return@mapNotNull null
            DownloadedTrack(
                track = track,
                filePath = filePath,
                fileExtension = o.optString("fileExtension", "m4a"),
                sizeBytes = f.length(),
                codecLabel = o.optString("codecLabel", "AAC"),
                bitrateKbps = o.optInt("bitrateKbps", 128),
                downloadedAtMs = o.optLong("downloadedAtMs", 0L),
            )
        }
        _downloads.value = loaded
        _downloadedIds.value = loaded.map { it.track.id }.toSet()
    }

    private fun persistListLocked(list: List<DownloadedTrack>) {
        _downloads.value = list
        _downloadedIds.value = list.map { it.track.id }.toSet()
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("track", LocalStore.trackToJson(d.track))
                    put("filePath", d.filePath)
                    put("fileExtension", d.fileExtension)
                    put("sizeBytes", d.sizeBytes)
                    put("codecLabel", d.codecLabel)
                    put("bitrateKbps", d.bitrateKbps)
                    put("downloadedAtMs", d.downloadedAtMs)
                },
            )
        }
        prefs.edit().putString(KEY_DOWNLOADS, arr.toString()).apply()
    }

    private const val KEY_DOWNLOADS = "downloads_v1"
}
