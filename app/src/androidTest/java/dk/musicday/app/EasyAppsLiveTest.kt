package dk.musicday.app

import android.content.ComponentName
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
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
 @Test fun ukrainianCatalogArtworkDecodes(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val catalog=LiveNetworkRetry.dns{Catalog.search(c,"music","","all","easyapps",true,language="uk")}
  assertFalse("Cached catalog is not a live check",catalog.notice.contains("сохранённый каталог"))
  val covers=catalog.rows.map{it.artwork}.filter{it.isNotBlank()}.distinct()
  assertTrue("No Ukrainian cover URLs survived parsing",covers.isNotEmpty())
  val candidates=covers.take(3)
  assertTrue("No publicly accessible image decoded; hosts="+candidates.map{android.net.Uri.parse(it).host},candidates.any{OfflineArtwork.remote(it)!=null})
 }
 private fun verify(language:String){
  val provider="easyapps";val source="Easy Apps"
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext
  // Probe through the real adapter before opening the UI, so its initial
  // background refresh cannot occupy the catalog lock or set a cooldown first.
  val rows=try {
   LiveNetworkRetry.dns{Catalog.search(c,"music","","all",provider,true,language=language)}.also{assertFalse("Cached catalog is not a live check",it.notice.contains("сохранённый каталог"))}.rows
  } catch(e:java.io.IOException){
   diagnoseCatalogConnection(language)
   throw e
  }
  val selected=rows.firstOrNull{Rules.playable(it)&&it.source==source}
   ?: error("No usable direct URL in "+source+" "+language)
  val prefs=c.getSharedPreferences("ui",android.content.Context.MODE_PRIVATE)
  val oldLanguage=prefs.getString("content_language",null)
  val oldProvider=prefs.getString("provider",null)
  val oldMigration=prefs.contains("zk_primary_v1") to prefs.getBoolean("zk_primary_v1",false)
  assertTrue(prefs.edit().putString("provider",provider).putString("content_language",language).putBoolean("zk_primary_v1",true).commit())
  try{
   ActivityScenario.launch(MainActivity::class.java).use{activity->
    lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
    ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
    val controller=future.get(20,TimeUnit.SECONDS)
    try{
     assertTrue("The playable track was not visible in the "+language+" list",tapTrack(activity,selected))
     val deadline=SystemClock.elapsedRealtime()+25_000
     var playing=false
     var position=0L
     var currentId:String?=null
     var error:String?=null
     while(SystemClock.elapsedRealtime()<deadline){
      ins.runOnMainSync{
       playing=controller.isPlaying;position=controller.currentPosition
       currentId=controller.currentMediaItem?.mediaId;error=controller.playerError?.errorCodeName
      }
      if(error!=null||(currentId==selected.id&&playing&&position>=1500))break
      SystemClock.sleep(150)
     }
     assertNull(error)
     assertEquals("Row tap selected a different track",selected.id,currentId)
     assertTrue("Native stream from "+source+" did not advance: "+position,playing&&position>=1500)
    }finally{ins.runOnMainSync{controller.pause();controller.clearMediaItems();MediaController.releaseFuture(future)}}
   }
  }finally{
   prefs.edit().putString("provider",oldProvider).putString("content_language",oldLanguage).apply{
    if(oldMigration.first)putBoolean("zk_primary_v1",oldMigration.second)else remove("zk_primary_v1")
   }.commit()
  }
 }
 private fun descend(view:View):Sequence<View> = sequence{
  yield(view)
  if(view is ViewGroup)for(i in 0 until view.childCount)yieldAll(descend(view.getChildAt(i)))
 }
 private fun tapTrack(activity:ActivityScenario<MainActivity>,selected:Track):Boolean{
  val deadline=SystemClock.elapsedRealtime()+15_000
  do{
   var clicked=false
   activity.onActivity{screen->
    val list=descend(screen.window.decorView).filterIsInstance<RecyclerView>().firstOrNull()?:return@onActivity
    for(i in 0 until list.childCount){
     val row=list.getChildAt(i)
     val labels=descend(row).filterIsInstance<TextView>().map{it.text.toString()}.toList()
     if(row.isShown&&row.isClickable&&selected.title in labels&&labels.any{it==selected.artist||it.startsWith(selected.artist+" · ")}){
      clicked=row.performClick();break
     }
    }
   }
   if(clicked)return true
   SystemClock.sleep(100)
  }while(SystemClock.elapsedRealtime()<deadline)
  return false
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
