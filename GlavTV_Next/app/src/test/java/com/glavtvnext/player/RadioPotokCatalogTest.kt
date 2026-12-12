package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class RadioPotokCatalogTest {
    @Test fun cataloguePreservesStationDataAndRejectsForeignLinks() {
        val html = """<div class="radio-collection">
            <div class="item radio-list-item"><a href="/station/"><img src="/logo.png" alt="Радио Тест"></a><p class="hidden-xs">Музыка</p></div>
            <div class="item radio-list-item"><a href="https://evil.example/station/"><img alt="Fake"></a></div>
            <div class="item radio-list-item"><a href="/radiostations/page-2/"><img alt="Page"></a></div></div>"""
        val row = parseRadioPotokCatalog(html).single()
        assertEquals("Радио Тест", row.title)
        assertEquals("https://radiopotok.ru/station/", row.url)
        assertEquals("https://radiopotok.ru/logo.png", row.image)
        assertEquals("Музыка", row.description)
        assertEquals(RADIOPOTOK_PAGE, row.mime)
        assertTrue(supportsCataloguePaging(radioPotokFeed))
        assertEquals("https://radiopotok.ru/pop", radioPotokPageUrl(2))
        assertEquals("https://radiopotok.ru/kids", radioPotokPageUrl(radioLastPage))
    }

    @Test fun currentNumericStationLinks() {
        val html = """<div><a href="/radio/1323"><img src="/logo.png" alt="Example"></a><a href="/radio/1323">Example FM</a><a href="/radio/85">Second FM</a><a href="/news">News</a></div>"""
        val rows = parseRadioPotokCatalog(html)
        assertEquals(2, rows.size)
        assertEquals("Example FM", rows.first().title)
        assertEquals("https://radiopotok.ru/logo.png", rows.first().image)
        assertEquals("https://radiopotok.ru/radiostations", radioPotokPageUrl(1))
    }

    @Test fun genreRowsKeepTheirLabelsAndRestrictions(){
        val rows=parseRadioPotokCatalog("""<a href="/radio/1"><img alt="Логотип Radio One" src="/logo.png"></a><div data-href="/radio/2"><img alt="Station 18+" src="/logo2.png"></div><a href="/pop">Genre</a>""",2)
        assertEquals(2,rows.size)
        assertEquals("Поп",rows.first().category)
        assertEquals("Radio One",rows.first().title)
        assertTrue(rows.last().ageRestricted)
        assertFalse(radioPotokStationUrl("https://radiopotok.ru/pop"))
        assertEquals(radioLastPage,catalogueLastPage(radioPotokFeed))
        assertTrue(runCatching{parseRadioPotokCatalog("<html></html>",2)}.isFailure)
    }

    @Test fun onlyExplicitHttpsAudioIsPlayable() {
        val station = "https://radiopotok.ru/station/"
        assertEquals("https://radio.example/live.mp3" to "audio/mpeg",
            radioPotokMedia("""<audio><source src="https://radio.example/live.mp3" type="audio/mpeg"></audio>""", station))
        assertNull(radioPotokMedia("""<audio src="http://radio.example/live.mp3"></audio>""", station))
        assertNull(radioPotokMedia("""<script>var stream='https://radio.example/live.mp3'</script>""", station))
        assertFalse(radioPotokStationUrl("https://radiopotok.ru.evil.example/station/"))
    }

    @Test fun cachePreservesResolverType() {
        val row = parseJson("""[{"title":"Radio","url":"https://radiopotok.ru/station/","mime":"$RADIOPOTOK_PAGE"}]""").single()
        assertEquals(RADIOPOTOK_PAGE, row.mime)
    }
}
