package com.glavtvnext.player

import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Read-only metadata search using the original module's public search route.
// No provider account, player API, streaming URL extraction or access bypass.
internal fun kinoBoxMetadataSearchUrl(query:String):String{
    val clean=query.trim()
    require(clean.length in 1..200)
    return "https://api.kinobox.tv/api/movies/search/?query="+URLEncoder.encode(clean,"UTF-8")
}
internal suspend fun searchKinoBoxMetadata(query:String,page:Int):PublicArchivePage=withContext(Dispatchers.IO){
    require(page==1)
    val url=kinoBoxMetadataSearchUrl(query)
    val expected=URI(url).rawQuery
    val body=CatalogTransport.get(url){
        httpsUrl(it.toString()) && it.host=="api.kinobox.tv" && it.port==-1 &&
            it.path=="/api/movies/search/" && it.rawQuery==expected
    }
    val rows=parseOriginalFilmMetadata("kinobox",body)
    require(rows.isNotEmpty()){"KinoBox: нет доступных результатов"}
    PublicArchivePage(rows,false)
}
