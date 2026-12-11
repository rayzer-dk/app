package com.glavtvnext.player
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.jsoup.Jsoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val PEREDELKA_CATALOG="Peredelka Catalogue"
const val PEREDELKA_PAGE="application/vnd.glavtv.peredelka-page"
const val PEREDELKA_KV="https://peredelka.tv/episodes/kv/"
const val PEREDELKA_DO="https://peredelka.tv/episodes/do/"
val peredelkaFeeds=listOf(Feed("Квартирный вопрос",PEREDELKA_KV,PEREDELKA_CATALOG,"peredelka"),
    Feed("Дачный ответ",PEREDELKA_DO,PEREDELKA_CATALOG,"peredelka"))
private fun publisherUrl(raw:String,base:String):String?=runCatching{
    require(raw.isNotBlank())
    val u=URI(base).resolve(raw.trim())
    u.toString().takeIf{httpsUrl(it)&&u.port==-1&&u.host.lowercase(java.util.Locale.ROOT) in setOf("peredelka.tv","www.peredelka.tv")}
}.getOrNull()
fun peredelkaEpisodeUrl(url:String):Boolean=runCatching{
    publisherUrl(url,PEREDELKA_KV)==url && Regex("""/episodes/(kv|do)/[^/]+/?""").matches(URI(url).path) && URI(url).rawQuery==null && URI(url).fragment==null
}.getOrDefault(false)
fun peredelkaPageUrl(feed:Feed,page:Int):String{
    require(peredelkaFeeds.contains(feed)&&page in 1..1000)
    return feed.url+if(page==1)"" else "?PAGEN_1="+page
}
// Independent parser of the public publisher catalogue format observed in GlavTV 6.5.76.
fun parsePeredelkaCatalog(html:String,feed:Feed):List<Video>{
    require(peredelkaFeeds.contains(feed)&&html.length<=8*1024*1024)
    val rows=linkedMapOf<String,Video>()
    val doc=Jsoup.parse(html,feed.url)
    for(card in doc.select("div.base-card.grid-item,div.base-card.base-card_big")){
        val a=card.selectFirst("a.base-card__title[href]")?:continue
        val link=publisherUrl(a.attr("href"),feed.url)?:continue
        val path=URI(link).path
        if(!path.startsWith(URI(feed.url).path)||!peredelkaEpisodeUrl(link))continue
        val url="https://peredelka.tv"+path.trimEnd('/')+"/"
        val title=a.text().trim().take(250)
        if(title.isBlank()||title.startsWith("Анонс",true))continue
        val image=card.select("img,[class*=image],[style]").firstNotNullOfOrNull{el->
            listOf("data-src","data-original","src").firstNotNullOfOrNull{publisherUrl(el.attr(it),feed.url)}
                ?:Regex("""url\(\s*['"]?([^'")]+)""",RegexOption.IGNORE_CASE).find(el.attr("style"))?.groupValues?.get(1)?.let{publisherUrl(it,feed.url)}
        }.orEmpty()
        val description=card.selectFirst(".base-card__text")?.text()?.take(3000).orEmpty()
        rows[url]=Video(videoId(url),title,url,image,feed.name,description,PEREDELKA_PAGE)
        if(rows.size>=100)break
    }
    require(rows.isNotEmpty()){"Переделка: нет доступных выпусков"}
    return rows.values.toList()
}
// Use explicitly published native HTML video sources only. Embedded players stay on publisher page.
fun peredelkaMedia(html:String,base:String):Pair<String,String>?{
    require(html.length<=8*1024*1024&&peredelkaEpisodeUrl(base))
    for(el in Jsoup.parse(html,base).select("video[src],video source[src]")){
        val url=publisherUrl(el.attr("src"),base)?:continue
        val path=URI(url).path.lowercase(java.util.Locale.ROOT)
        val type=when{
            path.endsWith(".m3u8")->"application/x-mpegURL"
            path.endsWith(".mpd")->"application/dash+xml"
            path.endsWith(".mp4")->"video/mp4"
            else->continue
        }
        return url to type
    }
    return null
}
private fun readPeredelka(url:String):String{
    var current=publisherUrl(url,PEREDELKA_KV)?:error("Некорректный адрес")
    repeat(4){
        val conn=URL(current).openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=10000;conn.readTimeout=15000
            val status=conn.responseCode
            if(status in setOf(301,302,303,307,308)){
                current=publisherUrl(conn.getHeaderField("Location").orEmpty(),current)?:error("Перенаправление за пределы сервиса")
            }else{
                check(status in 200..299){"Переделка: HTTP "+status}
                return conn.inputStream.use{input->
                    val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
                    while(true){val k=input.read(buf);if(k<0)break;check(out.size()+k<=8*1024*1024);out.write(buf,0,k)}
                    out.toString("UTF-8")
                }
            }
        }finally{conn.disconnect()}
    }
    error("Слишком много перенаправлений")
}
suspend fun loadPeredelka(feed:Feed,page:Int=1):List<Video> = withContext(Dispatchers.IO){
    parsePeredelkaCatalog(readPeredelka(peredelkaPageUrl(feed,page)),feed)
}
suspend fun resolvePeredelka(video:Video):Video? = withContext(Dispatchers.IO){
    require(video.mime==PEREDELKA_PAGE&&peredelkaEpisodeUrl(video.url))
    peredelkaMedia(readPeredelka(video.url),video.url)?.let{video.copy(url=it.first,mime=it.second)}
}
