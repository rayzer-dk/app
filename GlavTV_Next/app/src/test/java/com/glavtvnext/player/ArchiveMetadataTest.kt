package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset
import org.json.JSONObject

class ArchiveMetadataTest {
    @Test fun multsOriginalTableAndEncoding() {
        val html="""<table><tr><td align='center'><a href='/mults/1'><img alt='Мультфильм' title='Мультфильм (Пилот, 1990 г.)'></a></td></tr></table>"""
        val row=parseProviderMetadata("mults",decodeArchiveText(html.toByteArray(Charset.forName("windows-1251")))).single()
        assertEquals("Мультфильм",row.title)
        assertEquals("1990",row.year)
        assertTrue(row.description.contains("Пилот"))
        assertEquals(html,decodeArchiveText(html.toByteArray(Charsets.UTF_8)))
        assertTrue(multsMetadataUrl(2).endsWith("p=2"))
    }
    @Test fun archiveTableOnlyMetadata() {
        val html="""<table><tr><td><a href='/ignored'>Film</a></td><td class='r'>1000</td><td>720x480</td><td>80 min</td><td><a href='/film/file.avi'>File</a></td></tr></table>"""
        val row=parseProviderMetadata("arjlover",html).single()
        assertEquals("Film",row.title)
        assertEquals("720x480",row.quality)
        assertFalse(row.description.contains(".avi"))
    }
    @Test fun animeCatalogsAndAgeFilter() {
        val ani="""<div class='th-item'><div class='th-title'>Anime</div><div class='th-subtitle'>2024 • Drama</div><a href='/xfsearch/year/2024/'>2024</a><div class='th-rating'>8</div></div>"""
        val a=parseProviderMetadata("anidub",ani).single()
        assertEquals("Anime",a.title)
        assertEquals("2024",a.year)
        assertEquals("Drama",a.genre)
        val spirit="""<div class='content-block'><a>Show</a><h3>Original</h3><table><tr><td>Description</td></tr><tr><td>Год выпуска: 2020 Жанр: Drama Возрастное ограничение: 12</td></tr></table></div><div class='content-block'><a>Restricted</a><p>Возрастное ограничение: 18</p></div>"""
        val b=parseProviderMetadata("animespirit",spirit).single()
        assertEquals("2020",b.year)
        assertEquals("Drama",b.genre)
    }
    @Test fun documentaryAndSeriesMetadata() {
        val dok="""<ul id='movie_view'><li><h5>Nature</h5><span class='icn-cat'>Science</span><span class='is_hd'>HD</span></li></ul>"""
        assertEquals("Science",parseProviderMetadata("dokonline",dok).single().genre)
        val multi="""<table><tr><td valign='top'><h2>Episode</h2><font id='dateCalendar'>Season 2</font></td></tr></table>"""
        assertTrue(parseProviderMetadata("multlove",multi).single().description.contains("Season 2"))
        val joy="""<div class='catalog-main-item'><h2>Film</h2><div class='film-item-genres'>Drama</div><span title='Рейтинг IMDB'>8.1</span></div>"""
        assertEquals("8.1",parseProviderMetadata("joyfilm",joy).single().rating)
        val hdvb="""[{"title_ru":"Film","year":2024,"quality":"HD","genres":["Drama"]},{"title_ru":"Restricted","adult":true}]"""
        assertEquals("Drama",parseProviderMetadata("hdvb",hdvb).single().genre)
    }
    @Test fun fourOriginalTelevisionDirectories() {
        val roots=mapOf("domatvnet" to "DomaTV.net channels id list","telego" to "TeleGo.club channels id list","tivix" to "Tivix.co channels id list","vikstv" to "Viks.tv channels id list")
        for((source,root) in roots){
            val obj=JSONObject().put(root,JSONObject().put("1",JSONObject().put("title","Channel").put("cat","News").put("tv_link","https://example.test/stream")).put("2",JSONObject().put("title","Restricted").put("cat","18+")))
            val row=parseProviderMetadata(source,obj.toString()).single()
            assertEquals("Channel",row.title)
            assertEquals("News",row.genre)
            assertFalse(row.description.contains("https"))
        }
    }
    @Test fun stableMetadataFavoriteIdentity() {
        val item=ProviderMovie("Film",year="2020",genre="Drama")
        assertEquals(metadataMovieId(item),metadataMovieId(item.copy(description="Updated")))
        assertNotEquals(metadataMovieId(item),metadataMovieId(item.copy(year="2021")))
        assertEquals(12,archiveMetadataSources.size)
        assertEquals(16,metadataSources.size)
    }
}
