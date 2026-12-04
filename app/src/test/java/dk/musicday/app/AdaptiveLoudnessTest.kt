package dk.musicday.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLoudnessTest {
    @Test fun narrowsDifferencesBetweenLoudAndQuietUntaggedSongsWithoutBoost() {
        val leveling = AdaptiveLoudness()
        leveling.reset(SAMPLE_RATE, 2)
        val quiet = render(leveling, 4_000)
        leveling.reset(SAMPLE_RATE, 2)
        val loud = render(leveling, 16_000)

        assertEquals(4_000, quiet)
        assertTrue("Expected settled output around -17 dBFS, was $loud", loud in 4_600..4_660)
        assertTrue(loud.toDouble() / quiet < 1.2)
    }

    @Test fun neverAmplifiesOrClipsFullScaleAndRetainsGainInSilence() {
        val leveling = AdaptiveLoudness()
        leveling.reset(SAMPLE_RATE, 2)
        val positive = render(leveling, Short.MAX_VALUE)
        val negative = render(leveling, Short.MIN_VALUE)
        assertTrue(positive in 8_185..8_195)
        assertTrue(negative in -8_195..-8_185)
        render(leveling, 0)
        assertEquals(0.25f, leveling.beginFrame(), 0.001f)
    }

    @Test fun resetRestoresUnityAndRecoveryIsSlowerThanAttenuation() {
        val leveling = AdaptiveLoudness()
        leveling.reset(SAMPLE_RATE, 2)
        render(leveling, 16_000)
        val duringQuiet = render(leveling, 4_000, frames = SAMPLE_RATE / 2)
        assertTrue(duringQuiet in 1_200..2_500)
        leveling.reset(SAMPLE_RATE, 2)
        assertEquals(1f, leveling.beginFrame(), 0f)
    }

    @Test fun validUnityReplayGainIsDistinctFromMissingOrInvalidTags() {
        assertNull(ReplayGain.taggedVolume(emptySequence()))
        assertNull(ReplayGain.taggedVolume(sequenceOf("REPLAYGAIN_TRACK_GAIN" to "NaN")))
        val validTag = ReplayGain.taggedVolume(sequenceOf("REPLAYGAIN_TRACK_GAIN" to "+3 dB"))
        assertNotNull(validTag)
        assertEquals(1f, validTag!!, 0f)
    }

    private fun render(leveling: AdaptiveLoudness, sample: Short, frames: Int = SAMPLE_RATE): Int {
        var output = 0
        repeat(frames) {
            val scale = leveling.beginFrame()
            assertTrue(scale in 0f..1f)
            output = (sample * scale).toInt()
            leveling.observe(sample, SAMPLE_RATE)
            leveling.observe(sample, SAMPLE_RATE)
        }
        return output
    }

    private companion object {
        const val SAMPLE_RATE = 8_000
    }
}
