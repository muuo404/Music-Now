package com.cloudmint.musicnow

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.cloudmint.musicnow.crash.CrashReporter
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.SpotifyRepository
import com.cloudmint.musicnow.data.StreamResolver
import com.cloudmint.musicnow.data.YtmApi

class MusicNowApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CrashReporter.init(this)
        YtmApi.init(this)
        LocalStore.init(this)
        DownloadManager.init(this)
        SpotifyRepository.init(this)
        StreamResolver.init(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
