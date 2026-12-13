package com.glavtvnext.player

import java.net.URI
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val FIRST_CHANNEL_CATALOG = "1TV Catalog"
const val FIRST_CHANNEL_PAGE = "application/vnd.glavtv.1tv-page"
const val FIRST_CHANNEL_URL = "https://api.1tv.ru/www/v1/collection/147?types=&page=1&per_page=100"
private const val SITE = "https://www.1tv.ru"
val firstChannelFeed = Feed("Что? Где? Когда? · Первый канал", FIRST_CHANNEL_URL, FIRST_CHANNEL_CATALOG, "chto_gde_kogda")

private fun officialHost(uri: URI): Boolean {
    val host = uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
    return httpsUrl(uri.toString()) && uri.port == -1 && (host == "1tv.ru" || host.endsWith(".1tv.ru"))
}
private fun safeOfficialUrl(raw: String, base: String): String? = runCatching {
    require(raw.isNotBlank())
    val uri = URI(base).resolve(raw.trim())
    uri.toString().takeIf { officialHost(uri) }
}.getOrNull()

private fun plain(raw: String): String = raw.replace(Regex("<[^>]+>")," ").replace("&amp;","&").replace("&quot;","\"").replace("&nbsp;"," ").replace(Regex("\\s+")," ").trim()

fun parseFirstChannelCatalog(text: String, allowEmpty:Boolean=false): List<Video> {
    require(text.length <= 8*1024*1024)
    val data = JSONObject(text).getJSONArray("data")
    val rows = mutableListOf<Video>()
    for(i in 0 until minOf(data.length(),100)){
        val obj=data.optJSONObject(i) ?: continue
        val link=safeOfficialUrl(obj.optString("href"),SITE) ?: continue
        val uri=URI(link)
        if(!uri.path.startsWith("/shows/chto-gde-kogda/") || uri.path=="/shows/chto-gde-kogda/vypuski") continue
        val title=plain(obj.optString("title")).take(250)
        if(title.isEmpty()) continue
        val image=safeOfficialUrl(obj.optString("img"),SITE).orEmpty()
        rows += Video(videoId(link),title,link,image,"Что? Где? Когда? · Первый канал",plain(obj.optString("text")).take(3000),FIRST_CHANNEL_PAGE)
    }
    require(rows.isNotEmpty() || (allowEmpty && data.length()==0)) { "Нет доступных выпусков Первого канала" }
    return mergeVideos(rows)
}

// Use only the publisher's explicit playlist reference in its public video page.
// No guessed identifiers, tokens, cookies, DRM or access-control workarounds.
fun officialPlaylistUrl(page: String): String? {
    val html=page.replace("\\/","/").replace("&amp;","&")
    val match=Regex("""/playlist\?[^"'<>\s\\]*?video_id=(\d{1,15})(?!\d)""").find(html) ?: return null
    return SITE+"/playlist?admin=false&single=false&sort=none&video_id="+match.groupValues[1]
}

fun firstChannelMedia(playlist: String): Pair<String,String>? {
    val item=JSONArray(playlist).optJSONObject(0) ?: return null
    val sources=item.optJSONArray("sources") ?: return null
    val candidates=mutableListOf<Pair<String,String>>()
    for(i in 0 until minOf(sources.length(),50)){
        val obj=sources.optJSONObject(i) ?: continue
        val url=safeOfficialUrl(obj.optString("src"),SITE) ?: continue
        val type=obj.optString("type").substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
        val path=URI(url).path.lowercase(java.util.Locale.ROOT)
        val mime=when {
            type in setOf("application/x-mpegurl","application/vnd.apple.mpegurl") || path.endsWith(".m3u8") -> "application/x-mpegURL"
            type=="application/dash+xml" || path.endsWith(".mpd") -> "application/dash+xml"
            type=="video/mp4" || path.endsWith(".mp4") -> "video/mp4"
            else -> continue
        }
        candidates+=url to mime
    }
    return candidates.firstOrNull{it.second=="application/x-mpegURL"} ?: candidates.firstOrNull{it.second=="application/dash+xml"} ?: candidates.firstOrNull()
}

// A publisher may expose a standard HTML video element instead of a playlist.
internal fun firstChannelHtmlMedia(html: String, base: String): Pair<String,String>? {
    require(html.length <= CatalogTransport.MAX_BYTES && officialHost(URI(base)))
    val doc = org.jsoup.Jsoup.parse(html, base)
    for (element in doc.select("video[src], video source[src]")) {
        val url = safeOfficialUrl(element.attr("src"), base) ?: continue
        val path = URI(url).path.lowercase(java.util.Locale.ROOT)
        val type = element.attr("type").substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
        val mime = when {
            path.endsWith(".m3u8") || type in setOf("application/x-mpegurl", "application/vnd.apple.mpegurl") -> "application/x-mpegURL"
            path.endsWith(".mpd") || type == "application/dash+xml" -> "application/dash+xml"
            path.endsWith(".mp4") || type == "video/mp4" -> "video/mp4"
            else -> continue
        }
        return url to mime
    }
    return null
}

private fun fetchOfficial(url: String): String = CatalogTransport.get(url, ::officialHost)

suspend fun loadFirstChannel(page:Int=1): List<Video> = withContext(Dispatchers.IO) { require(page in 1..1000); parseFirstChannelCatalog(fetchOfficial(FIRST_CHANNEL_URL.replace("page=1&","page=$page&")),allowEmpty=page>1) }

suspend fun resolveFirstChannel(video: Video): Video = withContext(Dispatchers.IO) {
    require(video.mime==FIRST_CHANNEL_PAGE && officialHost(URI(video.url)) && URI(video.url).path.startsWith("/shows/chto-gde-kogda/"))
    val html=fetchOfficial(video.url)
    val direct=firstChannelHtmlMedia(html,video.url)
    val media=direct ?: officialPlaylistUrl(html)?.let { firstChannelMedia(fetchOfficial(it)) }
        ?: error("Официальный плеер не предоставил открытый поток")
    video.copy(url=media.first,mime=media.second)
}
