package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class LocalFolderNamesTest {
 @Test fun acceptsTheExpectedLocalAudioAndMp4(){
  for(name in listOf("file.MP3","file.flac","file.ogg","file.opus","file.mp4","file.m4a"))
   assertTrue(name,LocalFolderCatalog.isAudioFile(name,"application/octet-stream"))
  assertTrue(LocalFolderCatalog.isAudioFile("unknown","audio/mpeg"))
 }
 @Test fun avoidsPicturesAndStreamManifests(){
  assertFalse(LocalFolderCatalog.isAudioFile("cover.jpg","image/jpeg"))
  assertFalse(LocalFolderCatalog.isAudioFile("playlist.m3u8","audio/x-mpegurl"))
  assertFalse(LocalFolderCatalog.isAudioFile("list.pls","application/octet-stream"))
  assertFalse(LocalFolderCatalog.isAudioFile("fake.mp3","application/pdf"))
 }
 @Test fun indexNamesAreHumanReadable(){
  assertEquals("Пісня",LocalFolderCatalog.displayTitle(" Пісня.FLAC "))
  assertEquals("song",LocalFolderCatalog.displayTitle("song"))
 }
}
