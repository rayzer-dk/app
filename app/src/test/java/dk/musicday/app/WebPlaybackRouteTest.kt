package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class WebPlaybackRouteTest {
 @Test fun exactTrackPages(){
  val z3=Track("z3:1","Title","Artist","","Z3.FM",sourcePage="https://z3.fm/song/123")
  val zaycev=Track("zaycev:1","Title","Artist","","Зайцев.NET",sourcePage="https://zaycev.net/pages/123/12345.shtml")
  assertEquals(z3.sourcePage,WebPlaybackRoute.trackPage(z3))
  assertEquals(zaycev.sourcePage,WebPlaybackRoute.trackPage(zaycev))
  assertTrue(WebPlaybackRoute.trackPage(z3.copy(sourcePage="https://z3.fm/"))!!.contains("/mp3/search?"))
  assertNull(WebPlaybackRoute.trackPage(zaycev.copy(sourcePage="https://evil.example/pages/123/12345.shtml")))
  assertNull(WebPlaybackRoute.trackPage(z3.copy(title="",artist="",sourcePage="https://z3.fm/")))
 }
 @Test fun restrictNavigationToSource(){
  assertNotNull(WebPlaybackRoute.trusted("https://m.z3.fm/song/123","z3"))
  assertNotNull(WebPlaybackRoute.trusted("https://ru.zaycev.net/pages/123/12345.shtml","zaycev"))
  for(url in listOf("http://z3.fm/song/123","https://z3.fm.evil.example/","https://z3.fm:444/","https://user@z3.fm/","file:///tmp/1"))assertNull(WebPlaybackRoute.trusted(url,"z3"))
  assertNull(WebPlaybackRoute.trusted("https://zaycev.net/","z3"))
 }
}
