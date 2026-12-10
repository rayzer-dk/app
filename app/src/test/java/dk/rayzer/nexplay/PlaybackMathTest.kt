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
    @Test fun folderPath() {
        assertEquals("Movies", joinFolderPath("", "Movies"))
        assertEquals("USB/Movies", joinFolderPath("USB", "Movies"))
        assertEquals("USB", joinFolderPath("USB", ""))
    }
    @Test fun folderMatching() {
        assertTrue(isMediaFilename("Movie.MKV"))
        assertTrue(isMediaFilename("song.flac"))
        assertFalse(isMediaFilename("movie.srt"))
        assertTrue(sameSubtitleStem("Film.MKV", "film.srt"))
        assertFalse(sameSubtitleStem("film2.mkv", "film.srt"))
    }
    @Test fun subtitleTypes() {
        assertEquals("application/x-subrip", subtitleMime("film.SRT"))
        assertEquals("text/x-ssa", subtitleMime("film.ass"))
        assertEquals("text/vtt", subtitleMime("film.vtt"))
        assertNull(subtitleMime("film.exe"))
    }
}
