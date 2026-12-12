package com.glavtvnext.player

internal fun filterProviderMovies(rows: List<ProviderMovie>, query: String, year: String, genre: String, quality: String, country:String="",kind:String="",minRating:Double?=null): List<ProviderMovie> {
    val term = query.trim()
    return rows.filter {
        (term.isEmpty() || listOf(it.title, it.description, it.genre, it.year,it.country,it.serialInfo,it.kind).any { value -> value.contains(term, true) }) &&
        (year.isEmpty() || it.year == year) &&
        (genre.isEmpty() || it.genre.split(',').any { value -> value.trim().equals(genre, true) }) &&
        (quality.isEmpty() || it.quality.equals(quality, true)) &&
        (country.isEmpty() || it.country.split(',').any{v->v.trim().equals(country,true)}) &&
        (kind.isEmpty() || it.kind.equals(kind,true)) &&
        (minRating==null || (it.displayRating()?:-1.0)>=minRating)
    }
}

internal fun metadataMovieId(row:ProviderMovie):String = videoId(listOf(row.title.trim().lowercase(java.util.Locale.ROOT),row.year,row.genre).joinToString("\u001f"))
