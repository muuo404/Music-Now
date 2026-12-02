package com.cloudmint.musicnow

import com.cloudmint.musicnow.data.GitHubRelease
import com.cloudmint.musicnow.data.StableVersion
import com.cloudmint.musicnow.data.validatedNewerRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class ReleaseValidationTest {
    private fun release(tag: String = "v1.0.10") = GitHubRelease(
        tag, "https://github.com/dennismutuku2005/music-now/releases/tag/$tag",
        "music-now-$tag.apk", false, false
    )

    @Test fun numericComparisonAndStrictParsing() {
        assertNotNull(validatedNewerRelease(release(), "1.0.9"))
        assertNull(validatedNewerRelease(release("v1.0.9"), "1.0.10"))
        assertNull(validatedNewerRelease(release(), "1.0.10"))
        assertEquals(StableVersion.parse("1.0.10"), StableVersion.parse("1.0.10"))
        listOf("1.0", "v1.0.0", "1.0.0-rc1", "01.0.0", "1.0.0 ", "-1.0.0").forEach {
            assertNull(StableVersion.parse(it))
        }
        assertNotNull(validatedNewerRelease(release("v999999999999999999999.0.0"), "1.0.9"))
    }

    @Test fun rejectsUntrustedOrUnsignedRelease() {
        val candidate = release()
        assertNull(validatedNewerRelease(candidate.copy(draft = true), "1.0.9"))
        assertNull(validatedNewerRelease(candidate.copy(prerelease = true), "1.0.9"))
        assertNull(validatedNewerRelease(candidate.copy(tag = "v1.0.10-beta"), "1.0.9"))
        assertNull(validatedNewerRelease(candidate.copy(pageUrl = "http://github.com/dennismutuku2005/music-now/releases/tag/v1.0.10"), "1.0.9"))
        assertNull(validatedNewerRelease(candidate.copy(pageUrl = "https://evil.example/releases/tag/v1.0.10"), "1.0.9"))
        assertNull(validatedNewerRelease(candidate.copy(assetName = "music-now-v1.0.10-unsigned.apk"), "1.0.9"))
        assertNull(validatedNewerRelease(candidate, "not-a-version"))
    }
}
