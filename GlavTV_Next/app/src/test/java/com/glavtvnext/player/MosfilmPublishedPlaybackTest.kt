package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class MosfilmPublishedPlaybackTest {
    private val page="https://www.mosfilm.ru/cinema/films/belyy-tigr/"
    private val id="0123456789abcdef0123456789abcdef"
    @Test fun officialFilmPageCanPublishOrdinaryRutubePlayer(){
        assertEquals("https://rutube.ru/video/$id/",mosfilmPublishedRutube("""<iframe data-src="https://rutube.ru/play/embed/$id"></iframe>""",page))
        assertEquals("https://rutube.ru/video/$id/",mosfilmPublishedRutube("""<a href="https://www.rutube.ru/video/$id/">Смотреть фильм</a>""",page))
    }
    @Test fun actualOriginalModalAttributeAndTrailerSeparation(){
        val trailer="fedcba9876543210fedcba9876543210"
        val body="""<div class="modal-video-player">Трейлер<iframe data-src="https://rutube.ru/play/embed/$trailer/"></iframe></div>
        <div class="modal-video-player"><button data-tab-src="https://rutube.ru/play/embed/$id/">RuTube</button></div>"""
        assertEquals("https://rutube.ru/video/$id/",mosfilmPublishedRutube(body,page))
        assertNull(mosfilmPublishedRutube("""<div class="modal-video-player">Трейлер<iframe data-src="https://rutube.ru/play/embed/$trailer/"></iframe></div>""",page))
    }
    @Test fun livePublisherFullFilmLink(){
        org.junit.Assume.assumeTrue(System.getenv("GLAVTV_MOSFILM_PLAYER_LIVE_TEST")=="1")
        val film="https://www.mosfilm.ru/cinema/films/ispolnenie-zhelaniy/"
        val body=CatalogTransport.get(film){it.host=="www.mosfilm.ru" && it.port==-1}
        val link=mosfilmPublishedRutube(body,film)
        assertNotNull("Publisher did not expose a recognized full-film player",link)
        val video=Video(videoId(film),"Исполнение желаний",requireNotNull(link),mime=RUTUBE_PAGE)
        assertTrue(officialPagePlayback(video))
    }
    @Test fun rejectsUnknownDomainsAndNonPublicParameters(){
        assertNull(mosfilmPublishedRutube("""<iframe src="https://example.org/play/embed/$id"></iframe>""",page))
        assertNull(mosfilmPublishedRutube("""<iframe src="https://rutube.ru/play/embed/$id?token=example"></iframe>""",page))
        assertNull(mosfilmPublishedRutube("""<script>var stream='https://rutube.ru/video/$id/'</script>""",page))
    }
}
