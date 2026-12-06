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
 @Test fun audiusUsesOnlyTheExplicitDownloadGrant(){
  fun record(raw:String)=org.json.JSONObject(raw)
  assertTrue(AudiusDownload.permitted(record("""{"downloadable":true}""")))
  assertFalse(AudiusDownload.permitted(record("""{"downloadable":true,"is_downloadable":false}""")))
  assertFalse(AudiusDownload.permitted(record("""{"is_downloadable":true,"download_conditions":{"type":"payment"}}""")))
  assertFalse(AudiusDownload.permitted(record("""{"is_downloadable":"true"}""")))
  val t=Track("audius:ABC","Fixture","Artist","https://api.audius.co/v1/tracks/ABC/stream?app_name=MusicDay","Audius",sourcePage="https://audius.co/artist/song",downloadUrl=requireNotNull(AudiusDownload.url("ABC")),playbackBasis="audius-public-download-v1")
  assertTrue(Rules.canSave(t))
  assertFalse(Rules.canSave(t.copy(downloadUrl=t.uri)))
  assertFalse(Rules.canSave(t.copy(downloadUrl="https://api.audius.co/v1/tracks/OTHER/download?app_name=Sonora")))
  assertFalse(Rules.canSave(t.copy(playbackBasis="")))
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
