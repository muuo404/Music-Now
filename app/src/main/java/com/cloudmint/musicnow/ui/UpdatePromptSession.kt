package com.cloudmint.musicnow.ui

import com.cloudmint.musicnow.data.GitHubRelease

class UpdatePromptSession {
    private var generation = 0
    var release: GitHubRelease? = null
        private set

    fun launch(cached: GitHubRelease?): Int {
        generation++
        release = cached
        return generation
    }

    fun resolveIfCurrent(launch: Int, candidate: GitHubRelease?): GitHubRelease? {
        if (launch == generation) release = candidate
        return release
    }

    fun dismiss() {
        generation++
        release = null
    }
}
