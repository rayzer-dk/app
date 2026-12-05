package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderNetworkAdapterTest {
 private val t=Track("z3:fixture","Test song","Test artist","","Z3.FM",sourcePage="https://z3.fm/song/123")
 private fun record()=JSONObject().put("version",1).put("source","Z3.FM")
  .put("sourcePage",t.sourcePage).put("title",t.title).put("singer",t.artist)
  .put("url","https://z3.fm/test/audio.mp3").put("playbackAllowed",true)
  .put("downloadUrl","https://z3.fm/test/download.mp3").put("downloadAllowed",false)

 @Test fun permitsExplicitSameProviderAudioWithoutGrantingDownload(){
  val row=ProviderNetworkAdapter.decode(t,record().toString())!!
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertEquals("",row.downloadUrl)
  assertEquals(t.id,row.id)
  assertEquals(t.source,row.source)
 }

 @Test fun onlyExplicitSeparateDownloadIsAccepted(){
  val row=ProviderNetworkAdapter.decode(t,record().put("downloadAllowed",true).toString())!!
  assertTrue(Rules.canSave(row))
  assertEquals("https://z3.fm/test/download.mp3",row.downloadUrl)
  val denied=ProviderNetworkAdapter.decode(t,record().put("downloadAllowed",true).put("downloadUrl","https://outside.example/test.mp3").toString())!!
  assertFalse(Rules.canSave(denied))
 }

 @Test fun downloadOnlyDoesNotRequirePlayableStream(){
  val row=ProviderNetworkAdapter.decode(t,record().put("playbackAllowed",false).put("downloadAllowed",true).toString())!!
  assertFalse(Rules.playable(row))
  assertTrue(Rules.canSave(row))
  assertEquals("",row.uri)
  assertEquals("https://z3.fm/test/download.mp3",row.downloadUrl)
  assertNull(ProviderNetworkAdapter.decode(t,record().put("playbackAllowed",false).put("downloadAllowed",true).put("downloadUrl","https://outside.example/test.mp3").toString()))
 }

 @Test fun rejectsOtherSongAndProviderAndAccessDenial(){
  assertNull(ProviderNetworkAdapter.decode(t,record().put("sourcePage","https://z3.fm/song/999").toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("title","Another song").toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("source","Зайцев.NET").toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("playbackAllowed",false).toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("url","https://outside.example/a.mp3").toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("url","https://z3.fm/test/audio.mp3?token=example").toString()))
  assertNull(ProviderNetworkAdapter.decode(t,record().put("version",2).toString()))
 }

 @Test fun requestKeepsLanguageAndExactSource(){
  val endpoint=ProviderNetworkAdapter.endpoint("https://z3.fm/authorized-api","z3")!!
  val request=ProviderNetworkAdapter.requestUrl(t,endpoint,"uk")
  assertEquals("uk",request.queryParameter("language"))
  assertEquals(t.sourcePage,request.queryParameter("sourcePage"))
  assertNull(ProviderNetworkAdapter.endpoint("https://zaycev.net/authorized-api","z3"))
  assertNull(ProviderNetworkAdapter.endpoint("https://z3.fm/authorized-api?token=example","z3"))
  assertNull(ProviderNetworkAdapter.endpoint("http://z3.fm/authorized-api","z3"))
 }

 @Test fun liveOperationsCannotGrantOneAnother(){
  val row=ProviderNetworkAdapter.decode(t,record().put("downloadAllowed",true).toString())!!
  val play=ProviderNetworkAdapter.onlyOperation(row,ProviderNetworkAdapter.Operation.PLAYBACK)!!
  assertTrue(Rules.playable(play))
  assertFalse(Rules.canSave(play))
  val save=ProviderNetworkAdapter.onlyOperation(row,ProviderNetworkAdapter.Operation.DOWNLOAD)!!
  assertTrue(Rules.canSave(save))
  assertFalse(Rules.playable(save))
  val streamOnly=ProviderNetworkAdapter.decode(t,record().toString())!!
  assertNull(ProviderNetworkAdapter.onlyOperation(streamOnly,ProviderNetworkAdapter.Operation.DOWNLOAD))
  val downloadOnly=ProviderNetworkAdapter.decode(t,record().put("playbackAllowed",false).put("downloadAllowed",true).toString())!!
  assertNull(ProviderNetworkAdapter.onlyOperation(downloadOnly,ProviderNetworkAdapter.Operation.PLAYBACK))
 }

 @Test fun unauthorizedZaycevCatalogueIsNotAPlayableOrDownloadableTrack(){
  val c=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
  val t=Track("zaycev:fixture","Test song","Test artist","","Зайцев.NET",sourcePage="https://zaycev.net/pages/1/123.shtml")
  assertFalse(ProviderNetworkAdapter.hasDownloadCheck(c,t))
  var inspected=false
  val result=ProviderNetworkAdapter.publicPlayback(t){row->
   inspected=true
   assertEquals(t,row)
   PublicTrackStream.Inspection(null,"NO_HTML_AUDIO_SOURCE")
  }
  assertTrue(inspected)
  assertNull(result.track)
  assertEquals("PROVIDER_ACCESS_REQUIRED",result.reason)
  assertEquals("PROVIDER_ACCESS_REQUIRED",ProviderNetworkAdapter.resolveDownload(c,t,"all").reason)
 }

 @Test fun nativeCatalogPreservesIdentityWithoutGrantingAudio(){
  val item=JSONObject().put("title","Song").put("singer","Artist")
   .put("sourcePage","https://zaycev.net/pages/1/123.shtml").put("url","https://zaycev.net/audio.mp3")
  val body=JSONObject().put("version",1).put("source","Зайцев.NET")
   .put("tracks",org.json.JSONArray().put(item).put(JSONObject(item.toString()).put("sourcePage","https://else.example/pages/1/123.shtml")))
   .put("next","next_2")
  val page=ProviderNetworkAdapter.decodeCatalog("zaycev",body.toString())
  val row=page.rows.single()
  assertEquals("zaycev:/pages/1/123.shtml",row.id)
  assertEquals("next_2",page.next)
  assertFalse(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  val request=ProviderNetworkAdapter.catalogUrl("zaycev","https://api.zaycev.net/authorized-catalog","Song & artist","all","ru",page.next)
  assertEquals("Song & artist",request.queryParameter("query"))
  assertEquals("ru",request.queryParameter("language"))
  assertEquals("next_2",request.queryParameter("cursor"))
 }

 @Test fun zaycevNativeMetadataDoesNotGrantThirdPartyPlayback(){
  val item=JSONObject().put("track","Song").put("artistName","Artist")
   .put("sourcePage","https://zaycev.net/pages/1/123.shtml")
   .put("trackImageUrl","https://zaycev.net/cover.jpg")
   .put("constraintRules",JSONObject().put("freemiumPL",true))
  val body=JSONObject().put("version",1).put("source","Зайцев.NET")
   .put("tracks",org.json.JSONArray().put(item))
  val row=ProviderNetworkAdapter.decodeCatalog("zaycev",body.toString()).rows.single()
  assertEquals("Song",row.title)
  assertEquals("Artist",row.artist)
  assertEquals("https://zaycev.net/cover.jpg",row.artwork)
  assertFalse(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  val response=JSONObject(item.toString()).put("version",1).put("source","Зайцев.NET")
   .put("url","https://zaycev.net/audio.mp3")
  assertNull(ProviderNetworkAdapter.decode(row,response.toString()))
  response.put("playbackAllowed",true)
  assertTrue(Rules.playable(ProviderNetworkAdapter.decode(row,response.toString())!!))
  response.put("constraintRules",JSONObject().put("rejectedByPossessor",true))
  assertNull(ProviderNetworkAdapter.decode(row,response.toString()))
 }
}
