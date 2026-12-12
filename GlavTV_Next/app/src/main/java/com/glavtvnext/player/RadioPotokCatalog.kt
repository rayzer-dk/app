package com.glavtvnext.player

import java.net.URI
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

const val RADIOPOTOK_CATALOG = "RadioPotok Catalog"
const val RADIOPOTOK_PAGE = "application/vnd.glavtv.radiopotok-page"
const val RADIOPOTOK_URL = "https://radiopotok.ru/radiostations/page-1/"
val radioPotokFeed = Feed("RadioPotok.ru", RADIOPOTOK_URL, RADIOPOTOK_CATALOG, "radiopotok")
private val root = "https://radiopotok.ru/"
// Genre URLs are the public navigation links of the current RadioPotok website.
internal val radioGenrePages=linkedMapOf("pop" to "Поп", "news" to "Новости", "chillout" to "Чилаут", "rock" to "Рок", "russian" to "Русская музыка", "foreign" to "Зарубежная музыка", "retro" to "Ретро", "jazz" to "Джаз", "classical" to "Классика", "kids" to "Детское")
internal val radioLastPage=radioGenrePages.size+1
internal fun radioPageCategory(page:Int)=if(page==1)"Радио" else radioGenrePages.values.elementAt(page-2)
private fun radioAdultTitle(title:String)=Regex("""(?:^|\D)(?:18|21)\s*\+""").containsMatchIn(title)
private fun radioHost(uri: URI): Boolean =
    httpsUrl(uri.toString()) && uri.port == -1 && uri.host.lowercase(Locale.ROOT) in setOf("radiopotok.ru", "www.radiopotok.ru")
private fun radioUrl(raw: String, base: String): String? = runCatching {
    require(raw.isNotBlank())
    val uri = URI(base).resolve(raw.trim())
    uri.toString().takeIf { radioHost(uri) && uri.fragment == null }
}.getOrNull()

fun radioPotokStationUrl(url: String): Boolean = runCatching {
    val uri = URI(url)
    radioHost(uri) && uri.rawQuery == null && uri.fragment == null &&
        uri.path.startsWith("/") && uri.path.trim('/').isNotBlank() &&
        !uri.path.startsWith("/radiostations") && !uri.path.startsWith("/radio/region") &&
        !uri.path.trimEnd('/').substringAfterLast('/').contains(".") &&
        uri.path.trim('/') !in radioGenrePages.keys
}.getOrDefault(false)

fun radioPotokPageUrl(page: Int): String {
    require(page in 1..radioLastPage)
    return if (page == 1) root + "radiostations" else root + radioGenrePages.keys.elementAt(page-2)
}

fun parseRadioPotokCatalog(html: String, page: Int = 1): List<Video> {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val base = radioPotokPageUrl(page)
    val category=radioPageCategory(page)
    val rows = linkedMapOf<String, Video>()
    val doc = Jsoup.parse(html, base)
    for (card in doc.select(".radio-collection .radio-list-item")) {
        val link = card.selectFirst("a[href]") ?: continue
        val raw = radioUrl(link.attr("href"), base) ?: continue
        if (!radioPotokStationUrl(raw)) continue
        val url = root.trimEnd('/') + URI(raw).path
        val img = card.selectFirst("img")
        val title = img?.attr("alt").orEmpty().ifBlank { link.text() }.trim().take(250)
        if (title.isBlank()) continue
        val image = img?.let { el ->
            listOf("data-src", "data-original", "src").firstNotNullOfOrNull { radioUrl(el.attr(it), base) }
        }.orEmpty()
        val description = card.selectFirst("p.hidden-xs")?.text().orEmpty().take(3000)
        rows[url] = Video(videoId(url), title, url, image, category, description, RADIOPOTOK_PAGE, ageRestricted=radioAdultTitle(title))
        if (rows.size >= 5000) break
    }
    // Current public catalogue uses /radio/<numeric-id> station URLs.
    for (link in doc.select("a[href], [data-href], [data-url]")) {
        val target=listOf(link.attr("href"),link.attr("data-href"),link.attr("data-url")).firstOrNull{it.isNotBlank()}.orEmpty()
        val raw = radioUrl(target, base) ?: continue
        val path = URI(raw).path.trimEnd('/')
        if (!Regex("/radio/[0-9]{1,12}").matches(path)) continue
        val url = root.trimEnd('/') + path
        val title = link.selectFirst("img[alt]")?.attr("alt").orEmpty().removePrefix("Логотип ").trim().ifBlank { link.text().trim() }.take(250)
        if (title.isBlank()) continue
        val img = link.selectFirst("img") ?: link.parent()?.selectFirst("img")
        val image = img?.let { el ->
            listOf("data-src", "data-original", "src").firstNotNullOfOrNull { radioUrl(el.attr(it), base) }
        }.orEmpty()
        val previous = rows[url]
        val description=link.parents().take(3).firstNotNullOfOrNull{p->p.selectFirst("p")?.text()?.takeIf{it.isNotBlank()}}.orEmpty().take(3000)
        rows[url] = Video(videoId(url), title, url, image.ifBlank { previous?.image.orEmpty() }, category, description.ifBlank{previous?.description.orEmpty()}, RADIOPOTOK_PAGE, ageRestricted=radioAdultTitle(title)||previous?.ageRestricted==true)
        if (rows.size >= 5000) break
    }
    require(rows.isNotEmpty()) { "RadioPotok: каталог пуст" }
    return rows.values.toList()
}

/** Only publicly declared native HTML audio sources; no execution of provider scripts. */
fun radioPotokMedia(html: String, stationUrl: String): Pair<String, String>? {
    require(html.length <= CatalogTransport.MAX_BYTES && radioPotokStationUrl(stationUrl))
    for (audio in Jsoup.parse(html, stationUrl).select("audio[src], audio source[src]")) {
        val raw = audio.attr("src").trim()
        if (raw.isBlank()) continue
        val url = runCatching { URI(stationUrl).resolve(raw).toString() }.getOrNull() ?: continue
        if (!httpsUrl(url)) continue
        val mime = audio.attr("type").substringBefore(';').trim().lowercase(Locale.ROOT)
        val path = URI(url).path.lowercase(Locale.ROOT)
        val type = when {
            mime in setOf("application/x-mpegurl", "application/vnd.apple.mpegurl") || path.endsWith(".m3u8") -> "application/x-mpegURL"
            mime in setOf("audio/mpeg", "audio/mp3") || path.endsWith(".mp3") -> "audio/mpeg"
            mime in setOf("audio/aac", "audio/aacp") || path.endsWith(".aac") -> "audio/aac"
            mime == "audio/ogg" || path.endsWith(".ogg") -> "audio/ogg"
            else -> resolveMediaMime(mime,url).takeIf{it.startsWith("audio/") || it=="application/x-mpegURL"} ?: continue
        }
        return url to type
    }
    return null
}

suspend fun loadRadioPotok(page: Int = 1): List<Video> = withContext(Dispatchers.IO) {
    parseRadioPotokCatalog(CatalogTransport.get(radioPotokPageUrl(page), ::radioHost), page)
}
suspend fun resolveRadioPotok(video: Video): Video? = withContext(Dispatchers.IO) {
    require(video.mime == RADIOPOTOK_PAGE && radioPotokStationUrl(video.url))
    radioPotokMedia(CatalogTransport.get(video.url, ::radioHost), video.url)?.let {
        video.copy(url = it.first, mime = it.second)
    }
}
