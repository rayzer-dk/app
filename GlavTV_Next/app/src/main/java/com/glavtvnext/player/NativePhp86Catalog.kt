package com.glavtvnext.player

import android.content.Context
import java.io.File
import java.net.URI
import java.net.URLDecoder
import org.json.JSONObject

// This origin is an in-process identifier, not a network destination.
internal const val EMBEDDED_CATALOG_ROOT="https://glavtv.local/GlavTV/"
private const val SELF_TEST="embedded:selftest"
private const val MAX_QUERY=8192

internal fun embeddedQuery(url:String):JSONObject {
    require(url.length<=MAX_QUERY && legacySameOrigin(EMBEDDED_CATALOG_ROOT,url))
    val uri=URI(url)
    require(uri.path in setOf("/GlavTV/","/GlavTV/index.php") && uri.fragment==null)
    val result=JSONObject()
    for(part in uri.rawQuery.orEmpty().split('&').filter{it.isNotBlank()}){
        val key=URLDecoder.decode(part.substringBefore('='),"UTF-8")
        val value=URLDecoder.decode(part.substringAfter('=',""),"UTF-8")
        require(key.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,40}")) && !result.has(key) &&
            value.length<=2048 && value.none{it.code<32})
        result.put(key,value)
    }
    return result
}
private fun stageAsset(context:Context,asset:String,dest:File){
    dest.parentFile?.mkdirs()
    context.assets.open(asset).use{input->dest.outputStream().use{output->input.copyTo(output)}}
}
internal fun prepareEmbeddedCatalog(context:Context,request:String):File{
    val fixture=request==SELF_TEST
    val core=if(fixture)File(context.cacheDir,"embedded-catalog-fixture").apply{mkdirs()}
        else verifiedOriginalProviderCore(context) ?: error("Original source pack unavailable")
    if(!fixture)File(core.parentFile,"GlavTV-cfg").mkdirs()
    val params=if(fixture)JSONObject().put("srv","compatdemo").put("req","startPage").put("page","2")
        else embeddedQuery(request)
    stageAsset(context,"embedded/glavtv-embedded.php",File(core,"glavtv-embedded.php"))
    if(fixture){
        stageAsset(context,"embedded/fixture-invoker.php",File(core,"invoker.inc"))
        stageAsset(context,"embedded/fixture-invoker.php",File(core,"lang/lang.inc"))
        stageAsset(context,"embedded/fixture-invoker.php",File(core,"coretools/xml.inc"))
        File(core,"platform.ini").writeText("useLocalPath = 0\n")
        File(core,"services/compatdemo").mkdirs()
        File(core,"services/compatdemo/compatdemoService.inc").writeText("<?php /* independent transport fixture */")
        File(core,"glavtv-approved.json").writeText("""[{"id":"compatdemo","title":"Fixture","start":"startPage","methods":["startPage"],"parameters":["page"]}]""")
    }
    File(core,"glavtv-request.json").writeText(params.toString())
    return core
}

internal suspend fun fetchEmbeddedLegacyPage(context:Context,url:String):LegacyPage{
    embeddedQuery(url)
    val xml=probeNativePhp86(context,7,url) ?: error("Встроенный каталог не запустился или превысил время ожидания")
    val parsed=parseLegacyPage(xml,url)
    fun clean(node:LegacyNode):LegacyNode = node.copy(
        image=node.image.takeUnless{legacySameOrigin(EMBEDDED_CATALOG_ROOT,it)}.orEmpty(),
        media=node.media.filterNot{legacySameOrigin(EMBEDDED_CATALOG_ROOT,it.url)},
        children=node.children.map(::clean))
    return parsed.copy(nodes=parsed.nodes.map(::clean))
}
internal suspend fun embeddedCatalogueSelfTest(context:Context):LegacyPage{
    val xml=probeNativePhp86(context,7,SELF_TEST) ?: error("Embedded catalogue transport failed")
    return parseLegacyPage(xml,EMBEDDED_CATALOG_ROOT)
}
