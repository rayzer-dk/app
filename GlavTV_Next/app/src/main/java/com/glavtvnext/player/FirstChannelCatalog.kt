package com.glavtvnext.player

import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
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

private fun fetchOfficial(url: String): String {
    require(officialHost(URI(url)))
    var current=url
    repeat(4){
        val connection=URL(current).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=10000
            connection.readTimeout=15000
            val status=connection.responseCode
            if(status in setOf(301,302,303,307,308)){
                current=safeOfficialUrl(connection.getHeaderField("Location") ?: error("Нет адреса перенаправления"),current) ?: error("Перенаправление за пределы сервиса")
            }else{
                check(status in 200..299){"Первый канал: HTTP $status"}
                return connection.inputStream.use{input->
                    val bytes=java.io.ByteArrayOutputStream()
                    val buffer=ByteArray(8192)
                    while(true){
                        val n=input.read(buffer);if(n<0)break
                        check(bytes.size()+n<=8*1024*1024){"Ответ слишком большой"}
                        bytes.write(buffer,0,n)
                    }
                    bytes.toString("UTF-8")
                }
            }
        }finally{connection.disconnect()}
    }
    error("Слишком много перенаправлений")
}
suspend fun loadFirstChannel(page:Int=1): List<Video> = withContext(Dispatchers.IO) { require(page in 1..1000); parseFirstChannelCatalog(fetchOfficial(FIRST_CHANNEL_URL.replace("page=1&","page=$page&")),allowEmpty=page>1) }

suspend fun resolveFirstChannel(video: Video): Video = withContext(Dispatchers.IO) {
    require(video.mime==FIRST_CHANNEL_PAGE && officialHost(URI(video.url)) && URI(video.url).path.startsWith("/shows/chto-gde-kogda/"))
    val playlist=officialPlaylistUrl(fetchOfficial(video.url)) ?: error("Официальный плеер не предоставил открытый поток")
    val media=firstChannelMedia(fetchOfficial(playlist)) ?: error("Нет поддерживаемого открытого потока")
    video.copy(url=media.first,mime=media.second)
}
