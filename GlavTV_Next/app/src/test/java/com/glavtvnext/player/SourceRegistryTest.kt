package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class SourceRegistryTest {
    @Test fun exactInventoryCount() {
        assertEquals(53, originalServiceCount)
        assertEquals(6, restrictedServiceCount)
        assertEquals(originalServiceCount, originalSources.size)
        assertEquals(51, visibleSources(false).size)
        assertEquals(57, visibleSources(true).size)
        assertEquals(4,additionalSources.size)
        assertEquals(57,visibleSources(true).map{it.id}.distinct().size)
        assertTrue(visibleSources(false).none { it.ageRestricted })
        assertEquals(originalSources.size, originalSources.map{it.id}.distinct().size)
    }
    @Test fun adaptiveGrid() {
        assertEquals(2,catalogColumnCount(332,false,false))
        assertEquals(2,catalogColumnCount(440,false,false))
        assertEquals(3,catalogColumnCount(560,true,false))
        assertEquals(4,catalogColumnCount(700,true,false))
        assertEquals(6,catalogColumnCount(1500,true,true))
    }
    @Test fun restrictedFilterAndDeduplication() {
        val safe=Video("1","Normal","https://example.org/a.mp4")
        val adult=safe.copy(ageRestricted=true)
        assertEquals(listOf(adult),mergeVideos(listOf(safe,adult)))
        assertTrue(visibleVideos(listOf(adult),false).isEmpty())
        assertEquals(listOf(adult),visibleVideos(listOf(adult),true))
        val playlist="#EXTM3U\n#EXTINF:-1 group-title=\"18+\",Restricted\nhttps://example.org/a.mp4"
        assertTrue(parseM3u(playlist,"").single().ageRestricted)
    }
    @Test fun publicStreamsAreHttpsAndUnique() {
        assertEquals(3,publicSamples.size)
        assertTrue(publicSamples.all { httpsUrl(it.url) })
        assertEquals(3,sampleVideos().map{it.id}.distinct().size)
    }
    @Test fun resolutionSelection() {
        assertEquals(2160,chooseHeight(2160,listOf(480,720,1080,2160)))
        assertEquals(1080,chooseHeight(2160,listOf(480,720,1080)))
        assertEquals(1080,chooseHeight(1080,listOf(480,720,1080)))
        assertEquals(720,chooseHeight(1080,listOf(480,720)))
        assertEquals(480,chooseHeight(1080,listOf(480)))
        assertEquals(720,chooseHeight(480,listOf(720,1080)))
    }
}
