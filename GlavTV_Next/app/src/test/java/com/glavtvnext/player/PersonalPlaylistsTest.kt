package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class PersonalPlaylistsTest {
    private val a=Video(videoId("https://example.test/a.mp4"),"Alpha","https://example.test/a.mp4",sourceId="one")
    private val b=Video(videoId("https://example.test/b.mp4"),"Beta","https://example.test/b.mp4",sourceId="two")
    @Test fun listPersistenceAndMembership() {
        val p=createPersonalPlaylist(emptyList()," My films ").single()
        val added=togglePlaylistVideo(togglePlaylistVideo(p,a),b)
        assertEquals(listOf(added),decodePersonalPlaylists(encodePersonalPlaylists(listOf(added))))
        assertEquals(listOf(a,b),playlistRows(added,listOf(b,a)))
        assertEquals(listOf(b),playlistRows(added,listOf(a,b),"beta"))
        assertEquals(listOf(a.id),togglePlaylistVideo(added,b).videoIds)
        assertTrue(runCatching{createPersonalPlaylist(listOf(p),"MY FILMS")}.isFailure)
    }
    @Test fun restrictedAndMissingRowsDoNotLeak() {
        val p=createPersonalPlaylist(emptyList(),"My films").single()
        val added=togglePlaylistVideo(p,a)
        assertTrue(playlistRows(added,listOf(a.copy(ageRestricted=true))).isEmpty())
        assertTrue(playlistRows(added,emptyList()).isEmpty())
        assertTrue(runCatching{togglePlaylistVideo(p,a.copy(ageRestricted=true))}.isFailure)
    }
    @Test fun favoriteSourcesReflectMembership() {
        assertEquals(listOf("source:two"),favoriteGroups(listOf(a,b),setOf(b.id)))
        assertEquals(listOf("source:one","source:two"),favoriteGroups(listOf(a,b),setOf(a.id,b.id)))
    }
}
