package com.glavtvnext.player

import java.net.URI
import java.net.URLEncoder
import org.json.JSONObject
import org.jsoup.Jsoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val blenderChannels=mapOf("blender_movies" to "blender_open_movies","blender_studio" to "blender_studio")
internal val archiveCollections=mapOf("prelinger" to "prelinger","archive_films" to "feature_films","archive_animation" to "animationandcartoons","archive_government" to "usgovfilms")
internal val openFilmSources=blenderChannels.keys+archiveCollections.keys
private const val BLENDER="https://video.blender.org"
private fun esc(value:String)=URLEncoder.encode(value,"UTF-8")
private fun pathSegment(value:String)=esc(value).replace("+","%20")
private fun JSONObject.stringValue(key:String)=if(isNull(key))"" else optString(key).trim()
private fun exactHost(raw:String,host:String):Boolean=runCatching{
    val u=URI(raw)
    httpsUrl(raw) && u.host.equals(host,true) && u.port==-1 && u.fragment==null && u.rawQuery==null
}.getOrDefault(false)
private fun uuid(value:String)=value.matches(Regex("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}"))
private fun archiveId(value:String)=value.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,159}")) && !value.contains("..")
internal fun validOpenFilmPage(source:String,url:String):Boolean=runCatching{
    val u=URI(url)
    when(source){
        in blenderChannels.keys -> exactHost(url,"video.blender.org") && u.path.startsWith("/videos/watch/") && uuid(u.path.removePrefix("/videos/watch/"))
        in archiveCollections.keys -> exactHost(url,"archive.org") && u.path.startsWith("/details/") && archiveId(u.path.removePrefix("/details/"))
        else -> false
    }
}.getOrDefault(false)

private fun authorizedBlender(source:String,o:JSONObject,requireLicence:Boolean=true):Boolean{
    val channel=o.optJSONObject("channel")?:return false
    val licence=o.optJSONObject("licence")?.optInt("id",0)?:0
    return o.optBoolean("isLocal",false) && !o.optBoolean("nsfw",true) &&
        o.optJSONObject("privacy")?.optInt("id",0)==1 &&
        channel.stringValue("name")==blenderChannels[source] &&
        channel.stringValue("host")=="video.blender.org" && (!requireLicence || licence in 1..7)
}
internal fun parseBlenderVideos(source:String,body:String,page:Int):LookupPage{
    require(source in blenderChannels.keys && body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val root=JSONObject(body)
    val a=root.getJSONArray("data")
    val rows=(0 until minOf(a.length(),100)).mapNotNull{ i->
        val o=a.optJSONObject(i)?:return@mapNotNull null
        if(!authorizedBlender(source,o,requireLicence=source!="blender_studio"))return@mapNotNull null
        val id=o.stringValue("uuid")
        val title=o.stringValue("name").take(250)
        if(!uuid(id) || title.isBlank())return@mapNotNull null
        val raw=o.stringValue("thumbnailPath")
        val image=runCatching{URI(BLENDER).resolve(raw).toString()}.getOrNull().orEmpty()
            .takeIf{raw.isNotBlank() && exactHost(it,"video.blender.org")}.orEmpty()
        val licence=o.optJSONObject("licence")?.stringValue("label").orEmpty()
        LookupItem(title,BLENDER+"/videos/watch/"+id,image,
            listOf(licence,Jsoup.parse(o.stringValue("description")).text()).filter(String::isNotBlank).joinToString(" · ").take(3000))
    }.distinctBy{it.url}
    return LookupPage(rows,page*25<root.optInt("total",0) && page<100)
}

internal fun isPublicDomainLicence(value:String):Boolean=runCatching{
    val u=URI(value.trim())
    u.scheme in setOf("http","https") && u.host=="creativecommons.org" && u.userInfo==null &&
        u.port==-1 && u.rawQuery==null && u.fragment==null &&
        u.path.trimEnd('/') in setOf("/licenses/publicdomain","/publicdomain/mark/1.0","/publicdomain/zero/1.0")
}.getOrDefault(false)
private fun JSONObject.hasPdLicence():Boolean{
    val a=optJSONArray("licenseurl")
    return if(a==null)isPublicDomainLicence(stringValue("licenseurl"))
    else a.length()==1 && isPublicDomainLicence(a.optString(0))
}
internal fun parsePrelingerVideos(body:String,page:Int):LookupPage=parseArchiveVideos("prelinger",body,page)
internal fun parseArchiveVideos(source:String,body:String,page:Int):LookupPage{
    val collection=archiveCollections.getValue(source)
    require(body.length<=CatalogTransport.MAX_BYTES && page in 1..100)
    val response=JSONObject(body).getJSONObject("response")
    val a=response.getJSONArray("docs")
    val rows=(0 until minOf(a.length(),100)).mapNotNull{ i->
        val o=a.optJSONObject(i)?:return@mapNotNull null
        val id=o.stringValue("identifier")
        val title=o.stringValue("title").take(250)
        val collections=o.optJSONArray("collection")
        val inCollection=if(collections==null)o.stringValue("collection")==collection
            else (0 until collections.length()).any{collections.optString(it)==collection}
        if(o.optBoolean("adult") || o.optBoolean("restricted") || !inCollection || !o.hasPdLicence() || o.stringValue("mediatype")!="movies" || !archiveId(id) || title.isBlank())return@mapNotNull null
        LookupItem(title,"https://archive.org/details/"+id,"https://archive.org/services/img/"+id,
            listOf("Public Domain",o.stringValue("year"),Jsoup.parse(o.stringValue("description")).text()).filter(String::isNotBlank).joinToString(" · ").take(3000))
    }.distinctBy{it.url}
    return LookupPage(rows,page*25<response.optInt("numFound",0) && page<100)
}
internal fun openFilmUrl(source:String,query:String,page:Int):String{
    require(source in openFilmSources && page in 1..100)
    if(source in blenderChannels.keys)return BLENDER+"/api/v1/video-channels/"+blenderChannels.getValue(source)+"/videos?start="+((page-1)*25)+"&count=25&sort=-publishedAt&nsfw=false"
    val term=query.trim().replace(Regex("""[^\p{L}\p{N} ._-]""")," ").take(150).trim()
    val q="collection:"+archiveCollections.getValue(source)+" AND mediatype:movies AND (licenseurl:\"http://creativecommons.org/licenses/publicdomain/\" OR licenseurl:\"https://creativecommons.org/publicdomain/mark/1.0/\" OR licenseurl:\"https://creativecommons.org/publicdomain/zero/1.0/\")"+
        (if(term.isBlank() || term=="history")"" else " AND title:\""+term+"\"")
    return "https://archive.org/advancedsearch.php?q="+esc(q)+"&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&fl[]=mediatype&fl[]=collection&fl[]=licenseurl&sort[]=identifier+asc&rows=25&page="+page+"&output=json"
}
internal fun loadOpenFilms(source:String,query:String,page:Int):LookupPage{
    val host=if(source in blenderChannels.keys)"video.blender.org" else "archive.org"
    val body=CatalogTransport.get(openFilmUrl(source,query,page)){ u->httpsUrl(u.toString()) && u.host==host && u.port==-1 }
    return if(source in blenderChannels.keys)parseBlenderVideos(source,body,page) else parseArchiveVideos(source,body,page)
}

internal data class OpenStream(val url:String,val mime:String)
internal fun blenderStream(source:String,body:String,expectedId:String):OpenStream?{
    require(body.length<=CatalogTransport.MAX_BYTES && uuid(expectedId))
    val o=JSONObject(body)
    if(o.stringValue("uuid")!=expectedId || !authorizedBlender(source,o))return null
    val playlists=o.optJSONArray("streamingPlaylists")
    for(i in 0 until minOf(playlists?.length()?:0,10)){
        val raw=playlists?.optJSONObject(i)?.stringValue("playlistUrl").orEmpty()
        if(exactHost(raw,"video.blender.org") && URI(raw).path.endsWith(".m3u8",true))return OpenStream(raw,"application/x-mpegURL")
    }
    val files=o.optJSONArray("files")?:return null
    return (0 until minOf(files.length(),50)).mapNotNull{files.optJSONObject(it)}
        .sortedByDescending{it.optJSONObject("resolution")?.optInt("id",0)?:0}
        .map{it.stringValue("fileUrl")}
        .firstOrNull{exactHost(it,"video.blender.org") && URI(it).path.endsWith(".mp4",true)}
        ?.let{OpenStream(it,"video/mp4")}
}

internal suspend fun resolveOpenFilm(source:String,row:LookupItem):Video?=withContext(Dispatchers.IO){
    require(source in blenderChannels.keys && validOpenFilmPage(source,row.url))
    val id=URI(row.url).path.removePrefix("/videos/watch/")
    val body=CatalogTransport.get(BLENDER+"/api/v1/videos/"+id){exactHost(it.toString(),"video.blender.org")}
    blenderStream(source,body,id)?.let{Video(videoId(it.url),row.title,it.url,row.image,"Blender",row.description,it.mime,sourceId=source)}
}


internal fun archiveMp4(source:String,body:String,expectedId:String):String?{
    require(source in archiveCollections && body.length<=CatalogTransport.MAX_BYTES && archiveId(expectedId))
    val root=JSONObject(body)
    val meta=root.optJSONObject("metadata")?:return null
    if(meta.stringValue("identifier")!=expectedId || meta.stringValue("mediatype")!="movies" ||
       !meta.hasPdLicence() || root.optBoolean("is_dark") || root.optBoolean("is_lending_required") ||
       meta.optBoolean("adult") || meta.optBoolean("restricted") ||
       meta.stringValue("access-restricted-item").lowercase(java.util.Locale.ROOT) in setOf("true","1","yes"))return null
    val collection=archiveCollections.getValue(source)
    val a=meta.optJSONArray("collection")
    if(if(a==null)meta.stringValue("collection")!=collection else (0 until a.length()).none{a.optString(it)==collection})return null
    val files=root.optJSONArray("files")?:return null
    val selected=(0 until minOf(files.length(),3000)).mapNotNull{files.optJSONObject(it)}.filter{f->
        val name=f.stringValue("name")
        val size=f.stringValue("size").toLongOrNull()?:0
        name.length in 1..240 && name.endsWith(".mp4",true) && !name.contains('/') && !name.contains('\\') &&
            !name.contains("..") && name.none(Char::isISOControl) && size>0 &&
            f.stringValue("private").lowercase(java.util.Locale.ROOT) !in setOf("true","1","yes") &&
            f.stringValue("format") in setOf("MPEG4","h.264","512Kb MPEG4","512Kb MPEG4 (400k)","H.264")
    }.minByOrNull{f->f.stringValue("size").toLongOrNull()?:Long.MAX_VALUE}?:return null
    return "https://archive.org/download/"+pathSegment(expectedId)+"/"+pathSegment(selected.stringValue("name"))
}
internal suspend fun resolveArchiveFilm(source:String,row:LookupItem):Video?=withContext(Dispatchers.IO){
    require(source in archiveCollections && validOpenFilmPage(source,row.url))
    val id=URI(row.url).path.removePrefix("/details/")
    val body=CatalogTransport.get("https://archive.org/metadata/"+pathSegment(id)){exactHost(it.toString(),"archive.org")}
    archiveMp4(source,body,id)?.let{Video(videoId(it),row.title,it,row.image,"Internet Archive",row.description,"video/mp4",sourceId=source)}
}
