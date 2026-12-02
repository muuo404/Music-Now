package com.cloudmint.musicnow.data

import java.math.BigInteger

data class StableVersion(val major: BigInteger, val minor: BigInteger, val patch: BigInteger) : Comparable<StableVersion> {
    override fun compareTo(other: StableVersion): Int = compareValuesBy(this, other,
        StableVersion::major, StableVersion::minor, StableVersion::patch)

    companion object {
        private val pattern = Regex("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$")

        fun parse(value: String?): StableVersion? {
            val match = value?.let(pattern::matchEntire) ?: return null
            return StableVersion(BigInteger(match.groupValues[1]), BigInteger(match.groupValues[2]), BigInteger(match.groupValues[3]))
        }
    }
}

data class GitHubRelease(
    val tag: String,
    val pageUrl: String,
    val assetName: String,
    val draft: Boolean,
    val prerelease: Boolean
)

fun validatedNewerRelease(release: GitHubRelease, installedVersion: String?): GitHubRelease? {
    val current = StableVersion.parse(installedVersion) ?: return null
    if (!isValidRelease(release)) return null
    val available = StableVersion.parse(release.tag.removePrefix("v")) ?: return null
    return release.takeIf { available > current }
}

fun isValidRelease(release: GitHubRelease): Boolean {
    if (!release.tag.startsWith("v")) return false
    if (StableVersion.parse(release.tag.removePrefix("v")) == null) return false
    if (release.draft || release.prerelease) return false
    if (release.pageUrl != "https://github.com/dennismutuku2005/music-now/releases/tag/${release.tag}") return false
    return release.assetName == "music-now-${release.tag}.apk"
}
