package com.glavtvnext.player

import android.content.Context
import java.io.File
import java.net.URI
import java.net.URLDecoder
import org.json.JSONObject

// This origin is an in-process identifier, not a network destination.
internal const val EMBEDDED_CATALOG_ROOT="https://glavtv.local/GlavTV/"
private const val SELF_TEST="embedded:selftest"
private const val ORIGINAL_TEST="embedded:original-selftest"
private const val SOURCE_AUDIT="embedded:source-audit"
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
    val originalTest=request==ORIGINAL_TEST
    val audit=request==SOURCE_AUDIT
    val core=when{
        fixture->File(context.cacheDir,"embedded-catalog-fixture").apply{mkdirs()}
        originalTest->{
            val source=verifiedOriginalProviderCore(context) ?: error("Original source pack unavailable")
            val root=File(context.cacheDir,"original-dispatch-fixture")
            root.deleteRecursively()
            val dest=File(root,"www/GlavTV").apply{mkdirs()}
            File(root,"www/GlavTV-cfg").mkdirs()
            val common=listOf("invoker.inc","platform.ini","interfaces","coretools","tools","lang","services/utils")
            for(path in common){
                val from=File(source,path)
                require(from.exists() && from.canonicalPath.startsWith(source.canonicalPath+File.separator))
                check(from.copyRecursively(File(dest,path),overwrite=false))
            }
            stageAsset(context,"embedded/original-fixture-service.php",File(dest,"services/compatdemo/compatdemoService.inc"))
            File(dest,"glavtv-approved.json").writeText("""[{"id":"compatdemo","title":"Fixture","start":"startPage","methods":["startPage"],"parameters":["page"]}]""")
            dest
        }
        else->verifiedOriginalProviderCore(context) ?: error("Original source pack unavailable")
    }
    if(!fixture && !originalTest)File(core.parentFile,"GlavTV-cfg").mkdirs()
    val params=when{
        fixture || originalTest->JSONObject().put("srv","compatdemo").put("req","startPage").put("page","2")
        audit->JSONObject().put("__audit",true)
        else->embeddedQuery(request)
    }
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
    check(NativePhp86.isAvailable()){"В этой сборке отсутствуют библиотеки PHP. Требуется полный APK с PHP 8.6."}
    when(originalPackState(context)){
        OriginalPackState.MISSING->error("Комплект исходных модулей отсутствует. Импорт ещё не выполнялся.")
        OriginalPackState.INVALID->error("Импортированный комплект не прошёл контроль целостности. Требуется восстановление.")
        OriginalPackState.VERIFIED->Unit
    }
    val xml=probeNativePhp86(context,7,url) ?: error("PHP загружен, но диспетчер не вернул ответ за 30 секунд.")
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

internal suspend fun inspectImportedPhpCompatibility(context:Context):String{
    val raw=probeNativePhp86(context,7,SOURCE_AUDIT) ?: error("PHP syntax audit did not return a result")
    val report=JSONObject(raw)
    val version=report.getString("php")
    val total=report.getInt("files")
    val failures=report.getJSONArray("failed")
    require(version.matches(Regex("""\d+\.\d+\.\d+""")) && total>0)
    val xml=probeNativePhp86(context,7,ORIGINAL_TEST) ?: error("Original dispatcher test failed")
    val page=parseLegacyPage(xml,EMBEDDED_CATALOG_ROOT)
    require(page.title=="Original dispatcher" && page.currentPage==2 && page.nodes.single().title=="Sample 2")
    return "PHP $version: синтаксис ${total-failures.length()}/$total файлов; оригинальный диспетчер и XML проверены. Онлайн-каталоги ещё не проверены."+
        if(failures.length()>0)" Ошибки: "+(0 until minOf(failures.length(),10)).joinToString(", "){failures.getString(it)} else ""
}
