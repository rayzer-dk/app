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
    private class Mode(val enabled: Boolean)
    @Volatile private var requestedMode = Mode(false)
    private var currentMode = requestedMode
    private val leveling = AdaptiveLoudness()

    fun setAdaptive(enabled: Boolean, startNewTrack: Boolean) {
        if (requestedMode.enabled != enabled || startNewTrack) requestedMode = Mode(enabled)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..32
        ) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        leveling.reset(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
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
            currentMode = mode
            leveling.reset(rate, channels)
        }
        if (!mode.enabled) {
            output.put(inputBuffer)
        } else {
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= inputAudioFormat.bytesPerFrame) {
                val gain = leveling.beginFrame()
                for (channel in 0 until channels) {
                    val sample = inputBuffer.short
                    output.putShort((sample * gain).toInt().toShort())
                    leveling.observe(sample, rate)
                }
            }
            // Media3 PCM is frame-aligned; preserve any unexpected trailing bytes unchanged.
            output.put(inputBuffer)
        }
        output.flip()
    }
}
