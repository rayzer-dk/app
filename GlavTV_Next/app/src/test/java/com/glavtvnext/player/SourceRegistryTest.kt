package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class SourceRegistryTest {
    @Test fun exactInventoryCount() {
        assertEquals(53, originalServiceCount)
        assertEquals(6, excludedAdultServiceCount)
        assertEquals(originalServiceCount-excludedAdultServiceCount, originalSources.size)
        assertEquals(originalSources.size, originalSources.map{it.id}.distinct().size)
    }
    @Test fun publicStreamsAreHttpsAndUnique() {
        assertEquals(3,publicSamples.size)
        assertTrue(publicSamples.all { httpsUrl(it.url) })
        assertEquals(3,sampleVideos().map{it.id}.distinct().size)
    }
    @Test fun resolutionSelection() {
        assertEquals(1080,chooseHeight(1080,listOf(480,720,1080)))
        assertEquals(720,chooseHeight(1080,listOf(480,720)))
        assertEquals(480,chooseHeight(1080,listOf(480)))
        assertEquals(720,chooseHeight(480,listOf(720,1080)))
    }
}
