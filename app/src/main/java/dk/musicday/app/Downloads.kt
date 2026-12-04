package dk.musicday.app

import android.app.DownloadManager
import android.content.Context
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
 @Synchronized fun enqueueWebAttachment(c:Context,url:String,name:String,page:String,domain:String,length:Long,wifiOnly:Boolean,title:String="",artist:String=""):Long{
  val site=when(domain){"z3.fm"->"z3";"zaycev.net"->"zaycev";"jamendo.com"->"jamendo";else->error("Неизвестный источник")}
  require(WebPlaybackRoute.trusted(url,site)!=null&&WebPlaybackRoute.trusted(page,site)!=null&&Rules.archiveAudioName(name)&& (length<0||length in 1..250L*1024*1024)){"Сайт не предоставил подходящий файл"}
  val id=java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){"%02x".format(it)}
  val t=Track("web:$id",title.trim().take(300).ifBlank{name.substringBeforeLast('.')},artist.trim().take(300),uri=url,source="Веб-загрузка",sourcePage=page)
  return enqueueFile(c,t,wifiOnly,name.substringAfterLast('.'))
 }
 private fun enqueueFile(c:Context,t:Track,wifiOnly:Boolean,extension:String?=null):Long{
  val p=state(c);val dm=manager(c)
  val existing=p.all.entries.firstOrNull{it.value==t.id}?.key?.toLongOrNull()
  if(existing!=null){
   val active=dm.query(DownloadManager.Query().setFilterById(existing)).use{cur->cur.moveToFirst()&&cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))!=DownloadManager.STATUS_FAILED}
   if(active)return existing
   p.edit().remove(existing.toString()).apply()
  }
  val dao=Library.of(c).dao()
  if(dao.local().any{it.id=="download:"+t.id})error("Композиция уже сохранена")
  dao.remember(t)
  val ext=Uri.parse(if(ProviderNetworkAdapter.canDownload(t)||EasyAppsCatalog.downloadable(t)||UkrToneCatalog.downloadable(t))t.downloadUrl else t.uri).lastPathSegment?.substringAfterLast('.', "audio")?.lowercase()?.takeIf{it in setOf("mp3","ogg","oga","wav","flac","m4a","m4b","opus","aac","mid","midi","mp2","amr","webm","mka")}?: "audio"
  val filename=t.title.replace(Regex("[^\\p{L}\\p{N} ._-]"),"_").take(80).ifBlank{"MusicDay"}+"-"+UUID.randomUUID().toString().take(8)+"."+(if(t.source in setOf("Jamendo","UKRtone"))"mp3" else extension?:ext)
  val request=DownloadManager.Request(Uri.parse(if(t.source=="Jamendo"||ProviderNetworkAdapter.canDownload(t)||UkrToneCatalog.downloadable(t)||EasyAppsCatalog.downloadable(t))t.downloadUrl else t.uri)).setTitle(t.title).setDescription(t.artist.ifBlank{"MusicDay · "+t.license}).setAllowedOverMetered(!wifiOnly).setAllowedOverRoaming(c.getSharedPreferences("ui",Context.MODE_PRIVATE).getBoolean("roaming_download",false)).addRequestHeader("User-Agent","MusicDay/0.3.3 (Android)").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(c,Environment.DIRECTORY_MUSIC,filename)
  val id=dm.enqueue(request);p.edit().putString(id.toString(),t.id).apply();return id
 }
 @Synchronized fun sync(c:Context):Int{
  val p=state(c);val dm=manager(c);val dao=Library.of(c).dao();var count=0
  for((key,value) in p.all){
   val id=key.toLongOrNull()?:continue;val original=value as? String?:continue
   dm.query(DownloadManager.Query().setFilterById(id)).use{cur->
    if(!cur.moveToFirst()){p.edit().remove(key).apply();return@use}
    when(cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))){
     DownloadManager.STATUS_SUCCESSFUL->{val uri=dm.getUriForDownloadedFile(id);val track=dao.track(original)
      if(uri!=null&&track!=null){val mime=dm.getMimeTypeForDownloadedFile(id).orEmpty();if(!mime.contains("text/html",true)&&!mime.contains("application/json",true)&& ((track.source !in setOf("Веб-загрузка","UKRtone","Easy Apps")&&!ProviderNetworkAdapter.isPlayable(track)&&!ProviderNetworkAdapter.canDownload(track))||verifyAudio(c,uri))){dao.remember(track.copy(id="download:"+track.id,uri=uri.toString(),source="Офлайн",local=true));count++}else{dm.remove(id);p.edit().putString("last_error","Источник вернул нераспознаваемый аудиофайл").apply()}}
      p.edit().remove(key).apply()
     }
     DownloadManager.STATUS_FAILED->{val reason=cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));p.edit().remove(key).putString("last_error","Не удалось скачать · код $reason").apply()}
    }
   }
  };return count
 }
}
