package dk.rayzer.nexplay
import org.junit.Assert.*
import org.junit.Test
class PlaybackMathTest {
    @Test fun seekBounds() {
        assertEquals(0L, seekTarget(100, -500, 1000))
        assertEquals(1000L, seekTarget(900, 500, 1000))
        assertEquals(400L, seekTarget(300, 100, 1000))
    }
    @Test fun progressPolling() {
        assertTrue(shouldPollProgress(true, true, false))
        assertFalse(shouldPollProgress(false, true, false))
        assertFalse(shouldPollProgress(true, false, false))
        assertFalse(shouldPollProgress(true, true, true))
    }
    @Test fun holdSpeedValidation() {
        assertEquals(2f,validHoldSpeed(2f),0f);assertEquals(1.5f,validHoldSpeed(1.5f),0f);assertEquals(3f,validHoldSpeed(3f),0f);assertEquals(5f,validHoldSpeed(5f),0f);assertEquals(2f,validHoldSpeed(0f),0f);assertEquals(2f,validHoldSpeed(Float.NaN),0f);assertEquals("1,5×",speedLabel(1.5f));assertEquals("5×",speedLabel(5f))
    }
    @Test fun seekZones() {
        assertEquals(-1, seekSide(10f,100f)); assertEquals(0,seekSide(50f,100f)); assertEquals(1,seekSide(90f,100f)); assertEquals(0,seekSide(0f,0f))
    }
    @Test fun networkRouting() {
        assertEquals("media3", networkEngine("https", true, false, false))
        assertEquals("media3", networkEngine("rtsp", true, false, true))
        assertEquals("vlc", networkEngine("smb", true, false, true))
        assertNull(networkEngine("smb", true, false, false))
        assertNull(networkEngine("smb", true, true, true))
        assertNull(networkEngine("http", true, false, true))
        assertNull(networkEngine("https", false, false, true))
        assertNull(networkEngine("file", true, false, true))
    }
    @Test fun equalizerProfiles() {
        assertEquals(450, profileGain("bass", 100))
        assertEquals(0, profileGain("bass", 1000))
        assertEquals(300, profileGain("voice", 1000))
        assertEquals(350, profileGain("treble", 8000))
        assertEquals(0, profileGain("flat", 100))
    }
    @Test fun folderPath() {
        assertEquals("Movies", joinFolderPath("", "Movies"))
        assertEquals("USB/Movies", joinFolderPath("USB", "Movies"))
        assertEquals("USB", joinFolderPath("USB", ""))
    }
    @Test fun folderMatching() {
        assertTrue(isMediaFilename("Movie.MKV"))
        assertTrue(isMediaFilename("song.flac"))
        for (name in listOf("iPhone.MOV","camera.MTS","old.DIVX","old.RM","audio.AIFF","film.MXF","sound.DTS")) assertTrue(name,isMediaFilename(name))
        assertFalse(isMediaFilename("movie.srt"))
        assertTrue(sameSubtitleStem("Film.MKV", "film.srt"))
        assertFalse(sameSubtitleStem("film2.mkv", "film.srt"))
    }
    @Test fun genericDocumentMediaInCorrectTabs() {
        assertTrue(matchesMediaType("Camera.MTS", "application/octet-stream", "video"))
        assertTrue(matchesMediaType("Music.FLAC", "application/octet-stream", "audio"))
        assertFalse(matchesMediaType("Music.FLAC", "application/octet-stream", "video"))
        assertFalse(matchesMediaType("Camera.MTS", "application/octet-stream", "audio"))
    }
    @Test fun explicitMediaMimeTakesPrecedence() {
        assertTrue(matchesMediaType("track.mp4", "audio/mp4", "audio"))
        assertFalse(matchesMediaType("track.mp4", "audio/mp4", "video"))
        assertTrue(matchesMediaType("movie", "video/x-matroska", "video"))
        assertFalse(matchesMediaType("movie.srt", "application/octet-stream", "audio"))
    }
    @Test fun subtitleTypes() {
        assertEquals("application/x-subrip", subtitleMime("film.SRT"))
        assertEquals("text/x-ssa", subtitleMime("film.ass"))
        assertEquals("text/vtt", subtitleMime("film.vtt"))
        assertNull(subtitleMime("film.exe"))
    }
}
