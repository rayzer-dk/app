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
    @Test fun rejectsUnknownDomainsAndNonPublicParameters(){
        assertNull(mosfilmPublishedRutube("""<iframe src="https://example.org/play/embed/$id"></iframe>""",page))
        assertNull(mosfilmPublishedRutube("""<iframe src="https://rutube.ru/play/embed/$id?token=example"></iframe>""",page))
        assertNull(mosfilmPublishedRutube("""<script>var stream='https://rutube.ru/video/$id/'</script>""",page))
    }
}
