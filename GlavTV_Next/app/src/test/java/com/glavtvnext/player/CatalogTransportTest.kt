package com.glavtvnext.player

import java.io.ByteArrayInputStream
import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class CatalogTransportTest {
    private val origin = URI("https://www.mosfilm.ru/cinema/films/")
    private val host: (URI) -> Boolean = { it.host == "www.mosfilm.ru" && it.port == -1 }

    @Test fun relativeRedirectStaysOnPublisher() {
        assertEquals(URI("https://www.mosfilm.ru/cinema/films/?page=2"),
            CatalogTransport.redirect(origin, "/cinema/films/?page=2", host))
    }

    @Test fun rejectsUnsafeRedirects() {
        for (target in listOf("http://www.mosfilm.ru/", "https://evil.example/", "https://www.mosfilm.ru.evil.example/", "https://user@www.mosfilm.ru/", "https://www.mosfilm.ru:8443/", "#fragment", "")) {
            assertTrue(target, runCatching { CatalogTransport.redirect(origin, target, host) }.isFailure)
        }
    }

    @Test fun enforcesExactByteLimit() {
        assertEquals("abcd", CatalogTransport.readBounded(ByteArrayInputStream("abcd".toByteArray()), 4))
        assertTrue(runCatching { CatalogTransport.readBounded(ByteArrayInputStream("abcde".toByteArray()), 4) }.isFailure)
    }

    @Test fun preservesUtf8() {
        val text = "Фильмотека"
        assertEquals(text, CatalogTransport.readBounded(ByteArrayInputStream(text.toByteArray())))
    }
}
