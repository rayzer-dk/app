package dk.rayzer.nexplay

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.videolan.libvlc.MediaPlayer
import kotlin.math.roundToInt

internal class VlcEqualizer(private val prefs: SharedPreferences) {
    var state by mutableStateOf(EqualizerState(prefs.getBoolean("vlcEqEnabled",false)))
        private set
    private var player: MediaPlayer? = null
    private var effect: MediaPlayer.Equalizer? = null
    fun attach(p: MediaPlayer) {
        detach()
        player = p
        refresh()
    }
    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("vlcEqEnabled",enabled).apply()
        state = EqualizerState(enabled)
        refresh()
    }
    private fun refresh() {
        val p = player ?: return
        if (!state.enabled) {
            runCatching { p.setEqualizer(null) }
            effect = null
            return
        }
        try {
            val eq = MediaPlayer.Equalizer.create()
            val bands = (0 until MediaPlayer.Equalizer.getBandCount()).map { i ->
                val hz = MediaPlayer.Equalizer.getBandFrequency(i).roundToInt()
                val gain = prefs.getInt("vlcEqBand:" + hz,0).coerceIn(-1200,1200)
                check(eq.setAmp(i,gain / 100f))
                EqualizerBand(hz,gain)
            }
            check(bands.isNotEmpty())
            eq.setPreAmp(-(bands.maxOf { it.gain }.coerceAtLeast(0) / 100f))
            p.setEqualizer(eq)
            effect = eq
            state = EqualizerState(true,bands,-1200,1200)
        } catch (_: Exception) { unavailable() }
        catch (_: LinkageError) { unavailable() }
    }
    fun updateBand(index: Int, gain: Int) {
        val eq = effect ?: return
        val p = player ?: return
        if (index !in state.bands.indices) return
        val value = gain.coerceIn(state.min,state.max)
        if (value == state.bands[index].gain) return
        try {
            check(eq.setAmp(index,value / 100f))
            val bands = state.bands.toMutableList()
            bands[index] = bands[index].copy(gain=value)
            eq.setPreAmp(-(bands.maxOf { it.gain }.coerceAtLeast(0) / 100f))
            p.setEqualizer(eq)
            state = state.copy(bands=bands)
        } catch (_: Exception) { unavailable() }
    }
    fun preset(profile: String) {
        state.bands.forEachIndexed { index, band -> updateBand(index, profileGain(profile,band.hz)) }
        save()
    }
    fun save() {
        if (state.bands.isEmpty()) return
        val edit = prefs.edit()
        state.bands.forEach { edit.putInt("vlcEqBand:" + it.hz,it.gain) }
        edit.apply()
    }
    private fun unavailable() {
        runCatching { player?.setEqualizer(null) }
        effect = null
        state = EqualizerState(state.enabled,unavailable=true)
    }
    fun detach() {
        save()
        runCatching { player?.setEqualizer(null) }
        player = null; effect = null
        state = EqualizerState(state.enabled)
    }
}

@Composable
internal fun VlcEqualizerDialog(eq: VlcEqualizer, close: () -> Unit) {
    val state = eq.state
    val dismiss = { eq.save(); close() }
    AlertDialog(onDismissRequest=dismiss,title={Text("Эквалайзер LibVLC")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Включить эквалайзер",Modifier.weight(1f))
                Switch(state.enabled,{eq.setEnabled(it)})
            }
            if (state.enabled && state.bands.isEmpty()) Text(if(state.unavailable) "Эквалайзер недоступен для этого движка." else "Откройте медиафайл.")
            if(state.bands.isNotEmpty()) {
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    listOf("flat" to "Ровно","bass" to "Бас").forEach { (id,title) -> TextButton(onClick={eq.preset(id)}){Text(title)} }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    listOf("voice" to "Голос","treble" to "Высокие").forEach { (id,title) -> TextButton(onClick={eq.preset(id)}){Text(title)} }
                }
                state.bands.forEachIndexed { index, band ->
                    Text("${band.hz} Гц · ${"%.1f".format(band.gain / 100f)} дБ")
                    Slider(band.gain.toFloat(),{eq.updateBand(index,it.roundToInt())},
                        valueRange=state.min.toFloat()..state.max.toFloat(),onValueChangeFinished={eq.save()})
                }
            }
        }},confirmButton={TextButton(onClick=dismiss){Text("Готово")}})
}
