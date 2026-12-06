package dk.musicday.app

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource

/** Select the dedicated TLS transport only after the published stream resolves
 * to the exact Z3 CDN. Other providers and local files keep their old transport. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class Z3AudioDataSource(private val standard:DataSource.Factory):DataSource {
 private val listeners=mutableListOf<TransferListener>()
 private var active:DataSource?=null
 override fun addTransferListener(transferListener:TransferListener) {
  if(transferListener !in listeners){listeners.add(transferListener);active?.addTransferListener(transferListener)}
 }
 override fun open(dataSpec:DataSpec):Long {
  check(active==null)
  val selected=if(dataSpec.uri.scheme=="https"&&dataSpec.uri.host==Z3Tls.HOST)
   OkHttpDataSource.Factory(Z3Tls.client).setUserAgent("MusicDay (Android)").createDataSource()
  else if(dataSpec.uri.scheme=="https"&&(UkrToneCatalog.playRoute(dataSpec.uri.toString())!=null||ZaycevPublicAudio.media(dataSpec.uri.toString())!=null))
   OkHttpDataSource.Factory(PublicProviderMedia.client).setUserAgent("Sonora (Android)").createDataSource()
  else standard.createDataSource()
  active=selected
  listeners.forEach(selected::addTransferListener)
  return selected.open(dataSpec)
 }
 override fun read(buffer:ByteArray,offset:Int,length:Int):Int=checkNotNull(active).read(buffer,offset,length)
 override fun getUri():Uri?=active?.uri
 override fun getResponseHeaders():Map<String,List<String>> = active?.responseHeaders?:emptyMap()
 override fun close(){val old=active;active=null;old?.close()}
}
