package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class FirstChannelTest {
 @Test fun catalogOnlyOfficialEpisodes(){
  val rows=parseFirstChannelCatalog("""{"data":[{"href":"/shows/chto-gde-kogda/vypuski/test","title":"Выпуск","img":"https://www.1tv.ru/image.jpg"},{"href":"https://www.1tv.ru.evil.example/shows/chto-gde-kogda/test","title":"Other"}]}""")
  assertEquals(1,rows.size)
  assertEquals(FIRST_CHANNEL_PAGE,rows.single().mime)
 }
 @Test fun explicitPlaylistOnly(){
  assertEquals("https://www.1tv.ru/playlist?admin=false&single=false&sort=none&video_id=123",officialPlaylistUrl("""<a href="/playlist?single=false&amp;video_id=123">Video</a>"""))
  assertNull(officialPlaylistUrl("uid=123"))
 }
 @Test fun adaptiveMediaPreferred(){
  val list="""[{"sources":[{"src":"https://www.1tv.ru/a.mp4","type":"video/mp4"},{"src":"https://www.1tv.ru/a.m3u8","type":"application/x-mpegURL"},{"src":"https://evil.example/a.m3u8","type":"application/x-mpegURL"}]}]"""
  assertEquals("application/x-mpegURL",firstChannelMedia(list)?.second)
  assertNull(firstChannelMedia("""[{"sources":[{"src":"https://evil.example/a.m3u8"}]}]"""))
 }
 @Test fun explicitHtmlVideoOnly(){
  val base="https://www.1tv.ru/shows/chto-gde-kogda/vypuski/test"
  assertEquals("https://www.1tv.ru/media/test.mp4" to "video/mp4",firstChannelHtmlMedia("""<video><source src="/media/test.mp4" type="video/mp4"></video>""",base))
  assertNull(firstChannelHtmlMedia("""<video src="https://evil.example/a.mp4"></video>""",base))
  assertNull(firstChannelHtmlMedia("""<a href="/media/test.mp4">link</a>""",base))
 }
}
