package com.glavtvnext.player

data class CatalogGroup(val id:String,val title:String,val logo:String,val count:Int,val connected:Boolean,val status:String,val ageRestricted:Boolean=false,val television:Boolean=false)
fun catalogKey(feed:Feed):String = if(feed.sourceId.isNotBlank()) "source:"+feed.sourceId else "feed:"+feed.id
fun catalogKey(video:Video):String = when {
    video.sourceId.isNotBlank() -> "source:"+video.sourceId
    video.feedId.isNotBlank() -> "feed:"+video.feedId
    video.category=="Тестовые видео" -> "samples"
    else -> "local"
}
fun searchCatalog(videos:List<Video>,group:String?,query:String,category:String="Все"):List<Video> {
    val term=query.trim()
    return mergeVideos(videos.filter { v ->
        (group==null || catalogKey(v)==group) &&
        (category=="Все" || category==v.category) &&
        (term.isEmpty() || v.title.contains(term,true) || v.description.contains(term,true))
    })
}
private val tvSourceIds=setOf("domatvnet","tivix","tvclub","vikstv","livetvru","telego","antenasport")
fun sourceGridColumns(width:Int,tv:Boolean):Int = ((width + 8) / if(tv) 140 else 112).coerceIn(2,if(tv) 7 else 6)
fun catalogGroups(feeds:List<Feed>,videos:List<Video>,sources:List<SourceDescriptor>,showRestricted:Boolean):List<CatalogGroup>{
    val visibleFeeds=feeds.map { it.withRestriction() }.filter{showRestricted || !it.ageRestricted}.groupBy{catalogKey(it)}
    val counts=visibleVideos(videos,showRestricted).distinctBy{catalogKey(it) to it.id}.groupingBy{catalogKey(it)}.eachCount()
    val result=linkedMapOf<String,CatalogGroup>()
    val utility=setOf("epg","fav","globalsearch","playlists","themoviedb","kpapiunofficial","enigma2","akado","radiopotok")
    for(source in sources.filter{(showRestricted || !it.ageRestricted) && it.id !in utility}){
        val id="source:"+source.id
        val linked=visibleFeeds[id].orEmpty()
        result[id]=CatalogGroup(id,source.title,linked.firstOrNull{it.logo.isNotBlank()}?.logo.orEmpty(),counts[id]?:0,linked.isNotEmpty(),if(linked.isEmpty())source.status else "",source.ageRestricted,source.id in tvSourceIds)
    }
    for((id,linked) in visibleFeeds){
        if(id !in result)result[id]=CatalogGroup(id,linked.first().name,linked.firstOrNull{it.logo.isNotBlank()}?.logo.orEmpty(),counts[id]?:0,true,"",linked.any{it.ageRestricted})
    }
    if((counts["samples"]?:0)>0)result["samples"]=CatalogGroup("samples","Тестовые видео","",counts.getValue("samples"),true,"")
    if((counts["local"]?:0)>0)result["local"]=CatalogGroup("local","Импортированные видео","",counts.getValue("local"),true,"")
    return result.values.sortedWith(compareByDescending<CatalogGroup>{it.count>0}.thenByDescending{it.connected}.thenBy{it.title.lowercase(java.util.Locale.ROOT)})
}
