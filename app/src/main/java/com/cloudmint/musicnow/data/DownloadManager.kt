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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Call
import kotlin.coroutines.coroutineContext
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
    val videoPath: String? = null,
    val videoSizeBytes: Long = 0L,
)

enum class DownloadFormat(val label: String) {
    AUDIO_ONLY("Audio only"), VIDEO_WITH_AUDIO("Video with audio")
}

internal fun downloadableVideoUrl(stream: ResolvedStream): String? =
    stream.videoUrl?.takeIf { stream.videoHeight > 0 && it.startsWith("https://") && !it.contains(".m3u8", true) }

enum class DownloadPhase(val label: String) {
    QUEUED("Queued"), RESOLVING("Resolving streams"), AUDIO("Downloading audio"),
    VIDEO("Downloading video")
}

data class DownloadStatus(
    val track: Track,
    val format: DownloadFormat,
    val phase: DownloadPhase,
    val progress: Float? = null,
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
    private val activeCalls = ConcurrentHashMap<String, Call>()

    private lateinit var prefs: SharedPreferences
    private lateinit var downloadsDir: File
    private lateinit var appContext: Context

    private val _downloads = MutableStateFlow<List<DownloadedTrack>>(emptyList())
    val downloads: StateFlow<List<DownloadedTrack>> = _downloads.asStateFlow()

    private val _downloadedIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedIds: StateFlow<Set<String>> = _downloadedIds.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadStatus>> = _downloadStates.asStateFlow()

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

    fun isDownloaded(trackId: String, format: DownloadFormat): Boolean {
        val entry = getDownloaded(trackId) ?: return false
        return format == DownloadFormat.AUDIO_ONLY || entry.videoPath != null
    }

    fun getDownloaded(trackId: String): DownloadedTrack? {
        val entry = _downloads.value.firstOrNull { it.track.id == trackId } ?: return null
        val f = File(entry.filePath)
        if (!f.exists() || f.length() <= 0L) {
            removeDownload(trackId)
            return null
        }
        if (entry.videoPath != null && File(entry.videoPath).let { !it.exists() || it.length() <= 0L }) {
            synchronized(stateLock) {
                persistListLocked(_downloads.value.map { if (it.track.id == trackId) it.copy(videoPath = null, videoSizeBytes = 0) else it })
            }
            return entry.copy(videoPath = null, videoSizeBytes = 0)
        }
        return entry
    }

    fun localUriFor(trackId: String): Uri? {
        val entry = getDownloaded(trackId) ?: return null
        return Uri.fromFile(File(entry.filePath))
    }

    fun localVideoUriFor(trackId: String): Uri? = getDownloaded(trackId)?.videoPath?.let { Uri.fromFile(File(it)) }

    fun totalSizeBytes(): Long = _downloads.value.sumOf { it.sizeBytes + it.videoSizeBytes }

    fun clearError(trackId: String) {
        synchronized(stateLock) {
            val next = _downloadErrors.value.toMutableMap()
            next.remove(trackId)
            _downloadErrors.value = next
        }
    }

    fun downloadTrack(track: Track, format: DownloadFormat = DownloadFormat.AUDIO_ONLY): Boolean {
        if (!::downloadsDir.isInitialized) return false
        synchronized(stateLock) {
            if (isDownloaded(track.id, format) || activeJobs.containsKey(track.id)) return false
            clearError(track.id)
            setStatus(DownloadStatus(track, format, DownloadPhase.QUEUED))
            val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                concurrency.withPermit {
                    performDownload(track, format)
                }
            } catch (e: Exception) {
                if (e !is CancellationException && activeJobs[track.id] == coroutineContext[Job]) {
                    setError(track.id, e.message ?: "Download failed")
                }
            } finally {
                if (activeJobs.remove(track.id, coroutineContext[Job])) clearStatus(track.id)
            }
            }
            activeJobs[track.id] = job
            job.start()
            return true
        }
    }

    fun downloadTracks(tracks: List<Track>, format: DownloadFormat = DownloadFormat.AUDIO_ONLY): Int =
        tracks.distinctBy { it.id }.count { downloadTrack(it, format) }

    fun cancelDownload(trackId: String) {
        activeJobs.remove(trackId)?.cancel()
        activeCalls.remove(trackId)?.cancel()
        clearStatus(trackId)
        if (::downloadsDir.isInitialized) {
            listOf("$trackId.part", "$trackId.audio.part", "$trackId.video.part").forEach { File(downloadsDir, it).delete() }
        }
    }

    fun removeDownload(trackId: String) {
        cancelDownload(trackId)
        synchronized(stateLock) {
            val removed = _downloads.value.firstOrNull { it.track.id == trackId }
            if (removed != null) {
                runCatching { File(removed.filePath).delete() }
                removed.videoPath?.let { runCatching { File(it).delete() } }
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

    private suspend fun performDownload(track: Track, format: DownloadFormat) {
        updateStatus(track.id, DownloadPhase.RESOLVING)
        val stream = StreamResolver.resolveForDownload(track.id, LocalStore.appPrefs.value.audioQuality)
            ?: error("No downloadable audio stream found")
        coroutineContext.ensureActive()

        val videoUrl = if (format == DownloadFormat.VIDEO_WITH_AUDIO) {
            downloadableVideoUrl(stream)
                ?: error("No downloadable MP4 video stream found")
        } else null

        val ext = if (stream.codecLabel.contains("Opus", ignoreCase = true)) "webm" else "m4a"
        val existing = getDownloaded(track.id)
        val partFile = File(downloadsDir, "${track.id}.audio.part")
        val finalFile = File(downloadsDir, "${track.id}.$ext")
        val videoPart = File(downloadsDir, "${track.id}.video.part")
        val videoFile = File(downloadsDir, "${track.id}.video.mp4")
        try {
            val audio = existing ?: run {
                transfer(track.id, stream.url, stream.userAgent, partFile, DownloadPhase.AUDIO, if (videoUrl == null) 1f else 0.5f, 0f)
                coroutineContext.ensureActive()
                if (!partFile.renameTo(finalFile)) error("Could not save audio download")
                DownloadedTrack(track, finalFile.absolutePath, ext, finalFile.length(), stream.codecLabel,
                    stream.bitrateKbps, System.currentTimeMillis())
            }
            // Commit audio separately: a failed video upgrade must not discard a usable soundtrack.
            coroutineContext.ensureActive()
            synchronized(stateLock) {
                if (activeJobs[track.id] == coroutineContext[Job])
                    persistListLocked(listOf(audio) + _downloads.value.filterNot { it.track.id == track.id })
            }
            if (videoUrl != null) {
                transfer(track.id, videoUrl, stream.userAgent, videoPart, DownloadPhase.VIDEO,
                    if (existing == null) 0.5f else 1f, if (existing == null) 0.5f else 0f)
                coroutineContext.ensureActive()
                if (!videoPart.renameTo(videoFile)) error("Could not save video download")
                synchronized(stateLock) {
                    if (activeJobs[track.id] == coroutineContext[Job]) {
                        persistListLocked(listOf(audio.copy(videoPath = videoFile.absolutePath, videoSizeBytes = videoFile.length())) +
                            _downloads.value.filterNot { it.track.id == track.id })
                    }
                }
            }
        } finally {
            partFile.delete()
            videoPart.delete()
            synchronized(stateLock) {
                val saved = _downloads.value.firstOrNull { it.track.id == track.id }
                if (existing == null && saved?.filePath != finalFile.absolutePath) finalFile.delete()
                if (saved?.videoPath != videoFile.absolutePath) videoFile.delete()
            }
        }
    }

    private suspend fun transfer(trackId: String, url: String, agent: String, part: File,
                                 phase: DownloadPhase, weight: Float, offset: Float) {
        part.delete()
        updateStatus(trackId, phase)
        val req = Request.Builder().url(url).header("User-Agent", agent).build()
        val call = YtmApi.httpClient.newCall(req)
        activeCalls[trackId] = call
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} downloading ${phase.label.lowercase()}")
                if (phase == DownloadPhase.VIDEO && resp.header("Content-Type")?.contains("mpegurl", true) == true)
                    error("Video stream is an HLS manifest, not an MP4 file")
                val body = resp.body ?: error("Empty download body")
                val total = body.contentLength()
                var written = 0L
                body.byteStream().use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            written += read
                            updateProgress(trackId, phase, if (total > 0) offset + weight * written.toFloat() / total else null)
                        }
                        output.fd.sync()
                    }
                }
                if (written <= 0) error("Downloaded file was empty")
            }
        } finally {
            activeCalls.remove(trackId, call)
        }
    }

    private fun setStatus(status: DownloadStatus) {
        synchronized(stateLock) {
            _downloadStates.value = _downloadStates.value + (status.track.id to status)
        }
    }

    private fun updateStatus(trackId: String, phase: DownloadPhase) {
        synchronized(stateLock) {
            _downloadStates.value[trackId]?.let { setStatus(it.copy(phase = phase, progress = null)) }
            _downloadProgress.value = _downloadProgress.value - trackId
        }
    }

    private fun updateProgress(trackId: String, phase: DownloadPhase, progress: Float?) {
        synchronized(stateLock) {
            val previous = _downloadStates.value[trackId]
            if (previous?.phase == phase && progress != null && previous.progress != null &&
                progress < 1f && progress - previous.progress < 0.01f) return
            _downloadStates.value[trackId]?.let { setStatus(it.copy(phase = phase, progress = progress)) }
            _downloadProgress.value = if (progress == null) _downloadProgress.value - trackId
                else _downloadProgress.value + (trackId to progress.coerceIn(0f, 1f))
        }
    }

    private fun clearStatus(trackId: String) {
        synchronized(stateLock) {
            _downloadStates.value = _downloadStates.value - trackId
            _downloadProgress.value = _downloadProgress.value - trackId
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
            val videoFile = o.optString("videoPath").takeIf { it.isNotBlank() }?.let(::File)
                ?.takeIf { it.exists() && it.length() > 0L }
            DownloadedTrack(
                track = track,
                filePath = filePath,
                fileExtension = o.optString("fileExtension", "m4a"),
                sizeBytes = f.length(),
                codecLabel = o.optString("codecLabel", "AAC"),
                bitrateKbps = o.optInt("bitrateKbps", 128),
                downloadedAtMs = o.optLong("downloadedAtMs", 0L),
                videoPath = videoFile?.absolutePath,
                videoSizeBytes = videoFile?.length() ?: 0L,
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
                    d.videoPath?.let { put("videoPath", it) }
                },
            )
        }
        prefs.edit().putString(KEY_DOWNLOADS, arr.toString()).apply()
    }

    private const val KEY_DOWNLOADS = "downloads_v1"
}
