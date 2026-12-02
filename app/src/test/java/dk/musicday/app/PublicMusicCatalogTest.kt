package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class PublicMusicCatalogTest {
 @Test fun pisniuaMetadataAndPageLinks(){
  val html="""<article><a href="/vykonavtsi/artist/album/song">Пісня — Виконавець</a><a href="/vykonavtsi/artist">Виконавець</a><span>3:15</span><img src="/covers/a.jpg"><audio src="/private.mp3"></audio></article><a href="?page=2">Далі</a>"""
  val result=PublicMusicCatalog.parse("pisniua","new",1,html,"пісня виконавець")
  val row=result.tracks.single()
  assertEquals("Пісня",row.title)
  assertEquals("Виконавець",row.artist)
  assertEquals("3:15",row.durationLabel)
  assertFalse(Rules.playable(row))
  assertEquals("2",result.next)
  assertTrue(PublicMusicCatalog.parse("pisniua","new",1,html,"absent").tracks.isEmpty())
 }
 @Test fun muzportalMetadata(){
  val html="""<article><a href="/ru/123-artist-title.html">Example song</a> Example artist <span>4:20</span></article><a href="/ru/novinki/page/2/">Next</a>"""
  val page=PublicMusicCatalog.parse("muzportal","new",1,html,"")
  assertEquals("Example artist",page.tracks.single().artist)
  assertEquals("2",page.next)
 }
 @Test fun zaycevMetadataAndDeduplication(){
  val row="""<li><a href="/pages/123/456.shtml">Example song</a><a href="/artist/example">Example artist</a><span>02:20</span></li>"""
  val html="<ul>"+row+row+"</ul>"+"""<a href="?page=2">Next</a>"""
  val page=PublicMusicCatalog.parse("zaycev","all",1,html,"")
  assertEquals(1,page.tracks.size)
  assertEquals("Example artist",page.tracks.single().artist)
  assertEquals("2",page.next)
  assertFalse(Rules.canSave(page.tracks.single()))
 }
 @Test fun externalPagesAreNotFollowed(){
  val html="""<article><a href="/ru/123-artist-title.html">Title</a> Artist <span>4:20</span></article><a href="https://evil.example/ru/novinki/page/2/">Next</a>"""
  assertNull(PublicMusicCatalog.parse("muzportal","new",1,html,"").next)
 }
 @Test fun missingLayoutIsReported(){
  try { PublicMusicCatalog.parse("zaycev","new",1,"<html>Unavailable</html>",""); fail("Expected an error") }
  catch(_:java.io.IOException){}
 }
}
