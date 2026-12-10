package com.glavtvnext.player

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

private fun Element.children(tag: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }
private fun Element.text(tag: String): String = children(tag).firstOrNull()?.textContent?.trim().orEmpty()
private fun Element.items():List<Element> = children("items").flatMap{it.children("item")}+children("item")
private fun xmlMediaUrl(raw:String,base:String):String{
    val value=raw.trim()
    if(value.isEmpty()||value.any{it.isWhitespace()})return ""
    return runCatching{
        val uri=URI(value)
        val resolved=if(uri.isAbsolute)uri else {
            if(!httpsUrl(base))return ""
            URI(base).resolve(uri)
        }
        resolved.toString()
    }.getOrDefault("")
}
private fun Element.artwork(base:String):String {
    for(tag in listOf("thumbnail","mediathumbnail","media:thumbnail","poster","image","icon")){
        val el=children(tag).firstOrNull()?:continue
        val candidate=xmlMediaUrl(el.getAttribute("url").ifBlank{el.textContent.orEmpty()},base)
        if(httpsUrl(candidate))return candidate
    }
    return ""
}
private fun Element.restricted():Boolean =
    explicitlyAdult(text("category")) || explicitlyAdult(text("title")) ||
    text("ageRestricted").equals("true",true) || text("ageRestricted")=="1" ||
    text("age").trim().removeSuffix("+").toIntOrNull()?.let{it>=18}==true
private fun xmlMime(value:String):String? {
    val type=value.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
    return when{
        type in setOf("application/x-mpegurl","application/vnd.apple.mpegurl")->"application/x-mpegURL"
        type in setOf("application/dash+xml","application/vnd.ms-sstr+xml","application/rtsp","video/mp4","video/mpeg","video/mp2t","video/webm","video/x-matroska","video/quicktime")->type
        else->null
    }
}
/** Imports explicit media from the original 2.0.813 XmlTools::channelToXml and
 * the alternate RSS-style Channel/Item serializer. Local menu actions are not video. */
fun parseGlavXml(text:String,base:String=""):List<Video>{
    require(text.length<=8*1024*1024){"XML слишком большой"}
    require(!Regex("<!\\s*(DOCTYPE|ENTITY)",RegexOption.IGNORE_CASE).containsMatchIn(text)){"DTD и сущности запрещены"}
    val factory=DocumentBuilderFactory.newInstance().apply{isNamespaceAware=false;isExpandEntityReferences=false}
    val builder=factory.newDocumentBuilder()
    builder.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entities disabled")}
    val document=builder.parse(InputSource(StringReader(text))).documentElement
    val root=if(document.tagName=="rss")document.children("channel").singleOrNull()?:error("Ожидается канал GlavTV") else document
    require(root.tagName=="channel"){"Ожидается канал GlavTV, а не сообщение или страница авторизации"}
    val videos=mutableListOf<Video>()
    val category=root.text("title").take(150).ifBlank{"GlavTV XML"}
    var visited=0
    fun visit(item:Element,depth:Int,parentTitle:String,parentImage:String,parentCategory:String,parentRestricted:Boolean){
        require(depth<=12 && ++visited<=20000){"Слишком большой или глубокий каталог"}
        val title=item.text("title").take(250).ifBlank{parentTitle}
        val image=item.artwork(base).ifBlank{parentImage}
        val group=item.text("category").take(150).ifBlank{parentCategory}
        val restricted=parentRestricted||item.restricted()
        val description=item.text("description").take(3000)
        val tags=listOf("year","country","genres","quality").map{item.text(it).take(100)}.filter{it.isNotBlank()}
        if(title.isNotBlank()){
            for(enc in item.children("enclosures").flatMap{it.children("enclosure")}+item.children("enclosure")){
                if(enc.getAttribute("headers").isNotBlank())continue
                val url=xmlMediaUrl(enc.getAttribute("url"),base)
                if(!playableUrl(url))continue
                val mime=xmlMime(enc.getAttribute("type"))?:continue
                val details=(listOf(description).filter{it.isNotBlank()}+tags).joinToString(" · ").take(3000)
                videos+=Video(videoId(url),title,url,image,group,details,mime,ageRestricted=restricted)
                require(videos.size<=10000){"Слишком много видео"}
            }
        }
        item.items().forEach{visit(it,depth+1,title,image,group,restricted)}
    }
    root.items().forEach{visit(it,0,"",root.artwork(base),category,root.restricted())}
    return mergeVideos(videos)
}
