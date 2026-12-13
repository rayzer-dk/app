package com.glavtvnext.player

import android.content.Context
import android.net.Uri
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Exact hashes of common classes inspected in the user's FULL archive.
// Provider code and account/session state are never imported or executed here.
private val originalCommonFiles=mapOf(
    "interfaces/channel.inc" to "b2bdf5c0f47321033925fcd5531d95b726095aa3ccc417cd483847e9af2d37f9",
    "interfaces/item.inc" to "6f3e299056910d6412c61cf382c315de87c64743e08c580aceeb3bfab5d3b31d",
    "interfaces/mediaMap.inc" to "62f6cb4985f7289bf4ff98eb1d2e159324002835bc2426adbe0d6c753bd9732c",
    "interfaces/pager.inc" to "96b27bb08c9151d5fe696d7b38f009c47c542dad57c851f8daec8f243eb5c1b9",
    "interfaces/templatable.inc" to "1f17c17c4dbf79aa805acbd831e49b6b63d9cbf05c4b28b5ab2fbebda4b839b3",
    "coretools/xml.inc" to "1398a220ca71152a0032d17f1a281db4d1cff6ee5d6a40d2590e35ded6159",
    "coretools/parser.inc" to "82ba9d2486cb70b555d13517cae075e9c4508ee3f6803091fd2e6932c520d721",
    "coretools/seen.inc" to "a4dff8fba8505d7fc4c2956fde84367b4b9dbe5c95c07a88610167a9b888a057",
    "tools/parser.inc" to "5ba06b926eee97c609186621f61016dc21e4ec1d368f17723f5be8a11f6fc027",
    "tools/arrayObj.inc" to "f77ef51d8c5de2d2ea481647f170f2848d31a035f156eeedeca1218f6dc0f643",
    "coretools/config.inc" to "94f2ab444da7f7dba76a261dc6b3798661bc6e964d188563cf123a20d138ad1d",
    "coretools/logger.inc" to "8a8f063522b18ee47c2c10ba7d19388ffbc18c7fd1fc576df3a99007a7cb30df",
    "coretools/cache.inc" to "038a9230f65c994696054c4e8e2fd2764e0d819c70d222aca647d8e8bc6a5974",
    "coretools/commonTools.inc" to "f04aeb0143e1d8345cf13f7c83178d2f5bbf39c8ab20632c0a83ead50be4f530",
    "coretools/sysinfo.inc" to "149e6a9bcd1251a935ca733f4a415e8002b01b635f312df276aaad49a735b29f"
)
private const val prefix="GlavTV_FULL/www/GlavTV/"
private fun sha256(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
private fun commonRoot(context:Context)=File(context.filesDir,"original-common-verified-v1")

internal fun verifiedOriginalCommonCore(context:Context):File?{
    val root=commonRoot(context)
    return root.takeIf{originalCommonFiles.all{(path,hash)->
        val file=File(root,path)
        file.isFile && file.length() in 1..524288 && runCatching{sha256(file.readBytes())==hash}.getOrDefault(false)
    }}
}

internal suspend fun importOriginalCommonCore(context:Context,uri:Uri):Int=withContext(Dispatchers.IO){
    verifiedOriginalCommonCore(context)?.let{return@withContext originalCommonFiles.size}
    val stage=Files.createTempDirectory(context.filesDir.toPath(),"original-common-").toFile()
    val archive=File.createTempFile("glavtv-original-",".zip",context.cacheDir)
    try{
        val stream=context.contentResolver.openInputStream(uri) ?: error("Архив не открывается")
        stream.use{input->archive.outputStream().use{out->
            val buf=ByteArray(8192);var total=0L
            while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=32L*1024*1024){"Архив слишком большой"};out.write(buf,0,n)}
        }}
        ZipFile(archive).use{zip->
            require(zip.size()<=10000)
            for((name,hash) in originalCommonFiles){
                val entry=zip.getEntry(prefix+name) ?: error("В архиве отсутствует "+name)
                require(!entry.isDirectory && entry.size in 1..524288)
                val bytes=zip.getInputStream(entry).use{input->
                    val out=java.io.ByteArrayOutputStream()
                    val buffer=ByteArray(8192)
                    while(true){
                        val n=input.read(buffer);if(n<0)break
                        require(out.size()+n<=524288){"Слишком большой файл ядра"}
                        out.write(buffer,0,n)
                    }
                    out.toByteArray()
                }
                require(bytes.size<=524288 && sha256(bytes)==hash){"Контрольная сумма не совпадает: "+name}
                File(stage,name).apply{parentFile?.mkdirs();writeBytes(bytes)}
            }
        }
        val destination=commonRoot(context)
        require(!destination.exists()){"Существующий комплект не прошёл проверку"}
        check(stage.renameTo(destination)){"Не удалось сохранить проверенное ядро"}
        originalCommonFiles.size
    }finally{archive.delete();stage.deleteRecursively()}
}
