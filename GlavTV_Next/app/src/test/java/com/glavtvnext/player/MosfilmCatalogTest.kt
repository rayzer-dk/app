package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class MosfilmCatalogTest{
 @Test fun filmAndPoster(){
    val html="""<a href="/cinema/films/movie/"><img src="/upload/poster.jpg"><h3>Название</h3><span>2023 драма</span></a><a href="https://example.org/cinema/films/fake/">Fake</a>"""
    val row=parseMosfilmCatalog(html).single()
    assertEquals("Название",row.title)
    assertEquals("https://www.mosfilm.ru/upload/poster.jpg",row.image)
    assertEquals(MOSFILM_PAGE,row.mime)
 }
 @Test fun directPublisherVideoOnly(){
    assertEquals("https://www.mosfilm.ru/media/movie.m3u8" to "application/x-mpegURL",mosfilmDirectMedia("""<video><source src="/media/movie.m3u8"></video>""",MOSFILM_URL))
    assertNull(mosfilmDirectMedia("""<iframe src="https://example.org/movie"></iframe><video src="https://example.org/movie.mp4"></video>""",MOSFILM_URL))
 }
}
