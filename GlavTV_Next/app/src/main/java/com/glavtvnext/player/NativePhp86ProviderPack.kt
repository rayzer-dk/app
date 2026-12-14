package com.glavtvnext.player

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Private import of the exact user-supplied original source archive.
 * No accounts, session databases, provider settings, binaries, installers or
 * arbitrary archives are imported. Import is not permission to execute a module.
 */
internal const val ORIGINAL_PACK_SHA256 = "6e911adbdb513808b730afe9254a8ceeb1b09ebb4600446a86a80f322ee47081"
private const val PREFIX = "GlavTV_FULL/www/GlavTV/"
private const val MAX_ARCHIVE = 32L * 1024 * 1024
private const val MAX_FILE = 2L * 1024 * 1024
private const val MAX_PACK = 32L * 1024 * 1024
private val originalIds get() = (originalSources + additionalSources).map { it.id }.toSet()
private val sourceDirs = setOf("services","providers","interfaces","coretools","tools","lang","templates")
private val sourceExtensions = setOf("inc","php","tpl","xml","png","jpg","jpeg","gif","css","js","xsl","html","htm","ico","svg","txt")

internal data class OriginalPackReport(val files: Int, val implementations: Int, val descriptors: Int, val missing: List<String>)

internal fun originalPackPath(name: String): String? {
    if (!name.startsWith(PREFIX)) return null
    val relative = name.removePrefix(PREFIX)
    val parts = relative.split('/')
    if (parts.any { it == "." || it == ".." || !it.matches(Regex("[A-Za-z0-9._+\\-]+")) }) return null
    if (parts.size == 1) return relative.takeIf { it in setOf("index.php","invoker.inc","platform.ini") }
    if (parts.first() !in sourceDirs) return null
    if (parts.first() == "services" && (parts.size < 3 || parts[1] !in originalIds + "utils")) return null
    val ext = parts.last().substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
    if (ext !in sourceExtensions && !(ext == "ini" && "lang" in parts.dropLast(1))) return null
    // Android filesystems are case-sensitive; the original Invoker expects this spelling.
    return if (relative == "services/kinovod/KinovodService.inc") "services/kinovod/kinovodService.inc" else relative
}
internal fun originalPackReport(paths: Set<String>): OriginalPackReport {
    val missing = originalIds.filterNot { "services/$it/${it}Service.inc" in paths }.sorted()
    return OriginalPackReport(paths.size, originalIds.size - missing.size,
        originalIds.count { "services/$it/service.xml" in paths }, missing)
}
private fun packRoot(context: Context) = File(context.noBackupFilesDir, "original-provider-pack-v1")

internal enum class OriginalPackState { MISSING, INVALID, VERIFIED }
internal suspend fun originalPackState(context:Context):OriginalPackState=withContext(Dispatchers.IO){
    val root=packRoot(context)
    if(!root.exists())OriginalPackState.MISSING else if(inspectPack(root)==null)OriginalPackState.INVALID else OriginalPackState.VERIFIED
}
private fun digest(file: File): String {
    val sha=MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;sha.update(buffer,0,n)}
    }
    return sha.digest().joinToString("") { "%02x".format(it) }
}
private fun inspectPack(root: File): OriginalPackReport? = runCatching {
    val manifest = File(root,"manifest.json")
    require(manifest.isFile && manifest.length() in 1..524288)
    val json = JSONObject(manifest.readText())
    require(json.getString("archive_sha256")==ORIGINAL_PACK_SHA256)
    val files=json.getJSONObject("files")
    val names=files.keys().asSequence().toSet()
    require(names.size in 1..10000)
    var total=0L
    for(name in names){
        require(originalPackPath(PREFIX+name)==name)
        val file=File(root,"www/GlavTV/$name")
        require(file.isFile && file.length() in 0..MAX_FILE)
        require(file.canonicalPath.startsWith(root.canonicalPath+File.separator))
        total+=file.length();require(total<=MAX_PACK)
        require(digest(file)==files.getString(name))
    }
    originalPackReport(names).also { require(it.implementations==56 && it.descriptors==53) }
}.getOrNull()

internal suspend fun inspectOriginalProviderPack(context: Context): OriginalPackReport? =
    withContext(Dispatchers.IO) { inspectPack(packRoot(context)) }

internal suspend fun importOriginalProviderPack(context: Context, uri: Uri): OriginalPackReport = withContext(Dispatchers.IO) {
    val destination=packRoot(context)
    inspectPack(destination)?.let { return@withContext it }
    val archive=File.createTempFile("glavtv-provider-",".zip",context.cacheDir)
    val stage=java.nio.file.Files.createTempDirectory(context.noBackupFilesDir.toPath(),"original-pack-").toFile()
    try {
        val input=context.contentResolver.openInputStream(uri) ?: error("Архив не открывается")
        input.use { stream -> archive.outputStream().use { out ->
            val buffer=ByteArray(8192); var total=0L
            while(true){val n=stream.read(buffer);if(n<0)break;total+=n;require(total<=MAX_ARCHIVE);out.write(buffer,0,n)}
        }}
        require(digest(archive)==ORIGINAL_PACK_SHA256) { "Нужен проверенный оригинальный GlavTV_FULL.zip" }
        val manifest=JSONObject()
        var total=0L
        ZipFile(archive).use { zip ->
            require(zip.size()<=10000)
            val entries=zip.entries()
            while(entries.hasMoreElements()){
                val entry=entries.nextElement()
                if(entry.isDirectory)continue
                val name=originalPackPath(entry.name)?:continue
                require(!manifest.has(name) && entry.size in 0..MAX_FILE)
                val file=File(stage,"www/GlavTV/$name")
                require(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
                var size=0L
                zip.getInputStream(entry).use { stream -> file.outputStream().use { out ->
                    val buffer=ByteArray(8192)
                    while(true){val n=stream.read(buffer);if(n<0)break
                        size+=n;total+=n;require(size<=MAX_FILE && total<=MAX_PACK);out.write(buffer,0,n)}
                }}
                require(size==entry.size)
                manifest.put(name,digest(file))
            }
        }
        val report=originalPackReport(manifest.keys().asSequence().toSet())
        require(report.implementations==56 && report.descriptors==53) { "Неполный комплект исходных модулей" }
        File(stage,"manifest.json").writeText(JSONObject().put("archive_sha256",ORIGINAL_PACK_SHA256).put("files",manifest).toString())
        require(inspectPack(stage)==report)
        // Replace an invalid prior installation only after validating the entire new pack.
        // Keep a rollback directory in the same private filesystem.
        val backup=File(context.noBackupFilesDir,"original-provider-recovery-"+java.util.UUID.randomUUID())
        if(destination.exists())check(destination.renameTo(backup)){"Не удалось подготовить восстановление комплекта"}
        if(!stage.renameTo(destination)){
            if(backup.exists())check(backup.renameTo(destination)){"Не удалось восстановить прежний комплект"}
            error("Не удалось сохранить комплект")
        }
        backup.deleteRecursively()
        report
    } finally { archive.delete();stage.deleteRecursively() }
}

internal fun verifiedOriginalProviderCore(context:Context):File? = packRoot(context).takeIf{inspectPack(it)!=null}?.let{File(it,"www/GlavTV")}
