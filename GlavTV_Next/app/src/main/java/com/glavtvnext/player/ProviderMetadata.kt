package com.glavtvnext.player

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Independent metadata port. No playback tokens, provider login, or anti-bot code. */
internal data class ProviderMovie(
    val title: String, val description: String = "", val year: String = "",
    val genre: String = "", val quality: String = "", val rating: String = "", val image: String = "",
    val country: String = "", val serialInfo: String = "", val kind: String = "",
    val imdbRating: String = "", val kpRating: String = "", val translation: String = "", val informationUrl: String = ""
)
internal val metadataSources = setOf("hdrezka", "filmix", "filmix2", "zona") + archiveMetadataSources + originalFilmMetadataSources + remainingMetadataSources + setOf("yohoho")
private fun Element.value(selector: String) = selectFirst(selector)?.text().orEmpty().trim().take(500)
private fun JSONObject.field(key: String) = opt(key)?.takeUnless { it == JSONObject.NULL }?.toString()?.trim().orEmpty().take(500)
private fun JSONObject.labels(key: String): String {
    val array = optJSONArray(key) ?: return field(key)
    return (0 until minOf(array.length(), 8)).mapNotNull { i ->
        when (val item = array.opt(i)) {
            is String -> item
            is JSONObject -> item.optString("name")
            else -> null
        }
    }.filter { it.isNotBlank() }.joinToString(", ").take(500)
}
private fun combined(vararg values: String) = values.filter { it.isNotBlank() }.distinct().joinToString(" / ").take(500)

internal fun parseProviderMetadata(source: String, body: String, base: String = ""): List<ProviderMovie> {
    require(source in metadataSources && body.length <= CatalogTransport.MAX_BYTES)
    if (source=="yohoho")return parseYohohoMetadata(body)
    if (source in remainingMetadataSources) return parseRemainingMetadata(source,body)
    if (source in originalFilmMetadataSources) return parseOriginalFilmMetadata(source,body)
    if (source in archiveMetadataSources) return parseArchiveMetadata(source, body)
    val rows = when (source) {
        "hdrezka" -> Jsoup.parse(body).select(".b-content__inline_item").take(1000).map { card ->
            val link = card.selectFirst(".b-content__inline_item-link")
            val detailText = link?.children()?.firstOrNull { it.tagName() == "div" }?.text().orEmpty().take(500)
            val details = detailText.split(",").map { it.trim() }
            ProviderMovie(link?.value("a").orEmpty(),
                combined(card.value("i.entity"), detailText),
                details.getOrElse(0) { "" }, details.getOrElse(2) { "" },
                rating = card.value("span.info").takeUnless{serialLabel(it)}.orEmpty(),image=card.posterArtwork(),
                country=details.getOrElse(1){""},serialInfo=card.value("span.info").takeIf{serialLabel(it)}.orEmpty(),kind=card.value("i.entity"))
        }
        "filmix" -> Jsoup.parse(body,base).select("article.shortstory, article[itemtype*=Movie], article[itemtype*=TVSeries]").take(1000).mapNotNull { card ->
            val positive = card.value(".rateinf.ratePos").toLongOrNull()?.coerceIn(0, 1000000000) ?: 0L
            val negative = card.value(".rateinf.rateNeg").toLongOrNull()?.coerceIn(0, 1000000000) ?: 0L
            val rating = if (positive + negative > 0) String.format(java.util.Locale.ROOT, "%.1f", positive * 10.0 / (positive + negative)) else ""
            val genre = card.select("a[itemprop=genre]").take(20).map{it.text().trim()}.distinct().joinToString(", ")
            if(explicitlyAdult(genre) || genre.contains("для взрослых",true))return@mapNotNull null
            val title=card.value("h2.name").ifBlank{card.value("h2[itemprop=name]")}.ifBlank{card.value("h2")}
            ProviderMovie(combined(title, card.value(".origin-name")),
                card.value("p[itemprop=description]"), card.value("[itemprop=copyrightYear]"),
                genre, card.value(".quality"), rating,card.posterArtwork(base),
                serialInfo=card.value("span.added-info").substringBefore(" -").trim())
        }
        else -> {
            val array = JSONArray(body.trim())
            (0 until minOf(array.length(), 1000)).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                if (source == "zona") ProviderMovie(
                    combined(row.field("name"), row.field("originalName")), row.field("description"),
                    row.field("year"), row.labels("genres"), row.field("quality"), row.field("zonaRating"),safeMetadataImage(row.field("coverUrl")),
                    country=row.labels("countries"),kind=if(row.has("serial") && !row.isNull("serial")){if(row.optBoolean("serial") || row.field("serial")=="1")"Сериал" else "Фильм"}else "",imdbRating=row.field("imdbRating"),kpRating=row.field("ksRating")
                ) else ProviderMovie(
                    combined(row.field("title"), row.field("original_title")),
                    combined(row.labels("countries"), row.labels("categories")),
                    row.field("year"), row.labels("categories"), row.field("quality"), row.field("rating"),safeMetadataImage(row.field("poster")),
                    country=row.labels("countries"),serialInfo=episodeSummary(row.optJSONObject("last_episode")),kind=filmixKind(row.labels("categories"))
                )
            }
        }
    }
    return rows.filter { it.title.isNotBlank() }.distinct()
}
