package dk.musicday.app
import org.junit.Assert.*
import org.junit.Test
class PlaybackFormatsTest{
 @Test fun unsupported(){assertFalse(Rules.supportedAudio("audio/midi","https://example.org/song.mid"));assertFalse(Rules.supportedAudio("audio/x-speex","https://example.org/song.ogg"));assertFalse(Rules.supportedAudio("text/html","https://example.org/song.mp3"))}
 @Test fun supported(){assertTrue(Rules.supportedAudio("audio/ogg","https://example.org/song.oga"));assertTrue(Rules.supportedAudio("audio/mpeg","https://example.org/song.mp3"))}
 @Test fun jamendoPermission(){val t=Track("j","J",uri="https://example.org/stream",source="Jamendo",sourcePage="https://example.org/page");assertFalse(Rules.canSave(t));assertTrue(Rules.canSave(t.copy(downloadUrl="https://example.org/download")))}
}
