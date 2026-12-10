package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoSession
import kotlin.math.roundToInt

/**
 * TOZO 10-band equalizer (`tozo-ble-v1`, docs/tozo/PROTOCOL.md).
 *
 * Presets select firmware preset IDs `0..31` via `SET_SOUND_EFFECT_MODE` (`10 13`).
 * Custom curves write 10 signed gain bytes (0.1 dB steps) + 10 Q bytes (0.1 steps) + `isSave = 1`
 * via `SET_DSP_EQ_10_BAND_GAIN` (`10 0B`).
 */
class TozoBandEq(private val session: TozoSession? = null) : BandEq {
    override val eqBandsHz: List<Int> = BANDS_HZ
    override val eqBaseBands: List<EqBand> = BANDS_HZ.map { EqBand(it, DEFAULT_Q, 0.0) }
    override val eqTuning: EqTuning = EqTuning()
    override val eqRangeDb: Int = RANGE_DB
    override val eqPresetNames: List<String> = PRESETS
    override val eqPresetGains: Map<String, List<Double>> = emptyMap()
    override val eqHasStock: Boolean = true
    override val eqRestoresOnConnect: Boolean = false
    override val eqReportsState: Boolean = false
    override val eqReport: BandEqReport? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val idx = PRESETS.indexOf(name)
        if (idx < 0) return null
        return listOf(TozoSession.frame(0x10, 0x13, idx))
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != BANDS_HZ.size) return null
        return listOf(buildCustomFrame(gains.map { it.toDouble() }, List(BANDS_HZ.size) { DEFAULT_Q }))
    }

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? {
        if (gains.size != BANDS_HZ.size || tune.size != BANDS_HZ.size) return null
        return listOf(buildCustomFrame(gains, tune.map { it.q }))
    }

    private fun buildCustomFrame(gains: List<Double>, qs: List<Double>): ByteArray {
        val payload = IntArray(21)
        for (i in BANDS_HZ.indices) {
            payload[i] = (gains[i] * 10.0).roundToInt().coerceIn(-RANGE_DB * 10, RANGE_DB * 10) and 0xFF
            payload[10 + i] = (qs[i] * 10.0).roundToInt().coerceIn(5, 50) and 0xFF
        }
        payload[20] = 0x01 // isSave = true
        return TozoSession.frame(0x10, 0x0B, *payload)
    }

    companion object {
        private const val RANGE_DB = 6
        private const val DEFAULT_Q = 1.0
        val BANDS_HZ = listOf(20, 50, 100, 200, 400, 800, 1600, 3200, 6400, 12800)
        val PRESETS = listOf(
            "Standard", "Bass +", "Bass -", "Classical", "Dance", "Deep", "Hip-Pop", "Jazz",
            "Latin", "Original", "Symphony", "Pop", "Rock", "Vocal", "Treble +", "Treble -",
            "Electronic", "Blues", "Keyboard", "Piano", "Trumpet", "Heavy Metal", "Anime",
            "Slow Rock", "Podcast", "Relaxing", "Quiet", "Awake", "Crazy", "Folk", "Country", "R&B",
        )
    }
}
