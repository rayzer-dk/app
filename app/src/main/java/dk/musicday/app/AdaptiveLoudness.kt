package dk.musicday.app

import kotlin.math.sqrt

/**
 * Bounded, attenuation-only loudness leveling. Estimates the original RMS in short windows;
 * it never amplifies input, adds audio latency, or changes the number of frames.
 */
internal class AdaptiveLoudness {
    private var windowSamples = 1
    private var samples = 0
    private var squares = 0L
    private var target = 1f
    private var applied = 1f
    private var frameStep = 0f

    fun reset(sampleRate: Int, channels: Int) {
        windowSamples = (sampleRate * channels / 10).coerceAtLeast(1)
        samples = 0
        squares = 0
        target = 1f
        applied = 1f
        frameStep = 0f
    }

    /** One gain per frame avoids changing the stereo image. */
    fun beginFrame(): Float {
        applied = if (frameStep < 0f) {
            (applied + frameStep).coerceAtLeast(target)
        } else {
            (applied + frameStep).coerceAtMost(target)
        }
        return applied
    }

    fun observe(sample: Short, sampleRate: Int) {
        val n = sample.toInt()
        squares += n.toLong() * n
        if (++samples < windowSamples) return
        val rms = sqrt(squares.toDouble() / samples)
        squares = 0
        samples = 0

        // Hold the previous estimate through silence. Apply a quick fade down and a slower
        // recovery so short quiet passages between notes don't pump the volume.
        if (rms < SILENCE_RMS) return
        val desired = (TARGET_RMS / rms).toFloat().coerceIn(MIN_GAIN, 1f)
        if (desired == target) return
        target = desired
        val fadeSeconds = if (target < applied) ATTACK_SECONDS else RELEASE_SECONDS
        frameStep = (target - applied) / (sampleRate * fadeSeconds).coerceAtLeast(1f)
    }

    private companion object {
        const val TARGET_RMS = 4630.0 // Approximately -17 dBFS.
        const val SILENCE_RMS = 184.0 // Approximately -45 dBFS.
        const val MIN_GAIN = 0.25f
        const val ATTACK_SECONDS = 0.25f
        const val RELEASE_SECONDS = 2f
    }
}
