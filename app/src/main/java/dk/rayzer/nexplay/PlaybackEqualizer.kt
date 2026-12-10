package dk.rayzer.nexplay

import android.content.SharedPreferences
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class EqualizerBand(val hz: Int, val gain: Int)
internal data class EqualizerState(
    val enabled: Boolean,
    val bands: List<EqualizerBand> = emptyList(),
    val min: Int = -1500,
    val max: Int = 1500,
    val unavailable: Boolean = false
)
internal class PlaybackEqualizer(private val prefs: SharedPreferences) {
    private val mutable = MutableStateFlow(EqualizerState(prefs.getBoolean("eqEnabled", false)))
    val state = mutable.asStateFlow()
    private var effect: Equalizer? = null
    private var attachedId = 0
    private var lastId = 0
    private var active = false

    fun refresh(session: Int, hasAudio: Boolean) {
        lastId = session
        active = hasAudio
        if (!mutable.value.enabled || !hasAudio || session <= 0) { releaseEffect(); return }
        if (effect != null && attachedId == session) return
        releaseEffect()
        try {
            val eq = Equalizer(0, session)
            effect = eq
            attachedId = session
            val range = eq.bandLevelRange
            val count = eq.numberOfBands.toInt()
            check(count > 0 && range[0] < range[1])
            val bands = (0 until count).map { index ->
                val hz = eq.getCenterFreq(index.toShort()) / 1000
                val gain = prefs.getInt("eqBand:" + hz, 0).coerceIn(range[0].toInt(), range[1].toInt())
                eq.setBandLevel(index.toShort(), gain.toShort())
                EqualizerBand(hz, gain)
            }
            check(eq.setEnabled(true) == AudioEffect.SUCCESS)
            mutable.value = EqualizerState(true, bands, range[0].toInt(), range[1].toInt())
        } catch (_: Exception) {
            releaseEffect()
            mutable.value = EqualizerState(true, unavailable = true)
        }
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("eqEnabled", enabled).apply()
        mutable.value = EqualizerState(enabled)
        refresh(lastId, active)
    }

    fun updateBand(index: Int, gain: Int) {
        val eq = effect ?: return
        val current = mutable.value
        if (index !in current.bands.indices) return
        val clamped = gain.coerceIn(current.min, current.max)
        if (clamped == current.bands[index].gain) return
        try {
            eq.setBandLevel(index.toShort(), clamped.toShort())
            val bands = current.bands.toMutableList()
            bands[index] = bands[index].copy(gain = clamped)
            mutable.value = current.copy(bands = bands)
        } catch (_: Exception) { releaseEffect(); mutable.value = EqualizerState(true, unavailable = true) }
    }

    fun preset(profile: String) {
        mutable.value.bands.forEachIndexed { index, band -> updateBand(index, profileGain(profile, band.hz)) }
        save()
    }

    fun save() {
        val edit = prefs.edit()
        mutable.value.bands.forEach { edit.putInt("eqBand:" + it.hz, it.gain) }
        edit.apply()
    }

    private fun releaseEffect() {
        effect?.let { runCatching { it.release() } }
        effect = null
        attachedId = 0
        if (mutable.value.bands.isNotEmpty() || mutable.value.unavailable)
            mutable.value = EqualizerState(mutable.value.enabled)
    }

    fun close() { active = false; lastId = 0; releaseEffect() }
}
