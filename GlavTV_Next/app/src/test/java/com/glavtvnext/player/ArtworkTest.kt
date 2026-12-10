package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class ArtworkTest {
 @Test fun canonicalThumbnail(){
  val url="https://www.youtube.com/watch?v=abcdefghijk"
  assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",youtubeArtwork(url))
  assertEquals("https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg",youtubeArtwork(url,"mqdefault"))
  assertEquals("",youtubeArtwork("https://evil.example/watch?v=abcdefghijk"))
  assertEquals("",youtubeArtwork(url,"other"))
  assertEquals(youtubeArtwork(url),videoArtwork(Video("a","Video",url,mime=YOUTUBE_PAGE)))
 }
}
