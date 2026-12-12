package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class GlobalAndMosfilmTest {
    @Test fun localSearchRespectsGroupAndRestriction() {
        val a = Video("a", "Film A", "https://example.test/a.mp4", sourceId = "mosfilm")
        val b = Video("b", "Film B", "https://example.test/b.mp4", sourceId = "ntv")
        val restricted = a.copy(id = "c", ageRestricted = true)
        assertEquals(listOf(a), globalLocalMatches(listOf(a,b,restricted), "film", "source:mosfilm"))
        assertTrue(globalLocalMatches(listOf(a), "", null).isEmpty())
    }

    @Test fun dispatchOnlyActiveMetadataProviders() {
        assertEquals(listOf("imdb"), metadataSearchProviders("tt1234567", emptySet()))
        assertEquals(listOf("kinopoisk"), metadataSearchProviders("1234", emptySet()))
        assertEquals(listOf("themoviedb"), metadataSearchProviders("Film", setOf("themoviedb")))
        assertTrue(metadataSearchProviders("Film", setOf("unknown")).isEmpty())
    }

    @Test fun mosfilmJsonPageAndPagination() {
        val html = """<a href="/cinema/films/example/"><div class="card-shiny__title">Example</div><div class="card-shiny__bottom"><span>1980</span><span>драма</span></div></a>"""
        val body = org.json.JSONObject().put("content", html).put("totalResult", "20").toString()
        val row = parseMosfilmPage(body).single()
        assertEquals("Example", row.title)
        assertEquals("драма", row.category)
        assertTrue(mosfilmPageUrl(2).endsWith("page=2"))
        assertTrue(supportsCataloguePaging(mosfilmFeed))
        assertTrue(parseMosfilmPage("""{"content":""}""").isEmpty())
    }
}
