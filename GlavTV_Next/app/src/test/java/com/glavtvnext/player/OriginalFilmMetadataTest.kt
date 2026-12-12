package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class OriginalFilmMetadataTest{
    @Test fun originalHtmlFormats(){
        val bas="""<div class="shortpost"><img title="Film" src="https://example.test/a.jpg"><div class="rinline">2020</div></div>"""
        assertEquals("2020",parseProviderMetadata("baskino",bas).single().year)
        val german="""<div id="content"><article><h2>Film</h2><ul class="clearfix"><li>Jahr: 2021 / Imdb: 8.2</li></ul></article></div>"""
        assertEquals("8.2",parseProviderMetadata("filmpalast",german).single().rating)
        val goblin="""<article class="featured-blog-item"><h2>Film 2010</h2><div class="result-category">Comedy</div><p>Text</p></article>"""
        assertEquals("Comedy",parseProviderMetadata("goblins",goblin).single().genre)
        val vibe="""<div class="custom1-item"><div class="custom1-title">Film 2024</div><img src="https://example.test/a.jpg"></div>"""
        assertEquals("https://example.test/a.jpg",parseProviderMetadata("kinovibe",vibe).single().image)
    }
    @Test fun originalJsonFormats(){
        val kino="""{"data":{"items":[{"title":{"russian":"Film"},"year":2024,"gallery":{"posterUrl":"https://example.test/a.jpg"}}]}}"""
        assertEquals("Film",parseProviderMetadata("kinobox",kino).single().title)
        val bd="""{"data":[{"name_russian":"Film","year":2022,"rating_kp":8,"genres":["Drama"]}]}"""
        assertEquals("Drama",parseProviderMetadata("kinobd",bd).single().genre)
        val kodik="""{"results":[{"title":"Film","quality":"HD","last_season":2}]}"""
        assertEquals("HD",parseProviderMetadata("kodik",kodik).single().quality)
        val cdn="""{"data":[{"title":"Film","year":"2020-2022","quality":"HD"}]}"""
        assertEquals("2020",parseProviderMetadata("videocdn",cdn).single().year)
    }
    @Test fun personalPlaylistUsesActualLogoAndStableChannelKey(){
        val body="#EXTM3U\n#EXTINF:-1 tvg-logo=\"https://example.test/logo.png\" group-title=\"News\",TV\nhttps://example.test/live.m3u8\n"
        val row=parseTvClubPersonalPlaylist(body).single()
        assertEquals("tvclub",row.sourceId)
        assertEquals("News",row.category)
        assertEquals("https://example.test/logo.png",row.image)
        assertEquals(tvClubChannelKey(row),tvClubChannelKey(row.copy(url="https://example.test/new.m3u8")))
    }
}
