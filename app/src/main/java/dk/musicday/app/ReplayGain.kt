package dk.musicday.app

import kotlin.math.min
import kotlin.math.pow

/** Track ReplayGain only; no automatic measurement, digital boost, or device volume changes. */
internal object ReplayGain {
    private val gainPattern = Regex("""([+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+))(?:\s*dB)?""", RegexOption.IGNORE_CASE)

    fun volume(enabled: Boolean, local: Boolean, tags: Sequence<Pair<String, String>>): Float =
        if (enabled && local) taggedVolume(tags) ?: 1f else 1f

    fun taggedVolume(tags: Sequence<Pair<String, String>>): Float? {
        var gainDb: Double? = null
        var peak: Double? = null
        for ((key, value) in tags) {
            when {
                key.equals("REPLAYGAIN_TRACK_GAIN", ignoreCase = true) && gainDb == null -> {
                    gainDb = gainPattern.matchEntire(value.trim())?.groupValues?.get(1)
                        ?.toDoubleOrNull()?.takeIf { it.isFinite() && it in -100.0..100.0 }
                }
                key.equals("REPLAYGAIN_TRACK_PEAK", ignoreCase = true) && peak == null -> {
                    peak = value.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 100.0 }
                }
            }
        }
        val gain = gainDb ?: return null
        val attenuation = 10.0.pow(min(gain, 0.0) / 20.0)
        val ceiling = peak?.let { if (it > 1.0) 1.0 / it else 1.0 } ?: 1.0
        return min(attenuation, ceiling).toFloat()
    }
}
