package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class RemainingMetadataTest {
    @Test fun animationAndFilmCatalogues(){
        val k="""<a title="Cartoon"><img src="https://example.test/a.webp"><div class="info-i new-mark">6+</div></a><a title="Restricted"><div class="info-i new-mark">18+</div></a>"""
        assertEquals("Cartoon",parseProviderMetadata("kadikama",k).single().title)
        val kong="""<div id="dle-content"><div class="owl-item"><h2>Film (2024)</h2><em>Drama</em><b>HD</b><span class="main-sliders-kp">8.1</span></div></div>"""
        val row=parseProviderMetadata("kinokong",kong).single()
        assertEquals("Film",row.title)
        assertEquals("2024",row.year)
        assertEquals("8.1",row.kpRating)
        val tochka="""<div id="dle-content"><article><div class="name">Film (2020)</div><span class="icon-hd">HD</span><div class="category">Drama</div><div class="metadata">90 min</div></article></div>"""
        assertEquals("HD",parseProviderMetadata("kinotochka",tochka).single().quality)
    }
    @Test fun sportCataloguesAreMetadataOnly(){
        val a="""<div class="live-card"><div class="live-title"><strong>Team A - Team B<span class="live-tag">LIVE</span></strong><small>Football</small></div></div>"""
        assertEquals("Football",parseProviderMetadata("antenasport",a).single().genre)
        val live="""<span id="upcoming"><table cellpadding="1" cellspacing="2"><tr><td><img alt="Football" src="https://example.test/s.png"><a href="/event">Match</a><span class="evdesc">12:00</span></td></tr></table></span>"""
        assertEquals("Match",parseProviderMetadata("livetvru",live).single().title)
        val rows=parseAntenaDirectory("""[["Channel","Denmark","Danish"],["https://example.test/stream","",""]]""")
        assertEquals("Denmark",rows.single().country)
    }
    @Test fun tvAndDocumentaryCatalogue(){
        val ru="""<div id="content"><div class="item-video"><div class="name-full">Programme</div><div class="label-quality">HD</div><div class="label-age">12+</div></div></div>"""
        assertEquals("HD",parseProviderMetadata("rufilmtv",ru).single().quality)
        val doc="""<div id="entryID123"><h2><a>Documentary (1990)</a></h2><div class="eMessage"><img src="https://example.test/a.jpg">Description</div><div class="eDetails">Категория: История | Дата: 2020</div></div>"""
        val row=parseProviderMetadata("voenhronika",doc).single()
        assertEquals("История",row.genre)
        assertEquals("https://example.test/a.jpg",row.image)
    }
}
