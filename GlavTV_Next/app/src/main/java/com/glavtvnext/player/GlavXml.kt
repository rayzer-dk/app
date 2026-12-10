package com.glavtvnext.player

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

private fun Element.children(tag: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }

private fun Element.text(tag: String): String = children(tag).firstOrNull()?.textContent?.trim().orEmpty()

/** Original GlavTV XML channel structure. Imports only explicitly provided playable media. */
fun parseGlavXml(text: String): List<Video> {
    require(text.length <= 8 * 1024 * 1024) { "XML слишком большой" }
    require(!Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE).containsMatchIn(text)) { "DTD и сущности запрещены" }
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = false
    factory.isExpandEntityReferences = false
    val builder = factory.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External entities disabled") }
    val root = builder.parse(InputSource(StringReader(text))).documentElement
    require(root.tagName == "channel") { "Ожидается канал GlavTV, а не сообщение или страница авторизации" }
    val videos = mutableListOf<Video>()
    val category = root.text("title").take(150).ifBlank { "GlavTV XML" }
    fun visit(item: Element, depth: Int) {
        require(depth <= 12) { "Слишком глубокий каталог" }
        val title = item.text("title").take(250)
        val thumb = item.children("thumbnail").firstOrNull()
        val image = (thumb?.getAttribute("url").orEmpty().ifBlank { thumb?.textContent?.trim().orEmpty() }).takeIf(::httpsUrl).orEmpty()
        if (title.isNotBlank()) {
            for (enc in item.children("enclosures").flatMap { it.children("enclosure") } + item.children("enclosure")) {
                val url = enc.getAttribute("url").trim()
                val type = enc.getAttribute("type").substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
                // Never import custom headers, menu commands, or authentication material.
                if (enc.getAttribute("headers").isNotBlank() || url.any { it.isWhitespace() } || !playableUrl(url)) continue
                val mime = when {
                    type in setOf("application/x-mpegurl", "application/vnd.apple.mpegurl") -> "application/x-mpegURL"
                    type == "application/dash+xml" -> type
                    type == "application/vnd.ms-sstr+xml" -> type
                    type in setOf("video/mp4","video/mpeg","video/mp2t","video/webm","video/x-matroska","video/quicktime") -> type
                    type == "application/rtsp" -> type
                    else -> continue
                }
                videos += Video(videoId(url), title, url, image, category, item.text("description").take(3000), mime,
                    ageRestricted = explicitlyAdult(category) || explicitlyAdult(item.text("category")) || item.text("ageRestricted").equals("true", true) || item.text("ageRestricted") == "1")
                require(videos.size <= 10000) { "Слишком много видео" }
            }
        }
        item.children("items").flatMap { it.children("item") }.forEach { visit(it, depth + 1) }
    }
    root.children("items").flatMap { it.children("item") }.forEach { visit(it, 0) }
    return mergeVideos(videos)
}
