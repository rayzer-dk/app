package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test
class MultsPaginationTest {
    @Test fun currentCatalogueUsesActualItemAnchorsNotRepeatedArtwork(){
        val header="""<img alt="Site logo" title="Site 2026" src="/logo.png">"""
        val a=parseMultsMetadata(header+"""<table><tr><td><a href="?id=1514">Аист</a> (Союзмультфильм, 1956 г.)</td></tr></table>""")
        val b=parseMultsMetadata(header+"""<table><tr><td><a href="/mults/?id=1515">Аистёнок и Пугало</a> (Союзмультфильм, 1970 г.)</td></tr></table>""")
        assertEquals(listOf("Аист"),a.map{it.title})
        assertEquals(listOf("Аистёнок и Пугало"),b.map{it.title})
        assertEquals("1956",a.single().year)
        assertEquals("1970",b.single().year)
    }
}
