package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class SourcePresentationTest {
    @Test fun allRegistryEntriesHaveVisual() {
        assertEquals(63,visibleSources(true).map{sourceVisual(it.id)}.size)
        assertEquals(SourceVisual.TV,sourceVisual("domatvnet"))
        assertEquals(SourceVisual.AUDIO,sourceVisual("radiopotok"))
        assertEquals(SourceVisual.SEARCH,sourceVisual("imdb"))
        assertEquals(SourceVisual.VIDEO,sourceVisual("unknown"))
        assertTrue(originalSources.filter{it.ageRestricted}.all{sourceVisual(it.id)==SourceVisual.RESTRICTED})
    }

    @Test fun tileSlotsAndStatusAreStable() {
        val group=CatalogGroup("source:example","Long title","",0,false,"")
        assertEquals("Не подключён",sourceTileStatus(group))
        assertEquals("Нет записей",sourceTileStatus(group.copy(connected=true)))
        assertEquals("42",sourceTileStatus(group.copy(count=42)))
        assertEquals(40f,sourceTitleHeight(1f))
        assertEquals(60f,sourceTitleHeight(1.5f))
        assertEquals(30f,sourceStatusHeight(1.5f))
        assertEquals("18+ · Не подключён",sourceTileStatus(group.copy(ageRestricted=true)))
    }
}
