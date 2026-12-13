package com.glavtvnext.player

import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.jsoup.Jsoup

internal enum class MediaKind(val label:String){VIDEO("Видео"),AUDIO("Аудио"),IMAGE("Фото"),UNKNOWN("Другие")}
private val pageTypes by lazy { setOf(YOUTUBE_PAGE,FIRST_CHANNEL_PAGE,NTV_PAGE,MOSFILM_PAGE,PEREDELKA_PAGE,RADIOPOTOK_PAGE,RUTUBE_PAGE) }
private val extensions=mapOf(
    "mp4" to "video/mp4","m4v" to "video/mp4","mov" to "video/quicktime","mkv" to "video/x-matroska",
    "webm" to "video/webm","avi" to "video/x-msvideo","mpg" to "video/mpeg","mpeg" to "video/mpeg",
    "ts" to "video/mp2t","m2ts" to "video/mp2t","3gp" to "video/3gpp","3g2" to "video/3gpp2",
    "flv" to "video/x-flv","ogv" to "video/ogg","wmv" to "video/x-ms-wmv",
    "m3u8" to "application/x-mpegURL","mpd" to "application/dash+xml",
    "mp3" to "audio/mpeg","m4a" to "audio/mp4","aac" to "audio/aac","adts" to "audio/aac",
    "flac" to "audio/flac","wav" to "audio/wav","wave" to "audio/wav","ogg" to "audio/ogg",
    "oga" to "audio/ogg","opus" to "audio/opus","amr" to "audio/amr","ac3" to "audio/ac3",
    "eac3" to "audio/eac3","aiff" to "audio/aiff","aif" to "audio/aiff","wma" to "audio/x-ms-wma",
    "jpg" to "image/jpeg","jpeg" to "image/jpeg","jfif" to "image/jpeg","png" to "image/png",
    "webp" to "image/webp","gif" to "image/gif","svg" to "image/svg+xml","bmp" to "image/bmp",
    "avif" to "image/avif","heic" to "image/heic","heif" to "image/heif","ico" to "image/x-icon",
    "tif" to "image/tiff","tiff" to "image/tiff"
)
private val canonicalTypes=extensions.values.toSet()+setOf("application/vnd.ms-sstr+xml","application/rtsp","audio/3gpp","audio/3gpp2","audio/amr-wb","audio/webm","audio/x-matroska","video/dolby-vision","audio/alac","audio/eac3-joc")
private val aliases=mapOf("application/vnd.apple.mpegurl" to "application/x-mpegURL",
    "application/x-mpegurl" to "application/x-mpegURL","audio/x-mpegurl" to "application/x-mpegURL",
    "audio/x-flac" to "audio/flac","audio/x-wav" to "audio/wav","audio/wave" to "audio/wav",
    "audio/mp3" to "audio/mpeg","audio/x-m4a" to "audio/mp4","audio/x-aac" to "audio/aac",
    "image/jpg" to "image/jpeg","image/vnd.microsoft.icon" to "image/x-icon",
    "video/x-m4v" to "video/mp4","application/ogg" to "audio/ogg")
internal fun mimeFromUrl(url:String):String=runCatching{
    val uri=URI(url)
    if(uri.scheme.equals("rtsp",true))return@runCatching "application/rtsp"
    val path=uri.path.orEmpty().lowercase(java.util.Locale.ROOT)
    if(path.endsWith(".ism/manifest") || path.endsWith(".isml/manifest"))return@runCatching "application/vnd.ms-sstr+xml"
    extensions[path.substringAfterLast('/').substringAfterLast('.', "")].orEmpty()
}.getOrDefault("")
internal fun declaredMediaMime(raw:String):String{
    val type=raw.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
    return pageTypes.firstOrNull{it.equals(type,true)}
        ?: aliases[type] ?: canonicalTypes.firstOrNull{it.equals(type,true)}.orEmpty()
}
internal fun resolveMediaMime(raw:String,url:String):String{
    val explicit=declaredMediaMime(raw)
    if(explicit.isNotBlank())return explicit
    val normalized=raw.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
    return if(normalized in setOf("","application/octet-stream","binary/octet-stream","application/binary"))mimeFromUrl(url) else ""
}
internal fun mediaKind(mime:String,url:String):MediaKind{
    val t=resolveMediaMime(mime,url)
    return when{
        t==RADIOPOTOK_PAGE || t.startsWith("audio/")->MediaKind.AUDIO
        t.startsWith("image/")->MediaKind.IMAGE
        t.startsWith("video/") || t in pageTypes || t in setOf("application/x-mpegURL","application/dash+xml","application/vnd.ms-sstr+xml","application/rtsp")->MediaKind.VIDEO
        else->MediaKind.UNKNOWN
    }
}
internal fun Video.mediaKind()=mediaKind(mime,url)
internal fun mediaCategory(mime:String,url:String)=mediaKind(mime,url).let{if(it==MediaKind.UNKNOWN)"Медиа" else it.label}
internal fun mediaUrl(raw:String,base:String=""):String=runCatching{
    val v=raw.trim()
    if(v.isBlank() || v.length>8192 || v.any(Char::isISOControl))return@runCatching ""
    val uri=URI(v)
    val result=if(uri.isAbsolute)uri.toString() else if(httpsUrl(base))URI(base).resolve(uri).toString() else ""
    result.takeIf(::playableUrl).orEmpty()
}.getOrDefault("")
internal fun artworkUrl(raw:String,base:String=""):String=mediaUrl(raw,base).takeIf(::httpsUrl).orEmpty()

// Only explicit user-provided HTML media tags; never execute scripts or follow embedded frames.
internal fun parseLocalMediaHtml(body:String):List<Video>{
    require(body.length<=CatalogTransport.MAX_BYTES)
    val doc=Jsoup.parse(body)
    val rows=mutableListOf<Video>()
    for(el in doc.select("video,audio,img").take(5000)){
        if(el.parents().any{it.tagName() in setOf("script","template","noscript","iframe","video","audio")})continue
        val tag=el.tagName()
        val title=el.attr("title").ifBlank{el.attr("alt")}.ifBlank{el.attr("aria-label")}.take(250)
        val cover=artworkUrl(el.attr("poster"))
        val candidates=if(tag=="img")listOf(el) else listOf(el)+el.select("source").take(16)
        for(c in candidates){
            val url=mediaUrl(c.attr("src").ifBlank{c.attr("data-src")})
            if(url.isBlank())continue
            val explicit=resolveMediaMime(c.attr("type"),url)
            val detected=if(explicit.isNotBlank())explicit else if(c.attr("type").isBlank() && tag=="img")"image/jpeg" else ""
            val kind=mediaKind(detected,url)
            if(kind==MediaKind.UNKNOWN || (tag=="img" && kind!=MediaKind.IMAGE) ||
                (tag=="audio" && kind!=MediaKind.AUDIO && detected!="application/x-mpegURL") ||
                (tag=="video" && kind!=MediaKind.VIDEO))continue
            rows+=Video(videoId(url),title.ifBlank{runCatching{URI(url).path.substringAfterLast('/').take(150)}.getOrDefault("").ifBlank{"Медиа"}},url,
                if(kind==MediaKind.IMAGE)url else cover,mediaCategory(detected,url),mime=detected)
            if(rows.size>=10000)return mergeVideos(rows)
        }
    }
    return mergeVideos(rows)
}

// Only for a direct, explicitly selected media URL without a recognized extension.
// HEAD does not download the file, follow redirects, or execute a web page.
internal fun probeDirectMime(url:String):String{
    val inferred=mimeFromUrl(url)
    if(inferred.isNotBlank() || !httpsUrl(url))return inferred
    return runCatching{
        val conn=URL(url).openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false
            conn.requestMethod="HEAD"
            conn.connectTimeout=3500;conn.readTimeout=3500
            if(conn.responseCode in 200..299)declaredMediaMime(conn.contentType.orEmpty()) else ""
        }finally{conn.disconnect()}
    }.getOrDefault("")
}
