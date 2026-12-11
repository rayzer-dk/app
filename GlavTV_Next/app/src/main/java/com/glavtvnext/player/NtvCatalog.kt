package com.glavtvnext.player

import java.net.URI
import java.net.URL
import java.io.StringReader
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val NTV_CATALOG = "NTV Catalog"
const val NTV_PAGE = "application/vnd.glavtv.ntv-page"
private const val NTV_SITE = "https://www.ntv.ru"
const val NTV_CATALOG_URL = "https://www.ntv.ru/peredacha/svoya_igra/issues/58980?page=1"
val ntvFeed = Feed("Своя игра · НТВ",NTV_CATALOG_URL,NTV_CATALOG,"svoyaigra")

private fun ntvHost(uri: URI): Boolean {
    val h=uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
    return httpsUrl(uri.toString()) && uri.port==-1 && (h=="ntv.ru" || h.endsWith(".ntv.ru"))
}
private fun entityText(s:String):String = s.replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replace("&nbsp;"," ").replace("&mdash;","—").replace("&ndash;","–").replace("&laquo;","«").replace("&raquo;","»").replace("&#160;"," ").replace("&lt;","<").replace("&gt;",">")
private fun ntvUrl(raw:String,base:String=NTV_SITE):String? = runCatching {
    require(raw.isNotBlank())
    val uri=URI(base).resolve(entityText(raw.trim()))
    uri.toString().takeIf{ntvHost(uri)}
}.getOrNull()
private val attrs=Regex("""\b([a-z0-9:_-]+)\s*=\s*(['"])(.*?)\2""",setOf(RegexOption.IGNORE_CASE,RegexOption.DOT_MATCHES_ALL))
private fun attributes(tag:String)=attrs.findAll(tag).associate{it.groupValues[1].lowercase(java.util.Locale.ROOT) to entityText(it.groupValues[3])}
private val episodePath=Regex("""/peredacha/svoya_igra/m\d+/o\d+(?:/video)?/?""")
private val anchor=Regex("""<a\b([^>]*)>(.*?)</a\s*>""",setOf(RegexOption.IGNORE_CASE,RegexOption.DOT_MATCHES_ALL))
private val imgTag=Regex("""<img\b[^>]*>""",RegexOption.IGNORE_CASE)
private fun plainNtv(raw:String):String = entityText(raw.replace(Regex("""<[^>]+>""")," ")).replace(Regex("""\s+""")," ").trim()

// Public publisher catalogue, based on the observed original 6.5.76 service's episode URLs.
fun parseNtvCatalog(html:String):List<Video>{
    require(html.length<=8*1024*1024)
    val rows=linkedMapOf<String,Video>()
    for(a in anchor.findAll(html)){
        val attr=attributes(a.groupValues[1])
        val url=ntvUrl(attr["href"].orEmpty()) ?: continue
        val uri=URI(url)
        if(!episodePath.matches(uri.path))continue
        val canonical=NTV_SITE+uri.path.removeSuffix("/").removeSuffix("/video")
        val content=a.groupValues[2]
        val imageAttr=imgTag.find(content)?.value?.let(::attributes).orEmpty()
        val title=listOf(attr["title"],attr["aria-label"],imageAttr["alt"],plainNtv(content)).filterNotNull().firstOrNull{it.isNotBlank()}.orEmpty().take(250)
        val image=listOf("data-src","data-original","data-lazy-src","src").firstNotNullOfOrNull{ntvUrl(imageAttr[it].orEmpty())}.orEmpty()
        val old=rows[canonical]
        val rawTitle=title.ifBlank{old?.title ?: "Выпуск "+URI(canonical).path.substringAfterLast('/')}
        val heading=Regex("""Выпуск от \d{1,2} [а-яё]+ \d{4} года""",RegexOption.IGNORE_CASE).find(rawTitle)?.value
        val name=heading?:rawTitle.take(100)
        val details=if(heading!=null)rawTitle.substringAfter(heading).trim().removePrefix("0+").trim() else rawTitle.takeIf{it!=name}.orEmpty()
        rows[canonical]=Video(videoId(canonical),name,canonical,image.ifBlank{old?.image.orEmpty()},"Своя игра",details.ifBlank{old?.description.orEmpty()},mime=NTV_PAGE)
        if(rows.size>=100)break
    }
    require(rows.isNotEmpty()){"НТВ: нет доступных выпусков"}
    return rows.values.toList()
}
fun ntvVideoId(html:String):String? {
    val tags=Regex("""<meta\b[^>]*>""",RegexOption.IGNORE_CASE)
    for(tag in tags.findAll(html)){
        val a=attributes(tag.value)
        if(!a["property"].equals("ya:ovs:feed_url",true))continue
        val url=ntvUrl(a["content"].orEmpty()) ?: continue
        val id=Regex("""/(?:exp/)?video/(\d{1,15})/?""").matchEntire(URI(url).path)?.groupValues?.get(1)
        if(id!=null)return id
    }
    return null
}
fun ntvMedia(xml:String):Pair<String,String>?{
    require(xml.length<=8*1024*1024)
    require(!Regex("""<!\s*(DOCTYPE|ENTITY)""",RegexOption.IGNORE_CASE).containsMatchIn(xml))
    val factory=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=true;isExpandEntityReferences=false}
    val builder=factory.newDocumentBuilder()
    builder.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entities disabled")}
    val doc=builder.parse(InputSource(StringReader(xml)))
    val tags=listOf("hls" to "application/x-mpegURL","dash" to "application/dash+xml","file" to "video/mp4","hifile" to "video/mp4")
    for((tag,mime) in tags){
        val nodes=doc.getElementsByTagNameNS("*",tag)
        for(i in 0 until nodes.length){
            val u=ntvUrl(nodes.item(i).textContent.orEmpty())?:continue
            val p=URI(u).path.lowercase(java.util.Locale.ROOT)
            if((tag=="hls"&&p.endsWith(".m3u8"))||(tag=="dash"&&p.endsWith(".mpd"))||(tag in setOf("file","hifile")&&p.endsWith(".mp4")))return u to mime
        }
    }
    return null
}
private fun readNtv(url:String):String{
    var current=ntvUrl(url)?:error("Неверный адрес НТВ")
    repeat(4){
        val conn=URL(current).openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=10000;conn.readTimeout=15000
            val status=conn.responseCode
            if(status in setOf(301,302,303,307,308)){
                current=ntvUrl(conn.getHeaderField("Location").orEmpty(),current)?:error("Недопустимый адрес перенаправления")
            }else{
                check(status in 200..299){"НТВ: HTTP $status"}
                return conn.inputStream.use{input->
                    val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
                    while(true){val n=input.read(buf);if(n<0)break;check(out.size()+n<=8*1024*1024);out.write(buf,0,n)}
                    out.toString("UTF-8")
                }
            }
        }finally{conn.disconnect()}
    }
    error("НТВ: слишком много перенаправлений")
}
suspend fun loadNtvCatalog(page:Int=1):List<Video> = withContext(Dispatchers.IO){require(page in 1..1000);parseNtvCatalog(readNtv(NTV_CATALOG_URL.substringBefore("?")+"?page=$page"))}
suspend fun resolveNtv(video:Video):Video = withContext(Dispatchers.IO){
    require(video.mime==NTV_PAGE && ntvHost(URI(video.url)) && episodePath.matches(URI(video.url).path))
    val id=ntvVideoId(readNtv(video.url))?:error("НТВ не предоставил публичный идентификатор видео")
    val media=ntvMedia(readNtv(NTV_SITE+"/vi"+id+"/"))?:error("НТВ не предоставил поддерживаемый открытый поток")
    video.copy(url=media.first,mime=media.second)
}
