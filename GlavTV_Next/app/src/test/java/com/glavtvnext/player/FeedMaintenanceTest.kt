package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class FeedMaintenanceTest {
    private val feed = Feed("Example", "https://example.test/catalog.json", "JSON")

    @Test fun renameKeepsIdentityAndConfiguration() {
        val renamed = renameFeed(listOf(feed), feed.id, " New ").single()
        assertEquals(feed.copy(name = "New"), renamed)
        assertEquals(feed.id, renamed.id)
        assertTrue(runCatching { renameFeed(listOf(feed), feed.id, " ") }.isFailure)
    }

    @Test fun onlyOrdinaryUserCataloguesAreEligible() {
        assertTrue(canMaintainFeed(feed))
        assertFalse(canMaintainFeed(feed.copy(ageRestricted = true)))
        assertFalse(canMaintainFeed(feed.copy(type = "Видео")))
        assertFalse(canMaintainFeed(builtinFeeds.first()))
        assertFalse(canMaintainFeed(feed.copy(url = "http://example.test/a")))
    }

    @Test fun catalogueCheckDoesNotClaimPlayback() {
        val video = Video("one", "Sample", "https://example.test/video.mp4")
        assertTrue(catalogueCheckMessage(listOf(video)).contains("Воспроизведение не проверено"))
        assertTrue(runCatching { catalogueCheckMessage(emptyList()) }.isFailure)
        assertTrue(runCatching { catalogueCheckMessage(listOf(video.copy(ageRestricted = true))) }.isFailure)
    }
}
