package com.glavtvnext.player

internal val globalMetadataSources = setOf("themoviedb", "kpapiunofficial")

internal fun globalLocalMatches(videos: List<Video>, query: String, group: String?): List<Video> {
    val term = query.trim()
    if (term.isEmpty()) return emptyList()
    return searchCatalog(videos.filterNot { it.isRestricted() }, group, term)
}

internal fun metadataSearchProviders(term: String, active: Set<String>): List<String> {
    val q = term.trim()
    if (q.isEmpty()) return emptyList()
    return when {
        q.matches(Regex("tt[0-9]{7,12}")) -> listOf("imdb")
        q.matches(Regex("[0-9]{1,9}")) -> listOf("kinopoisk")
        else -> globalMetadataSources.filter { it in active }
    }
}
