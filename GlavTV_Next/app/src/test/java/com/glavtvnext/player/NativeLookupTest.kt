package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class NativeLookupTest {
    @Test fun imdbJsonLd() {
        val html = """<script type="application/ld+json">{"@type":"Movie","name":"Example","image":"https://m.media-amazon.com/a.jpg","description":"Example description"}</script>"""
        val row = parseImdbTitle(html, "tt1234567").items.single()
        assertEquals("Example", row.title)
        assertEquals("https://www.imdb.com/title/tt1234567/", row.url)
        assertEquals("https://m.media-amazon.com/a.jpg", row.image)
        assertTrue(runCatching { imdbTitleUrl("../evil") }.isFailure)
    }
    @Test fun worldArtMetadata() {
        val html = """<font size="5">Example</font><img src="/img/1/2/3.jpg"><div class="comment_block">Description</div>"""
        val row = parseWorldArtTitle(html, "42", true).items.single()
        assertEquals("https://www.world-art.ru/animation/animation.php?id=42", row.url)
        assertEquals("https://www.world-art.ru/img/1/2/3.jpg", row.image)
        assertEquals("Description", row.description)
    }
    @Test fun tmdbSearchFiltersAdultAndInvalidPoster() {
        val result = parseTmdbSearch("""{"total_pages":3,"results":[{"id":42,"title":"Film","poster_path":"/a.jpg","adult":false},{"id":43,"title":"Restricted","adult":true},{"id":44,"title":"Other","poster_path":"https://evil.test/image"}]}""", 1)
        assertEquals(2, result.items.size)
        assertEquals("https://image.tmdb.org/t/p/w342/a.jpg", result.items.first().image)
        assertEquals("", result.items.last().image)
        assertTrue(result.next)
    }
    @Test fun rutubeCanonicalLinkAndRestriction() {
        val id = "0123456789abcdef0123456789abcdef"
        val result = parseRutubeSearch("""{"next":"https://evil.test","results":[{"id":"$id","title":"Sample","video_url":"https://evil.test","thumbnail_url":"https://pic.rutube.ru/x.jpg"},{"id":"11111111111111111111111111111111","title":"Restricted","is_adult":true}]}""")
        assertEquals("https://rutube.ru/video/$id/", result.items.single().url)
        assertTrue(result.next)
    }
}
