package dk.musicday.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class MuzportalPlaybackTest {
 private val page="https://muzportal.net/ru/32635-deewana.html".toHttpUrl()
 private val plain=Track("muzportal:"+page.encodedPath,"Deewana","Shehryar Khan, Hasan Raheem","","Музпортал",sourcePage=page.toString())
 private val card="""<article class="mzk-track-hero" data-id="32635" data-base-title="Deewana" data-base-artist="Shehryar Khan, Hasan Raheem" data-audio-320="/uploads/music/song.mp3"><button data-id="32635" class="mzk-track-play play-btn" aria-label="Слушать Deewana" title="Слушать трек онлайн"></button></article>"""

 @Test fun exactVisiblePlayIsAcceptedButNotDownload(){
  val stream=requireNotNull(PublicMusicCatalog.parseMuzportalStream(plain,card,page))
  assertTrue(Rules.playable(stream))
  assertEquals("https://muzportal.net/uploads/music/song.mp3",stream.uri)
  assertEquals(plain.id,stream.id)
  assertFalse(Rules.canSave(stream))
  assertFalse(Rules.playable(stream.copy(playbackBasis="")))
  assertFalse(Rules.playable(stream.copy(uri="https://example.test/uploads/music/song.mp3")))
 }
 @Test fun refusesWrongMetadataAnotherHostHiddenOrDownloadOnly(){
  for(bad in listOf(
    card.replace("Deewana","Different"),
    card.replace("Hasan Raheem","Different"),
    card.replace("32635","32636"),
    card.replace("button data-id","button disabled data-id"),
    card.replace("Слушать Deewana","Скачать Deewana").replace("Слушать трек онлайн","Скачать трек"),
    card.replace("mzk-track-hero","mzk-related"),
    "<main hidden>"+card+"</main>",
    card.replace("data-audio-320","data-base-file"),
    card.replace("/uploads/music/song.mp3","https://example.test/uploads/music/song.mp3"),
    card.replace("/uploads/music/song.mp3","/uploads/music/song.mp3?token=123"),
    card.replace("/uploads/music/song.mp3","/uploads/other/song.mp3"),
    card+card
  ))assertNull(PublicMusicCatalog.parseMuzportalStream(plain,bad,page))
  assertNull(PublicMusicCatalog.parseMuzportalStream(plain,card,"https://muzportal.net/ru/32636-another.html".toHttpUrl()))
 }
}
