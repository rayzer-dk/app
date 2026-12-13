package com.glavtvnext.player

import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal val archiveMetadataSources = setOf("mults","arjlover","anidub","animespirit","dokonline","multlove","joyfilm","hdvb","domatvnet","telego","tivix","vikstv")
private val tvRoots = mapOf(
    "domatvnet" to "DomaTV.net channels id list",
    "telego" to "TeleGo.club channels id list",
    "tivix" to "Tivix.co channels id list",
    "vikstv" to "Viks.tv channels id list"
)

internal fun decodeArchiveText(bytes: ByteArray): String {
    require(bytes.size <= CatalogTransport.MAX_BYTES)
    return runCatching { Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrElse { String(bytes, Charset.forName("windows-1251")) }.removePrefix("\uFEFF")
}
internal fun readArchiveText(input: InputStream): String {
    val out=ByteArrayOutputStream()
    val buf=ByteArray(8192)
    while(true) {
        val n=input.read(buf)
        if(n<0)break
        if(n==0)continue
        require(n<=CatalogTransport.MAX_BYTES-out.size())
        out.write(buf,0,n)
    }
    return decodeArchiveText(out.toByteArray())
}
private fun Element.valueOf(selector: String) = selectFirst(selector)?.text().orEmpty().trim().take(500)
private fun cleanYear(text: String) = Regex("""(?<!\d)(?:18|19|20)\d{2}(?!\d)""").find(text)?.value.orEmpty()
private fun joinFacts(vararg parts: String) = parts.map(String::trim).filter(String::isNotBlank).distinct().joinToString(" · ").take(500)
private fun JSONObject.textOf(key: String) = opt(key)?.takeUnless { it==JSONObject.NULL || it is JSONObject || it is JSONArray }?.toString()?.trim().orEmpty().take(500)
private fun labels(obj: JSONObject, key: String): String {
    val a=obj.optJSONArray(key) ?: return obj.textOf(key)
    return (0 until minOf(a.length(),12)).mapNotNull { i ->
        when(val v=a.opt(i)) {
            is String -> v
            is JSONObject -> v.textOf("name").ifBlank { v.textOf("title") }
            else -> null
        }
    }.filter(String::isNotBlank).joinToString(", ").take(500)
}

/** The original table shape stores names, studio and release year in the image attributes.
 * No download URLs, stream URLs, credentials or provider executable code are retained.
 */
internal fun parseMultsMetadata(html: String): List<ProviderMovie> {
    require(html.length<=CatalogTransport.MAX_BYTES)
    val doc=Jsoup.parse(html)
    // The current catalogue uses /mults/?id=NNNN item anchors. Match the
    // individual catalogue entry instead of collecting unrelated image labels.
    val entries=doc.select("a[href]").take(5000).mapNotNull { a ->
        val raw=a.attr("href")
        val u=runCatching { java.net.URI("https://mults.info/mults/").resolve(raw) }.getOrNull() ?: return@mapNotNull null
        if(u.scheme!="https" || u.host !in setOf("mults.info","www.mults.info") || u.userInfo!=null || u.port!=-1 || u.path!="/mults/" ||
            !Regex("""id=\d+""").matches(u.rawQuery.orEmpty())) return@mapNotNull null
        val title=a.text().trim().take(250).ifBlank { a.selectFirst("img[alt]")?.attr("alt")?.trim()?.take(250).orEmpty() }
        val parent=a.closest("tr") ?: a.parent() ?: return@mapNotNull null
        val detail=parent.text().trim().take(500)
        val year=cleanYear(detail).ifBlank { cleanYear(a.selectFirst("img[title]")?.attr("title").orEmpty()) }
        if(title.isBlank() || year.isBlank()) return@mapNotNull null
        ProviderMovie(title,detail,year,"Мультфильмы",image=parent.posterArtwork("https://mults.info/"))
    }.distinctBy { it.title to it.year }.take(1000)
    if(entries.isNotEmpty())return entries
    val rows=doc.select("td[align=center] img[alt][title]").take(1000).mapNotNull { img ->
        val title=img.attr("alt").trim().take(250)
        val detail=img.attr("title").trim().take(500)
        val year=cleanYear(detail)
        if(title.isBlank() || year.isBlank()) return@mapNotNull null
        val studio=detail.substringAfterLast('(').substringBefore(')').substringBeforeLast(",").trim().take(250)
        ProviderMovie(title,joinFacts(studio,year),year,"Мультфильмы",image=safeMetadataImage(img.attr("src"),"https://mults.info/"))
    }
    if(rows.isNotEmpty())return rows.distinctBy { it.title to it.year }
    // Some newer list pages use title anchors without poster attributes.
    return doc.select("a[href]").take(3000).mapNotNull { a ->
        val parent=a.parent() ?: return@mapNotNull null
        val detail=parent.text().trim()
        val title=a.text().trim().take(250)
        val year=cleanYear(detail)
        if(title.isBlank() || year.isBlank() || parent.select("a[href]").size!=1 || detail.length>500) return@mapNotNull null
        ProviderMovie(title, detail.take(500),year,"Мультфильмы",image=parent.posterArtwork("https://mults.info/"))
    }.distinctBy { it.title to it.year }.take(1000)
}

internal fun parseArjloverMetadata(html: String): List<ProviderMovie> {
    require(html.length<=CatalogTransport.MAX_BYTES)
    return Jsoup.parse(html).select("tr").take(15000).mapNotNull { row ->
        val cells=row.children().filter { it.tagName()=="td" }
        if(cells.size<5 || !cells[1].hasClass("r")) return@mapNotNull null
        val title=cells[0].valueOf("a")
        if(title.isBlank() || cells[4].selectFirst("a[href]")==null) return@mapNotNull null
        ProviderMovie(title,joinFacts(cells[2].text(),cells[3].text()),quality=cells[2].text().take(100))
    }.distinctBy { it.title to it.quality }
}

internal fun parseArchiveMetadata(source: String, body: String): List<ProviderMovie> {
    require(source in archiveMetadataSources && body.length<=CatalogTransport.MAX_BYTES)
    val rows=when(source) {
        "mults" -> parseMultsMetadata(body)
        "arjlover" -> parseArjloverMetadata(body)
        "anidub" -> Jsoup.parse(body).select(".th-item").take(1000).map { card ->
            val title=card.valueOf(".th-title").ifBlank { card.valueOf(".fx-1") }
            val subtitle=card.valueOf(".th-subtitle")
            val year=card.select("a[href]").firstOrNull{"/xfsearch/year/" in it.attr("href")}?.text()?.let(::cleanYear).orEmpty().ifBlank { cleanYear(subtitle) }
            ProviderMovie(title,joinFacts(subtitle,card.valueOf(".th-lastser")),year,subtitle.substringAfter("•","").trim().take(200),rating=card.valueOf(".th-rating"),image=card.posterArtwork())
        }
        "animespirit" -> Jsoup.parse(body).select(".content-block").take(1000).mapNotNull { card ->
            val title=joinFacts(card.valueOf("a"),card.valueOf("h3"))
            val text=card.text()
            if(title.contains("Shini Game",true) || text.contains("Новости AnimeSpirit",true))return@mapNotNull null
            val age=Regex("""Возрастн(?:ые|ое) ограничени(?:я|е)\s*:\s*(\d{1,2})""",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull()
            if(age!=null && age>=18)return@mapNotNull null
            val year=Regex("""Год выпуска\s*:\s*(\d{4})""",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1).orEmpty()
            val genre=Regex("""Жанр\s*:\s*(.+?)(?=Возрастн|Год выпуска|$)""",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1).orEmpty().trim().take(250)
            ProviderMovie(title,card.valueOf("tr"),year,genre,image=card.posterArtwork())
        }
        "dokonline" -> Jsoup.parse(body).select("#movie_view li").take(1000).map { card ->
            ProviderMovie(card.valueOf("h5"),joinFacts(card.valueOf("span[title=Длительность]"),card.valueOf(".icn-date")),genre=card.valueOf(".icn-cat"),quality=card.valueOf(".is_hd"),image=card.posterArtwork())
        }
        "multlove" -> Jsoup.parse(body).select("tr:has(h2)").take(1000).map { card ->
            ProviderMovie(card.valueOf("h2"),joinFacts(card.valueOf("font#dateCalendar"),card.valueOf("td[valign=top]")),genre="Мультсериалы",image=card.posterArtwork())
        }
        "joyfilm" -> Jsoup.parse(body).select(".catalog-main-item,.catalog-full-item").take(1000).map { card ->
            ProviderMovie(card.valueOf("h2"),joinFacts(card.valueOf(".film-item-type"),card.valueOf(".film-item-episode")),genre=card.valueOf(".film-item-genres"),rating=card.valueOf("[title=Рейтинг Кинопоиска]").ifBlank{card.valueOf("[title=Рейтинг IMDB]")},image=card.posterArtwork())
        }
        "hdvb" -> {
            val a=JSONArray(body.trim())
            (0 until minOf(a.length(),1000)).mapNotNull { i ->
                val o=a.optJSONObject(i) ?: return@mapNotNull null
                if(o.optBoolean("adult") || o.optInt("age",0)>=18)return@mapNotNull null
                ProviderMovie(o.textOf("title_ru").ifBlank{o.textOf("title_en")},o.textOf("title_en"),o.textOf("year"),labels(o,"genres"),o.textOf("quality"),image=safeMetadataImage(o.textOf("poster")))
            }
        }
        in tvRoots.keys -> {
            val channels=JSONObject(body.trim()).getJSONObject(tvRoots.getValue(source))
            channels.keys().asSequence().take(5000).mapNotNull { id ->
                val o=channels.optJSONObject(id) ?: return@mapNotNull null
                val cat=labels(o,"cat")
                if(explicitlyAdult(cat) || o.optBoolean("adult"))return@mapNotNull null
                ProviderMovie(o.textOf("title"),o.textOf("alt_name"),genre=cat.ifBlank{"Телеканалы"},image=safeMetadataImage(o.textOf("image_url")))
            }.toList()
        }
        else -> emptyList()
    }
    return rows.filter { it.title.isNotBlank() }.distinct()
}
