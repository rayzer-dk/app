package com.glavtvnext.player
import java.net.URI
fun youtubeArtwork(url:String,variant:String="hqdefault"):String {
    if(!youtubeWatchUrl(url) || variant !in setOf("hqdefault","mqdefault")) return ""
    val id=URI(url).rawQuery.removePrefix("v=")
    return "https://i.ytimg.com/vi/"+id+"/"+variant+".jpg"
}
fun videoArtwork(video:Video):String = video.image.takeIf(::httpsUrl).orEmpty().ifBlank {
    if(video.mime==YOUTUBE_PAGE) youtubeArtwork(video.url) else if(video.mediaKind()==MediaKind.IMAGE)video.url.takeIf(::httpsUrl).orEmpty() else ""
}
