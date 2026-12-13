package com.glavtvnext.player

import java.net.URI
import org.jsoup.Jsoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val KINO_BASE="https://kino.is"
internal fun kinoBdDirectoryUrl(page:Int):String{
    require(page in 1..100)
    return KINO_BASE+"/catalog"+if(page==1)"" else "/page/$page"
}
internal fun validKinoBdInformationUrl(url:String):Boolean=runCatching{
    val uri=URI(url)
    httpsUrl(url) && uri.host=="kino.is" && uri.port==-1 && uri.rawQuery==null && uri.fragment==null &&
        uri.path.matches(Regex("/film/[0-9]{1,12}/?"))
}.getOrDefault(false)

// kino.is now advertises itself as an information directory only.
// Read only the visible public catalogue; no player, tokens, private API or media extraction.
internal fun parseKinoBdPublicDirectory(body:String,page:Int):PublicArchivePage{
    require(body.length<=CatalogTransport.MAX_BYTES)
    val base=kinoBdDirectoryUrl(page)
    val doc=Jsoup.parse(body,base)
    val rows=linkedMapOf<String,ProviderMovie>()
    val listPattern=Regex("""^(.+?)\s*((?:18|19|20)\d{2})(?:\s*[-–]\s*(?:\d{4}|\.\.\.|…))?\s*·\s*(Фильмы|Сериалы|Мультфильмы|Мультсериалы|Аниме)\s*(\d(?:[.,]\d)?|10(?:[.,]0)?)?$""",RegexOption.IGNORE_CASE)
    val tilePattern=Regex("""^\s*(?:(\d(?:[.,]\d)?|10(?:[.,]0)?)\s*(?:\d{1,3}\s*)?◎?\s*)?(.+?)\s*((?:18|19|20)\d{2})\s*(сериал)?\s*$""",RegexOption.IGNORE_CASE)
    for(link in doc.select("a[href]").take(4000)){
        val raw=link.absUrl("href")
        if(!validKinoBdInformationUrl(raw))continue
        val url=raw.trimEnd('/')
        val line=link.text().trim().take(400)
        val list=listPattern.matchEntire(line)
        val tile=if(list==null)tilePattern.matchEntire(line) else null
        if(list==null && tile==null)continue
        val title=(list?.groupValues?.get(1)?:tile!!.groupValues[2]).trim()
        if(title.isBlank()||title.length>250||explicitlyAdult(title))continue
        val year=list?.groupValues?.get(2)?:tile!!.groupValues[3]
        val kind=list?.groupValues?.get(3)?:if(tile!!.groupValues[4].isNotBlank())"Сериалы" else "Фильмы"
        val rating=list?.groupValues?.get(4)?:tile!!.groupValues[1]
        val image=link.posterArtwork(base)
        val old=rows[url]
        val row=ProviderMovie(title,year=year,kind=kind,rating=rating.replace(',','.'),image=image.ifBlank{old?.image.orEmpty()},informationUrl=url)
        if(old==null || list!=null || old.image.isBlank())rows[url]=row
        if(rows.size>=500)break
    }
    val next=page<100 && doc.select("a[href]").any{it.absUrl("href")==kinoBdDirectoryUrl(page+1)}
    require(rows.isNotEmpty()){"KinoBD: публичный справочник не вернул записи"}
    return PublicArchivePage(rows.values.toList(),next)
}
internal suspend fun loadKinoBdPublicDirectory(page:Int):PublicArchivePage=withContext(Dispatchers.IO){
    val body=CatalogTransport.get(kinoBdDirectoryUrl(page)){
        httpsUrl(it.toString()) && it.host=="kino.is" && it.port==-1 && it.rawQuery==null &&
            it.path.matches(Regex("/catalog(?:/page/[0-9]{1,3})?/?"))
    }
    parseKinoBdPublicDirectory(body,page)
}
