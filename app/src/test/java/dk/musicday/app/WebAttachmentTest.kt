package dk.musicday.app
import org.junit.Assert.*
import org.junit.Test
class WebAttachmentTest{
 @Test fun ordinaryAudio(){assertTrue(Rules.webAudioAttachment("song.mp3","audio/mpeg","attachment; filename=song.mp3",1000))}
 @Test fun ordinaryBinaryAttachmentRequiresAudioFilename(){assertTrue(Rules.webAudioAttachment("song.mp3","application/octet-stream","attachment; filename=song.mp3",1000));assertFalse(Rules.webAudioAttachment("song.html","application/octet-stream","attachment",1000));assertFalse(Rules.webAudioAttachment("song.mp3","application/octet-stream","inline",1000))}
 @Test fun noStreamExtraction(){assertFalse(Rules.webAudioAttachment("song.mp3","audio/mpeg","inline",1000));assertFalse(Rules.webAudioAttachment("song.html","text/html","attachment",1000));assertFalse(Rules.webAudioAttachment("playlist.m3u8","audio/x-mpegurl","attachment",1000));assertFalse(Rules.webAudioAttachment("song.mp3","audio/mpeg","attachment",300L*1024*1024))}
}
