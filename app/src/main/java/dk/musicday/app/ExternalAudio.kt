package dk.musicday.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/** Explicit user-selected content only. Temporary share permissions cannot be
 * relied on after Activity closure, so retain a private copy if needed. */
internal object ExternalAudio {
 const val MAX_BYTES=256L*1024*1024
 private const val MAX_FILES=32
 private const val MAX_TOTAL=512L*1024*1024
 fun incoming(intent:Intent?):List<Uri>{
  if(intent==null||intent.action !in setOf(Intent.ACTION_VIEW,Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE))return emptyList()
  @Suppress("DEPRECATION")
  val streams=when(intent.action){
   Intent.ACTION_VIEW->listOfNotNull(intent.data)
   Intent.ACTION_SEND->listOfNotNull(runCatching{intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)}.getOrNull())
   else->runCatching{intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)}.getOrNull().orEmpty()
  }
  val clips=intent.clipData?.let{data->(0 until minOf(data.itemCount,MAX_FILES)).mapNotNull{data.getItemAt(it).uri}}.orEmpty()
  return (streams+clips).filter{it.scheme=="content"&&!it.authority.isNullOrBlank()}.distinct().take(MAX_FILES)
 }
 fun name(c:Context,uri:Uri):String=runCatching{
  c.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}
 }.getOrNull()?.take(300)?.takeIf{it.isNotBlank()}?:uri.lastPathSegment?.substringAfterLast('/')?.take(300)?: "Аудиофайл"
 fun retain(c:Context,uri:Uri,flags:Int):Uri{
  require(uri.scheme=="content"&&uri.authority!=c.packageName+".provider.audio")
  val resolver=c.contentResolver
  val title=name(c,uri)
  val mime=resolver.getType(uri).orEmpty()
  require(LocalFolderCatalog.isAudioFile(title,mime)){"Неизвестный тип аудиофайла"}
  if(flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION!=0){
   runCatching{resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
  }
  if(resolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission})return uri
  // Reuse a completed copy of identical content, never overwrite another file.
  val dir=File(c.filesDir,"imported-audio")
  check(dir.isDirectory||dir.mkdirs())
  val used=dir.listFiles()?.filter{it.isFile}?.sumOf{it.length()}?:0L
  val limit=minOf(MAX_BYTES,MAX_TOTAL-used)
  if(limit<=0)throw IOException("Недостаточно места для импорта")
  val suffix=title.substringAfterLast('.', "audio").lowercase(Locale.ROOT).takeIf{it.matches(Regex("[a-z0-9]{1,6}"))}?:"audio"
  val temp=File.createTempFile("incoming-",".part",dir)
  try{
   val digest=MessageDigest.getInstance("SHA-256")
   requireNotNull(resolver.openInputStream(uri)).use{input->
    temp.outputStream().use{output->
     val buffer=ByteArray(64*1024);var total=0L
     while(true){
      if(Thread.currentThread().isInterrupted)throw InterruptedException()
      val n=input.read(buffer);if(n<0)break;if(n==0)continue
      total+=n;if(total>limit)throw IOException("Аудиофайл слишком большой для импорта")
      digest.update(buffer,0,n);output.write(buffer,0,n)
     }
     if(total==0L)throw IOException("Пустой аудиофайл")
    }
   }
   val key=digest.digest().joinToString(""){"%02x".format(it)}
   val target=File(dir,key+"."+suffix)
   if(!target.isFile&&!temp.renameTo(target))throw IOException("Не удалось сохранить аудио")
   return FileProvider.getUriForFile(c,c.packageName+".provider.audio",target)
  }finally{temp.delete()}
 }
}
