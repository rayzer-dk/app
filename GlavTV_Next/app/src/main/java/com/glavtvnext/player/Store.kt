package com.glavtvnext.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Feed(val name: String, val url: String, val type: String, val sourceId: String = "", val ageRestricted: Boolean = false, val logo: String = "") { val id: String = videoId(url) }
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    fun get(key: String, fallback: String = "") = prefs.getString(key, fallback) ?: fallback
    fun set(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    fun ids(key: String): Set<String> = get(key).split(',').filter { it.isNotBlank() }.toSet()
    fun ids(key: String, value: Set<String>) = set(key, value.joinToString(","))
    fun position(id: String): Long = prefs.getLong("pos_$id", 0)
    fun position(id: String, value: Long) { prefs.edit().putLong("pos_$id", value).apply() }
    private fun savedFeeds(): List<Feed> = runCatching { val a = JSONArray(get("feeds", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> Feed(o.getString("name"), o.getString("url"), o.getString("type"), o.optString("sourceId"), o.optBoolean("ageRestricted"), o.optString("logo").takeIf(::httpsUrl).orEmpty()) } } }.getOrDefault(emptyList())
    fun feeds(): List<Feed> = mergeBuiltinFeeds(savedFeeds(),ids("disabledBuiltinFeeds")).map { it.withRestriction() }
    fun feeds(items: List<Feed>) {
        ids("disabledBuiltinFeeds",builtinFeeds.filter { original -> items.none { it.id==original.id } }.map { it.id }.toSet())
        saveFeeds(items.map { it.withRestriction() })
    }
    private fun saveFeeds(items: List<Feed>) = set("feeds", JSONArray().apply { items.forEach { put(JSONObject().put("name", it.name).put("url", it.url).put("type", it.type).put("sourceId", it.sourceId).put("ageRestricted",it.isRestricted()).put("logo",it.logo)) } }.toString())
    fun cache(): List<Video> = runCatching { parseJson(get("cache", "[]"),cached=true) }.getOrDefault(emptyList())
    fun cache(items: List<Video>) = set("cache", JSONArray().apply { items.forEach { put(JSONObject().put("title",it.title).put("url",it.url).put("image",it.image).put("category",it.category).put("description",it.description).put("mime",it.mime).put("ageRestricted",it.ageRestricted).put("sourceId",it.sourceId).put("feedId",it.feedId)) } }.toString())
}
fun parseJson(text: String, base:String="",cached:Boolean=false): List<Video> {
    require(cached || text.length<=CatalogTransport.MAX_BYTES)
    val a = JSONArray(text)
    return (0 until if(cached)a.length() else minOf(a.length(),10000)).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        fun field(vararg keys:String)=keys.asSequence().map{o.optString(it).trim()}.firstOrNull{it.isNotBlank() && it!="null"}.orEmpty()
        val url=mediaUrl(field("url","media_url","mediaUrl","src","video_url","audio_url"),base)
        if (!playableUrl(url)) return@mapNotNull null
        val rawType=field("mime","mimeType","mime_type","contentType","content_type","type")
        if(!cached && rawType.substringBefore(";").trim().lowercase(java.util.Locale.ROOT) in setOf("text/html","application/json","input","command"))return@mapNotNull null
        val mime=resolveMediaMime(rawType,url)
        val image=listOf("image","logo","poster","thumbnail","thumbnail_url","cover","coverUrl","image_url","preview").asSequence()
            .map{artworkUrl(o.optString(it),base)}.firstOrNull{it.isNotBlank()}.orEmpty()
        Video(videoId(url),field("title","name").ifBlank { URI(url).host },url,
            image.ifBlank{if(mediaKind(mime,url)==MediaKind.IMAGE)url else ""},
            field("category","genre","group").ifBlank{mediaCategory(mime,url)},field("description","summary"),mime,
            ageRestricted=o.optBoolean("ageRestricted")||o.optBoolean("adult")||explicitlyAdult(field("category","genre","group")),
            sourceId=o.optString("sourceId"),feedId=o.optString("feedId"))
    }.let(::mergeFeedRows)
}
private fun readCatalog(input: java.io.InputStream): String = input.use {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = it.read(buf)
        if (n < 0) break
        check(out.size() + n <= 8 * 1024 * 1024) { "Каталог больше 8 МБ" }
        out.write(buf, 0, n)
    }
    out.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF").trim()
}
suspend fun loadFeed(feed: Feed, context: Context): List<Video> = withContext(Dispatchers.IO) { loadFeedRaw(feed, context).map { it.copy(sourceId=feed.sourceId, feedId=feed.id, ageRestricted=it.isRestricted() || feed.isRestricted()) } }
private suspend fun loadFeedRaw(feed: Feed, context: Context): List<Video> = withContext(Dispatchers.IO) {
    if(feed.type==AKADO_CATALOG){require(feed==akadoFeed);return@withContext loadAkado()}
    if(feed.type==RADIOPOTOK_CATALOG){require(feed==radioPotokFeed);return@withContext loadRadioPotok()}
    if(feed.type==PEREDELKA_CATALOG){require(feed in peredelkaFeeds);return@withContext loadPeredelka(feed)}
    if(feed.type==MOSFILM_CATALOG){require(feed.url==MOSFILM_URL && feed.sourceId=="mosfilm");return@withContext loadMosfilm()}
    if(feed.type==NTV_CATALOG){require(feed.url==NTV_CATALOG_URL && feed.sourceId=="svoyaigra");return@withContext loadNtvCatalog()}
    if(feed.type==FIRST_CHANNEL_CATALOG){ require(feed.url==FIRST_CHANNEL_URL && feed.sourceId=="chto_gde_kogda");return@withContext loadFirstChannel() }
    if (feed.type == "Файл") {
        val uri = android.net.Uri.parse(feed.url)
        require(uri.scheme == "content") { "Требуется документ Android" }
        val text = readCatalog(context.contentResolver.openInputStream(uri) ?: error("Не удалось открыть файл"))
        return@withContext when {
            text.startsWith("[") -> parseJson(text)
            text.startsWith("#EXTM3U") -> parseM3u(text, "")
            text.startsWith("<!DOCTYPE html",true) || text.startsWith("<html",true) -> parseLocalMediaHtml(text)
            text.startsWith("<") -> parseGlavXml(text)
            else -> error("Поддерживаются M3U, JSON, GlavTV XML и локальный HTML с медиатегами")
        }
    }
    if (feed.type == "Видео") { require(playableUrl(feed.url)); val mime=probeDirectMime(feed.url); return@withContext listOf(Video(videoId(feed.url),feed.name,feed.url,if(mediaKind(mime,feed.url)==MediaKind.IMAGE)feed.url else "",mediaCategory(mime,feed.url),mime=mime)) }
    require(httpsUrl(feed.url)) { "Требуется HTTPS" }
    val official = if(feed.type==YOUTUBE_ATOM) requireNotNull(officialChannelFor(feed)) { "Неизвестная официальная лента" } else null
    var current = feed.url
    repeat(5) {
        val conn = URL(current).openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false; conn.connectTimeout = 10000; conn.readTimeout = 15000
            val status = conn.responseCode
            if (status in setOf(301,302,303,307,308)) {
                current = URI(current).resolve(conn.getHeaderField("Location") ?: error("Нет адреса перенаправления")).toString()
                require(httpsUrl(current)) { "Небезопасное перенаправление" }
                if(feed.type==YOUTUBE_ATOM) require(URI(current).host=="www.youtube.com") { "Неожиданный адрес ленты" }
            } else {
                check(status in 200..299) { "HTTP $status" }
                val bytes = conn.inputStream.use { input -> val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); while (true) { val n = input.read(buf); if (n < 0) break; check(out.size()+n <= 8*1024*1024) { "Каталог больше 8 МБ" }; out.write(buf,0,n) }; out.toByteArray() }
                val body = bytes.toString(Charsets.UTF_8)
                return@withContext when (feed.type) {
                    YOUTUBE_ATOM -> parseYoutubeAtom(body,requireNotNull(official).channelId)
                    "JSON" -> parseJson(body,current)
                    "GlavTV XML" -> parseGlavXml(body,current)
                    else -> parseM3u(body, current)
                }
            }
        } finally { conn.disconnect() }
    }
    error("Слишком много перенаправлений")
}


data class CatalogSnapshot(val rows:List<Video>,val captured:String)
suspend fun loadCatalogSnapshot(feed:Feed,context:Context):CatalogSnapshot?=withContext(Dispatchers.IO){
    if(builtinFeeds.none{it==feed})return@withContext null
    try{
        val path="catalog-snapshots/"+feed.id
        val body=readCatalog(context.assets.open(path+".txt"))
        val date=readCatalog(context.assets.open(path+".date")).take(32)
        val rows=parseCatalogSnapshot(feed,body)
        if(rows.isEmpty())null else CatalogSnapshot(rows,date)
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){null}
}
fun catalogError(e:Exception):String{
    val status=Regex("""HTTP\s+([1-5]\d{2})""").find(e.message.orEmpty())?.groupValues?.get(1)
    val causes=generateSequence<Throwable>(e){it.cause?.takeUnless{cause->cause===it}}.take(12).toList()
    return when{
        status!=null->"HTTP "+status
        causes.any{it is java.security.cert.CertificateExpiredException}->"TLS: срок действия сертификата истёк"
        causes.any{it is java.security.cert.CertificateNotYetValidException}->"TLS: сертификат ещё недействителен; проверьте дату устройства"
        causes.any{it is java.security.cert.CertPathValidatorException}->"TLS: цепочка сертификатов не прошла проверку Android"
        causes.any{it is javax.net.ssl.SSLPeerUnverifiedException}->"TLS: имя сервера или сертификат не подтверждены"
        causes.any{it is javax.net.ssl.SSLHandshakeException}->"TLS: сервер и Android не смогли установить защищённое соединение"
        causes.any{it is javax.net.ssl.SSLProtocolException}->"TLS: ошибка протокола защищённого соединения"
        e is java.net.UnknownHostException->"Сервер не найден (DNS)"
        e is java.net.SocketTimeoutException->"Сервер не отвечает"
        e is java.net.ConnectException->"Сервер отклонил соединение"
        e is javax.net.ssl.SSLException->"Ошибка защищённого соединения"
        e is java.io.IOException->"Нет доступа к источнику"
        else->"Источник вернул пустой или неподдерживаемый каталог"
    }
}

fun parseCatalogSnapshot(feed:Feed,body:String):List<Video>{
    require(builtinFeeds.any{it==feed})
    return when(feed.type){
            YOUTUBE_ATOM->parseYoutubeAtom(body,requireNotNull(officialChannelFor(feed)).channelId)
            FIRST_CHANNEL_CATALOG->parseFirstChannelCatalog(body)
            NTV_CATALOG->parseNtvCatalog(body)
            MOSFILM_CATALOG->parseMosfilmCatalog(body)
            PEREDELKA_CATALOG->parsePeredelkaCatalog(body,feed)
            RADIOPOTOK_CATALOG->parseRadioPotokCatalog(body)
            else->emptyList()
        }.map{it.copy(sourceId=feed.sourceId,feedId=feed.id,ageRestricted=it.isRestricted()||feed.isRestricted())}
}


internal fun catalogueLastPage(feed:Feed):Int = if(feed==radioPotokFeed)radioLastPage else 1000

fun supportsCataloguePaging(feed:Feed):Boolean =
    (feed==mosfilmFeed) || (feed==radioPotokFeed) || (feed in peredelkaFeeds) ||
    (feed.type==NTV_CATALOG && feed.url==NTV_CATALOG_URL && feed.sourceId=="svoyaigra") ||
    (feed.type==FIRST_CHANNEL_CATALOG && feed.url==FIRST_CHANNEL_URL && feed.sourceId=="chto_gde_kogda")

suspend fun loadCataloguePage(feed:Feed,page:Int):List<Video> {
    require(supportsCataloguePaging(feed) && page in 2..catalogueLastPage(feed))
    val rows=when(feed.type){
        RADIOPOTOK_CATALOG->loadRadioPotok(page)
        MOSFILM_CATALOG->loadMosfilm(page)
        PEREDELKA_CATALOG->loadPeredelka(feed,page)
        NTV_CATALOG->loadNtvCatalog(page)
        FIRST_CHANNEL_CATALOG->loadFirstChannel(page)
        else->error("Поставщик не поддерживает страницы")
    }
    return rows.map{it.copy(sourceId=feed.sourceId,feedId=feed.id,ageRestricted=it.isRestricted()||feed.isRestricted())}
}
fun appendCataloguePage(previous:List<Video>,feed:Feed,loaded:List<Video>):List<Video>{
    val known=previous.filter{it.feedId==feed.id}.mapTo(hashSetOf()){it.id}
    return mergeFeedRows(previous+loaded.filter{it.id !in known}.map{
        it.copy(sourceId=feed.sourceId,feedId=feed.id,ageRestricted=it.isRestricted()||feed.isRestricted())
    })
}
