package com.glavtvnext.player

import java.net.URI
import org.jsoup.Jsoup
import org.json.JSONObject
import org.json.JSONArray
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
// Documented public API: https://github.com/kino-is/api/blob/main/openapi.yaml
internal fun kinoBdApiUrl(page:Int):String{
    require(page in 1..100)
    return "$KINO_BASE/api/catalog?lang=ru&page=$page"
}
private fun JSONObject.clean(key:String):String =
    if(isNull(key))"" else opt(key)?.takeUnless{it is JSONObject || it is JSONArray}?.toString()?.trim().orEmpty().take(3000)
internal fun parseKinoBdApi(body:String,page:Int):PublicArchivePage{
    require(body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val root=JSONObject(body)
    val nested=root.optJSONObject("data")
    val rows=root.optJSONArray("items") ?: root.optJSONArray("films") ?: root.optJSONArray("results") ?:
        nested?.optJSONArray("items") ?: nested?.optJSONArray("films") ?: root.optJSONArray("data") ?:
        error("KinoBD: неизвестный формат каталога API")
    val movies=(0 until minOf(rows.length(),500)).mapNotNull{index->
        val row=rows.optJSONObject(index)?:return@mapNotNull null
        val id=row.clean("id").takeIf{it.matches(Regex("[1-9][0-9]{0,11}"))}?:return@mapNotNull null
        val age=row.clean("age_rating").trimEnd('+').toIntOrNull() ?: row.optInt("age",0)
        if(row.optBoolean("adult") || age>=18)return@mapNotNull null
        val title=row.clean("name_russian").ifBlank{row.clean("name_original")}.ifBlank{row.clean("title")}.take(250)
        if(title.isBlank()||explicitlyAdult(title))return@mapNotNull null
        val genre=row.clean("genre")
        if(explicitlyAdult(genre))return@mapNotNull null
        val cover=sequenceOf("poster","poster_url","posterUrl","image").map{safeMetadataImage(row.clean(it),KINO_BASE)}.firstOrNull{it.isNotBlank()}.orEmpty()
        ProviderMovie(title,Jsoup.parse(row.clean("description")).text().take(1000),row.clean("year").take(20),genre,
            rating=row.clean("rating_kp").ifBlank{row.clean("rating")}.take(20),
            image=cover,kind=row.clean("type").take(80),informationUrl="$KINO_BASE/film/$id")
    }.distinctBy{it.informationUrl}
    require(movies.isNotEmpty()){"KinoBD: API не вернул доступные записи"}
    val pagination=root.optJSONObject("pagination")?:nested?.optJSONObject("pagination")
    val totalPages=pagination?.optInt("total_pages",0)?.takeIf{it>0}?:root.optInt("total_pages",0)
    val next=page<100 && (if(totalPages>0) page<totalPages else root.optBoolean("has_next",movies.size>=20))
    return PublicArchivePage(movies,next)
}
internal suspend fun loadKinoBdPublicDirectory(page:Int):PublicArchivePage=withContext(Dispatchers.IO){
    val body=CatalogTransport.get(kinoBdApiUrl(page)){
        httpsUrl(it.toString()) && it.host=="kino.is" && it.port==-1 &&
            it.path=="/api/catalog" && it.rawQuery=="lang=ru&page=$page"
    }
    parseKinoBdApi(body,page)
}
