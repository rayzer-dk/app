package com.glavtvnext.player

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Independent Kotlin equivalent of the common HTTP transport; default TLS validation stays enabled. */
internal object CatalogTransport {
    const val MAX_BYTES = 8 * 1024 * 1024
    private val redirects = setOf(301, 302, 303, 307, 308)

    fun allowed(uri: URI, hostAllowed: (URI) -> Boolean): Boolean =
        httpsUrl(uri.toString()) && uri.fragment == null && hostAllowed(uri)

    fun redirect(current: URI, location: String?, hostAllowed: (URI) -> Boolean): URI {
        require(!location.isNullOrBlank()) { "Нет адреса перенаправления" }
        val next = current.resolve(location)
        require(allowed(next, hostAllowed)) { "Недопустимое перенаправление" }
        return next
    }

    fun readBounded(input: InputStream, limit: Int = MAX_BYTES): String {
        require(limit in 1..MAX_BYTES)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) continue
            check(n <= limit - out.size()) { "Ответ слишком большой" }
            out.write(buffer, 0, n)
        }
        return out.toString("UTF-8")
    }

    fun get(url: String, hostAllowed: (URI) -> Boolean): String {
        var current = URI(url)
        require(allowed(current, hostAllowed)) { "Недопустимый адрес" }
        val visited = hashSetOf<URI>()
        repeat(5) {
            check(visited.add(current)) { "Циклическое перенаправление" }
            val connection = URL(current.toString()).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                val status = connection.responseCode
                if (status in redirects) {
                    current = redirect(current, connection.getHeaderField("Location"), hostAllowed)
                } else {
                    check(status in 200..299) { "HTTP $status" }
                    check(connection.contentLengthLong <= MAX_BYTES) { "Ответ слишком большой" }
                    return connection.inputStream.use { readBounded(it) }
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Слишком много перенаправлений")
    }
}
