package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class SeriesMetadataTest{
    @Test fun filmixEpisodeAndCountry(){
        val movie=parseProviderMetadata("filmix2","""[{"title":"Show","year":2024,"countries":["Украина","Дания"],"categories":["Сериалы","Драма"],"last_episode":{"season":2,"episode":5},"rating":8}]""").single()
        assertEquals("Сезон 2 · Серия 5",movie.serialInfo)
        assertEquals("Сериал",movie.kind)
        assertEquals("Украина, Дания",movie.country)
        assertEquals(listOf(movie),filterProviderMovies(listOf(movie),"Серия 5","","","",country="Дания",kind="Сериал",minRating=7.0))
        assertTrue(filterProviderMovies(listOf(movie),"","","","",minRating=9.0).isEmpty())
    }
    @Test fun zonaSeparateRatings(){
        val movie=parseProviderMetadata("zona","""[{"name":"Film","serial":false,"countries":"США","zonaRating":8,"ksRating":7.5,"imdbRating":8.2}]""").single()
        assertEquals("Фильм",movie.kind)
        assertEquals("7.5",movie.kpRating)
        assertEquals("8.2",movie.imdbRating)
        assertEquals(7.5,movie.displayRating()!!,0.001)
    }
    @Test fun originalHtmlEpisodeLabels(){
        val filmix="""<article class="shortstory"><h2 class="name">Film</h2><span class="added-info">2 сезон 5 серия - HD</span></article>"""
        assertEquals("2 сезон 5 серия",parseProviderMetadata("filmix",filmix).single().serialInfo)
        val rezka="""<div class="b-content__inline_item"><i class="entity">Сериал</i><div class="b-content__inline_item-link"><a>Show</a><div>2024, Дания, Драма</div></div><span class="info">1 сезон 2 серия</span></div>"""
        val row=parseProviderMetadata("hdrezka",rezka).single()
        assertEquals("Дания",row.country)
        assertEquals("1 сезон 2 серия",row.serialInfo)
        assertEquals("",row.rating)
    }
    @Test fun sortingAndStableFavoriteIdentity(){
        val a=ProviderMovie("A",year="2010",rating="6")
        val b=ProviderMovie("B",year="2025",rating="8")
        assertEquals(listOf(b,a),sortProviderMovies(listOf(a,b),"По рейтингу"))
        assertEquals(listOf(b,a),sortProviderMovies(listOf(a,b),"Сначала новые"))
        assertEquals(metadataMovieId(a),metadataMovieId(a.copy(serialInfo="Сезон 2")))
    }
}
