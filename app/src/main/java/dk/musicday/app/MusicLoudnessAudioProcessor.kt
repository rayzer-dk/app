package dk.musicday.app

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(UnstableApi::class)
internal class MusicLoudnessAudioProcessor : BaseAudioProcessor() {
    // The player app thread posts policy; the audio thread alone handles PCM and gain state.
    private class Mode(val enabled: Boolean, val trackId: String?, val boost: Boolean = false, val attenuate: Boolean = true) {
        fun cacheKey() = trackId?.let { "$it|$boost|$attenuate" }
    }
    @Volatile private var requestedMode = Mode(false, null)
    private var currentMode = requestedMode
    private val leveling = AdaptiveLoudness()

    private val knownGains = object : LinkedHashMap<String, Float>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>?) = size > 128
    }

    fun setAdaptive(enabled: Boolean, startNewTrack: Boolean, trackId: String? = null, boost: Boolean = false, attenuate: Boolean = true) {
        if (requestedMode.enabled != enabled || requestedMode.trackId != trackId || requestedMode.boost != boost || requestedMode.attenuate != attenuate || startNewTrack)
            requestedMode = Mode(enabled, trackId, boost, attenuate)
    }

    private fun resetEstimate(rate: Int, channels: Int) {
        val mode = requestedMode
        currentMode = mode
        leveling.reset(rate, channels, if (mode.enabled) mode.cacheKey()?.let { knownGains[it] } else null, mode.boost, mode.attenuate)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..32
        ) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        resetEstimate(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 polls the pipeline with its shared EMPTY_BUFFER before the first
        // decoded frame. BaseAudioProcessor initially uses that same output buffer.
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val mode = requestedMode
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        if (mode !== currentMode) {
            resetEstimate(rate, channels)
        }
        if (!mode.enabled) {
            output.put(inputBuffer)
        } else {
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= inputAudioFormat.bytesPerFrame) {
                val gain = leveling.beginFrame()
                for (channel in 0 until channels) {
                    val sample = inputBuffer.short
                    output.putShort(AdaptiveLoudness.scale(sample, gain))
                    leveling.observe(sample, rate)
                }
            }
            mode.cacheKey()?.let { id -> leveling.settledGain?.let { knownGains[id] = it } }
            // Media3 PCM is frame-aligned; preserve any unexpected trailing bytes unchanged.
            output.put(inputBuffer)
        }
        output.flip()
    }
}
