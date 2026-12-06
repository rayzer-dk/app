package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogDownloadVisibilityTest {
 @Test fun remoteUnavailableTrackKeepsDownloadIconWithoutGrantingAccess(){
  assertEquals(TrackRowAction.UNAVAILABLE,TrackRowAction.forTrack(false,false,true))
  assertEquals(TrackRowAction.DOWNLOAD,TrackRowAction.forTrack(true,false,true))
  assertEquals(TrackRowAction.CHECK_DOWNLOAD,TrackRowAction.forTrack(false,true,true))
  assertEquals(TrackRowAction.HIDDEN,TrackRowAction.forTrack(false,false,false))
 }
 @Test fun onlyExplicitlyLicensedCatalogAudioCanBeSaved(){
  val license="https://creativecommons.org/licenses/by/4.0/"
  val row=Track("pisniua:/vykonavtsi/artist/album/song/","Song","Artist","https://pisniua.com/audio/song.mp3","PisniUA",license="by",sourcePage="https://pisniua.com/vykonavtsi/artist/album/song/",licenseUrl=license)
  assertTrue(Rules.canSave(row))
  assertFalse(Rules.canSave(row.copy(licenseUrl="")))
  assertFalse(Rules.canSave(row.copy(license="cc0")))
  assertFalse(Rules.canSave(row.copy(uri="https://example.org/song.mp3")))
  assertFalse(Rules.canSave(row.copy(uri="https://pisniua.com/audio/song.m3u8")))
  assertFalse(Rules.canSave(row.copy(id="pisniua:other-song")))
  val listenOnly=Track("muzportal:/ru/123-song.html","Song","Artist","https://muzportal.net/uploads/music/song.mp3","Музпортал",sourcePage="https://muzportal.net/ru/123-song.html",playbackBasis="muzportal-public-listen")
  assertFalse(Rules.canSave(listenOnly))
 }
}
