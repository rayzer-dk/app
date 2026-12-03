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
}
