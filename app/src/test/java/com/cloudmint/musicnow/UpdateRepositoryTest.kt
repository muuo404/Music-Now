package com.cloudmint.musicnow

import com.cloudmint.musicnow.data.GitHubRelease
import com.cloudmint.musicnow.data.ReleaseCheckCache
import com.cloudmint.musicnow.data.SavedReleaseCheck
import com.cloudmint.musicnow.data.UpdateCheck
import com.cloudmint.musicnow.data.UpdateRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class UpdateRepositoryTest {
    private val release = GitHubRelease("v1.0.10",
        "https://github.com/dennismutuku2005/music-now/releases/tag/v1.0.10",
        "music-now-v1.0.10.apk", false, false)

    private class MemoryCache : ReleaseCheckCache {
        var value: SavedReleaseCheck? = null
        override fun read() = value
        override fun save(value: SavedReleaseCheck) { this.value = value }
    }

    @Test fun successIsFreshForOneDayAndManualBypassesIt() = runBlocking {
        val cache = MemoryCache()
        var now = 100_000L
        var calls = 0
        val repo = UpdateRepository("1.0.9", cache, { calls++; release }, { now })
        assertTrue(repo.check() is UpdateCheck.Newer)
        assertTrue(repo.check() is UpdateCheck.Newer)
        assertEquals(1, calls)
        repo.check(manual = true)
        assertEquals(2, calls)
        now += 24L * 60 * 60 * 1000
        repo.check()
        assertEquals(3, calls)
    }

    @Test fun offlineReturnsCachedNewerAndRetriesAfterFailure() = runBlocking {
        val cache = MemoryCache()
        var calls = 0
        var offline = true
        val repo = UpdateRepository("1.0.9", cache, { calls++; if (offline) throw IOException("offline") else release }, { 100L })
        assertEquals(UpdateCheck.Failed, repo.check())
        assertEquals(UpdateCheck.Failed, repo.check())
        assertEquals(2, calls)
        offline = false
        assertTrue(repo.check() is UpdateCheck.Newer)
        offline = true
        assertEquals(UpdateCheck.Failed, repo.check(manual = true))
        assertEquals(release, repo.cachedNewer())
    }

    @Test fun concurrentChecksShareOneRequest() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repo = UpdateRepository("1.0.9", MemoryCache(), { calls++; gate.await(); release })
        val first = async(start = CoroutineStart.UNDISPATCHED) { repo.check() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { repo.check(manual = true) }
        gate.complete(Unit)
        assertTrue(first.await() is UpdateCheck.Newer)
        assertTrue(second.await() is UpdateCheck.Newer)
        assertEquals(1, calls)
    }

    @Test fun invalidReleaseDoesNotPoisonCache() = runBlocking {
        val cache = MemoryCache()
        val repo = UpdateRepository("1.0.9", cache, { release.copy(assetName = "unsigned.apk") })
        assertEquals(UpdateCheck.Failed, repo.check())
        assertEquals(null, cache.value)
    }
}
