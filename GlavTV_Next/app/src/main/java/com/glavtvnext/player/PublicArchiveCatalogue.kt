package com.glavtvnext.player

import java.net.URI
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val publicArchiveSources=setOf("mults")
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
