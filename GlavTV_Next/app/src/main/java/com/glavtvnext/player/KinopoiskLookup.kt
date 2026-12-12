package com.glavtvnext.player

import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.io.StringReader
import java.nio.charset.Charset
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import org.w3c.dom.Element
import org.json.JSONObject

internal fun parseKpRating(xml: String, id: String): LookupPage {
    require(id.matches(Regex("[0-9]{1,9}")) && xml.length <= CatalogTransport.MAX_BYTES)
    require(!Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE).containsMatchIn(xml))
    val builder = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External entities disabled") }
    val doc = builder.parse(InputSource(StringReader(xml)))
    val values = listOf("kp_rating" to "Кинопоиск", "imdb_rating" to "IMDb").mapNotNull { (tag, label) ->
        val el = doc.getElementsByTagName(tag).item(0) as? Element ?: return@mapNotNull null
        val rating = el.textContent.trim().toDoubleOrNull()?.takeIf { it in 0.0..10.0 } ?: return@mapNotNull null
        val votes = el.getAttribute("num_vote").toLongOrNull()?.takeIf { it >= 0 }
        label + ": " + rating + (votes?.let { " (" + it + " голосов)" } ?: "")
    }
    require(values.isNotEmpty()) { "Рейтинги не найдены" }
    return LookupPage(listOf(LookupItem("Кинопоиск #" + id, "https://www.kinopoisk.ru/film/" + id + "/", description = values.joinToString(" · "))))
}

internal fun loadKpRating(id: String): LookupPage {
    require(id.matches(Regex("[0-9]{1,9}")))
    val xml = CatalogTransport.getEncoded("https://rating.kinopoisk.ru/$id.xml", Charset.forName("windows-1251")) {
        it.host.equals("rating.kinopoisk.ru", true) && it.port == -1
    }
    return parseKpRating(xml, id)
}

internal fun parseKpSearch(json: String, page: Int): LookupPage {
    require(json.length <= CatalogTransport.MAX_BYTES && page in 1..100)
    val root = JSONObject(json)
    val items = root.getJSONArray("items")
    fun JSONObject.field(key: String) = if (isNull(key)) "" else optString(key).trim()
    fun JSONObject.labels(key: String, field: String): String {
        val a = optJSONArray(key) ?: return ""
        return (0 until minOf(a.length(), 12)).mapNotNull { a.optJSONObject(it)?.field(field)?.takeIf(String::isNotBlank) }.joinToString(", ")
    }
    val rows = (0 until minOf(items.length(), 100)).mapNotNull { i ->
        val o = items.optJSONObject(i) ?: return@mapNotNull null
        val id = o.field("kinopoiskId").takeIf { it.matches(Regex("[0-9]{1,9}")) } ?: return@mapNotNull null
        val title = listOf(o.field("nameRu"), o.field("nameOriginal").ifBlank { o.field("nameEn") }).filter { it.isNotBlank() }.distinct().joinToString(" / ").take(250)
        if (title.isBlank()) return@mapNotNull null
        val poster = o.field("posterUrlPreview").ifBlank { o.field("posterUrl") }.takeIf { raw ->
            runCatching { val u = URI(raw); httpsUrl(raw) && u.port == -1 && u.host in setOf("kinopoiskapiunofficial.tech", "st.kp.yandex.net", "avatars.mds.yandex.net") }.getOrDefault(false)
        }.orEmpty()
        val details = listOf(o.field("year"), o.labels("countries", "country"), o.labels("genres", "genre"),
            o.field("ratingKinopoisk").takeIf(String::isNotBlank)?.let { "КП: " + it }.orEmpty(),
            o.field("ratingImdb").takeIf(String::isNotBlank)?.let { "IMDb: " + it }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
        LookupItem(title, "https://www.kinopoisk.ru/film/" + id + "/", poster, details.take(3000))
    }.distinctBy { it.url }
    return LookupPage(rows, page < minOf(100, root.optInt("totalPages", page)))
}

internal fun loadKpSearch(query: String, page: Int, key: String): LookupPage {
    require(query.length in 1..200 && page in 1..100)
    require(key.length in 12..256 && key.matches(Regex("[A-Za-z0-9_-]+"))) { "Нужен собственный API-ключ" }
    val url = "https://kinopoiskapiunofficial.tech/api/v2.2/films?keyword=" + URLEncoder.encode(query, "UTF-8") + "&page=" + page
    val c = URL(url).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("X-API-KEY", key)
        c.setRequestProperty("Accept", "application/json")
        val status = c.responseCode
        check(status in 200..299) { "HTTP $status" }
        return parseKpSearch(c.inputStream.use { CatalogTransport.readBounded(it) }, page)
    } finally { c.disconnect() }
}
