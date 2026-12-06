package dk.musicday.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/** Explicit UKRtone downloads use the verified public file response. */
internal object UkrToneDownload {
 private val active=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
 private fun network(c:Context,wifiOnly:Boolean){
  val cm=c.getSystemService(ConnectivityManager::class.java)
  val caps=cm.getNetworkCapabilities(cm.activeNetwork)?:throw IOException("Нет соединения с интернетом")
  if(wifiOnly&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))throw IOException("Загрузка разрешена только через Wi-Fi")
  @Suppress("DEPRECATION")
  val roaming=if(android.os.Build.VERSION.SDK_INT>=28)!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) else cm.activeNetworkInfo?.isRoaming==true
  if(roaming&&!c.getSharedPreferences("ui",Context.MODE_PRIVATE).getBoolean("roaming_download",false))throw IOException("Загрузка в роуминге отключена")
 }
 fun save(c:Context,t:Track,wifiOnly:Boolean):android.net.Uri{
  require(t.source in setOf("UKRtone","Зайцев.NET")&&!t.local)
  if(!active.add(t.id))throw IOException("Композиция уже загружается")
  var file:File?=null
  try{
   network(c,wifiOnly)
   Library.of(c).dao().track("download:"+t.id)?.takeIf{it.local}?.let{return android.net.Uri.parse(it.uri)}
   val dir=File(c.filesDir,"provider-audio")
   if(!dir.exists()&&!dir.mkdirs())throw IOException("Не удалось создать папку")
   val output=File(dir,UUID.randomUUID().toString()+".mp3")
   file=output
   val bytes=output.outputStream().use{out->
    if(t.source=="Зайцев.NET")ZaycevPublicAudio.copyDownload(t,out){network(c,wifiOnly)}
    else UkrToneCatalog.copyDownload(t,out){network(c,wifiOnly)}
   }
   val uri=FileProvider.getUriForFile(c,c.packageName+".provider.audio",output)
   val saved=Downloads.storeVerified(c,t,uri,"audio/mpeg",bytes,publishMp3File=true)?:throw IOException("Не удалось проверить аудиофайл")
   if(saved!=uri)output.delete()
   file=null
   return saved
  }finally{file?.delete();active.remove(t.id)}
 }
}
