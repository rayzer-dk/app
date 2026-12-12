package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class ProviderMetadataTest {
    @Test fun rezkaCard() {
        val html = """<div class="b-content__inline_item"><i class="entity">Фильм</i><span class="info">7.5</span><div class="b-content__inline_item-link"><a href="/film">Пример</a><div>2024, Дания, Драма</div></div></div>"""
        val row = parseProviderMetadata("hdrezka", html).single()
        assertEquals("Пример", row.title)
        assertEquals("2024", row.year)
        assertEquals("Драма", row.genre)
        assertEquals("7.5", row.rating)
    }
    @Test fun filmixCard() {
        val html = """<article class="shortstory"><h2 class="name">Film</h2><div class="origin-name">Original</div><span class="rateinf ratePos">3</span><span class="rateinf rateNeg">1</span><a itemprop="genre">Drama</a><a itemprop="copyrightYear">2024</a><div class="quality">HD</div></article>"""
        val row = parseProviderMetadata("filmix", html).single()
        assertEquals("Film / Original", row.title)
        assertEquals("7.5", row.rating)
        assertEquals("HD", row.quality)
    }
    @Test fun zonaJson() {
        val row = parseProviderMetadata("zona", """[{"name":"Film","originalName":"Original","year":2024,"genres":["Drama"],"zonaRating":8,"stream":"https://example.test/a"}]""").single()
        assertEquals("Film / Original", row.title)
        assertEquals("Drama", row.genre)
        assertEquals("8", row.rating)
        assertFalse(row.toString().contains("https://"))
    }
    @Test fun filmix2Json() {
        val row = parseProviderMetadata("filmix2", """[{"title":"Film","original_title":"Original","countries":["Denmark"],"categories":["Drama"],"year":2024,"quality":"HD","rating":7},null,{"title":""}]""").single()
        assertEquals("Film / Original", row.title)
        assertEquals("Drama", row.genre)
        assertEquals("2024", row.year)
    }
    @Test fun unknownProviderAndInvalidJsonFail() {
        assertTrue(runCatching { parseProviderMetadata("unknown", "[]") }.isFailure)
        assertTrue(runCatching { parseProviderMetadata("zona", "{}") }.isFailure)
        assertTrue(parseProviderMetadata("filmix2", """[{"title":null}]""").isEmpty())
    }
}
