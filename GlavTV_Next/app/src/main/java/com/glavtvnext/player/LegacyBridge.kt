package com.glavtvnext.player
import java.io.StringReader
import java.net.URI
import java.net.URL
import java.net.HttpURLConnection
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LegacyNode(val title:String,val description:String,val image:String,val category:String,val link:String?,val media:List<Video>,val children:List<LegacyNode>,val restricted:Boolean,val searchUrl:String?=null,val quality:String="",val translation:String="",val year:String="",val serialInfo:String="",val rating:String="")
data class LegacyPage(val title:String,val template:String,val nodes:List<LegacyNode>,val pagination:String="",val message:String?=null,val searchUrl:String?=null,val currentPage:Int?=null,val totalPages:Int?=null,val thumbnailRatio:Int?=null)
private fun Element.parts(tag:String):List<Element> = (0 until childNodes.length).mapNotNull{childNodes.item(it) as? Element}.filter{it.tagName==tag}
private fun Element.field(tag:String):String=parts(tag).firstOrNull()?.textContent?.trim().orEmpty()
private fun Element.entries():List<Element> = parts("items").flatMap{it.parts("item")}+parts("item")
private fun URI.portOrDefault():Int=if(port!=-1)port else if(scheme.equals("https",true))443 else 80
fun validLegacyServer(value:String):Boolean=runCatching{
    val u=URI(value)
    u.userInfo==null && u.fragment==null && !u.host.isNullOrBlank() && u.port in -1..65535 && u.port!=0 &&
        (u.scheme.equals("https",true) || u.scheme.equals("http",true)&&(u.host=="127.0.0.1"||u.host.equals("localhost",true)))
}.getOrDefault(false)
fun legacySameOrigin(base:String,value:String):Boolean=runCatching{
    val a=URI(base);val b=URI(value)
    validLegacyServer(base)&&validLegacyServer(value)&&a.scheme.equals(b.scheme,true)&&a.host.equals(b.host,true)&&a.portOrDefault()==b.portOrDefault()
}.getOrDefault(false)
private fun resolveLegacy(base:String,raw:String):String?=runCatching{
    require(raw.isNotBlank() && raw.length<=8192 && raw.none{it.isWhitespace()})
    if(raw.startsWith("?"))base.substringBefore('?')+raw else URI(base).resolve(raw).normalize().toString()
}.getOrNull()
fun legacyNavigation(base:String,raw:String):String? {
    val value=resolveLegacy(base,raw)?:return null
    if(!legacySameOrigin(base,value))return null
    val params=runCatching{URI(value).rawQuery.orEmpty().split('&').filter{it.isNotBlank()}.map{
        java.net.URLDecoder.decode(it.substringBefore('='),"UTF-8").lowercase(Locale.ROOT) to
            java.net.URLDecoder.decode(it.substringAfter('=',""),"UTF-8").lowercase(Locale.ROOT)
    }}.getOrNull()?:return null
    val forbidden=Regex("^(save|set|delete|remove|reset|clear|uninstall|install|update|login|logout|auth|register|password|exec|proxy|prelogin|ondesktop|fromdesktop|sortdesktop).*")
    if(params.any{(k,v)->k in setOf("password","token","cookie","authorization","apikey","api_key") || k=="req"&&forbidden.matches(v)})return null
    return value
}
private fun artwork(base:String,raw:String):String {
    val value=resolveLegacy(base,raw)?:return ""
    return value.takeIf{httpsUrl(it)||legacySameOrigin(base,it)}.orEmpty()
}
private fun restricted(item:Element):Boolean =
    explicitlyAdult(item.field("title")) || explicitlyAdult(item.field("category")) ||
    item.field("ageRestricted").equals("true",true) || item.field("ageRestricted")=="1" ||
    (item.field("age").removeSuffix("+").toIntOrNull()?:0)>=18 ||
    originalSources.any{it.ageRestricted && (item.field("id").equals(it.id,true) || item.field("title").equals(it.title,true))}
private fun legacyMediaMime(value:String,url:String):String? {
    val type=resolveMediaMime(value,url)
    // Only actual media enclosures, not the original input/command/player-page actions.
    return type.takeIf{it.startsWith("video/") || it.startsWith("audio/") || it.startsWith("image/") ||
        it in setOf("application/x-mpegURL","application/dash+xml","application/vnd.ms-sstr+xml","application/rtsp")}
}
// Match only a service actually advertised by the configured catalogue root.
fun legacySourceLink(root:String,page:LegacyPage,id:String):String? {
    if(id !in (originalSources+additionalSources).filterNot{it.ageRestricted}.map{it.id})return null
    return page.nodes.firstNotNullOfOrNull{node->
        if(node.restricted)return@firstNotNullOfOrNull null
        val link=legacyNavigation(root,node.link.orEmpty())?:return@firstNotNullOfOrNull null
        val params=runCatching{URI(link).rawQuery.orEmpty().split('&').map{
            java.net.URLDecoder.decode(it.substringBefore('='),"UTF-8") to
                java.net.URLDecoder.decode(it.substringAfter('=',""),"UTF-8")
        }}.getOrNull()?:return@firstNotNullOfOrNull null
        link.takeIf{params.filter{it.first=="srv"}.map{it.second}==listOf(id) &&
            params.count{it.first=="req"}==1}
    }
}
fun legacySearchUrl(base:String,endpoint:String,term:String):String? {
    val safe=legacyNavigation(base,endpoint)?:return null
    if(term.isBlank() || term.length>200)return null
    val query=URI(safe).rawQuery.orEmpty()
    val keys=query.split('&').filter{it.isNotBlank()}.map{java.net.URLDecoder.decode(it.substringBefore('='),"UTF-8")}
    if("input" in keys)return null
    val result=safe+(if(safe.contains('?')) "&" else "?")+"input="+java.net.URLEncoder.encode(term.trim(),"UTF-8")
    return legacyNavigation(base,result)
}
// Original ServiceTools::getToPageLink replaces the page parameter in the current request.
fun legacyPageUrl(base:String,current:String,page:Int):String? {
    if(page<1 || page>100000)return null
    val safe=legacyNavigation(base,current)?:return null
    val u=URI(safe)
    val existing=u.rawQuery.orEmpty().split('&').filter{it.isNotBlank()}
    val decoded=runCatching{existing.map{java.net.URLDecoder.decode(it.substringBefore('='),"UTF-8")}}.getOrNull()?:return null
    if(!decoded.contains("srv") || !decoded.contains("req"))return null
    val kept=existing.filterIndexed{i,_->decoded[i]!="page"}
    return legacyNavigation(base,safe.substringBefore('?')+"?"+(kept+"page=$page").joinToString("&"))
}
fun parseLegacyPage(text:String,base:String):LegacyPage{
    require(validLegacyServer(base)){"Недопустимый адрес сервера"}
    require(text.length<=8*1024*1024 && !Regex("""<!\s*(DOCTYPE|ENTITY)""",RegexOption.IGNORE_CASE).containsMatchIn(text)){"Небезопасный или слишком большой XML"}
    val factory=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=false;isExpandEntityReferences=false}
    val builder=factory.newDocumentBuilder()
    builder.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entities disabled")}
    val doc=builder.parse(InputSource(StringReader(text))).documentElement
    val root=if(doc.tagName=="rss")doc.parts("channel").singleOrNull()?:error("Нет канала XML") else doc
    if(root.tagName=="message")return LegacyPage(root.field("caption").take(150),"message",emptyList(),message=root.field("text").ifBlank{root.field("message")}.ifBlank{"Сервер вернул сообщение. Проверьте настройки сервера."}.take(2000))
    require(root.tagName=="channel"){"Сервер не вернул каталог GlavTV XML"}
    val title=root.field("title").take(200).ifBlank{"Каталог сервера"}
    var count=0
    fun node(el:Element,depth:Int,parentCategory:String,parentImage:String,adultParent:Boolean):LegacyNode{
        require(depth<=12 && ++count<=10000){"Слишком большой каталог"}
        val name=el.field("title").take(250).ifBlank{"Раздел"}
        val category=el.field("category").take(150).ifBlank{parentCategory}
        val desc=el.field("description").take(3000)
        val adult=adultParent||restricted(el)
        val image=listOf("thumbnail","mediathumbnail","media:thumbnail","poster","image","icon","logo","cover","preview").firstNotNullOfOrNull{tag->
            el.parts(tag).firstOrNull()?.let{artwork(base,it.getAttribute("url").ifBlank{it.textContent.orEmpty()}).takeIf{it.isNotBlank()}}
        }?:parentImage
        val quality=el.field("quality").ifBlank{el.field("movieQuality")}.take(80)
        val translation=el.field("translation").take(150)
        val year=el.field("year").take(20)
        val serial=el.field("serialInfo").take(150)
        val rating=el.field("rating").ifBlank{el.field("kpRating")}.take(40)
        val media=(el.parts("enclosures").flatMap{it.parts("enclosure")}+el.parts("enclosure")).mapNotNull{enc->
            if(enc.getAttribute("headers").isNotBlank())return@mapNotNull null
            val url=resolveLegacy(base,enc.getAttribute("url"))?:return@mapNotNull null
            if(!playableUrl(url) && !legacySameOrigin(base,url))return@mapNotNull null
            val type=legacyMediaMime(enc.getAttribute("type"),url)?:return@mapNotNull null
            val details=listOf(desc,year,quality,translation,serial).filter(String::isNotBlank).joinToString(" · ").take(3000)
            Video(videoId(url),name,url,image.ifBlank{if(type.startsWith("image/"))url else ""},category,details,type,ageRestricted=adult)
        }.distinctBy{it.id}
        return LegacyNode(name,desc,image,category,legacyNavigation(base,el.field("link")),media,
            el.entries().map{node(it,depth+1,category,image,adult)},adult,legacyNavigation(base,el.field("searchUrl")),quality,translation,year,serial,rating)
    }
    val pager=root.parts("pager").firstOrNull()
    val pagination=pager?.let{listOf(it.field("current"),it.field("pages"),it.field("total")).joinToString(" / ").take(80)}.orEmpty()
    return LegacyPage(title,root.field("template").take(80),root.entries().map{node(it,0,title,"",restricted(root))},pagination,searchUrl=legacyNavigation(base,root.field("searchUrl")),
        currentPage=pager?.field("current")?.toIntOrNull()?.takeIf{it>0},totalPages=pager?.field("pages")?.toIntOrNull()?.takeIf{it>0},thumbnailRatio=root.field("thumbRatio").toIntOrNull())
}
suspend fun fetchLegacyPage(root:String,url:String):LegacyPage=withContext(Dispatchers.IO){
    require(legacySameOrigin(root,url))
    var current=url
    repeat(4){
        val conn=URL(current).openConnection() as HttpURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=6000;conn.readTimeout=12000
            conn.setRequestProperty("Accept","application/xml, text/xml")
            val status=conn.responseCode
            if(status in setOf(301,302,303,307,308)){
                current=legacyNavigation(root,resolveLegacy(current,conn.getHeaderField("Location").orEmpty()).orEmpty())?:error("Переход за пределы сервера")
            }else{
                check(status in 200..299){"Сервер: HTTP $status"}
                val data=conn.inputStream.use{input->
                    val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
                    while(true){val n=input.read(buf);if(n<0)break;check(out.size()+n<=8*1024*1024){"Каталог слишком большой"};out.write(buf,0,n)}
                    out.toString("UTF-8")
                }
                return@withContext parseLegacyPage(data,current)
            }
        }finally{conn.disconnect()}
    }
    error("Слишком много перенаправлений")
}


// Only discover a compatible companion on the same device, never scan a network.
const val LOCAL_COMPATIBILITY_ROOT="http://127.0.0.1:19090/GlavTV/"
suspend fun discoverLocalCompatibility():LegacyPage?=withContext(Dispatchers.IO){
    val conn=URL(LOCAL_COMPATIBILITY_ROOT).openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false;conn.connectTimeout=1000;conn.readTimeout=1500
        if(conn.responseCode!=200 || conn.getHeaderField("X-GlavTV-Compatibility")!="1")return@withContext null
        val data=conn.inputStream.use{input->
            val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
            while(true){val n=input.read(buf);if(n<0)break;check(out.size()+n<=2*1024*1024);out.write(buf,0,n)}
            out.toString("UTF-8")
        }
        parseLegacyPage(data,LOCAL_COMPATIBILITY_ROOT).takeIf{it.message==null && it.nodes.isNotEmpty()}
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){null}
    finally{conn.disconnect()}
}

fun appendLegacyPage(previous:LegacyPage,next:LegacyPage):LegacyPage{
    require(next.message==null){"Сервер вернул сообщение вместо следующей страницы"}
    require(previous.currentPage!=null && next.currentPage==previous.currentPage+1){"Сервер не предоставил следующую страницу"}
    require(previous.nodes.size+next.nodes.size<=10000){"Достигнут предел размера каталога"}
    fun key(n:LegacyNode):String = n.link ?: n.media.firstOrNull()?.url ?: (n.title+"\u0000"+n.image+"\u0000"+n.category)
    val existing=previous.nodes.mapTo(hashSetOf(),::key)
    val added=next.nodes.filter{existing.add(key(it))}
    return previous.copy(nodes=previous.nodes+added,currentPage=next.currentPage,
        totalPages=if(added.isEmpty())next.currentPage else next.totalPages ?: previous.totalPages,
        pagination=next.pagination)
}
