package dk.musicday.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReplayGainTest {
    private fun local(vararg tags: Pair<String, String>) = ReplayGain.volume(true, true, tags.asSequence())

    @Test fun parsesTaggedTrackAttenuation() {
        assertEquals(0.5f, local("replaygain_track_gain" to " -6.0206 db "), 0.0001f)
        assertEquals(0.5f, local("REPLAYGAIN_TRACK_GAIN" to "-6.0206"), 0.0001f)
    }

    @Test fun neverBoostsAndCapsKnownPeak() {
        assertEquals(1f, local("REPLAYGAIN_TRACK_GAIN" to "+3 dB", "REPLAYGAIN_TRACK_PEAK" to "0.25"), 0f)
        assertEquals(0.5f, local("REPLAYGAIN_TRACK_GAIN" to "-1 dB", "REPLAYGAIN_TRACK_PEAK" to "2.0"), 0.0001f)
        assertEquals(0.5f, local("REPLAYGAIN_TRACK_GAIN" to "+3 dB", "REPLAYGAIN_TRACK_PEAK" to "2.0"), 0.0001f)
    }

    @Test fun returnsUnityForNextUntaggedTrackAndIgnoresAlbumOnlyTags() {
        assertEquals(0.5f, local("REPLAYGAIN_TRACK_GAIN" to "-6.0206 dB"), 0.0001f)
        assertEquals(1f, local(), 0f)
        assertEquals(1f, local("REPLAYGAIN_ALBUM_GAIN" to "-5 dB", "REPLAYGAIN_TRACK_PEAK" to "1.2"), 0f)
    }

    @Test fun ignoresInvalidValuesAndDoesNotReadTagsWhenNotApplicable() {
        assertEquals(1f, local("REPLAYGAIN_TRACK_GAIN" to "NaN"), 0f)
        assertEquals(1f, local("REPLAYGAIN_TRACK_GAIN" to "-999 dB"), 0f)
        assertEquals(0.5f, local("REPLAYGAIN_TRACK_GAIN" to "-6.0206", "REPLAYGAIN_TRACK_PEAK" to "Infinity"), 0.0001f)
        val tags = sequence<Pair<String, String>> { error("Tags should not be read") }
        assertEquals(1f, ReplayGain.volume(false, true, tags), 0f)
        assertEquals(1f, ReplayGain.volume(true, false, tags), 0f)
    }
}
