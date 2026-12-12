package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class RestrictedSourceTest {
    @Test fun allSixRegistryEntriesRetainRestriction() {
        val ids = setOf("erotixtv", "hentaiz", "pornolab", "prostoporno", "vtraxe", "xnxx")
        assertEquals(ids, originalSources.filter { it.ageRestricted }.map { it.id }.toSet())
        for (id in ids) {
            assertTrue(restrictedSource(id.uppercase()))
            val feed = Feed("Example", "https://example.test/catalog", "JSON", id)
            val video = Video("one", "Test fixture", "https://example.test/test.mp4", sourceId = id)
            assertTrue(feed.withRestriction().ageRestricted)
            assertTrue(video.withRestriction().ageRestricted)
            assertTrue(visibleVideos(listOf(video), false).isEmpty())
            assertTrue(visibleVideos(listOf(video), true).single().ageRestricted)
            assertTrue(catalogGroups(listOf(feed), listOf(video), emptyList(), false).isEmpty())
            assertFalse(canAttachCatalog(originalSources.first { it.id == id }))
        }
    }

    @Test fun cacheImportCannotRemoveRegistryFlag() {
        val rows = parseJson("""[{"title":"Test","url":"https://example.test/test.mp4","sourceId":"xnxx","ageRestricted":false}]""")
        assertTrue(rows.single().ageRestricted)
    }

    @Test fun feedReplacementAndDeduplicationPreserveRestriction() {
        val row = Video("same", "Fixture", "https://example.test/test.mp4")
        val feed = Feed("Example", "https://example.test/catalog", "JSON", "erotixtv")
        val loaded = replaceFeedRows(emptyList(), feed, listOf(row))
        assertTrue(loaded.single().ageRestricted)
        assertTrue(mergeVideos(listOf(row, row.copy(sourceId="hentaiz"))).single().ageRestricted)
        assertTrue(mergeFeedRows(listOf(row, row.copy(sourceId="hentaiz"))).all { it.ageRestricted })
        assertFalse(row.isRestricted())
    }
}
