package com.glavtvnext.player

import java.net.URI
import org.jsoup.Jsoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val AKADO_URL = "https://radio.akado.ru/"
internal const val AKADO_CATALOG = "Akado Radio"
internal val akadoFeed = Feed("АКАДО Радио", AKADO_URL, AKADO_CATALOG, "akado")
private fun akadoHost(u: URI): Boolean = httpsUrl(u.toString()) && u.port == -1 && u.host.equals("radio.akado.ru", true)

internal fun parseAkadoCatalog(html: String): List<Video> {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val rows = Jsoup.parse(html, AKADO_URL).select("#stationListOuter .st").take(1000).mapNotNull { card ->
        val link = card.selectFirst(".play a[href]") ?: card.selectFirst("a[href]") ?: return@mapNotNull null
        val title = card.selectFirst("[title]")?.attr("title").orEmpty().ifBlank { link.text() }.trim().take(250)
        if (title.isBlank()) return@mapNotNull null
        val url = runCatching { URI(AKADO_URL).resolve(link.attr("href")).toString() }.getOrNull() ?: return@mapNotNull null
        if (!httpsUrl(url)) return@mapNotNull null
        // Explicit HTTPS audio URLs only; do not execute old intermediate scripts.
        val path = URI(url).path.lowercase(java.util.Locale.ROOT)
        val mime = when {
            path.endsWith(".mp3") -> "audio/mpeg"
            path.endsWith(".aac") -> "audio/aac"
            path.endsWith(".ogg") -> "audio/ogg"
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            else -> return@mapNotNull null
        }
        val img = card.selectFirst("img[src]")?.attr("src").orEmpty()
        val image = runCatching { URI(AKADO_URL).resolve(img) }.getOrNull()?.takeIf { img.isNotBlank() && akadoHost(it) }?.toString().orEmpty()
        Video(videoId(url), title, url, image, "Радио", mime = mime)
    }.distinctBy { it.id }
    require(rows.isNotEmpty()) { "АКАДО: открытые HTTPS-аудиопотоки не найдены" }
    return rows
}

internal suspend fun loadAkado(): List<Video> = withContext(Dispatchers.IO) {
    parseAkadoCatalog(CatalogTransport.get(AKADO_URL, ::akadoHost))
}
