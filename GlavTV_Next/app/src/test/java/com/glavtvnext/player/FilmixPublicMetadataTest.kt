package com.glavtvnext.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class FilmixPublicMetadataTest {
    @Test fun publicCardsHaveRealMetadataAndRelativeArtwork() {
        val html="""<article class="shortstory"><h2 class="name">Film A</h2><p itemprop="description">Description</p><a itemprop="copyrightYear">2026</a><a itemprop="genre">Drama</a><span class="quality">720p</span><img src="/poster.jpg"></article>
            <article class="shortstory"><h2 class="name">Excluded</h2><a itemprop="genre">Для взрослых</a></article>"""
        val row=parseProviderMetadata("filmix",html,FILMIX_PUBLIC_METADATA).single()
        assertEquals("Film A",row.title)
        assertEquals("2026",row.year)
        assertEquals("720p",row.quality)
        assertEquals("https://filmix.pub/poster.jpg",row.image)
    }
    @Test fun livePublicCatalogReturnsEntries() {
        assumeTrue(System.getenv("GLAVTV_FILMIX_LIVE_TEST")=="1")
        val page=runBlocking{loadOnlineProviderMetadata("filmix",1)}
        assertTrue("Actual public catalogue is empty",page.rows.isNotEmpty())
        assertTrue(page.rows.all{it.title.isNotBlank()})
        println("FILMIX_PUBLIC_METADATA_OK: "+page.rows.size+" entries; playback not tested")
    }
}
