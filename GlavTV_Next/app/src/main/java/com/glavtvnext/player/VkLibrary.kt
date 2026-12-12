package com.glavtvnext.player

import java.net.URI
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal fun parseVkLibrary(json: String, page: Int): LookupPage {
    require(json.length <= CatalogTransport.MAX_BYTES && page in 1..100)
    val root = JSONObject(json)
    root.optJSONObject("error")?.let {
        val code = it.optInt("error_code", -1)
        error("VK API $code")
    }
    val response = root.getJSONObject("response")
    val items = response.getJSONArray("items")
    val rows = (0 until minOf(items.length(), 100)).mapNotNull { i ->
        val item = items.optJSONObject(i) ?: return@mapNotNull null
        if (item.optBoolean("is_private") || item.optInt("is_private") == 1 ||
            item.optInt("content_restricted") != 0 || item.optInt("is_adult") == 1 || item.optBoolean("is_adult")) return@mapNotNull null
        val owner = item.optLong("owner_id")
        val id = item.optLong("id")
        val title = item.optString("title").trim().take(250)
        if (owner == 0L || id <= 0L || title.isBlank()) return@mapNotNull null
        val url = "https://vkvideo.ru/video" + owner + "_" + id
        val imageList = item.optJSONArray("image")
        val image = if (imageList == null) "" else (0 until minOf(imageList.length(), 30))
            .mapNotNull { imageList.optJSONObject(it) }
            .sortedByDescending { it.optInt("width") }
            .map { it.optString("url") }.firstOrNull { raw ->
                runCatching {
                    val u = URI(raw)
                    val host = u.host.lowercase(java.util.Locale.ROOT)
                    httpsUrl(raw) && u.port == -1 && (host.endsWith(".userapi.com") || host.endsWith(".vkuser.net") || host.endsWith(".vk.com"))
                }.getOrDefault(false)
            }.orEmpty()
        LookupItem(title, url, image, item.optString("description").take(3000))
    }.distinctBy { it.url }
    return LookupPage(rows, items.length() > 0 && page * 50 < response.optInt("count", 0))
}

internal fun loadVkLibrary(page: Int, token: String): LookupPage {
    require(page in 1..100 && validLookupCredential("vkt", token))
    // The authenticated user's own video library. No global video search or stream extraction.
    val body = "count=50&offset=" + ((page - 1) * 50) +
        "&v=5.199&access_token=" + URLEncoder.encode(token, "UTF-8")
    val c = URL("https://api.vk.com/method/video.get").openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        c.setRequestProperty("Accept", "application/json")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = c.responseCode
        check(status in 200..299) { "HTTP $status" }
        check(c.contentLengthLong <= CatalogTransport.MAX_BYTES)
        return parseVkLibrary(c.inputStream.use { CatalogTransport.readBounded(it) }, page)
    } finally { c.disconnect() }
}
