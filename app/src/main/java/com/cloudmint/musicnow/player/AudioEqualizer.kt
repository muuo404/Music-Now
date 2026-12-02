package com.cloudmint.musicnow.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class EqPreset(val displayName: String, val gainsDb: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("Bass Boost", listOf(5.5f, 3.5f, 0.5f, -0.5f, 1.0f)),
    VOCAL("Vocal", listOf(-2.0f, 0.5f, 4.0f, 3.0f, 0.5f)),
    ROCK("Rock", listOf(4.0f, 2.0f, -1.0f, 2.5f, 4.5f)),
    ELECTRONIC("Electronic", listOf(5.0f, 3.0f, -1.5f, 2.0f, 4.5f)),
    POP("Pop", listOf(-1.0f, 2.5f, 4.0f, 2.0f, -1.0f)),
    LATE_NIGHT("Late Night", listOf(3.0f, 1.5f, 0.0f, 1.5f, 2.5f)),
    CUSTOM("Custom", listOf(0f, 0f, 0f, 0f, 0f))
}

data class EqBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val levelDb: Float
) {
    val label: String
        get() = if (centerFreqHz >= 1000) "${centerFreqHz / 1000} kHz" else "$centerFreqHz Hz"
}

data class EqState(
    val supported: Boolean = false,
    val enabled: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    val minDb: Float = -12f,
    val maxDb: Float = 12f,
    val bands: List<EqBandInfo> = emptyList(),
    val bassBoostStrength: Int = 0 // 0..1000
)

/**
 * Hardware Android AudioFX Equalizer + BassBoost bound to ExoPlayer's audioSessionId.
 */
object AudioEqualizer {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var boundSessionId: Int = 0

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == boundSessionId) return
        release()
        boundSessionId = audioSessionId
        try {
            val eq = Equalizer(0, audioSessionId)
            val range = eq.bandLevelRange
            val minDb = (range[0] / 100f).coerceAtLeast(-15f)
            val maxDb = (range[1] / 100f).coerceAtMost(15f)
            val count = eq.numberOfBands.toInt().coerceAtLeast(0)
            val bands = (0 until count).map { i ->
                val hz = eq.getCenterFreq(i.toShort()) / 1000
                val level = eq.getBandLevel(i.toShort()) / 100f
                EqBandInfo(i, hz, level)
            }
            val prev = _state.value
            eq.enabled = prev.enabled
            equalizer = eq

            val bb = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
            bb?.enabled = prev.enabled && prev.bassBoostStrength > 0
            if (bb != null && bb.strengthSupported) {
                runCatching { bb.setStrength(prev.bassBoostStrength.toShort()) }
            }
            bassBoost = bb

            _state.value = prev.copy(
                supported = count > 0,
                minDb = minDb,
                maxDb = maxDb,
                bands = bands
            )
            if (prev.enabled) {
                applyCurrentBands()
            }
        } catch (_: Exception) {
            _state.value = _state.value.copy(supported = false)
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
        runCatching {
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled && _state.value.bassBoostStrength > 0
        }
        if (enabled) applyCurrentBands()
    }

    fun selectPreset(preset: EqPreset) {
        val cur = _state.value
        val bands = cur.bands
        val updatedBands = bands.mapIndexed { idx, band ->
            val targetGain = if (bands.size <= preset.gainsDb.size) {
                preset.gainsDb.getOrElse(idx) { 0f }
            } else {
                val mapped = (idx.toFloat() / (bands.size - 1).coerceAtLeast(1)) * (preset.gainsDb.size - 1)
                val lo = mapped.toInt().coerceIn(0, preset.gainsDb.lastIndex)
                val hi = (lo + 1).coerceIn(0, preset.gainsDb.lastIndex)
                val frac = mapped - lo
                preset.gainsDb[lo] * (1f - frac) + preset.gainsDb[hi] * frac
            }.coerceIn(cur.minDb, cur.maxDb)
            band.copy(levelDb = targetGain)
        }
        _state.value = cur.copy(preset = preset, enabled = true, bands = updatedBands)
        runCatching { equalizer?.enabled = true }
        applyCurrentBands()
    }

    fun setBandLevel(bandIndex: Int, db: Float) {
        val cur = _state.value
        val clamped = db.coerceIn(cur.minDb, cur.maxDb)
        val updated = cur.bands.map { if (it.index == bandIndex) it.copy(levelDb = clamped) else it }
        _state.value = cur.copy(preset = EqPreset.CUSTOM, enabled = true, bands = updated)
        runCatching {
            equalizer?.enabled = true
            equalizer?.setBandLevel(bandIndex.toShort(), (clamped * 100f).toInt().toShort())
        }
    }

    fun setBassBoost(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.value = _state.value.copy(bassBoostStrength = clamped)
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = _state.value.enabled && clamped > 0
                if (bb.strengthSupported) {
                    bb.setStrength(clamped.toShort())
                }
            }
        }
    }

    private fun applyCurrentBands() {
        val eq = equalizer ?: return
        for (band in _state.value.bands) {
            runCatching {
                eq.setBandLevel(band.index.toShort(), (band.levelDb * 100f).toInt().toShort())
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        boundSessionId = 0
    }
}
