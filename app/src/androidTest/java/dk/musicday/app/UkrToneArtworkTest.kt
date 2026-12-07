package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UkrToneArtworkTest {
 private val page="https://ukrtone.com/ukrainska-muzyka/"
 private fun card(id:Int,artist:String,title:String,art:String)="""<div class="track-card">
 $art
 <a href="/$id-song-$id.html"><span class="track-artist">$artist</span> - <span class="track-title">$title</span></a>
 <span>03:20</span></div>"""
 @Test fun lazyImagesWithoutAltAreBoundToTheirOwnTrack(){
  val html=card(123,"Artist","Song","""<img class="track-cover" src="/images/noimage.png" data-original="/uploads/posts/song.jpg">""")+
   card(456,"Other","Second","""<img class="track-cover" data-src="/uploads/posts/other.webp">""")
  val rows=UkrToneCatalog.parse(html,page,"","all",1).tracks
  assertEquals(2,rows.size)
  assertEquals("https://ukrtone.com/uploads/posts/song.jpg",rows[0].artwork)
  assertEquals("https://ukrtone.com/uploads/posts/other.webp",rows[1].artwork)
 }
 @Test fun backgroundCoversAndSrcsetAreRecognizedWithoutAudioChanges(){
  val html=card(123,"Artist","Song","""<div class="track-cover" style="background-image:url('/uploads/posts/song.jpg')"></div>""")+
   card(456,"Other","Second","""<img class="track-cover" data-srcset="/uploads/posts/other.webp 320w, /uploads/posts/large.webp 640w">""")
  val rows=UkrToneCatalog.parse(html,page,"","all",1).tracks
  assertEquals("https://ukrtone.com/uploads/posts/song.jpg",rows[0].artwork)
  assertEquals("https://ukrtone.com/uploads/posts/other.webp",rows[1].artwork)
  assertTrue(rows.all{it.uri.isBlank()&&!Rules.canSave(it)})
 }
 @Test fun detailPageArtworkDoesNotRequirePlaybackOrDownloadGrant(){
  val url="https://ukrtone.com/123-song.html"
  val track=Track("ukrtone:/123-song.html","Song","Artist","","UKRtone",sourcePage=url)
  val html="""<html><head><meta property="og:title" content="Artist - Song"><meta property="og:image" content="https://ukrtone.com/uploads/posts/song.jpg"></head><body><article><h1>Artist - Song</h1><p>Release information</p></article></body></html>"""
  assertEquals("https://ukrtone.com/uploads/posts/song.jpg",UkrToneCatalog.artworkFromPage(track,html,url))
  assertNull(UkrToneCatalog.resolvePage(track,html,url))
  assertEquals("",UkrToneCatalog.artworkFromPage(track,html.replace("Artist - Song","Other - Recording"),url))
  assertEquals("",UkrToneCatalog.artworkFromPage(track,html,"https://ukrtone.com/999-other.html"))
 }
 @Test fun artworkCacheDoesNotErasePlaybackOrFavoriteState(){
  val c=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
  val db=Library.of(c)
  val dao=db.dao()
  val id="ukrtone:artwork-test-"+java.util.UUID.randomUUID()
  val t=Track(id,"Song","Artist","","UKRtone",sourcePage="https://ukrtone.com/123-song.html")
  val cover="https://ukrtone.com/uploads/posts/song.jpg"
  val resolved=t.copy(uri="https://dlapi.ukrtone.com/song.mp3",favorite=true)
  try{
   dao.put(resolved)
   dao.rememberArtwork(t,cover)
   val saved=requireNotNull(dao.track(id))
   assertEquals(resolved.uri,saved.uri)
   assertTrue(saved.favorite)
   assertEquals(cover,saved.artwork)
   dao.remember(resolved)
   assertEquals(cover,dao.track(id)?.artwork)
   assertEquals(cover,t.withLibraryState(saved).artwork)
  }finally{db.openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id=?",arrayOf(id))}
 }
 @Test fun placeholdersUnrelatedAndForeignImagesAreRejected(){
  val html=card(123,"Artist","Song","""<img class="track-cover" alt="Different - Recording" src="/uploads/posts/wrong.jpg"><img src="/images/logo.png"><img src="https://unknown.example/cover.jpg">""")+
   card(456,"Other","Second","""<img class="track-cover" src="/uploads/posts/other.jpg">""")
  val rows=UkrToneCatalog.parse(html,page,"","all",1).tracks
  assertEquals("",rows[0].artwork)
  assertEquals("https://ukrtone.com/uploads/posts/other.jpg",rows[1].artwork)
 }
}
