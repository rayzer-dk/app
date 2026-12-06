package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class UkrToneCatalogTest {
 private val page="https://ukrtone.com/123-example/"
 private val t=Track("ukrtone:/123-example/","Test song","Test artist","","UKRtone",sourcePage=page)
 @Test fun readsExactPublicAudioAndSeparateDownload(){
  val html="""<main><section><h1>Test artist - Test song</h1><audio controls src="/music/example.mp3"></audio><a href="/index.php?do=download&amp;id=456">Скачати</a></section></main>"""
  val row=UkrToneCatalog.resolvePage(t,html,page)!!
  assertTrue(Rules.playable(row));assertTrue(Rules.canSave(row))
  assertEquals("https://ukrtone.com/music/example.mp3",row.uri)
  assertFalse(Rules.canSave(row.copy(downloadUrl="")))
  assertNull(UkrToneCatalog.resolvePage(t,html.replace("Test song","Other song"),page))
  assertNull(UkrToneCatalog.resolvePage(t,html,"https://ukrtone.com/999-other/"))
  val cross=UkrToneCatalog.resolvePage(t,html.replace("/music/example.mp3","https://example.com/song.mp3"),page)!!
  assertFalse(Rules.playable(cross));assertTrue(Rules.canSave(cross))
 }
 @Test fun downloadOnlyDoesNotBecomeAStream(){
  val row=UkrToneCatalog.resolvePage(t,"""<section><h1>Test artist - Test song</h1><a href="/index.php?do=download&amp;id=456">Скачати</a></section>""",page)!!
  assertFalse(Rules.playable(row));assertTrue(Rules.canSave(row))
 }
 @Test fun catalogUsesPublicPagination(){
  val html="""<main><div><a href="/123-example/"><span>Test artist</span><span>Test song</span></a><span>3:21</span></div><a href="/ukrainska-muzyka/page/2/">2</a></main>"""
  val rows=UkrToneCatalog.parse(html,"https://ukrtone.com/ukrainska-muzyka/","","all",1)
  assertEquals("Test artist",rows.tracks.single().artist);assertEquals("Test song",rows.tracks.single().title);assertEquals("2",rows.next)
 }

 @Test fun publicPlayControlSupportsHeadingWithoutSeparator(){
  val html="""<main><section><h1>Test artist Test song</h1><button title="Слухати" data-src="/music/example.mp3"></button><a href="/index.php?do=download&amp;id=456">Скачати</a></section><a href="/999-other/">Other recording</a></main>"""
  val row=UkrToneCatalog.resolvePage(t,html,page)!!
  assertEquals("https://ukrtone.com/music/example.mp3",row.uri)
  assertTrue(Rules.playable(row));assertTrue(Rules.canSave(row))
  for(markup in listOf(html.replace("title=\"Слухати\"","title=\"Скачати\""),
   html.replace("<button","<button hidden"),html.replace("<button","<button data-preview=\"1\""),
   html.replace("/music/example.mp3","https://evil.example/track.mp3"),
   html.replace("/music/example.mp3","/music/example.mp3?token=sample"))){
   assertFalse(Rules.playable(UkrToneCatalog.resolvePage(t,markup,page)!!))
  }
  assertNull(UkrToneCatalog.resolvePage(t,html.replace("<h1>Test artist Test song</h1>","<h1>Other artist Test song</h1>"),page))
 }
 @Test fun hiddenStandardPlayerIsNotAccepted(){
  val html="""<section><h1>Test artist - Test song</h1><audio hidden controls src="/music/example.mp3"></audio></section>"""
  assertNull(UkrToneCatalog.resolvePage(t,html,page))
 }
 @Test fun downloadControlCannotBeUsedAsAnAudioStream(){
  val html="""<section><h1>Test artist Test song</h1><a download href="/music/example.mp3">Скачати</a></section>"""
  val row=UkrToneCatalog.resolvePage(t,html,page)!!
  assertTrue(Rules.canSave(row));assertFalse(Rules.playable(row))
 }

 @Test fun exactPublicCdnIsAllowedButForeignHostsAreNot(){
  val html="""<section><h1>Test artist - Test song</h1><audio controls src="https://dlapi.ukrtone.com/uk/sample/fixture.mp3"></audio><a download href="https://dlapi.ukrtone.com/uk/sample/fixture.mp3">Скачати</a></section>"""
  val row=UkrToneCatalog.resolvePage(t,html,page)!!
  assertTrue(Rules.playable(row));assertTrue(Rules.canSave(row))
  assertFalse(UkrToneCatalog.trackPage("https://dlapi.ukrtone.com/123-example/")!=null)
  for(host in listOf("evil.example","dlapi.ukrtone.com.evil.example","other.ukrtone.com")){
   assertNull(UkrToneCatalog.resolvePage(t,html.replace("dlapi.ukrtone.com",host),page))
  }
 }
 @Test fun full206WithCombinedMimeIsAcceptedButPartialOrMarkupIsNot(){
  assertEquals(6850890L,UkrToneCatalog.completeLength(206,"bytes 0-6850889/6850890",6850890L))
  assertEquals(8751407L,UkrToneCatalog.completeLength(206,"bytes 0-8751406/8751407",8751407L))
  assertEquals(120L,UkrToneCatalog.completeLength(200,null,120L))
  assertNull(UkrToneCatalog.completeLength(206,"bytes 0-63/6850890",64))
  assertNull(UkrToneCatalog.completeLength(206,"bytes 100-199/200",100))
  assertNull(UkrToneCatalog.completeLength(206,"bytes 0-99/100",99))
  assertNull(UkrToneCatalog.completeLength(403,null,100))
  val mp3=byteArrayOf(255.toByte(),251.toByte(),144.toByte(),0)
  assertTrue(UkrToneCatalog.attachmentMp3("audio/mpeg, application/octet-stream","attachment",mp3))
  assertFalse(UkrToneCatalog.attachmentMp3("audio/mpeg, application/octet-stream",null,mp3))
  assertFalse(UkrToneCatalog.attachmentMp3("audio/mpeg, text/html","attachment",mp3))
  assertFalse(UkrToneCatalog.attachmentMp3("audio/mpeg, application/octet-stream","attachment","<html>refused</html>".toByteArray()))
 }

 @Test fun resolvesObservedCustomPlayerWithoutGuessingFileId(){
  val html="""<article><div class="song-main-content"><h1>Test artist- Test song</h1><div class="track-player-box" data-audio-src="/index.php?do=download&amp;id=456"><button class="track-player-toggle" type="button"><i class="fas fa-play"></i></button><a class="track-player-download" download href="/index.php?do=download&amp;id=456">Скачати</a></div></div><a href="/999-other/">Other recording</a></article>"""
  val row=UkrToneCatalog.resolvePage(t,html,page)!!
  assertTrue(Rules.playable(row));assertTrue(Rules.canSave(row))
  assertEquals("https://ukrtone.com/index.php?do=download&id=456",row.uri)
  assertEquals(row.uri,row.downloadUrl)
  assertFalse(Rules.playable(UkrToneCatalog.resolvePage(t,html.replace("<button","<button disabled"),page)!!))
  assertFalse(Rules.playable(UkrToneCatalog.resolvePage(t,html.replace("data-audio-src=","data-other="),page)!!))
 }
}
