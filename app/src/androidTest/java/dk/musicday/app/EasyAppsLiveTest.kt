package dk.musicday.app

import android.content.ComponentName
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Publication requires actual playback from each selected provider.
 * Only published, explicitly permitted native audio is considered. */
@RunWith(AndroidJUnit4::class)
class EasyAppsLiveTest {
 @Test fun russianCatalogAudio(){verify("ru")}
 @Test fun ukrainianCatalogAudio(){verify("uk")}
 private fun verify(language:String){
  val provider="easyapps";val source="Easy Apps"
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext
  // Probe through the real adapter before opening the UI, so its initial
  // background refresh cannot occupy the catalog lock or set a cooldown first.
  val rows=try {
   LiveNetworkRetry.dns{Catalog.search(c,"music","","all",provider,true,language=language)}.rows
  } catch(e:java.io.IOException){
   diagnoseCatalogConnection(language)
   throw e
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   assertTrue("Empty catalog: "+source+" "+language,rows.isNotEmpty())
   val track=rows.firstOrNull{Rules.playable(it)&&it.source==source}
   assertNotNull("No usable direct URL in "+source+" "+language,track)
   val selected=track!!
   assertEquals(source,selected.source)
   Library.of(c).dao().remember(selected)
   lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
   ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
   val controller=future.get(20,TimeUnit.SECONDS)
   try{
    ins.runOnMainSync{controller.setMediaItem(selected.media());controller.prepare();controller.play()}
    val deadline=SystemClock.elapsedRealtime()+25_000
    var playing=false
    var position=0L
    var error:String?=null
    while(SystemClock.elapsedRealtime()<deadline){
     ins.runOnMainSync{playing=controller.isPlaying;position=controller.currentPosition;error=controller.playerError?.errorCodeName}
     if(error!=null||(playing&&position>=1500))break
     SystemClock.sleep(150)
    }
    assertNull(error)
    assertTrue("Native stream from "+source+" did not advance: "+position,playing&&position>=1500)
   }finally{ins.runOnMainSync{controller.pause();controller.clearMediaItems();MediaController.releaseFuture(future)}}
  }
 }
 private fun diagnoseCatalogConnection(language:String){
  val events=mutableListOf<String>()
  val listener=object:okhttp3.EventListener(){
   override fun dnsStart(call:okhttp3.Call,domainName:String){events.add("dns-start")}
   override fun dnsEnd(call:okhttp3.Call,domainName:String,inetAddressList:List<java.net.InetAddress>){events.add("dns-ok:"+inetAddressList.joinToString("/") { if(it is java.net.Inet6Address)"IPv6" else "IPv4" })}
   override fun connectStart(call:okhttp3.Call,inetSocketAddress:java.net.InetSocketAddress,proxy:java.net.Proxy){events.add("tcp-start")}
   override fun secureConnectStart(call:okhttp3.Call){events.add("tls-start")}
   override fun secureConnectEnd(call:okhttp3.Call,handshake:okhttp3.Handshake?){events.add("tls-ok")}
   override fun responseHeadersEnd(call:okhttp3.Call,response:okhttp3.Response){events.add("headers:"+response.code)}
  }
  val client=okhttp3.OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(6,TimeUnit.SECONDS)
   .callTimeout(10,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).eventListener(listener).build()
  val request=okhttp3.Request.Builder().url(EasyAppsCatalog.requestUrl(language,"all",1,""))
   .header("Accept","application/json").header("User-Agent","MusicDay/0.3.8 (Android)").build()
  val result=try{client.newCall(request).execute().use{it.body?.source()?.request(1); "http-"+it.code}}
   catch(e:java.io.IOException){e.javaClass.simpleName}
  println("MusicDay Easy Apps diagnostic "+language+": "+events.joinToString(",")+" result="+result)
 }

}
