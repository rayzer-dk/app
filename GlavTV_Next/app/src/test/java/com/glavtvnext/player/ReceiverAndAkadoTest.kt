package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class ReceiverAndAkadoTest {
    @Test fun bouquetAndProgrammeXml() {
        val bouquets = parseReceiverEntries("""<e2servicelist><e2service><e2servicereference>1:7:1:</e2servicereference><e2servicename>TV</e2servicename></e2service></e2servicelist>""", false)
        assertEquals("TV", bouquets.single().name)
        val rows = parseReceiverEntries("""<e2eventlist><e2event><e2eventservicereference>1:0:1:123:0:0:0:0:0:0:</e2eventservicereference><e2eventservicename>Channel</e2eventservicename><e2eventtitle>News</e2eventtitle></e2event></e2eventlist>""", true)
        assertEquals("News", rows.single().programme)
        assertTrue(runCatching { parseReceiverEntries("<!DOCTYPE x><x/>", false) }.isFailure)
    }

    @Test fun receiverAddressesAreStrict() {
        val root = receiverRoot("https://receiver.example.test:443/")
        assertEquals("https://receiver.example.test:443/web/getservices", receiverEndpoint(root, null).toString())
        assertTrue(receiverEndpoint(root, "A & B").rawQuery.contains("%26"))
        assertTrue(receiverStream(root, 8001, "1:0:1:123:0:0:0:0:0:0:").startsWith("https://receiver.example.test:8001/"))
        assertTrue(runCatching { receiverRoot("http://receiver.example.test") }.isFailure)
        assertTrue(runCatching { receiverStream(root, 8001, "https://other.example.test") }.isFailure)
    }

    @Test fun akadoOnlyDirectSecureAudio() {
        val html = """<div id="stationListOuter"><div class="st"><img title="Example" src="/ai/a.png"><div class="play"><a href="https://radio.example.test/live.mp3">Play</a></div></div><div class="st"><a title="HTTP" href="http://radio.example.test/a.mp3">Play</a></div><div class="st"><a title="Script" href="/stream.php">Play</a></div></div>"""
        val row = parseAkadoCatalog(html).single()
        assertEquals("Example", row.title)
        assertEquals("audio/mpeg", row.mime)
        assertEquals("https://radio.akado.ru/ai/a.png", row.image)
    }
}
