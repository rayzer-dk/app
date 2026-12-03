package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class Z3RenderedCatalogTest {
 @Test fun mobileMetadataWithoutDirectLink(){
  val html="""<ul><li><img src="/covers/a.jpg" alt="Example Artist — Example Song"><a href="#">Example Song Example Artist</a><span>3:20</span></li></ul>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Artist",row.artist)
  assertEquals("Example Song",row.title)
  assertEquals("3:20",row.duration)
  assertEquals("",row.stream)
 }
 @Test fun importedTrackDoesNotTrustMediaOrExternalLinks(){
  val track=Z3RenderedCatalog.track("Song","Artist","3:20","https://evil.example/song/1","https://evil.example/a.jpg")!!
  assertEquals("",track.uri)
  assertEquals("",track.artwork)
  assertTrue(track.sourcePage.startsWith("https://z3.fm/mp3/search?"))
  assertFalse(Rules.playable(track))
 }
 @Test fun importKeepsExactPublicPage(){
  val track=Z3RenderedCatalog.track("Song","Artist","3:20","https://z3.fm/song/123","")!!
  assertEquals("https://z3.fm/song/123",track.sourcePage)
  assertEquals(Z3Catalog.id("Song","Artist"),track.id)
 }
}
