package com.glavtvnext.player

import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup

internal val lookupSources = setOf("imdb", "worldart", "themoviedb", "rutube", "kinopoisk", "kpapiunofficial", "vkt") + externalVideoSources
internal data class LookupItem(val title: String, val url: String, val image: String = "", val description: String = "")
internal data class LookupPage(val items: List<LookupItem>, val next: Boolean = false)

private fun publisherHost(uri: URI, domains: Set<String>): Boolean =
    httpsUrl(uri.toString()) && uri.port == -1 && uri.host.lowercase(java.util.Locale.ROOT) in domains
private fun lookupImage(value: String, domains: Set<String>): String = value.takeIf {
    runCatching { publisherHost(URI(it), domains) && URI(it).fragment == null }.getOrDefault(false)
}.orEmpty()
private fun JSONObject.string(key: String) = if (isNull(key)) "" else optString(key).trim()
internal fun imdbTitleUrl(id: String): String {
    require(id.matches(Regex("tt[0-9]{7,12}")))
    return "https://www.imdb.com/title/$id/"
}
internal fun worldArtUrl(id: String, animation: Boolean): String {
    require(id.matches(Regex("[0-9]{1,9}")))
    val section = if (animation) "animation" else "cinema"
    return "https://www.world-art.ru/$section/$section.php?id=$id"
}
internal fun parseImdbTitle(html: String, id: String): LookupPage {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val objects = mutableListOf<JSONObject>()
    for (script in Jsoup.parse(html).select("script[type=application/ld+json]").take(30)) {
        val obj = runCatching { JSONObject(script.data().trim()) }.getOrNull() ?: continue
        objects += obj
        val graph = obj.optJSONArray("@graph")
        if (graph != null) for (i in 0 until minOf(graph.length(), 30)) graph.optJSONObject(i)?.let { objects += it }
    }
    val film = objects.firstOrNull {
        it.string("@type") in setOf("Movie", "TVSeries", "TVEpisode", "TVMiniSeries") && it.string("name").isNotBlank()
    } ?: error("IMDb: сведения не найдены")
    val image = lookupImage(film.string("image"), setOf("m.media-amazon.com", "ia.media-imdb.com", "images-na.ssl-images-amazon.com"))
    return LookupPage(listOf(LookupItem(film.string("name").take(250), imdbTitleUrl(id), image, film.string("description").take(3000))))
}
internal fun parseWorldArtTitle(html: String, id: String, animation: Boolean): LookupPage {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val url = worldArtUrl(id, animation)
    val doc = Jsoup.parse(html, url)
    val title = doc.selectFirst("font[size=5]")?.text()?.trim().orEmpty().take(250)
    require(title.isNotBlank()) { "WorldArt: сведения не найдены" }
    val image = doc.select("img[src]").firstNotNullOfOrNull { img ->
        val raw = img.attr("src")
        if (!Regex("img/[0-9]+/[0-9]+/[0-9]+\\.jpg", RegexOption.IGNORE_CASE).containsMatchIn(raw)) null
        else runCatching { URI(url).resolve(raw).toString() }.getOrNull()?.let { lookupImage(it, setOf("www.world-art.ru", "world-art.ru")).takeIf(String::isNotBlank) }
    }.orEmpty()
    return LookupPage(listOf(LookupItem(title, url, image, doc.selectFirst(".comment_block")?.text().orEmpty().take(3000))))
}
internal fun parseTmdbSearch(json: String, page: Int): LookupPage {
    require(json.length <= CatalogTransport.MAX_BYTES && page in 1..100)
    val root = JSONObject(json)
    val results = root.getJSONArray("results")
    val items = (0 until minOf(results.length(), 100)).mapNotNull { i ->
        val o = results.optJSONObject(i) ?: return@mapNotNull null
        if (o.optBoolean("adult")) return@mapNotNull null
        val id = o.string("id").takeIf { it.matches(Regex("[0-9]{1,12}")) } ?: return@mapNotNull null
        val title = o.string("title").take(250)
        if (title.isBlank()) return@mapNotNull null
        val poster = o.string("poster_path").takeIf { it.matches(Regex("/[a-zA-Z0-9_-]+\\.(jpg|png|webp)")) }
        LookupItem(title, "https://www.themoviedb.org/movie/$id",
            poster?.let { "https://image.tmdb.org/t/p/w342$it" }.orEmpty(),
            listOf(o.string("release_date"), o.string("overview")).filter { it.isNotBlank() }.joinToString(" · ").take(3000))
    }.distinctBy { it.url }
    return LookupPage(items, page < minOf(100, root.optInt("total_pages", page)))
}
internal fun parseRutubeSearch(json: String): LookupPage {
    require(json.length <= CatalogTransport.MAX_BYTES)
    val root = JSONObject(json)
    val results = root.getJSONArray("results")
    val items = (0 until minOf(results.length(), 100)).mapNotNull { i ->
        val o = results.optJSONObject(i) ?: return@mapNotNull null
        if (o.optBoolean("is_adult") || (o.optJSONObject("pg_rating")?.optInt("age", 0) ?: 0) >= 18) return@mapNotNull null
        val id = o.string("id").takeIf { it.matches(Regex("[a-fA-F0-9]{32}")) } ?: return@mapNotNull null
        val title = o.string("title").take(250)
        if (title.isBlank()) return@mapNotNull null
        LookupItem(title, "https://rutube.ru/video/$id/", lookupImage(o.string("thumbnail_url"), setOf("pic.rutube.ru", "rutube.ru")), o.string("description").take(3000))
    }.distinctBy { it.url }
    return LookupPage(items, root.string("next").isNotBlank())
}
private fun tmdbGet(url: String, token: String): String {
    require(publisherHost(URI(url), setOf("api.themoviedb.org")))
    require(token.length in 20..4096 && token.matches(Regex("[A-Za-z0-9._~-]+"))) { "Нужен собственный токен TMDB" }
    val c = URL(url).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", "application/json")
        val status = c.responseCode
        check(status in 200..299) { "HTTP $status" }
        check(c.contentLengthLong <= CatalogTransport.MAX_BYTES)
        return c.inputStream.use { CatalogTransport.readBounded(it) }
    } finally { c.disconnect() }
}
internal suspend fun lookupProvider(source: String, raw: String, page: Int, token: String = "", animation: Boolean = false): LookupPage = withContext(Dispatchers.IO) {
    val query = raw.trim()
    require(source in lookupSources && query.length in 1..200 && page in 1..100)
    val encoded = URLEncoder.encode(query, "UTF-8")
    when (source) {
        in externalVideoSources -> loadPublicVideoProvider(source, query, page)
        "imdb" -> parseImdbTitle(CatalogTransport.get(imdbTitleUrl(query)) { publisherHost(it, setOf("www.imdb.com", "imdb.com")) }, query)
        "worldart" -> parseWorldArtTitle(CatalogTransport.getEncoded(worldArtUrl(query, animation), Charset.forName("windows-1251")) {
            publisherHost(it, setOf("www.world-art.ru", "world-art.ru"))
        }, query, animation)
        "themoviedb" -> parseTmdbSearch(tmdbGet("https://api.themoviedb.org/3/search/movie?query=$encoded&page=$page&language=ru-RU&include_adult=false", token), page)
        "vkt" -> loadVkLibrary(page, token)
        "kinopoisk" -> loadKpRating(query)
        "kpapiunofficial" -> loadKpSearch(query, page, token)
        "rutube" -> parseRutubeSearch(CatalogTransport.get("https://rutube.ru/api/search/video/?query=$encoded&page=$page&order_by=rank&no_adult=true&limit=20&format=json") {
            publisherHost(it, setOf("rutube.ru", "www.rutube.ru"))
        })
        else -> error("Unknown provider")
    }
}
