package com.cloudmint.musicnow.model

import androidx.compose.runtime.Immutable

enum class LyricSyncType {
    NONE,
    LINE,
    WORD
}

enum class LyricProvider(val displayName: String, val syncLabel: String) {
    UNISON_RICH("Unison", "Syllable"),
    UNISON_WORD("Unison", "Word"),
    UNISON_SYNCED("Unison", "Synced"),
    LRCLIB_SYNCED("LRCLib", "Synced"),
    UNISON_PLAIN("Unison", "Plain"),
    LRCLIB_PLAIN("LRCLib", "Plain"),
    YOUTUBE_PLAIN("YouTube Music", "Plain")
}

@Immutable
data class LyricPart(
    val startMs: Int,
    val durationMs: Int,
    val text: String,
    val isBg: Boolean = false
) {
    val endMs: Int get() = startMs + durationMs
}

@Immutable
data class LyricLine(
    val startMs: Int,
    val durationMs: Int,
    val text: String,
    val parts: List<LyricPart> = emptyList(),
    val agent: String? = null,
    val isInstrumental: Boolean = false
) {
    val endMs: Int get() = startMs + durationMs
}

@Immutable
data class LyricsData(
    val lines: List<LyricLine>,
    val sync: LyricSyncType,
    val provider: LyricProvider,
    val songwriters: List<String> = emptyList(),
    val creditName: String? = null
)
