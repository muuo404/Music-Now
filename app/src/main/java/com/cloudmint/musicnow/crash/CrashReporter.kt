package com.cloudmint.musicnow.crash

import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID

object CrashReporter {
    private const val PREFS_NAME = "crash_prefs"
    private const val KEY_OPT_OUT = "crash_opt_out"
    private const val DIR_NAME = "crash_reports"
    private const val MAX_REPORTS = 5
    private const val MAX_REPORT_BYTES = 16 * 1024
    private const val EXPIRY_DAYS = 7L

    private lateinit var appRef: Application
    private var initialized = false

    fun init(application: Application) {
        if (initialized) return
        initialized = true
        appRef = application

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                captureJavaCrash(throwable)
            } catch (_: Throwable) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }

        if (!isOptedOut(application)) {
            scanExitInfoAsync(application)
            scheduleUpload(application)
        }
    }

    fun isOptedOut(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OPT_OUT, false)
    }

    fun setOptOut(context: Context, optedOut: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_OPT_OUT, optedOut).apply()
        if (optedOut) {
            clearQueue(context)
            WorkManager.getInstance(context).cancelUniqueWork("CrashUploadWork")
        } else {
            scheduleUpload(context)
        }
    }

    fun clearQueue(context: Context) {
        try {
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { it.delete() }
            }
        } catch (_: Throwable) {
        }
    }

    private fun captureJavaCrash(throwable: Throwable) {
        if (isOptedOut(appRef)) return
        val reportId = UUID.randomUUID().toString()
        val occurredAt = java.time.Instant.now().toString()
        val appVersion = com.cloudmint.musicnow.data.BuildVersion.name(appRef) ?: "1.0.0"
        val versionCode = com.cloudmint.musicnow.data.BuildVersion.code(appRef)
        val androidApi = Build.VERSION.SDK_INT

        val exceptionClass = throwable.javaClass.name.take(200)
        val stack = formatStack(throwable)

        val json = JSONObject().apply {
            put("schema_version", 1)
            put("report_id", reportId)
            put("type", "java_crash")
            put("occurred_at", occurredAt)
            put("app_version", appVersion)
            put("version_code", versionCode)
            put("android_api", androidApi)
            put("exception_class", exceptionClass)
            put("stack", stack)
        }

        saveReport(appRef, reportId, json.toString())
    }

    private fun formatStack(throwable: Throwable): String {
        val lines = mutableListOf<String>()
        var curr: Throwable? = throwable
        while (curr != null && lines.size < 40) {
            val cls = curr.javaClass.name
            val msg = curr.message?.take(80)
            if (lines.isEmpty()) {
                lines.add("$cls${if (!msg.isNullOrBlank()) ": $msg" else ""}")
            } else {
                lines.add("Caused by: $cls${if (!msg.isNullOrBlank()) ": $msg" else ""}")
            }
            for (el in curr.stackTrace) {
                if (lines.size >= 40) break
                val frameStr = "${el.className}.${el.methodName}(${el.fileName ?: "Unknown"}:${el.lineNumber})"
                if (frameStr.length <= 180) {
                    lines.add(frameStr)
                }
            }
            curr = curr.cause
        }
        val joined = lines.joinToString("\n")
        return if (joined.length <= 8192) joined else joined.take(8192)
    }

    private fun saveReport(context: Context, reportId: String, content: String) {
        try {
            if (content.toByteArray(StandardCharsets.UTF_8).size > MAX_REPORT_BYTES) return
            val dir = File(context.filesDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()

            val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: emptyList()
            if (files.size >= MAX_REPORTS) {
                files.firstOrNull()?.delete()
            }

            val file = File(dir, "$reportId.json")
            file.writeText(content, StandardCharsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    private fun scanExitInfoAsync(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            val exits = am.getHistoricalProcessExitReasons(null, 0, 10)
            val now = System.currentTimeMillis()
            val maxAgeMs = EXPIRY_DAYS * 24L * 60L * 60L * 1000L

            for (exit in exits) {
                if (now - exit.timestamp > maxAgeMs) continue
                val reason = exit.reason
                val type = when (reason) {
                    ApplicationExitInfo.REASON_CRASH -> "native_crash"
                    ApplicationExitInfo.REASON_ANR -> "anr"
                    else -> continue
                }

                val reportId = UUID.nameUUIDFromBytes(exit.timestamp.toString().toByteArray()).toString()
                val dir = File(context.filesDir, DIR_NAME)
                val file = File(dir, "$reportId.json")
                if (file.exists()) continue

                val traceback = if (reason == ApplicationExitInfo.REASON_ANR) {
                    try {
                        exit.traceInputStream?.bufferedReader()?.use { reader ->
                            reader.readText().take(2000)
                        }
                    } catch (_: Throwable) {
                        null
                    }
                } else null

                val json = JSONObject().apply {
                    put("schema_version", 1)
                    put("report_id", reportId)
                    put("type", type)
                    put("occurred_at", java.time.Instant.ofEpochMilli(exit.timestamp).toString())
                    put("app_version", com.cloudmint.musicnow.data.BuildVersion.name(context) ?: "1.0.0")
                    put("version_code", com.cloudmint.musicnow.data.BuildVersion.code(context))
                    put("android_api", Build.VERSION.SDK_INT)
                    put("exception_class", if (reason == ApplicationExitInfo.REASON_ANR) "android.app.ApplicationExitInfo.ANR" else "android.app.ApplicationExitInfo.NativeCrash")
                    put("stack", traceback ?: "com.cloudmint.musicnow.ProcessExitInfo(Reason: $reason)")
                }
                saveReport(context, reportId, json.toString())
            }
        } catch (_: Throwable) {
        }
    }

    fun scheduleUpload(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workReq = OneTimeWorkRequestBuilder<CrashUploadWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "CrashUploadWork",
            ExistingWorkPolicy.KEEP,
            workReq
        )
    }
}

class CrashUploadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (CrashReporter.isOptedOut(applicationContext)) {
            CrashReporter.clearQueue(applicationContext)
            return@withContext Result.success()
        }

        val endpointUrl = com.cloudmint.musicnow.data.CrashConfig.getEndpointUrl(applicationContext)
        if (endpointUrl.isBlank()) {
            return@withContext Result.success()
        }

        val dir = File(applicationContext.filesDir, "crash_reports")
        if (!dir.exists() || !dir.isDirectory) return@withContext Result.success()

        val files = dir.listFiles()?.filter { it.extension == "json" } ?: emptyList()
        if (files.isEmpty()) return@withContext Result.success()

        val now = System.currentTimeMillis()
        val expiryMs = 7L * 24L * 60L * 60L * 1000L

        var successCount = 0
        for (file in files) {
            if (CrashReporter.isOptedOut(applicationContext)) {
                CrashReporter.clearQueue(applicationContext)
                return@withContext Result.success()
            }

            if (now - file.lastModified() > expiryMs) {
                file.delete()
                continue
            }

            val jsonStr = try {
                file.readText(StandardCharsets.UTF_8)
            } catch (_: Throwable) {
                file.delete()
                continue
            }

            val uploaded = sendReport(endpointUrl, jsonStr)
            if (uploaded == UploadStatus.ACCEPTED || uploaded == UploadStatus.DISCARD) {
                file.delete()
                if (uploaded == UploadStatus.ACCEPTED) successCount++
            } else if (uploaded == UploadStatus.RETRY) {
                return@withContext Result.retry()
            }
        }

        Result.success()
    }

    private enum class UploadStatus { ACCEPTED, RETRY, DISCARD }

    private fun sendReport(urlString: String, jsonPayload: String): UploadStatus {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(urlString)
            if (url.protocol != "https") return UploadStatus.DISCARD

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setDoOutput(true)
                connectTimeout = 10000
                readTimeout = 10000
                instanceFollowRedirects = false
            }

            val bytes = jsonPayload.toByteArray(StandardCharsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }

            val code = conn.responseCode
            return when (code) {
                in 200..299 -> UploadStatus.ACCEPTED
                429, in 500..599 -> UploadStatus.RETRY
                in 400..499 -> UploadStatus.DISCARD
                else -> UploadStatus.RETRY
            }
        } catch (_: Throwable) {
            return UploadStatus.RETRY
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
