package com.glavtvnext.player

import java.net.URI
import java.nio.charset.Charset
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

private const val EPG_ROOT = "https://www.vsetv.com/"
const val EPG_CHANNELS_URL = EPG_ROOT + "schedule_channel_410_day.html"
data class EpgChannel(val id: String, val name: String, val image: String)
data class EpgProgramme(val time: String, val title: String, val state: String)

private fun epgHost(uri: URI): Boolean =
    httpsUrl(uri.toString()) && uri.port == -1 && uri.host.lowercase(java.util.Locale.ROOT) in setOf("vsetv.com", "www.vsetv.com")

fun epgScheduleUrl(id: String, day: LocalDate): String {
    require(id.matches(Regex("[0-9]{1,9}")))
    return EPG_ROOT + "schedule_channel_" + id + "_day_" + day + ".html"
}

/** Source format: channel_N options in the original Vsetv channel selector. */
fun parseEpgChannels(html: String): List<EpgChannel> {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val rows = linkedMapOf<String, EpgChannel>()
    for (option in Jsoup.parse(html).select("option[value^=channel_]")) {
        val id = option.attr("value").removePrefix("channel_")
        if (!id.matches(Regex("[0-9]{1,9}"))) continue
        val title = option.text().trim().take(200)
        if (title.isBlank()) continue
        rows[id] = EpgChannel(id, title, EPG_ROOT + "pic/channel_logos/" + id + ".gif")
        if (rows.size >= 3000) break
    }
    require(rows.isNotEmpty()) { "EPG: список каналов пуст" }
    return rows.values.toList()
}

/** Preserve publisher time and past/current/future classes, without guessing its time zone. */
fun parseEpgSchedule(html: String): List<EpgProgramme> {
    require(html.length <= CatalogTransport.MAX_BYTES)
    val container = Jsoup.parse(html).getElementById("schedule_container")
        ?: error("EPG: расписание не найдено")
    val rows = mutableListOf<EpgProgramme>()
    var time: String? = null
    var state = "future"
    for (entry in container.children()) {
        val classes = entry.classNames()
        val isTime = classes.any { it.contains("time", true) || it.equals("onair", true) }
        val text = entry.text().trim()
        val clock = Regex("""(?:[01]?\d|2[0-3]):[0-5]\d""").matchEntire(text)
        if (isTime && clock != null) {
            time = clock.value
            state = when {
                classes.any { it.contains("past", true) } -> "past"
                classes.any { it.contains("onair", true) } -> "current"
                else -> "future"
            }
        } else if (time != null && text.isNotBlank()) {
            rows += EpgProgramme(time, text.take(500), state)
            time = null
            if (rows.size >= 300) break
        }
    }
    require(rows.isNotEmpty()) { "EPG: нет передач" }
    return rows
}

private fun readEpg(url: String): String =
    CatalogTransport.getEncoded(url, Charset.forName("windows-1251"), ::epgHost)

suspend fun loadEpgChannels(): List<EpgChannel> = withContext(Dispatchers.IO) {
    parseEpgChannels(readEpg(EPG_CHANNELS_URL))
}
suspend fun loadEpgSchedule(channel: EpgChannel, day: LocalDate): List<EpgProgramme> = withContext(Dispatchers.IO) {
    parseEpgSchedule(readEpg(epgScheduleUrl(channel.id, day)))
}
