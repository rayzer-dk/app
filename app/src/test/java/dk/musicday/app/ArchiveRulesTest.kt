package dk.musicday.app
import org.junit.Assert.*
import org.junit.Test
class ArchiveRulesTest{
 @Test fun explicitLicenses(){assertEquals("by-sa",Rules.archiveLicense("https://creativecommons.org/licenses/by-sa/4.0/"));assertEquals("cc0",Rules.archiveLicense("https://creativecommons.org/publicdomain/zero/1.0/"));assertNull(Rules.archiveLicense(""));assertNull(Rules.archiveLicense("https://creativecommons.org.example.com/licenses/by/4.0/"))}
 @Test fun audio(){assertTrue(Rules.archiveAudioName("recording.flac"));assertFalse(Rules.archiveAudioName("index.html"));assertFalse(Rules.archiveAudioName("stream.m3u8"))}
 @Test fun saving(){val t=Track("a","A",uri="https://archive.org/download/a/a.mp3",source="Internet Archive",license="by",sourcePage="https://archive.org/details/a",licenseUrl="https://creativecommons.org/licenses/by/4.0/");assertTrue(Rules.canSave(t));assertFalse(Rules.canSave(t.copy(licenseUrl="")));assertFalse(Rules.canSave(t.copy(uri="https://example.org/a.mp3")))}
}
