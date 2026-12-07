package dk.musicday.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale

internal data class FolderSnapshot(val label:String,val tracks:List<Track>,val complete:Boolean)

internal object LocalFolderCatalog {
 private const val MAX_FILES=5_000
 private const val MAX_ROWS=20_000
 private const val MAX_DIRECTORIES=400
 private val extensions=setOf("mp3","mp2","flac","ogg","oga","opus","wav","m4a","m4b","aac","adts","mp4","webm","mka","amr","awb","3gp","3gpp","3g2","m4r","caf","aif","aiff","aifc","alac","ape","wma","wv","dsf","dff","ac3","ec3","eac3","dts","m4v","mid","midi")
 private val manifests=setOf("m3u","m3u8","pls","xspf","mpd","cue")
 private val projection=arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS)
 fun canRead(context:Context,tree:Uri):Boolean=
  DocumentsContract.isTreeUri(tree)&&context.contentResolver.persistedUriPermissions.any{it.uri==tree&&it.isReadPermission}

 fun isAudioFile(name:String,mime:String):Boolean{
  val ext=name.trim().substringAfterLast('.', "").lowercase(Locale.ROOT)
  val type=mime.substringBefore(';').trim().lowercase(Locale.ROOT)
  if(ext in manifests||type.contains("mpegurl")||type.startsWith("image/")||type in setOf("application/pdf","text/html",Document.MIME_TYPE_DIR))return false
  return type.startsWith("audio/")||ext in extensions
 }
 fun displayTitle(name:String):String{
  val clean=name.trim()
  return clean.substringBeforeLast('.',clean).ifBlank{clean.ifBlank{"Аудиофайл"}}.take(300)
 }

 fun scan(context:Context,tree:Uri):FolderSnapshot{
  if(!canRead(context,tree))throw SecurityException("Доступ к папке не предоставлен")
  val resolver=context.contentResolver
  val root=DocumentsContract.getTreeDocumentId(tree)
  val rootDoc=DocumentsContract.buildDocumentUriUsingTree(tree,root)
  val label=resolver.query(rootDoc,arrayOf(Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{
   if(it.moveToFirst())it.getString(0)?.trim().orEmpty() else ""
  }.orEmpty().ifBlank{"Папка"}.take(100)
  val pending=ArrayDeque<String>().apply{add(root)}
  val seenDirs=HashSet<String>().apply{add(root)}
  val seenFiles=HashSet<String>()
  val songs=ArrayList<Track>()
  val hash=MessageDigest.getInstance("SHA-256")
  var visited=0
  var complete=true
  folders@ while(pending.isNotEmpty()){
   if(Thread.currentThread().isInterrupted)throw InterruptedException()
   val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,pending.removeFirst())
   val cursor=resolver.query(children,projection,null,null,null)?:throw IOException("Не удалось прочитать папку")
   try {
    while(cursor.moveToNext()){
     if(Thread.currentThread().isInterrupted)throw InterruptedException()
     if(++visited>MAX_ROWS){complete=false;break@folders}
     val id=cursor.getString(0)?.takeIf{value->value.isNotBlank()}?:continue
     val name=cursor.getString(1).orEmpty()
     val type=cursor.getString(2).orEmpty()
     if(type==Document.MIME_TYPE_DIR){
      if(id !in seenDirs){
       if(seenDirs.size>=MAX_DIRECTORIES)complete=false else{seenDirs.add(id);pending.add(id)}
      }
     }else if((cursor.getInt(3) and Document.FLAG_VIRTUAL_DOCUMENT)==0&&isAudioFile(name,type)&&seenFiles.add(id)){
      if(songs.size>=MAX_FILES){complete=false;break@folders}
      val uri=DocumentsContract.buildDocumentUriUsingTree(tree,id).toString()
      val key=hash.digest(uri.toByteArray(Charsets.UTF_8)).joinToString(""){byte->"%02x".format(Locale.ROOT,byte)}
      songs.add(Track("folder:"+key,displayTitle(name),uri=uri,source="На телефоне",sourcePage=tree.toString(),local=true))
     }
    }
   }finally{cursor.close()}
  }
  return FolderSnapshot(label,songs,complete)
 }
}
