package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test
class LookupPreferencesTest {
    @Test fun credentialsAreProviderSpecific() {
        assertTrue(validLookupCredential("themoviedb", "A".repeat(30)))
        assertTrue(validLookupCredential("kpapiunofficial", "abc-def-1234567"))
        assertFalse(validLookupCredential("imdb", "A".repeat(30)))
        assertFalse(validLookupCredential("themoviedb", "invalid key"))
    }

    @Test fun bookmarksSurviveSerializationAndRejectOtherHosts() {
        val film = LookupItem("Film","https://www.themoviedb.org/movie/42",description="Test")
        val other = film.copy(url="https://evil.test/movie/42")
        val encoded = encodeLookupFavorites("themoviedb", listOf(film,other,film))
        assertEquals(listOf(film), decodeLookupFavorites("themoviedb",encoded))
        assertTrue(decodeLookupFavorites("imdb",encoded).isEmpty())
        assertFalse(validLookupBookmark("imdb","https://www.imdb.com.evil.test/title/tt1234567/"))
        assertTrue(toggleLookupFavorite(listOf(film),film).isEmpty())
    }

    @Test fun metadataFiltersCombineConstraints() {
        val a = ProviderMovie("A",year="2024",genre="Drama, Comedy",quality="HD")
        val b = ProviderMovie("B",year="2023",genre="Drama",quality="SD")
        assertEquals(listOf(a),filterProviderMovies(listOf(a,b),"", "2024","Comedy","HD"))
        assertEquals(listOf(a,b),filterProviderMovies(listOf(a,b),"drama","","",""))
    }
}
