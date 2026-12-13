package com.glavtvnext.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class KinoBdPublicDirectoryTest {
    @Test fun parsesVisibleCardsAndDeduplicatesFilmLinks(){
        val html="""<a href="/film/123">8.2 165◎Пример 2011<img src="/poster.jpg"></a>
            <a href="/film/123">Пример2011 · Фильмы8.2</a>
            <a href="/film/321">8.0◎Другой 2018сериал</a>
            <a href="https://example.org/film/999">Fake2020 · Фильмы9.0</a>
            <a href="/catalog/page/2">2</a>"""
        val result=parseKinoBdPublicDirectory(html,1)
        assertEquals(2,result.rows.size)
        assertEquals("Пример",result.rows.first().title)
        assertEquals("2011",result.rows.first().year)
        assertEquals("8.2",result.rows.first().rating)
        assertEquals("https://kino.is/film/123",result.rows.first().informationUrl)
        assertEquals("https://kino.is/poster.jpg",result.rows.first().image)
        assertTrue(result.next)
        assertFalse(validKinoBdInformationUrl("https://kino.is/film/123?token=x"))
    }
    @Test fun parsesDocumentedJsonFilmSummaries(){
        val response="""{"items":[{"id":123,"name_russian":"Пример","year":2024,"type":"movie","poster_url":"/poster.jpg"},{"id":321,"name_russian":"Excluded","adult":true},{"id":0,"name_russian":"Invalid"}],"pagination":{"total_pages":3}}"""
        val result=parseKinoBdApi(response,1)
        assertEquals(1,result.rows.size)
        assertEquals("Пример",result.rows.single().title)
        assertEquals("https://kino.is/film/123",result.rows.single().informationUrl)
        assertEquals("https://kino.is/poster.jpg",result.rows.single().image)
        assertTrue(result.next)
        assertEquals("https://kino.is/api/catalog?lang=ru&page=2",kinoBdApiUrl(2))
    }
    @Test fun liveDirectory(){
        assumeTrue(System.getenv("GLAVTV_KINOBD_LIVE_TEST")=="1")
        val page=runBlocking{loadKinoBdPublicDirectory(1)}
        assertTrue(page.rows.isNotEmpty())
        assertTrue(page.rows.all{validKinoBdInformationUrl(it.informationUrl)})
    }
}
