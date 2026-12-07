package dk.musicday.app

import android.app.DownloadManager
import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import android.net.Uri
import android.os.Environment
import java.util.UUID

object Downloads{
 private fun state(c:Context)=c.getSharedPreferences("downloads",Context.MODE_PRIVATE)
 private fun manager(c:Context)=c.getSystemService(DownloadManager::class.java)
 internal data class Active(val id:Long,val title:String,val status:Int,val bytes:Long,val total:Long){
  val percent:Int? get()=progressPercent(bytes,total)
 }
 internal fun progressPercent(bytes:Long,total:Long):Int?=
  if(total<=0L)null else ((bytes.coerceIn(0L,total).toDouble()/total)*100).toInt().coerceIn(0,100)
 private fun pending(status:Int)=status in setOf(DownloadManager.STATUS_PENDING,DownloadManager.STATUS_RUNNING,DownloadManager.STATUS_PAUSED)
 @Synchronized internal fun active(c:Context):List<Active>{
  val ids=state(c).all.keys.mapNotNull{it.toLongOrNull()}.toLongArray()
  if(ids.isEmpty())return emptyList()
  val rows=mutableListOf<Active>()
  manager(c).query(DownloadManager.Query().setFilterById(*ids)).use{cur->
   while(cur.moveToNext()){
    val status=cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
    if(pending(status))rows.add(Active(cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
     cur.getString(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)).orEmpty(),status,
     cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
     cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))))
   }
  }
  return rows.sortedBy{it.id}
 }
 @Synchronized internal fun cancel(c:Context,id:Long):Boolean{
  val p=state(c)
  if(!p.contains(id.toString()))return false
  val dm=manager(c)
  val active=dm.query(DownloadManager.Query().setFilterById(id)).use{cur->
   cur.moveToFirst()&&pending(cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)))
  }
  if(!active)return false
  if(dm.remove(id)<=0)return false
  p.edit().remove(id.toString()).apply()
  return true
 }
 internal fun verifyAudio(c:Context,uri:Uri):Boolean{
  val r=android.media.MediaMetadataRetriever()
  return try{r.setDataSource(c,uri);r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes"&&(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L)>0L}catch(_:Exception){false}finally{runCatching{r.release()}}
 }
 @Synchronized fun enqueue(c:Context,t:Track,wifiOnly:Boolean):Long{
  require(Rules.canSave(t)){"Скачивание не предоставлено источником"}
  return enqueueFile(c,t,wifiOnly)
 }
 private fun enqueueFile(c:Context,t:Track,wifiOnly:Boolean):Long{
  val p=state(c);val dm=manager(c)
  val existing=p.all.entries.firstOrNull{it.value==t.id}?.key?.toLongOrNull()
  if(existing!=null){
   val active=dm.query(DownloadManager.Query().setFilterById(existing)).use{cur->cur.moveToFirst()&&cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))!=DownloadManager.STATUS_FAILED}
   if(active)return existing
   p.edit().remove(existing.toString()).apply()
  }
  val dao=Library.of(c).dao()
  if(dao.track("download:"+t.id)?.let{it.local&&readableOffline(c,it)}==true)error("Композиция уже сохранена")
  dao.remember(t)
  val same=EasyAppsCatalog.publicSameFile(t)
  val url=if(t.source=="Jamendo"||AudiusDownload.canSave(t)||ProviderNetworkAdapter.canDownload(t)||UkrToneCatalog.downloadable(t)||EasyAppsCatalog.downloadable(t))t.downloadUrl else t.uri
  val ext=Uri.parse(url).lastPathSegment?.substringAfterLast('.', "audio")?.lowercase()?.takeIf{it in setOf("mp3","ogg","oga","wav","flac","m4a","m4b","opus","aac","mid","midi","mp2","amr","webm","mka")}?: "audio"
  // DownloadManager staging names are private and unique; the exported file has a readable name.
  val filename=UUID.randomUUID().toString()+"."+(if(same||t.source in setOf("Jamendo","UKRtone"))"mp3" else ext)
  val request=DownloadManager.Request(Uri.parse(url)).setTitle(t.title).setDescription(t.artist.ifBlank{"Sonora · "+t.license}).setAllowedOverMetered(!wifiOnly).setAllowedOverRoaming(true).addRequestHeader("User-Agent","MusicDay/0.5.15 (Android)").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(c,Environment.DIRECTORY_MUSIC,filename)
  val id=dm.enqueue(request);p.edit().putString(id.toString(),t.id).apply();return id
 }
 internal fun displayName(t:Track,extension:String="mp3"):String{
  val base=listOf(t.artist,t.title).filter{it.isNotBlank()}.joinToString(" - ")
   .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"),"_").replace(Regex("\\s+")," ").take(100).trim(' ','.').ifBlank{"Sonora"}
  return base+"."+extension
 }


 // Collision numbers are used only for genuinely occupied names.
 internal fun reserveNamedFile(dir:java.io.File,name:String):java.io.File{
  val base=name.substringBeforeLast('.')
  val ext=name.substringAfterLast('.')
  for(index in 0..999){
   val suffix=if(index==0)"" else " ("+(index+1)+")"
   val candidate=java.io.File(dir,base+suffix+"."+ext)
   if(candidate.createNewFile())return candidate
  }
  throw java.io.IOException("Слишком много файлов с одинаковым названием")
 }
 private data class AudioType(val extension:String,val mime:String)
 private fun audioType(raw:String):AudioType?=when(raw.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)){
  "audio/mpeg","audio/mp3","audio/x-mp3"->AudioType("mp3","audio/mpeg")
  "audio/flac","audio/x-flac"->AudioType("flac","audio/flac")
  "audio/wav","audio/x-wav","audio/wave","audio/vnd.wave"->AudioType("wav","audio/wav")
  "audio/mp4","audio/x-m4a"->AudioType("m4a","audio/mp4")
  "video/mp4"->AudioType("mp4","video/mp4")
  "audio/aac","audio/aac-adts"->AudioType("aac","audio/aac")
  "audio/ogg","application/ogg"->AudioType("ogg","audio/ogg")
  "audio/opus"->AudioType("opus","audio/opus")
  "audio/amr"->AudioType("amr","audio/amr")
  "audio/amr-wb"->AudioType("awb","audio/amr-wb")
  "audio/3gpp"->AudioType("3gp","audio/3gpp")
  "video/3gpp"->AudioType("3gp","video/3gpp")
  "audio/x-matroska"->AudioType("mka","audio/x-matroska")
  "video/x-matroska"->AudioType("mkv","video/x-matroska")
  "audio/webm"->AudioType("webm","audio/webm")
  "video/webm"->AudioType("webm","video/webm")
  else->null
 }
 private fun copyVerified(c:Context,from:Uri,to:Uri){
  requireNotNull(c.contentResolver.openInputStream(from)).use{input->
   requireNotNull(c.contentResolver.openOutputStream(to,"wt")).use{out->input.copyTo(out,64*1024)}
  }
  check(verifyAudio(c,to))
 }
 @RequiresApi(29) private fun publishOriginal(c:Context,from:Uri,t:Track,type:AudioType):Uri?{
  val resolver=c.contentResolver
  val output=runCatching{resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
   put(MediaStore.MediaColumns.DISPLAY_NAME,displayName(t,type.extension))
   put(MediaStore.MediaColumns.MIME_TYPE,type.mime)
   put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Sonora")
   put(MediaStore.MediaColumns.IS_PENDING,1)
  })}.getOrNull()?:return null
  return runCatching{
   copyVerified(c,from,output)
   check(resolver.update(output,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)==1)
   output
  }.getOrElse{runCatching{resolver.delete(output,null,null)};null}
 }
 private fun privateOriginal(c:Context,from:Uri,t:Track,type:AudioType):Uri?{
  val dir=java.io.File(c.filesDir,"provider-audio")
  if(!dir.isDirectory&&!dir.mkdirs())return null
  val file=runCatching{reserveNamedFile(dir,displayName(t,type.extension))}.getOrNull()?:return null
  return runCatching{
   val output=androidx.core.content.FileProvider.getUriForFile(c,c.packageName+".provider.audio",file)
   copyVerified(c,from,output);output
  }.getOrElse{file.delete();null}
 }

 // The original remains intact until a separately written file has been verified.
 private fun writeMp3(c:Context,from:Uri,to:Uri,t:Track,cover:ByteArray?,replaceCover:Boolean=false){
  val resolver=c.contentResolver
  fun copy(tagged:Boolean){
   requireNotNull(resolver.openInputStream(from)).use{src->
    requireNotNull(resolver.openOutputStream(to,"wt")).use{dest->
     if(tagged)Mp3Tags.write(src,dest,t.title,t.artist,t.album,cover,replaceCover) else src.copyTo(dest)
    }
   }
  }
  try{copy(true);check(verifyAudio(c,to))}catch(_:Exception){copy(false);check(verifyAudio(c,to))}
 }
 @RequiresApi(29) private fun publishMp3(c:Context,from:Uri,t:Track,cover:ByteArray?,replaceCover:Boolean=false):Uri?{
  val resolver=c.contentResolver
  val output=runCatching{resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
   put(MediaStore.MediaColumns.DISPLAY_NAME,displayName(t))
   put(MediaStore.MediaColumns.MIME_TYPE,"audio/mpeg")
   put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Sonora")
   put(MediaStore.MediaColumns.IS_PENDING,1)
  })}.getOrNull()?:return null
  return runCatching{
   writeMp3(c,from,output,t,cover,replaceCover)
   check(resolver.update(output,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)==1)
   output
  }.getOrElse{runCatching{resolver.delete(output,null,null)};null}
 }
 private fun privateMp3(c:Context,from:Uri,t:Track,cover:ByteArray?,replaceCover:Boolean=false):Uri?{
  val dir=java.io.File(c.filesDir,"provider-audio")
  if(!dir.isDirectory&&!dir.mkdirs())return null
  val file=runCatching{reserveNamedFile(dir,displayName(t))}.getOrNull()?:return null
  return runCatching{
   val output=androidx.core.content.FileProvider.getUriForFile(c,c.packageName+".provider.audio",file)
   writeMp3(c,from,output,t,cover,replaceCover);output
  }.getOrElse{file.delete();null}
 }
 @Synchronized internal fun storeVerified(c:Context,track:Track,uri:Uri,mime:String,bytes:Long,publishMp3File:Boolean=false):Uri?{
  val dao=Library.of(c).dao()
  val same=EasyAppsCatalog.publicSameFile(track)
  if(mime.contains("text/html",true)||mime.contains("application/json",true)||((same||publishMp3File)&&bytes !in 1..64L*1024*1024)||!verifyAudio(c,uri))return null
  dao.track("download:"+track.id)?.takeIf{it.local&&readableOffline(c,it)}?.let{return Uri.parse(it.uri)}
  val metadata=OfflineArtwork.read(c,uri)
  val enriched=track.copy(title=track.title.ifBlank{metadata.title},artist=track.artist.ifBlank{metadata.artist},album=metadata.album.ifBlank{track.album})
  val verifiedCover=if(track.source=="UKRtone")OfflineArtwork.remote(track.artwork) else null
  val cover=verifiedCover?:metadata.picture?.let(OfflineArtwork::jpeg)?:OfflineArtwork.remote(track.artwork)
  val replaceCover=verifiedCover!=null
  val art=cover?.let{OfflineArtwork.localUri(c,it)}?:track.artwork
  // Verify the actual container format, not a server filename or extension.
  val mp3=metadata.mime.substringBefore(';').lowercase(java.util.Locale.ROOT) in setOf("audio/mpeg","audio/mp3","audio/x-mp3")
  val shared=if(mp3&&bytes in 1..64L*1024*1024){
   if(Build.VERSION.SDK_INT>=29)publishMp3(c,uri,enriched,cover,replaceCover)?:privateMp3(c,uri,enriched,cover,replaceCover)
   else privateMp3(c,uri,enriched,cover,replaceCover)
  }else audioType(metadata.mime)?.let{type->
   if(Build.VERSION.SDK_INT>=29)publishOriginal(c,uri,enriched,type)?:privateOriginal(c,uri,enriched,type)
   else privateOriginal(c,uri,enriched,type)
  }
  try{
   val saved=enriched.copy(id="download:"+track.id,uri=(shared?:uri).toString(),artwork=art,source="Офлайн",local=true,favorite=false)
   dao.put(saved.withLibraryState(dao.track(saved.id)).copy(local=true))
  }catch(e:Exception){shared?.let{runCatching{c.contentResolver.delete(it,null,null)}};throw e}
  return shared?:uri
 }
 @Synchronized fun sync(c:Context):Int{
  val p=state(c);val pending=p.all.filterKeys{it.toLongOrNull()!=null};if(pending.isEmpty())return 0
  val dm=manager(c);val dao=Library.of(c).dao();var count=0
  for((key,value) in pending){
   val id=key.toLongOrNull()?:continue;val original=value as? String?:continue
   dm.query(DownloadManager.Query().setFilterById(id)).use{cur->
    if(!cur.moveToFirst()){p.edit().remove(key).apply();return@use}
    when(cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))){
     DownloadManager.STATUS_SUCCESSFUL->{val uri=dm.getUriForDownloadedFile(id);val track=dao.track(original)
      if(uri!=null&&track!=null){
       val mime=dm.getMimeTypeForDownloadedFile(id).orEmpty()
       val bytes=cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
       val saved=storeVerified(c,track,uri,mime,bytes)
       if(saved!=null){
        count++
        if(saved!=uri)runCatching{dm.remove(id)}
       }else{dm.remove(id);p.edit().putString("last_error","Источник вернул неподходящий аудиофайл").apply()}
      }
      p.edit().remove(key).apply()
     }
     DownloadManager.STATUS_FAILED->{val reason=cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));p.edit().remove(key).putString("last_error",if(reason==DownloadManager.ERROR_INSUFFICIENT_SPACE)"Недостаточно места для загрузки" else "Не удалось скачать аудиофайл").apply()}
    }
   }
  };return count
 }
}
