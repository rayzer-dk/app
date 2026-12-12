package com.glavtvnext.player

import java.net.URI
import java.net.URLEncoder
import org.json.JSONObject
import org.jsoup.Jsoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val externalVideoSources=setOf("nasa_video","loc_video","commons_video")+openFilmSources
internal fun defaultPublicQuery(source:String)=when(source){
    "nasa_video"->"space"
    "loc_video"->"history"
    "commons_video"->"nature"
    "prelinger","archive_government"->"history"
    "archive_films"->"film"
    "archive_animation"->"animation"
    in blenderChannels.keys->"library"
    else->""
}
private fun encode(value:String)=URLEncoder.encode(value,"UTF-8")
private fun encodedPath(value:String)=encode(value).replace("+","%20")
private fun JSONObject.str(key:String)=if(isNull(key))"" else optString(key).trim()
private fun publicHost(raw:String,allowed:Set<String>):Boolean=runCatching{
    val u=URI(raw)
    httpsUrl(raw) && u.port==-1 && u.fragment==null && u.host.lowercase(java.util.Locale.ROOT) in allowed
}.getOrDefault(false)
internal fun publicPreview(raw:String,allowed:Set<String>):String {
    val url=if(raw.startsWith("//"))"https:"+raw else raw
    return url.takeIf { publicHost(it,allowed) && it.length<=2048 }.orEmpty()
}
private fun nasaId(id:String)=id.length in 1..160 && id.matches(Regex("[A-Za-z0-9_ .-]+")) && id.any(Char::isLetterOrDigit) && !id.contains("..")
internal fun validPublicVideoPage(source:String,url:String):Boolean=runCatching{
    val u=URI(url)
    if(u.rawQuery!=null || u.fragment!=null)return@runCatching false
    when(source){
        in openFilmSources -> validOpenFilmPage(source,url)
        "nasa_video"->publicHost(url,setOf("images.nasa.gov")) && u.path.startsWith("/details/") && nasaId(u.path.removePrefix("/details/"))
        "loc_video"->publicHost(url,setOf("www.loc.gov","loc.gov")) && Regex("/item/[A-Za-z0-9_.-]+/?").matches(u.path)
        "commons_video"->publicHost(url,setOf("commons.wikimedia.org")) && u.path.startsWith("/wiki/File:") &&
            (u.path.endsWith(".webm",true)||u.path.endsWith(".ogv",true))
        else->false
    }
}.getOrDefault(false)

internal fun parseNasaVideos(body:String,page:Int):LookupPage{
    require(body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val collection=JSONObject(body).getJSONObject("collection")
    val a=collection.getJSONArray("items")
    val items=(0 until minOf(a.length(),100)).mapNotNull{ i->
        val o=a.optJSONObject(i)?:return@mapNotNull null
        val data=o.optJSONArray("data")?.optJSONObject(0)?:return@mapNotNull null
        val id=data.str("nasa_id")
        val title=data.str("title").take(250)
        if(!nasaId(id) || title.isBlank() || data.str("media_type")!="video")return@mapNotNull null
        val links=o.optJSONArray("links")
        val image=(0 until minOf(links?.length()?:0,20)).mapNotNull{links?.optJSONObject(it)}
            .firstNotNullOfOrNull { link -> publicPreview(link.str("href"),setOf("images-assets.nasa.gov")).takeIf(String::isNotBlank) }.orEmpty()
        LookupItem(title,"https://images.nasa.gov/details/"+encodedPath(id),image,
            listOf(data.str("date_created").take(10),data.str("description")).filter(String::isNotBlank).joinToString(" · ").take(3000))
    }.distinctBy{it.url}
    val total=collection.optJSONObject("metadata")?.optInt("total_hits",0)?:0
    return LookupPage(items,page*25<total && page<100)
}

internal fun parseLocVideos(body:String,page:Int):LookupPage{
    require(body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val obj=JSONObject(body)
    val a=obj.getJSONArray("results")
    val items=(0 until minOf(a.length(),100)).mapNotNull { i->
        val o=a.optJSONObject(i)?:return@mapNotNull null
        val formats=o.optJSONArray("online_format")?:return@mapNotNull null
        if((0 until formats.length()).none{formats.optString(it).equals("video",true)})return@mapNotNull null
        val title=o.str("title").take(250)
        val raw=o.str("url").ifBlank{o.str("id")}
        val url=if(raw.startsWith("http://www.loc.gov/"))raw.replaceFirst("http:","https:") else raw
        if(title.isBlank() || !validPublicVideoPage("loc_video",url))return@mapNotNull null
        val imgs=o.optJSONArray("image_url")
        val image=(0 until minOf(imgs?.length()?:0,20)).mapNotNull { j ->
            publicPreview(imgs?.optString(j).orEmpty(),setOf("tile.loc.gov","cdn.loc.gov","www.loc.gov","loc.gov")).takeIf(String::isNotBlank)
        }.lastOrNull().orEmpty()
        val desc=o.optJSONArray("description")?.optString(0).orEmpty()
        LookupItem(title,url,image,desc.take(3000))
    }.distinctBy{it.url}
    val last=obj.optJSONObject("pagination")?.optInt("total",page)?:page
    return LookupPage(items,page<minOf(last,100))
}

internal fun parseCommonsVideos(body:String,page:Int):LookupPage{
    require(body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val root=JSONObject(body)
    val pages=root.optJSONObject("query")?.optJSONArray("pages")?:return LookupPage(emptyList())
    val items=(0 until minOf(pages.length(),50)).mapNotNull { i->
        val o=pages.optJSONObject(i)?:return@mapNotNull null
        val info=o.optJSONArray("imageinfo")?.optJSONObject(0)?:return@mapNotNull null
        val ext=info.optJSONObject("extmetadata")?:return@mapNotNull null
        val license=ext.optJSONObject("LicenseShortName")?.str("value").orEmpty()
        if(license.lowercase(java.util.Locale.ROOT) !in setOf("public domain","cc0","cc0 1.0"))return@mapNotNull null
        if(info.str("mime") !in setOf("video/webm","video/ogg"))return@mapNotNull null
        val url=info.str("descriptionurl")
        val title=o.str("title").removePrefix("File:").substringBeforeLast('.').replace('_',' ').take(250)
        if(title.isBlank() || !validPublicVideoPage("commons_video",url))return@mapNotNull null
        val image=publicPreview(info.str("thumburl"),setOf("upload.wikimedia.org"))
        val description=Jsoup.parse(ext.optJSONObject("ImageDescription")?.str("value").orEmpty()).text().take(1000)
        val artist=Jsoup.parse(ext.optJSONObject("Artist")?.str("value").orEmpty()).text().take(250)
        LookupItem(title,url,image,listOf(license,artist,description).filter(String::isNotBlank).joinToString(" · ").take(3000))
    }.distinctBy{it.url}
    return LookupPage(items,root.has("continue") && page<100)
}

internal fun publicProviderUrl(source:String,query:String,page:Int):String{
    require(query.length in 1..200 && page in 1..100)
    val q=encode(query)
    return when(source){
        "nasa_video"->"https://images-api.nasa.gov/search?media_type=video&q="+q+"&page="+page+"&page_size=25"
        "loc_video"->"https://www.loc.gov/film-and-videos/?fo=json&fa=online-format%3Avideo&q="+q+"&sp="+page+"&c=25"
        "commons_video"->"https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrlimit=25&gsroffset="+((page-1)*25)+"&gsrsearch="+encode(query+" filetype:video")+"&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiurlwidth=320"
        else->error("Unknown provider")
    }
}

internal fun loadPublicVideoProvider(source:String,query:String,page:Int):LookupPage{
    if(source in openFilmSources)return loadOpenFilms(source,query,page)
    val host=when(source){"nasa_video"->"images-api.nasa.gov";"loc_video"->"www.loc.gov";"commons_video"->"commons.wikimedia.org";else->error("Unknown provider")}
    val body=CatalogTransport.get(publicProviderUrl(source,query,page)){ publicHost(it.toString(),setOf(host)) }
    return when(source){"nasa_video"->parseNasaVideos(body,page);"loc_video"->parseLocVideos(body,page);else->parseCommonsVideos(body,page)}
}

internal fun nasaVideoAsset(body:String):String?{
    require(body.length<=CatalogTransport.MAX_BYTES)
    val items=JSONObject(body).getJSONObject("collection").getJSONArray("items")
    val urls=(0 until minOf(items.length(),200)).mapNotNull{items.optJSONObject(it)?.str("href")}
        .filter{publicHost(it,setOf("images-assets.nasa.gov")) && runCatching{URI(it).rawQuery==null && URI(it).path.endsWith(".mp4",true)}.getOrDefault(false)}
    return urls.firstOrNull{it.contains("~medium",true)}?:urls.firstOrNull{it.contains("~small",true)}?:urls.firstOrNull()
}
internal suspend fun resolveNasaVideo(row:LookupItem):Video?=withContext(Dispatchers.IO){
    require(validPublicVideoPage("nasa_video",row.url))
    val id=URI(row.url).path.removePrefix("/details/")
    val body=CatalogTransport.get("https://images-api.nasa.gov/asset/"+encodedPath(id)){
        publicHost(it.toString(),setOf("images-api.nasa.gov"))
    }
    nasaVideoAsset(body)?.let{Video(videoId(it),row.title,it,row.image,"NASA",row.description,"video/mp4",sourceId="nasa_video")}
}


internal fun commonsPublicStream(body:String,expectedPage:String):OpenStream?{
    require(body.length<=CatalogTransport.MAX_BYTES && validPublicVideoPage("commons_video",expectedPage))
    val pages=JSONObject(body).optJSONObject("query")?.optJSONArray("pages")?:return null
    for(i in 0 until minOf(pages.length(),5)){
        val row=pages.optJSONObject(i)?:continue
        val info=row.optJSONArray("imageinfo")?.optJSONObject(0)?:continue
        val license=info.optJSONObject("extmetadata")?.optJSONObject("LicenseShortName")?.str("value").orEmpty().lowercase(java.util.Locale.ROOT)
        if(license !in setOf("public domain","cc0","cc0 1.0") || info.str("descriptionurl")!=expectedPage)continue
        val mime=info.str("mime")
        if(mime !in setOf("video/webm","video/ogg"))continue
        val raw=info.str("url")
        if(publicHost(raw,setOf("upload.wikimedia.org")) && URI(raw).rawQuery==null &&
           (URI(raw).path.endsWith(".webm",true)||URI(raw).path.endsWith(".ogv",true)))return OpenStream(raw,mime)
    }
    return null
}
internal suspend fun resolveCommonsFilm(row:LookupItem):Video?=withContext(Dispatchers.IO){
    require(validPublicVideoPage("commons_video",row.url))
    val title=URI(row.url).path.removePrefix("/wiki/").replace('_',' ')
    val endpoint="https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&titles="+encode(title)+"&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata"
    val body=CatalogTransport.get(endpoint){publicHost(it.toString(),setOf("commons.wikimedia.org"))}
    commonsPublicStream(body,row.url)?.let{Video(videoId(it.url),row.title,it.url,row.image,"Wikimedia Commons",row.description,it.mime,sourceId="commons_video")}
}
