package com.glavtvnext.player

import org.json.JSONObject

// The original response maps provider names to translation and quality labels.
// Deliberately only consume descriptive fields, not player/iframe addresses.
internal fun parseYohohoMetadata(body:String):List<ProviderMovie>{
    require(body.length<=CatalogTransport.MAX_BYTES)
    val root=JSONObject(body)
    val excluded=setOf("iframe","pleer","videospider","torrent")
    fun label(value:Any?):String=(value as? String).orEmpty().trim().take(250)
        .takeUnless{"://" in it || it.contains('<') || it.any(Char::isISOControl)}.orEmpty()
    return root.keys().asSequence().take(1000).mapNotNull{key->
        if(!key.matches(Regex("[A-Za-z0-9_-]{1,40}")) || key.lowercase(java.util.Locale.ROOT) in excluded)return@mapNotNull null
        val row=root.optJSONObject(key)?:return@mapNotNull null
        val translation=label(row.opt("translate"))
        val quality=label(row.opt("quality"))
        if(translation.isBlank() && quality.isBlank())return@mapNotNull null
        if(explicitlyAdult(translation))return@mapNotNull null
        val title=when(key){"videocdn"->"VideoCDN";"hdvb"->"HDvb";"trailer"->"Трейлер";else->key.replaceFirstChar{it.uppercase()}}
        ProviderMovie(title,description=listOfNotNull(translation.takeIf(String::isNotBlank)?.let{"Озвучка: "+it},
            quality.takeIf(String::isNotBlank)?.let{"Качество: "+it}).joinToString(" · "),quality=quality,
            kind=if(key=="trailer")"Трейлер" else "Источник",translation=translation)
    }.distinct().toList()
}

internal fun sourceDocumentFeed(source:SourceDescriptor?,uri:String):Feed{
    require(runCatching{java.net.URI(uri).scheme=="content"}.getOrDefault(false))
    require(source==null || canAttachCatalog(source))
    return Feed(source?.title?.let{"$it — импорт"}?:"Импортированный каталог",uri,"Файл",source?.id.orEmpty())
}
internal fun mergeImportedDocumentFeeds(feeds:List<Feed>,feed:Feed):List<Feed>{
    require(feed.type=="Файл")
    val existing=feeds.firstOrNull{it.url==feed.url}
    require(existing==null || existing.sourceId==feed.sourceId){"Документ уже подключён к другому источнику"}
    return if(existing==null)feeds+feed else feeds.map{if(it.id==existing.id)feed else it}
}
