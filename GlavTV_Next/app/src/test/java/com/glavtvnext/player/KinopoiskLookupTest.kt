package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test
class KinopoiskLookupTest {
    @Test fun ratingXml() {
        val result = parseKpRating("""<rating><kp_rating num_vote="42">7.5</kp_rating><imdb_rating num_vote="15">8.0</imdb_rating></rating>""", "123")
        assertTrue(result.items.single().description.contains("7.5 (42"))
        assertTrue(result.items.single().description.contains("8.0 (15"))
        assertTrue(runCatching { parseKpRating("<!DOCTYPE rating><rating/>", "123") }.isFailure)
    }
    @Test fun searchJson() {
        val result = parseKpSearch("""{"totalPages":2,"items":[{"kinopoiskId":42,"nameRu":"Фильм","nameOriginal":"Film","year":2024,"genres":[{"genre":"драма"}],"ratingKinopoisk":8.2,"posterUrl":"https://evil.test/image.jpg"},{"kinopoiskId":"../x","nameRu":"Bad"}]}""", 1)
        val row = result.items.single()
        assertEquals("Фильм / Film", row.title)
        assertEquals("", row.image)
        assertTrue(row.description.contains("драма"))
        assertTrue(result.next)
    }
}
