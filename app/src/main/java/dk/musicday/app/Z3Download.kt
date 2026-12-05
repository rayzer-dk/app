package dk.musicday.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Downloads are independent from playback and never scrape ExoPlayer's cache. */
internal object Z3Download {
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
  .callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 // Each user-initiated download gets a fresh, memory-only public-site
 // session. Accept normal Set-Cookie responses, never import APK credentials,
 // fabricate tokens, or persist cookies. The CDN uses a separate client.
 private class PublicSiteSession:okhttp3.CookieJar {
  private val allowed=setOf("z3.fm","m.z3.fm","www.z3.fm")
  private val stored=mutableListOf<okhttp3.Cookie>()
  @Synchronized override fun saveFromResponse(url:okhttp3.HttpUrl,cookies:List<okhttp3.Cookie>){
   if(!url.isHttps||url.host !in allowed)return
   for(cookie in cookies){
    if(cookie.domain !in allowed||cookie.value.length>4096)continue
    stored.removeAll{it.name==cookie.name&&it.domain==cookie.domain&&it.path==cookie.path}
    if(cookie.expiresAt>System.currentTimeMillis()&&stored.size<64)stored.add(cookie)
   }
  }
  @Synchronized override fun loadForRequest(url:okhttp3.HttpUrl):List<okhttp3.Cookie>{
   if(!url.isHttps||url.host !in allowed)return emptyList()
   cookies.removeAll{it.expiresAt<=System.currentTimeMillis()}
   return stored.filter{it.matches(url)}
  }
 }
 private val active=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
 private fun network(c:Context,wifiOnly:Boolean){
  val cm=c.getSystemService(ConnectivityManager::class.java)
  val capabilities=cm.getNetworkCapabilities(cm.activeNetwork)?:throw IOException("Нет соединения с интернетом")
  if(wifiOnly&&!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))throw IOException("Загрузка разрешена только через Wi-Fi")
  @Suppress("DEPRECATION")
  val roaming=if(android.os.Build.VERSION.SDK_INT>=28)!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) else cm.activeNetworkInfo?.isRoaming==true
  if(!c.getSharedPreferences("ui",Context.MODE_PRIVATE).getBoolean("roaming_download",false)&&roaming)throw IOException("Загрузка в роуминге отключена")
 }
 fun save(c:Context,t:Track,wifiOnly:Boolean):android.net.Uri {
  require(t.source=="Z3.FM"&&!t.local)
  if(!active.add(t.id))throw IOException("Композиция уже загружается")
  var file:File?=null
  try{
   network(c,wifiOnly)
   val session=client.newBuilder().cookieJar(PublicSiteSession()).build()
   val dao=Library.of(c).dao()
   dao.track("download:"+t.id)?.takeIf{it.local}?.let{return android.net.Uri.parse(it.uri)}
   val selected=if(PublicTrackStream.page(t)!=null)t else t.copy(sourcePage=Z3Catalog.findExactPage(t)?:throw IOException("Не найдена точная композиция"))
   val page=PublicTrackStream.page(selected)?:throw IOException("Не найдена страница композиции")
   val alternate=page.newBuilder().host(if(page.host=="m.z3.fm")"z3.fm" else "m.z3.fm").build()
   var shape=""
   var original:okhttp3.HttpUrl?=null
   var explicitControl=false
   fun inspect(url:okhttp3.HttpUrl):okhttp3.HttpUrl?{
    val req=Request.Builder().url(url).header("Accept","text/html").header("User-Agent","MusicDay (Android)").build()
    return CatalogRedirect.execute(session,req,setOf("z3.fm","m.z3.fm","www.z3.fm")).use{r->
     if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
     val actual=PublicTrackStream.page(selected,r.request.url.toString())?:throw IOException("Неожиданная страница")
     if(actual.encodedPath.trimEnd('/')!=page.encodedPath.trimEnd('/'))throw IOException("Другая композиция")
     val b=r.body?:throw IOException("Пустая страница")
     val type=b.contentType()?:throw IOException("Неизвестный формат")
     if(!type.subtype.contains("html"))throw IOException("Ожидалась страница композиции")
     val input=b.source()
     if(input.request(2_000_001L))throw IOException("Слишком большая страница")
     val doc=Jsoup.parse(input.readString(type.charset(Charsets.UTF_8)?:Charsets.UTF_8),actual.toString())
     val layout=Z3PublishedAudio.downloadShape(doc)
     shape+=actual.host+"="+layout+" "
     if(layout!="NO_VISIBLE_DOWNLOAD_CONTROL")explicitControl=true
     if(original==null)original=Z3PublishedAudio.originalDownload(selected,doc)
     Z3PublishedAudio.publishedDownload(selected,doc)
    }
   }
   // Only try the alternate public layout if the first page loads successfully
   // but doesn't expose a recognized download action. HTTP denials stay denials.
   val handler=inspect(page)?:inspect(alternate)?:original?.takeUnless{explicitControl}?:throw IOException("Источник не предоставил отдельную ссылку скачивания ("+shape.trim()+")")
   val dir=File(c.filesDir,"provider-audio");if(!dir.exists()&&!dir.mkdirs())throw IOException("Не удалось создать папку")
   val output=File(dir,UUID.randomUUID().toString()+".mp3");file=output
   val bytes=output.outputStream().use{Z3PublishedAudio.copyPublishedFile(handler,it,session){network(c,wifiOnly)}}
   val uri=FileProvider.getUriForFile(c,c.packageName+".provider.audio",output)
   val saved=Downloads.storeVerified(c,selected,uri,"audio/mpeg",bytes,publishMp3File=true)?:throw IOException("Не удалось проверить аудиофайл")
   if(saved!=uri)output.delete()
   file=null
   return saved
  }finally{file?.delete();active.remove(t.id)}
 }
}
