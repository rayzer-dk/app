package com.glavtvnext.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class KinoBoxMetadataSearchTest {
    @Test fun originalPublicMetadataSchema(){
        val body="""{"data":{"items":[{"title":{"russian":"Пример","original":"Example"},"year":2024,"description":"Описание","gallery":{"posterUrl":"https://example.org/poster.jpg"}},{"adult":true,"title":{"russian":"Excluded"}}]}}"""
        val rows=parseOriginalFilmMetadata("kinobox",body)
        assertEquals(1,rows.size)
        assertEquals("2024",rows.single().year)
        assertTrue(rows.single().title.contains("Пример"))
        assertEquals("https://example.org/poster.jpg",rows.single().image)
        assertEquals("https://api.kinobox.tv/api/movies/search/?query=The+Matrix",kinoBoxMetadataSearchUrl("The Matrix"))
    }
    @Test fun livePublicSearch(){
        assumeTrue(System.getenv("GLAVTV_KINOBOX_LIVE_TEST")=="1")
        val page=runBlocking{searchKinoBoxMetadata("Матрица",1)}
        assertTrue(page.rows.isNotEmpty())
    }
}
