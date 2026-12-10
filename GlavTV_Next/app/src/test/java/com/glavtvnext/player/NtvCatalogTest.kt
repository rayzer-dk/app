package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class NtvCatalogTest{
 @Test fun publicEpisodesAndArtwork(){
  val html="""<a href="/peredacha/svoya_igra/m1/o2" title="Выпуск"><img data-src="https://img.ntv.ru/cover.jpg"></a><a href="/peredacha/svoya_igra/m1/o2/video">Смотреть</a><a href="https://evil.example/peredacha/svoya_igra/m1/o3">Other</a>"""
  val row=parseNtvCatalog(html).single()
  assertEquals(NTV_PAGE,row.mime)
  assertEquals("https://img.ntv.ru/cover.jpg",row.image)
  assertEquals("https://www.ntv.ru/peredacha/svoya_igra/m1/o2",row.url)
 }
 @Test fun explicitPublisherId(){
  assertEquals("123",ntvVideoId("""<meta content="https://www.ntv.ru/exp/video/123" property="ya:ovs:feed_url">"""))
  assertNull(ntvVideoId("""<meta property="ya:ovs:feed_url" content="https://evil.example/exp/video/123">"""))
 }
 @Test fun directAdaptiveMedia(){
  assertEquals("https://video.ntv.ru/a.m3u8" to "application/x-mpegURL",ntvMedia("""<video><file>https://video.ntv.ru/a.mp4</file><hls><![CDATA[https://video.ntv.ru/a.m3u8]]></hls></video>"""))
  assertNull(ntvMedia("<video><hls>https://evil.example/a.m3u8</hls></video>"))
 }
 @Test(expected=IllegalArgumentException::class) fun rejectDtd(){ntvMedia("""<!DOCTYPE video [<!ENTITY x SYSTEM "file:///etc/passwd">]><video>&x;</video>""")}
}
