package com.glavtvnext.player

import java.io.StringReader
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ReceiverEntry(val reference: String, val name: String, val programme: String = "", val description: String = "")

internal fun receiverRoot(raw: String): URI {
    val u = URI(raw.trim())
    require(httpsUrl(u.toString()) && u.rawQuery == null && u.fragment == null &&
        u.path in setOf("", "/") && (u.port == -1 || u.port in 1..65535))
    return URI("https", null, u.host, u.port, "/", null, null)
}

internal fun receiverEndpoint(root: URI, bouquet: String?): URI {
    val safe = receiverRoot(root.toString())
    if (bouquet == null) return safe.resolve("web/getservices")
    require(bouquet.length in 1..1024 && bouquet.none(Char::isISOControl))
    return safe.resolve("web/epgnow?bRef=" + URLEncoder.encode(bouquet, "UTF-8"))
}

internal fun parseReceiverEntries(xml: String, channels: Boolean): List<ReceiverEntry> {
    require(xml.length <= CatalogTransport.MAX_BYTES)
    require(!Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE).containsMatchIn(xml))
    val builder = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External entities disabled") }
    val doc = builder.parse(InputSource(StringReader(xml)))
    val tag = if (channels) "e2event" else "e2service"
    val prefix = if (channels) "e2event" else "e2"
    val nodes = doc.getElementsByTagName(tag)
    return (0 until minOf(nodes.length, 3000)).mapNotNull { i ->
        val el = nodes.item(i) as? Element ?: return@mapNotNull null
        fun field(name: String) = el.getElementsByTagName(name).item(0)?.textContent?.trim().orEmpty().let { if (it == "None") "" else it }
        val ref = field(prefix + "servicereference")
        val name = field(prefix + "servicename").take(250)
        if (ref.length !in 1..1024 || ref.any(Char::isISOControl) || name.isBlank()) return@mapNotNull null
        ReceiverEntry(ref, name, if (channels) field("e2eventtitle").take(250) else "",
            if (channels) field("e2eventdescriptionextended").take(3000) else "")
    }.distinctBy { it.reference }
}

internal fun receiverStream(root: URI, port: Int, reference: String): String {
    val safe = receiverRoot(root.toString())
    require(port in 1..65535)
    // Only DVB service references; never interpret an IPTV URL embedded in a reference.
    require(Regex("(?:[0-9A-Fa-f]+:){9,11}[0-9A-Fa-f]*").matches(reference))
    return URI("https", null, safe.host, port, "/" + reference, null, null).toASCIIString()
}

internal suspend fun loadReceiver(root: URI, bouquet: String?, username: String, password: String): List<ReceiverEntry> = withContext(Dispatchers.IO) {
    require(username.length <= 120 && ':' !in username && username.none(Char::isISOControl))
    require(password.length <= 512 && password.none(Char::isISOControl))
    require(username.isNotBlank() || password.isEmpty())
    val url = receiverEndpoint(root, bouquet)
    val c = URL(url.toString()).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("Accept", "application/xml, text/xml")
        if (username.isNotBlank()) {
            val value = Base64.getEncoder().encodeToString((username + ":" + password).toByteArray(Charsets.UTF_8))
            c.setRequestProperty("Authorization", "Basic " + value)
        }
        val status = c.responseCode
        check(status in 200..299) { "HTTP $status" }
        check(c.contentLengthLong <= CatalogTransport.MAX_BYTES)
        parseReceiverEntries(c.inputStream.use { CatalogTransport.readBounded(it) }, bouquet != null)
    } finally { c.disconnect() }
}
