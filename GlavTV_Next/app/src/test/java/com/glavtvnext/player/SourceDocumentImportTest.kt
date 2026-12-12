package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class SourceDocumentImportTest {
    @Test fun originalYohohoDescriptionFieldsOnly(){
        val json="""{"videocdn":{"translate":"Studio A","quality":"1080p","iframe":"https://example.test/embedded"},"trailer":{"translate":"Original","quality":"720p"},"iframe":{"translate":"Ignored","quality":"HD"},"other":{"iframe":"https://example.test/hidden"}}"""
        val rows=parseProviderMetadata("yohoho",json)
        assertEquals(2,rows.size)
        val row=rows.first{it.title=="VideoCDN"}
        assertEquals("Studio A",row.translation)
        assertEquals("1080p",row.quality)
        assertFalse(row.description.contains("https"))
        assertEquals(listOf(row),filterProviderMovies(rows,"","","","",translation="Studio A"))
    }
    @Test fun sourceImportHasOwnCatalogueAndStableIdentity(){
        val source=originalSources.first{it.id=="hdrezka"}
        val feed=sourceDocumentFeed(source,"content://example.test/catalog")
        assertEquals("hdrezka",feed.sourceId)
        assertEquals("source:hdrezka",catalogKey(feed))
        assertEquals(listOf(feed),mergeImportedDocumentFeeds(listOf(feed),feed))
        val row=Video("1","Film","https://example.test/film.mp4")
        assertEquals("hdrezka",replaceFeedRows(emptyList(),feed,listOf(row)).single().sourceId)
        assertTrue(runCatching{mergeImportedDocumentFeeds(listOf(feed),feed.copy(sourceId="filmix"))}.isFailure)
    }
    @Test fun noRestrictedOrNonDocumentSource(){
        val restricted=originalSources.first{it.ageRestricted}
        assertTrue(runCatching{sourceDocumentFeed(restricted,"content://example.test/catalog")}.isFailure)
        assertTrue(runCatching{sourceDocumentFeed(null,"https://example.test/catalog")}.isFailure)
    }
}
