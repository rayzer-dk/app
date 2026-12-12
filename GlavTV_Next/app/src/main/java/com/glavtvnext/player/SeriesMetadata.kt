package com.glavtvnext.player

import org.json.JSONObject

internal fun serialLabel(value:String):Boolean =
    Regex("""сезон|сер(?:ия|ии|ий)|season|episode""",RegexOption.IGNORE_CASE).containsMatchIn(value)

internal fun episodeSummary(obj:JSONObject?):String {
    if(obj==null)return ""
    val season=obj.optString("season").trim().toIntOrNull()?.takeIf{it in 1..10000}
    val episode=obj.optString("episode").trim().toIntOrNull()?.takeIf{it in 1..100000}
    return listOfNotNull(season?.let{"Сезон "+it},episode?.let{"Серия "+it}).joinToString(" · ")
}

internal fun filmixKind(categories:String):String {
    val labels=categories.split(',').map{it.trim().lowercase(java.util.Locale.ROOT)}
    return when{
        "мультсериалы" in labels->"Мультсериал"
        "сериалы" in labels->"Сериал"
        "мультфильмы" in labels->"Мультфильм"
        "трейлеры" in labels->"Трейлер"
        "фильмы" in labels->"Фильм"
        else->""
    }
}

internal fun metadataRating(raw:String):Double? =
    raw.trim().replace(',','.').toDoubleOrNull()?.takeIf{it.isFinite() && it in 0.0..10.0}

internal fun ProviderMovie.displayRating():Double? =
    metadataRating(kpRating)?:metadataRating(imdbRating)?:metadataRating(rating)

internal fun sortProviderMovies(rows:List<ProviderMovie>,sort:String):List<ProviderMovie> = when(sort){
    "По названию"->rows.sortedBy{it.title.lowercase(java.util.Locale.ROOT)}
    "Сначала новые"->rows.sortedByDescending{it.year.take(4).toIntOrNull()?:0}
    "По рейтингу"->rows.sortedByDescending{it.displayRating()?:-1.0}
    else->rows
}
