package com.cloudmint.musicnow

import com.cloudmint.musicnow.data.GitHubRelease
import com.cloudmint.musicnow.ui.UpdatePromptSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdatePromptSessionTest {
    private val release = GitHubRelease("v1.0.10",
        "https://github.com/dennismutuku2005/music-now/releases/tag/v1.0.10",
        "music-now-v1.0.10.apk", false, false)

    @Test fun dismissedReleaseReturnsOnNextLaunchButNotDuringSameLaunch() {
        val prompt = UpdatePromptSession()
        val first = prompt.launch(release)
        assertEquals(release, prompt.release)
        prompt.dismiss()
        assertNull(prompt.release)
        assertNull(prompt.resolveIfCurrent(first, release))
        prompt.launch(release)
        assertEquals(release, prompt.release)
    }

    @Test fun previousLaunchCannotReplaceNewerPrompt() {
        val prompt = UpdatePromptSession()
        val first = prompt.launch(null)
        val second = prompt.launch(release)
        assertEquals(release, prompt.resolveIfCurrent(first, release.copy(tag = "v2.0.0")))
        assertEquals(release, prompt.resolveIfCurrent(second, release))
        assertNull(prompt.resolveIfCurrent(second, null))
    }
}
