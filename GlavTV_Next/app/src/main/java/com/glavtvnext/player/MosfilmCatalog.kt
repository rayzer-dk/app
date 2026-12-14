package com.glavtvnext.player
import java.net.URI
import org.jsoup.Jsoup
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MOSFILM_CATALOG="Mosfilm Catalog"
const val MOSFILM_PAGE="application/vnd.glavtv.mosfilm-page"
const val MOSFILM_URL="https://www.mosfilm.ru/cinema/films/"
val mosfilmFeed=Feed("Мосфильм · Фильмотека",MOSFILM_URL,MOSFILM_CATALOG,"mosfilm")

private fun officialMosfilmUrl(value:String,base:String=MOSFILM_URL):String?=runCatching{
    require(value.isNotBlank())
    val uri=URI(base).resolve(value.trim())
    val host=uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
    uri.toString().takeIf{httpsUrl(it) && uri.port==-1 && (host=="mosfilm.ru"||host.endsWith(".mosfilm.ru"))}
}.getOrNull()
fun mosfilmFilmUrl(value:String):Boolean=runCatching{
    officialMosfilmUrl(value)==value && Regex("""/cinema/films/[^/?#]+/?""").matches(URI(value).path)
}.getOrDefault(false)
fun parseMosfilmCatalog(html:String,base:String=MOSFILM_URL):List<Video>{
    require(html.length<=8*1024*1024)
    val rows=linkedMapOf<String,Video>()
    for(a in Jsoup.parse(html,base).select("a[href]")){
        val url=officialMosfilmUrl(a.attr("href"),base)?:continue
        if(!mosfilmFilmUrl(url))continue
        val canonical="https://www.mosfilm.ru"+URI(url).path.trimEnd('/')+"/"
        val text=a.text().trim()
        val year=Regex("""(?<!\d)(19\d{2}|20\d{2})(?!\d)""").find(text)
        val heading=a.selectFirst("[class*=title], h2, h3, h4")?.text()?.trim().orEmpty()
        val title=heading.ifBlank{if(year!=null)text.substring(0,year.range.first).trim() else text}.ifBlank{a.attr("title")}.ifBlank{a.selectFirst("img[alt]")?.attr("alt").orEmpty()}.take(180)
        if(title.length<2)continue
        val details=year?.let{text.substring(it.range.first).take(200)}.orEmpty()
        val genre=a.select(".card-shiny__bottom span").getOrNull(1)?.text()?.trim()?.take(100).orEmpty().ifBlank { year?.let { text.substring(it.range.last+1).trim().take(100) }.orEmpty() }.ifBlank { "Фильмотека" }
        val image=a.select("img,[data-src],[data-original],[style]").firstNotNullOfOrNull{el->
            listOf("data-src","data-original","src").firstNotNullOfOrNull{attr->officialMosfilmUrl(el.attr(attr),base)}
                ?:Regex("""url\(\s*['"]?([^'")]+)""",RegexOption.IGNORE_CASE).find(el.attr("style"))?.groupValues?.get(1)?.let{officialMosfilmUrl(it,base)}
        }.orEmpty()
        val old=rows[canonical]
        if(old==null||old.image.isBlank()&&image.isNotBlank())rows[canonical]=Video(videoId(canonical),title,canonical,image,genre,details,MOSFILM_PAGE)
        if(rows.size>=200)break
    }
    require(rows.isNotEmpty()){"Мосфильм: каталог пуст"}
    return rows.values.toList()
}
// Only openly declared video elements on the publisher domain. No DRM or embedded-player extraction.
fun mosfilmDirectMedia(html:String,base:String):Pair<String,String>?{
    for(el in Jsoup.parse(html,base).select("video[src],video source[src]")){
        val url=officialMosfilmUrl(el.attr("src"),base)?:continue
        val path=URI(url).path.lowercase(java.util.Locale.ROOT)
        val mime=when{
            path.endsWith(".m3u8")->"application/x-mpegURL"
            path.endsWith(".mpd")->"application/dash+xml"
            path.endsWith(".mp4")->"video/mp4"
            else->continue
        }
        return url to mime
    }
    return null
}
private fun readMosfilm(url: String): String = CatalogTransport.get(url) { officialMosfilmUrl(it.toString()) != null }

internal fun mosfilmPageUrl(page: Int): String {
    require(page in 2..1000)
    return MOSFILM_URL + "?component_code=catalog-filters&sort=news&page=" + page
}

internal fun parseMosfilmPage(body: String): List<Video> {
    require(body.length <= CatalogTransport.MAX_BYTES)
    val clean = body.trim().removePrefix("\uFEFF").trim()
    if (!clean.startsWith("{")) return parseMosfilmCatalog(clean)
    val payload = JSONObject(clean)
    val html = payload.getString("content")
    if (html.isBlank()) return emptyList()
    return parseMosfilmCatalog(html)
}

suspend fun loadMosfilm(page: Int = 1): List<Video> = withContext(Dispatchers.IO) {
    if (page == 1) parseMosfilmCatalog(readMosfilm(MOSFILM_URL))
    else parseMosfilmPage(CatalogTransport.getAjax(mosfilmPageUrl(page)) {
        httpsUrl(it.toString()) && it.port == -1 && it.host in setOf("www.mosfilm.ru", "mosfilm.ru")
    })
}
suspend fun resolveMosfilm(video:Video):Video? = withContext(Dispatchers.IO){
    require(video.mime==MOSFILM_PAGE && mosfilmFilmUrl(video.url))
    val body=readMosfilm(video.url)
    mosfilmDirectMedia(body,video.url)?.let{return@withContext video.copy(url=it.first,mime=it.second)}
    mosfilmPublishedRutube(body,video.url)?.let{video.copy(url=it,mime=RUTUBE_PAGE)}
}

// The film's own official Mosfilm page may publish an ordinary RuTube player.
// Use that published player, not a stream extracted from its implementation.
internal fun mosfilmPublishedRutube(html:String,base:String):String?{
    require(html.length<=CatalogTransport.MAX_BYTES && mosfilmFilmUrl(base))
    val doc=Jsoup.parse(html,base)
    fun canonical(raw:String):String?{
        if(raw.isBlank()||raw.length>2048)return null
        val uri=runCatching{URI(base).resolve(raw.trim())}.getOrNull()?:return null
        if(!httpsUrl(uri.toString())||uri.port!=-1||uri.host?.lowercase(java.util.Locale.ROOT) !in setOf("rutube.ru","www.rutube.ru")||uri.rawQuery!=null||uri.fragment!=null)return null
        val id=Regex("/(?:video|play/embed)/([a-fA-F0-9]{32})/?").matchEntire(uri.path)?.groupValues?.get(1)?:return null
        return "https://rutube.ru/video/$id/"
    }
    // Original MosfilmService::details reads data-tab-src from the full-film
    // modal and handles trailers separately. Do not select a trailer as a film.
    val players=doc.select(".modal-video-player")
    for(player in players.take(20)){
        if(player.text().contains("Трейлер",true))continue
        for(tab in player.select("[data-tab-src]").take(30)){
            canonical(tab.attr("data-tab-src"))?.let{return it}
        }
    }
    // Older publisher markup, only if no full-film modal structure is present.
    if(players.isNotEmpty())return null
    for(el in doc.select("iframe[src],iframe[data-src],a[href],[data-video],[data-url],[data-src]").take(3000)){
        for(attr in listOf("src","data-src","href","data-video","data-url")){
            canonical(el.attr(attr))?.let{return it}
        }
    }
    return null
}
