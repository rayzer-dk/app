package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class GlavXmlTest {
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
