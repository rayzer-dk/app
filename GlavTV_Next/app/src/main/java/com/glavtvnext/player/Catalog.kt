package com.glavtvnext.player

import java.net.URI
import java.security.MessageDigest

data class Video(val id: String, val title: String, val url: String, val image: String = "", val category: String = "Видео", val description: String = "", val mime: String = "")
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
                attrs["tvg-logo"].orEmpty().takeIf(::httpsUrl).orEmpty(), attrs["group-title"].orEmpty().ifBlank { "Видео" })
        }
        info = ""
    }
    return result.distinctBy { it.id }
}
