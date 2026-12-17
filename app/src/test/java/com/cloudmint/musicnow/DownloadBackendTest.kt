package com.cloudmint.musicnow

import com.cloudmint.musicnow.data.AppPreferences
import com.cloudmint.musicnow.data.DownloadSlots
import com.cloudmint.musicnow.data.boundedDownloadLimit
import com.cloudmint.musicnow.data.retryAfterMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadBackendTest {
    @Test fun preferencesDefaultsAndClamp() {
        assertEquals(4, AppPreferences().wifiDownloadLimit)
        assertEquals(2, AppPreferences().mobileDownloadLimit)
        assertEquals(1, boundedDownloadLimit(-10))
        assertEquals(6, boundedDownloadLimit(100))
    }

    @Test fun fifoLimitsCancellationAndLiveChanges() {
        for (limit in listOf(1, 2, 4, 6)) {
            val slots = DownloadSlots()
            (1..8).forEach { assertTrue(slots.enqueue("$it")) }
            assertEquals((1..limit).map { "$it" }, slots.take(limit))
            assertFalse(slots.enqueue("1"))
            assertTrue(slots.cancel("${limit + 1}"))
            assertTrue(slots.take(1).isEmpty()) // Lower limit never preempts running work.
            slots.finish("1")
            if (limit > 1) assertTrue(slots.take(1).isEmpty())
            assertEquals(listOf("${limit + 2}"), slots.take(limit))
        }
        val slots = DownloadSlots()
        (1..6).forEach { slots.enqueue("$it") }
        assertEquals(listOf("1", "2"), slots.take(2))
        assertEquals(listOf("3", "4", "5", "6"), slots.take(6))
    }

    @Test fun retryAfterIsBoundedAndRejectsInvalidHeaders() {
        assertEquals(30_000L, retryAfterMs("500", 0L))
        assertEquals(0L, retryAfterMs("-5", 0L))
        assertEquals(2_000L, retryAfterMs("2", 0L))
        assertEquals(null, retryAfterMs("not a date", 0L))
        assertEquals(30_000L, retryAfterMs("Wed, 21 Oct 2015 07:28:00 GMT", 0L))
    }
}
