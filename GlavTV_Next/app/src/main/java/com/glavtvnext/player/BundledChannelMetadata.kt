package com.glavtvnext.player

import android.content.Context
import org.json.JSONObject
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val bundledDirectorySources=setOf("domatvnet","telego","tivix","vikstv","antenasport")

internal fun parseBundledChannels(source:String,body:String):List<ProviderMovie>{
    require(source in bundledDirectorySources && body.length<=CatalogTransport.MAX_BYTES)
    if(source=="antenasport")return parseAntenaDirectory(body)
    val rows=JSONObject(body).getJSONArray(source)
    return (0 until minOf(rows.length(),5000)).mapNotNull { i ->
        val entry=rows.optJSONArray(i) ?: return@mapNotNull null
        val title=entry.optString(0).trim().take(200)
        val genre=entry.optString(1).trim().take(500)
        if(title.isBlank() || "://" in title || explicitlyAdult(genre))return@mapNotNull null
        ProviderMovie(title,genre=genre.ifBlank{"Телеканалы"})
    }.distinctBy { it.title }
}
internal suspend fun loadBundledChannels(context:Context,source:String):List<ProviderMovie> = withContext(Dispatchers.IO){
    require(source in bundledDirectorySources)
    val text=context.assets.open(if(source=="antenasport")"antenasport-directory.json.gz" else "archive-channel-metadata.json.gz").use{ input ->
        GZIPInputStream(input).use{ readArchiveText(it) }
    }
    parseBundledChannels(source,text)
}
