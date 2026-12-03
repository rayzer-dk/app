package dk.musicday.app

import android.content.Context
import android.net.ConnectivityManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Save only an ordinary attachment offered by the visible download UI.
 * No stream extraction or access bypass. Cookies never leave the exact page origin. */
internal object ProviderAttachment {
 private const val MAX_BYTES=250L*1024*1024
 private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
  .callTimeout(5,TimeUnit.MINUTES).followRedirects(false).followSslRedirects(false).build()

 internal fun sameOrigin(a:HttpUrl,b:HttpUrl)=a.scheme==b.scheme&&a.host==b.host&&a.port==b.port
 internal fun redirect(from:HttpUrl,location:String?,start:HttpUrl,site:String):HttpUrl?=
  location?.let{from.resolve(it)}?.let{WebPlaybackRoute.trusted(it.toString(),site)}?.takeIf{sameOrigin(start,it)&&it.fragment==null}
 internal fun safeHeader(raw:String,max:Int)=raw.takeIf{it.length<=max&&it.all{ch->ch=='\t'||ch.code in 32..126}}.orEmpty()

 @Suppress("DEPRECATION")
 private fun checkNetwork(c:Context){
  val prefs=c.getSharedPreferences("ui",Context.MODE_PRIVATE)
  val network=c.getSystemService(ConnectivityManager::class.java)
  if(network.activeNetwork==null)throw IOException("Нет подключения к интернету")
  if(prefs.getBoolean("wifi_download",false)&&network.isActiveNetworkMetered)throw IOException("Загрузка ожидает Wi-Fi. Измените настройки загрузок при необходимости.")
  if(!prefs.getBoolean("roaming_download",false)&&network.activeNetworkInfo?.isRoaming==true)throw IOException("Загрузки в роуминге отключены в настройках MusicDay")
 }

 @Synchronized fun save(c:Context,site:String,pageRaw:String,urlRaw:String,name:String,agent:String):Track{
  val page=WebPlaybackRoute.trusted(pageRaw,site)?:throw IOException("Недопустимая страница источника")
  val start=WebPlaybackRoute.trusted(urlRaw,site)?.takeIf{it.fragment==null}?:throw IOException("Недопустимый адрес файла")
  require(name.length in 1..200&&Rules.archiveAudioName(name)){"Неизвестный формат файла"}
  checkNetwork(c)
  val safePage=page.newBuilder().query(null).fragment(null).build()
  val dao=Library.of(c).dao()
  val dir=File(c.filesDir,"provider-audio").apply{if(!isDirectory&&!mkdirs())throw IOException("Не удалось создать папку музыки")}
  dir.listFiles()?.filter{it.name.endsWith(".part")&&System.currentTimeMillis()-it.lastModified()>24*60*60*1000L}?.forEach{it.delete()}
  val nonce=UUID.randomUUID().toString()
  val digest=java.security.MessageDigest.getInstance("SHA-256")
  val ext=name.substringAfterLast('.').lowercase(java.util.Locale.ROOT)
  val part=File(dir,"$nonce.part")
  val target=File(dir,"$nonce.$ext")
  var current=start
  val visited=mutableSetOf(current)
  try{
   repeat(5){
    checkNetwork(c)
    val builder=Request.Builder().url(current).header("Accept","audio/*, application/octet-stream")
     .header("User-Agent",safeHeader(agent,512).ifBlank{"MusicDay/0.3.3 (Android)"})
    if(sameOrigin(page,current)){
     builder.header("Referer",safePage.toString())
     val cookies=safeHeader(CookieManager.getInstance().getCookie(current.toString()).orEmpty(),8192)
     if(cookies.isNotBlank())builder.header("Cookie",cookies)
    }
    client.newCall(builder.build()).execute().use{r->
     if(r.code in setOf(301,302,303,307,308)){
      val next=redirect(current,r.header("Location"),start,site)?:throw IOException("Сайт перенаправил загрузку на другой сервер; используйте штатную загрузку сервиса")
      if(!visited.add(next))throw IOException("Циклическое перенаправление")
      current=next
     }else{
      if(!r.isSuccessful)throw IOException("Сервис отклонил загрузку: HTTP "+r.code)
      val body=r.body?:throw IOException("Пустой ответ сервиса")
      val mime=r.header("Content-Type").orEmpty()
      val disposition=r.header("Content-Disposition").orEmpty()
      val length=body.contentLength()
      val actualName=URLUtil.guessFileName(current.toString(),disposition,mime)
      if(!Rules.webAudioAttachment(actualName,mime,disposition,length))throw IOException("В ответе нет аудиовложения")
      if(!actualName.substringAfterLast('.').equals(ext,true))throw IOException("Формат файла изменился")
      val buffer=ByteArray(32*1024)
      var total=0L
      part.outputStream().use{output->
       body.byteStream().use{input->
        while(true){
         val n=input.read(buffer);if(n<0)break
         total+=n
         if(total>MAX_BYTES)throw IOException("Файл превышает 250 МБ")
         digest.update(buffer,0,n)
         output.write(buffer,0,n)
        }
       }
      }
      if(total<=0L||(length>=0&&total!=length))throw IOException("Файл получен не полностью")
      if(!part.renameTo(target))throw IOException("Не удалось сохранить аудиофайл")
      val uri=FileProvider.getUriForFile(c,c.packageName+".provider.audio",target)
      if(!Downloads.verifyAudio(c,uri))throw IOException("Полученный файл не содержит распознаваемое аудио")
      val hash=digest.digest().joinToString(""){"%02x".format(it)}
      val id="download:provider:"+hash
      val existing=dao.track(id)
      if(existing!=null&&existing.local&&Downloads.verifyAudio(c,android.net.Uri.parse(existing.uri))){target.delete();return existing}
      val retriever=android.media.MediaMetadataRetriever()
      var embeddedTitle="";var embeddedArtist=""
      try{
       retriever.setDataSource(c,uri)
       embeddedTitle=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim().take(300)
       embeddedArtist=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim().take(300)
      }catch(_:Exception){}finally{runCatching{retriever.release()}}
      // The visible page can change before a user clicks Download.
      // Prefer actual file metadata and filename instead of the original song's labels.
      val local=Track(id,embeddedTitle.ifBlank{actualName.substringBeforeLast('.').take(300)},embeddedArtist,uri.toString(),"Офлайн",sourcePage=safePage.toString(),local=true)
      dao.remember(local)
      return local
     }
    }
   }
   throw IOException("Слишком много перенаправлений")
  }catch(e:Exception){target.delete();throw e}finally{part.delete()}
 }
}
