package com.glavtvnext.player

import java.net.URI
import java.security.MessageDigest

data class Video(val id: String, val title: String, val url: String, val image: String = "", val category: String = "Видео", val description: String = "", val mime: String = "", val ageRestricted: Boolean = false, val sourceId: String = "", val feedId: String = "")
fun httpsUrl(value: String): Boolean = runCatching { URI(value).let { it.scheme.equals("https", true) && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
fun playableUrl(value: String): Boolean = httpsUrl(value) || runCatching { URI(value).let { it.scheme.equals("rtsp", true) && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
fun videoId(url: String): String = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
fun parseM3u(text: String, base: String): List<Video> {
    require(!text.contains("#EXT-X-STREAM-INF") && !text.contains("#EXT-X-TARGETDURATION") && !text.contains("#EXT-X-MEDIA-SEQUENCE")) { "Это видеопоток HLS, добавьте его как прямую ссылку." }
    var info = ""
    val attribute = Regex("([\\w-]+)=\"([^\"]*)\"")
    val result = mutableListOf<Video>()
    for (raw in text.lineSequence()) {
        val line = raw.trim().removePrefix("\uFEFF")
        if (line.startsWith("#EXTINF:")) { info = line; continue }
        if (line.isBlank() || line.startsWith("#")) continue
        val url = runCatching { URI(base).resolve(line).toString() }.getOrNull().orEmpty()
        if (playableUrl(url)) {
            val attrs = attribute.findAll(info).associate { it.groupValues[1] to it.groupValues[2] }
            var quoted = false
            val comma = info.indexOfFirst { c -> if (c == '"') quoted = !quoted; c == ',' && !quoted }
            val title = if (comma >= 0) info.substring(comma + 1).trim() else ""
            result += Video(videoId(url), title.ifBlank { attrs["tvg-name"].orEmpty().ifBlank { URI(url).host } }, url,
                artworkUrl(attrs["tvg-logo"].orEmpty(),base).ifBlank{artworkUrl(attrs["logo"].orEmpty(),base)}, attrs["group-title"].orEmpty().ifBlank { mediaCategory(resolveMediaMime(attrs["type"].orEmpty(),url),url) }, mime=resolveMediaMime(attrs["type"].orEmpty(),url), ageRestricted = explicitlyAdult(attrs["group-title"].orEmpty()) || attrs["tvg-adult"]?.equals("true", true) == true || attrs["tvg-adult"] == "1")
        }
        info = ""
    }
    return mergeVideos(result)
}

/** Filters explicitly labelled content; this is not automatic content classification. */
fun explicitlyAdult(label: String): Boolean = label.trim().lowercase(java.util.Locale.ROOT) in setOf("18+", "adult", "для взрослых", "взрослые", "xxx")
fun visibleVideos(videos: List<Video>, showRestricted: Boolean): List<Video> = videos.map { it.withRestriction() }.filter { showRestricted || !it.ageRestricted }
fun mergeVideos(items: List<Video>): List<Video> {
    val unique = linkedMapOf<String, Video>()
    for (raw in items) {
        val item = raw.withRestriction()
        val existing = unique[item.id]
        if (existing == null) unique[item.id] = item
        else if (item.ageRestricted && !existing.ageRestricted) unique[item.id] = existing.copy(ageRestricted=true)
    }
    return unique.values.toList()
}


/** Keep the same video in independent feeds. Restriction labels are never lost on duplicates. */
fun mergeFeedRows(items:List<Video>):List<Video>{
    val restricted=items.filter{it.isRestricted()}.mapTo(hashSetOf()){it.id}
    val unique=linkedMapOf<Triple<String,String,String>,Video>()
    for(raw in items){
        val item=raw.withRestriction()
        val key=Triple(item.sourceId,item.feedId,item.id)
        val old=unique[key]
        val entry=if(old==null)item else old.copy(
            image=old.image.ifBlank{item.image},
            description=old.description.ifBlank{item.description},mime=old.mime.ifBlank{item.mime})
        unique[key]=if(item.id in restricted && !entry.ageRestricted)entry.copy(ageRestricted=true) else entry
    }
    return unique.values.toList()
}
fun replaceFeedRows(previous:List<Video>,feed:Feed,loaded:List<Video>):List<Video>{
    if(loaded.isEmpty())return previous
    return mergeFeedRows(previous.filter{it.feedId!=feed.id}+loaded.map{
        it.copy(feedId=feed.id,sourceId=feed.sourceId,ageRestricted=it.isRestricted()||feed.isRestricted())
    })
}
