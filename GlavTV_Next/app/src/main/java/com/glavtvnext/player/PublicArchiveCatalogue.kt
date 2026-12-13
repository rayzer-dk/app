package com.glavtvnext.player

import java.net.URI
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val publicArchiveSources=setOf("mults")
internal val onlineMetadataSources=publicArchiveSources+setOf("filmix","kinobd","kinobox")
internal data class PublicArchivePage(val rows: List<ProviderMovie>,val next: Boolean)

internal fun multsMetadataUrl(page: Int): String {
    require(page in 1..200)
    return "https://mults.info/mults/?p="+page
}
internal suspend fun loadPublicArchiveMetadata(source: String,page:Int):PublicArchivePage=withContext(Dispatchers.IO){
    require(source in publicArchiveSources)
    val body=CatalogTransport.getEncoded(multsMetadataUrl(page),Charset.forName("windows-1251")){
        httpsUrl(it.toString()) && it.port==-1 && it.host in setOf("mults.info","www.mults.info")
    }
    val rows=parseMultsMetadata(body)
    require(rows.isNotEmpty()){"Каталог Mults: нет записей"}
    PublicArchivePage(rows,rows.size>=30 && page<200)
}

// The domain occurs in the imported original Filmix descriptor. Fetch only its public HTML;
 // never invoke account, access-check, player, token, or stream APIs.
internal const val FILMIX_PUBLIC_METADATA="https://filmix.pub/"
internal suspend fun loadOnlineProviderMetadata(source:String,page:Int,query:String=""):PublicArchivePage=withContext(Dispatchers.IO){
    if(source=="kinobox")return@withContext searchKinoBoxMetadata(query,page)
    if(source=="kinobd")return@withContext loadKinoBdPublicDirectory(page)
    if(source!="filmix")return@withContext loadPublicArchiveMetadata(source,page)
    require(page==1)
    val html=CatalogTransport.get(FILMIX_PUBLIC_METADATA){
        httpsUrl(it.toString()) && it.port==-1 && it.host=="filmix.pub" && it.rawQuery==null
    }
    val rows=parseProviderMetadata("filmix",html,FILMIX_PUBLIC_METADATA)
    require(rows.isNotEmpty()){"Filmix: публичный каталог недоступен или формат изменился"}
    PublicArchivePage(rows,false)
}

// Only the previously captured public metadata from a successful HTTPS build fetch.
// This is explicitly dated catalogue information, not a live playback result.
internal data class FilmixMetadataSnapshot(val rows:List<ProviderMovie>,val captured:String)
internal suspend fun loadFilmixMetadataSnapshot(context:android.content.Context):FilmixMetadataSnapshot?=withContext(Dispatchers.IO){
    try{
        val id=videoId(FILMIX_PUBLIC_METADATA)
        val path="catalog-snapshots/"+id
        val body=context.assets.open(path+".txt").use{CatalogTransport.readBounded(it)}
        val date=context.assets.open(path+".date").use{CatalogTransport.readBounded(it,64)}.trim()
        require(date.matches(Regex("""\d{4}-\d{2}-\d{2}""")))
        val rows=parseProviderMetadata("filmix",body,FILMIX_PUBLIC_METADATA)
        if(rows.isEmpty())null else FilmixMetadataSnapshot(rows,date)
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){null}
}
