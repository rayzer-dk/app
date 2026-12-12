package com.glavtvnext.player

import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class EpgCatalogTest {
    @Test fun channelsDeduplicateAndRejectMalformedIds() {
        val result = parseEpgChannels("""<select><option value=channel_410>Первый канал</option><option value=channel_410>Первый канал</option><option value=channel_x>Fake</option></select>""")
        assertEquals(listOf("410"), result.map { it.id })
        assertEquals("Первый канал", result.single().name)
        assertEquals("https://www.vsetv.com/schedule_channel_410_day_2026-12-12.html", epgScheduleUrl("410", LocalDate.of(2026, 12, 12)))
        assertTrue(runCatching { epgScheduleUrl("../x", LocalDate.now()) }.isFailure)
    }

    @Test fun schedulePreservesSourceStateAndOrder() {
        val html = """<div id="schedule_container"><div class="pasttime">09:00</div><div class="pastprg">Новости</div><div class="onair">10:00</div><div class="prg"><a href="x">Фильм</a></div><div class="time">11:30</div><div class="prg">Спорт</div></div>"""
        val rows = parseEpgSchedule(html)
        assertEquals(listOf("past", "current", "future"), rows.map { it.state })
        assertEquals(listOf("Новости", "Фильм", "Спорт"), rows.map { it.title })
        assertEquals("10:00", rows[1].time)
    }

    @Test fun supportsLegacyCyrillicEncoding() {
        val charset = Charset.forName("windows-1251")
        val text = "Телепрограмма"
        assertEquals(text, CatalogTransport.readBounded(ByteArrayInputStream(text.toByteArray(charset)), charset = charset))
    }
}
