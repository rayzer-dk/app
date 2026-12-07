package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EasyAppsContractTest {
 private val sample="""[{"id":123,"singer":"Test artist","title":"Test song","duration":"03:21","image":"https://static.hitmcdn.com/covers/test.jpg","url":"https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample"}]"""
 @Test fun knownPublicMp3CanBeSavedWithoutRewriting(){
  val row=EasyAppsCatalog.decode(sample,"ru").single()
  assertEquals("easyapps:ru:123",row.id)
  assertEquals("Test artist",row.artist)
  assertEquals("Test song",row.title)
  assertEquals("03:21",row.durationLabel)
  assertTrue(Rules.playable(row))
  assertTrue(Rules.canSave(row))
  assertEquals(row.uri,row.downloadUrl)
  assertTrue(row.uri.endsWith("data/stream.mp3?u=public-catalog-sample"))
 }
 @Test fun validatesDomainsAndExplicitAccessFlags(){
  val cross=EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz","https://example.org"),"ru").single()
  assertFalse(Rules.playable(cross))
  val denied=EasyAppsCatalog.decode(sample.replace("\"id\":123","\"id\":123,\"playbackAllowed\":false"),"ru").single()
  assertFalse(Rules.playable(denied))
  assertFalse(Rules.canSave(denied))
  val deniedSave=EasyAppsCatalog.decode(sample.replace("\"id\":123","\"id\":123,\"downloadAllowed\":false"),"ru").single()
  assertTrue(Rules.playable(deniedSave))
  assertFalse(Rules.canSave(deniedSave))
  val unknownQuery=EasyAppsCatalog.decode(sample.replace("?u=public-catalog-sample","?key=unknown"),"ru").single()
  assertFalse(Rules.canSave(unknownQuery))
 }
 @Test fun honorsSeparateDownloadWhenProvided(){
  val row=EasyAppsCatalog.decode(sample.replace("\"id\":123","\"id\":123,\"downloadAllowed\":true,\"downloadUrl\":\"https://labs.easyapps.kz/apps/z3/file.mp3\""),"uk").single()
  assertTrue(Rules.canSave(row))
  assertNotEquals(row.uri,row.downloadUrl)
  assertFalse(Rules.canSave(row.copy(downloadUrl="http://labs.easyapps.kz/apps/z3/file.mp3")))
 }
 @Test fun knownCdnCanReturnExtensionlessMediaWithoutGrantingDownload(){
  val row=EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample","https://eu.hitmotop.com/get/music/test-id"),"ru").single()
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertFalse(Rules.playable(EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample","https://eu.hitmotop.com/unrelated/test-id"),"ru").single()))
 }
 @Test fun opaqueProviderMediaPathIsPlaybackCandidateOnly(){
  val row=EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample","https://labs.easyapps.kz/apps/z3/uk/media/123?x=1"),"uk").single()
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertEquals("https://labs.easyapps.kz/apps/z3/uk/media/123?x=1",row.uri)
  assertFalse(Rules.playable(EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample","https://labs.easyapps.kz/outside/123"),"uk").single()))
  assertFalse(Rules.playable(EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample","https://labs.easyapps.kz/apps/z3/uk/catalog.html"),"uk").single()))
  val phpMedia="https://labs.easyapps.kz/apps/z3/uk/stream.php?u=public-catalog-sample"
  val phpRow=EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample",phpMedia),"uk").single()
  assertEquals(phpMedia,phpRow.uri)
  assertTrue(Rules.playable(phpRow))
  assertTrue(Rules.canSave(phpRow))
  assertEquals(phpRow.uri,phpRow.downloadUrl)
  for(untrusted in listOf(phpMedia.replace("stream.php","catalog.php"),phpMedia.replace("labs.easyapps.kz","example.org"),phpMedia.replace("/uk/","/data/"))){
   assertFalse(Rules.playable(EasyAppsCatalog.decode(sample.replace("https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=public-catalog-sample",untrusted),"uk").single()))
  }
 }
 @Test fun responseFormatValidation(){
  assertEquals(1,EasyAppsCatalog.decodeResponse(sample,"text/html","ru").size)
  assertEquals(1,EasyAppsCatalog.decodeResponse("\uFEFF "+sample,"","ru").size)
  assertEquals(1,EasyAppsCatalog.decodeResponse(sample,"application/octet-stream","ru").size)
  assertTrue(EasyAppsCatalog.decodeResponse("[]","application/json","ru").isEmpty())
  for(body in listOf("<html>error</html>","", "{\"error\":true}", "[{}]", "[broken")){
   val result=runCatching{EasyAppsCatalog.decodeResponse(body,"text/html","ru")}
   assertTrue("Unexpected acceptance of non-catalog body",result.exceptionOrNull() is java.io.IOException)
  }
  assertTrue(runCatching{EasyAppsCatalog.decodeResponse(sample,"audio/mpeg","ru")}.exceptionOrNull() is java.io.IOException)
 }
 @Test fun artworkSupportsUkrainianCoverFieldsAndSafeHttpsVariants(){
  val row=EasyAppsCatalog.decode(sample.replace("\"image\":\"https://static.hitmcdn.com/covers/test.jpg\"","\"image\":\"\",\"cover\":{\"url\":\"/apps/z3/uk/covers/123\"}"),"uk").single()
  assertEquals("https://labs.easyapps.kz/apps/z3/uk/covers/123",row.artwork)
  assertEquals("https://static.hitmcdn.com/covers/test.jpg",EasyAppsCatalog.image("http://static.hitmcdn.com/covers/test.jpg","uk"))
  assertEquals("https://static.hitmcdn.com/cover/123",EasyAppsCatalog.image("//static.hitmcdn.com/cover/123","uk"))
  assertEquals("",EasyAppsCatalog.image("https://labs.easyapps.kz/apps/z3/uk/stream.php?u=fixture","uk"))
  assertEquals("",EasyAppsCatalog.image("https://example.org/covers/test.jpg","uk"))
  assertTrue(Rules.canSave(row));assertTrue(Rules.playable(row))
 }
 @Test fun ukrainianCatalogPreservesUkrToneArtworkWithoutChangingAudioGrants(){
  val row=EasyAppsCatalog.decode(sample.replace("https://static.hitmcdn.com/covers/test.jpg","https://ukrtone.com/uploads/posts/fixture.jpg").replace("/data/stream.mp3","/uk/stream.php"),"uk").single()
  assertEquals("https://ukrtone.com/uploads/posts/fixture.jpg",row.artwork)
  assertEquals("https://labs.easyapps.kz/apps/z3/uk/stream.php?u=public-catalog-sample",row.uri)
  assertTrue(Rules.playable(row));assertTrue(Rules.canSave(row));assertEquals(row.uri,row.downloadUrl)
  assertEquals("https://ukrtone.com/uploads/posts/fixture.jpg",EasyAppsCatalog.image("http://ukrtone.com/uploads/posts/fixture.jpg","uk"))
  assertEquals("https://www.ukrtone.com/images/fixture.webp",EasyAppsCatalog.image("//www.ukrtone.com/images/fixture.webp","uk"))
  assertEquals("",EasyAppsCatalog.image("https://ukrtone.com/uploads/posts/fixture.jpg","ru"))
  for(url in listOf("https://ukrtone.com.example.org/image.jpg","https://ukrtone.com:8443/image.jpg","https://ukrtone.com/images/track.mp3","https://user@ukrtone.com/image.jpg","https://ukrtone.com/index.php?do=download&id=1"))
   assertEquals(url,"",EasyAppsCatalog.image(url,"uk"))
 }
 @Test fun languageRoutesAndPagination(){
  assertEquals("/apps/z3/data/popular",EasyAppsCatalog.requestUrl("ru","all",2,"").encodedPath)
  assertEquals("2",EasyAppsCatalog.requestUrl("ru","all",2,"").queryParameter("page"))
  assertEquals("/apps/z3/uk/new/page/3",EasyAppsCatalog.requestUrl("uk","new",3,"").encodedPath)
  val search=EasyAppsCatalog.requestUrl("ru","all",1,"A/B ?")
  assertTrue(search.encodedPath.contains("A%2FB%20%3F"))
  assertEquals("/apps/z3/uk/popular/page/1",EasyAppsCatalog.requestUrl("uk","all",1,"song").encodedPath)
 }
}
