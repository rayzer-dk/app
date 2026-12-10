package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class GlavXmlTest {
    @Test fun originalRssSerializerAndNestedArtwork(){
        val xml="""<rss xmlns:media="http://search.yahoo.com/mrss/"><channel><title>Original</title><item><title>Series</title><media:thumbnail url="https://example.org/poster.jpg"/><category>Drama</category><age>18</age><item><title>Episode 1</title><year>2025</year><enclosure url="https://example.org/video.mp4" type="video/mp4"/></item></item></channel></rss>"""
        val row=parseGlavXml(xml).single()
        assertEquals("Episode 1",row.title)
        assertEquals("Drama",row.category)
        assertEquals("https://example.org/poster.jpg",row.image)
        assertTrue(row.description.contains("2025"))
        assertTrue(row.ageRestricted)
    }
    @Test fun originalXmlRelativeArtworkAndMedia(){
        val xml="""<channel><title>TV</title><items><item><title>Channel</title><icon>/logo.png</icon><enclosures><enclosure url="/live.m3u8" type="application/vnd.apple.mpegurl"/><enclosure url="https://example.org/command" type="input"/></enclosures></item></items></channel>"""
        val row=parseGlavXml(xml,"https://example.org/catalog.xml").single()
        assertEquals("https://example.org/logo.png",row.image)
        assertEquals("https://example.org/live.m3u8",row.url)
        assertTrue(parseGlavXml(xml).isEmpty())
    }
    @Test fun directMediaAndNavigation() {
        val x = """<channel><title>Каталог</title><items><item><title>Фильм</title><thumbnail>https://example.org/a.jpg</thumbnail><enclosures><enclosure url="https://example.org/a.m3u8" type="application/x-mpegURL"/></enclosures></item><item><title>Меню</title><link>http://localhost:11837/GlavTV/?srv=example</link></item><item><title>Закрытый поток</title><enclosures><enclosure url="https://example.org/private.mp4" type="video/mp4" headers="Cookie,secret"/></enclosures></item></items></channel>"""
        val entries = parseGlavXml(x)
        assertEquals(1,entries.size)
        assertEquals("Фильм",entries.single().title)
        assertEquals("Каталог",entries.single().category)
        assertEquals("https://example.org/a.jpg",entries.single().image)
        assertEquals("application/x-mpegURL",entries.single().mime)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectDtd() {
        parseGlavXml("""<!DOCTYPE channel [<!ENTITY x SYSTEM "file:///etc/passwd">]><channel>&x;</channel>""")
    }
    @Test(expected=IllegalArgumentException::class) fun messageNotCatalog() {
        parseGlavXml("<message><caption>Авторизация</caption></message>")
    }
    @Test fun noInsecureLinks() {
        assertTrue(parseGlavXml("""<channel><items><item><title>Bad</title><enclosures><enclosure url="http://example.org/a.mp4" type="video/mp4"/><enclosure url="https://example.org/page" type="text/html"/></enclosures></item></items></channel>""").isEmpty())
    }
    @Test fun markedAdultNotSilentlyCleared() {
        val result = parseGlavXml("""<channel><items><item><title>Example</title><ageRestricted>true</ageRestricted><enclosures><enclosure url="https://example.org/a.mp4" type="video/mp4"/></enclosures></item></items></channel>""")
        assertTrue(result.single().ageRestricted)
    }
}
