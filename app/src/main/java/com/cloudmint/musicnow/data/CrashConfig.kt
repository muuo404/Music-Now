package com.cloudmint.musicnow.data
import android.content.Context
import com.cloudmint.musicnow.BuildConfig

object CrashConfig {
    fun getEndpointUrl(context: Context): String {
        val url = BuildConfig.CRASH_REPORT_URL
        return if (url.isNotBlank()) url else ""
    }
}
