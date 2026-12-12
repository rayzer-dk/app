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
    mosfilmDirectMedia(readMosfilm(video.url),video.url)?.let{video.copy(url=it.first,mime=it.second)}
}
