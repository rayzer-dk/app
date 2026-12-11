package com.glavtvnext.player
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.jsoup.Jsoup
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
        val image=a.select("img,[data-src],[data-original],[style]").firstNotNullOfOrNull{el->
            listOf("data-src","data-original","src").firstNotNullOfOrNull{attr->officialMosfilmUrl(el.attr(attr),base)}
                ?:Regex("""url\(\s*['"]?([^'")]+)""",RegexOption.IGNORE_CASE).find(el.attr("style"))?.groupValues?.get(1)?.let{officialMosfilmUrl(it,base)}
        }.orEmpty()
        val old=rows[canonical]
        if(old==null||old.image.isBlank()&&image.isNotBlank())rows[canonical]=Video(videoId(canonical),title,canonical,image,"Фильмотека",details,MOSFILM_PAGE)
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
private fun readMosfilm(url:String):String{
    var current=officialMosfilmUrl(url)?:error("Некорректный адрес")
    repeat(4){
        val conn=URL(current).openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=10000;conn.readTimeout=15000
            val status=conn.responseCode
            if(status in setOf(301,302,303,307,308)){
                current=officialMosfilmUrl(conn.getHeaderField("Location").orEmpty(),current)?:error("Недопустимый переход")
            }else{
                check(status in 200..299){"Мосфильм: HTTP $status"}
                return conn.inputStream.use{input->
                    val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
                    while(true){val n=input.read(buf);if(n<0)break;check(out.size()+n<=8*1024*1024);out.write(buf,0,n)}
                    out.toString("UTF-8")
                }
            }
        }finally{conn.disconnect()}
    }
    error("Слишком много перенаправлений")
}
suspend fun loadMosfilm():List<Video> = withContext(Dispatchers.IO){parseMosfilmCatalog(readMosfilm(MOSFILM_URL))}
suspend fun resolveMosfilm(video:Video):Video? = withContext(Dispatchers.IO){
    require(video.mime==MOSFILM_PAGE && mosfilmFilmUrl(video.url))
    mosfilmDirectMedia(readMosfilm(video.url),video.url)?.let{video.copy(url=it.first,mime=it.second)}
}
