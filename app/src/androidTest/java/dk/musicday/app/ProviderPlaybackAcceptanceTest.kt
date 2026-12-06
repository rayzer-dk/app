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
class ProviderPlaybackAcceptanceTest {
 @Test fun z3ActualAudio(){verify("z3","Z3.FM")}
 @Test fun zaycevActualAudio(){verify("zaycev","Зайцев.NET")}
 @Test fun ukrtoneActualAudio(){verify("ukrtone","UKRtone")}
 @Test fun muzportalExactSongUsesItsOwnPublicStream(){
  val ins=InstrumentationRegistry.getInstrumentation()
  val path="/ru/32635-shehryar-khan-hasan-raheem-deewana.html"
  val catalogTrack=Track("muzportal:"+path,"Deewana","Shehryar Khan, Hasan Raheem","","Музпортал",sourcePage="https://muzportal.net"+path)
  ActivityScenario.launch(MainActivity::class.java).use{
   val resolved=LiveNetworkRetry.dns{PublicMusicCatalog.resolveMuzportal(catalogTrack)}
   assertNotNull("Public Muzportal play route did not resolve the exact song",resolved)
   val selected=resolved!!
   assertEquals(catalogTrack.id,selected.id)
   assertTrue(Rules.playable(selected))
   assertFalse("A play URL is not a download grant",Rules.canSave(selected))
   verifySelected(selected,ins)
  }
 }
 private fun verify(provider:String,source:String){
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext
  ActivityScenario.launch(MainActivity::class.java).use{
   val rows=LiveNetworkRetry.dns{Catalog.search(c,if(provider=="ukrtone")"" else "music","","all",provider,true)}.rows
   assertTrue("Empty catalog: "+source,rows.size>=5)
   val diagnostics=mutableListOf<String>()
   val track=rows.filter{it.source==source}.take(5).asSequence().mapNotNull{t->
    if(Rules.playable(t))t else {
     try{
      val result=LiveNetworkRetry.dns{ProviderNetworkAdapter.resolveInspection(c,t,"all")}
      if(result.track==null)diagnostics.add(result.summary())
      result.track
     }catch(e:Exception){
      // Report only exception type, never a URL, cookie, credential or token.
      diagnostics.add(when(e){
       is CatalogHttp->"HTTP "+e.code
       is Z3PublishedAudio.SecureConnectionFailure->e.diagnostic()
       is Z3PublishedAudio.AudioFailure->e.message.orEmpty()
       else->e.javaClass.simpleName
      })
      null
     }
    }
   }.firstOrNull{Rules.playable(it)&&it.source==source}
   assertNotNull("No confirmed native audio from "+source+"; attempts: "+diagnostics.groupingBy{it}.eachCount()+"; release blocked",track)
   val selected=track!!
   assertEquals(source,selected.source)
   verifySelected(selected,ins)
  }
 }
 private fun verifySelected(selected:Track,ins:android.app.Instrumentation){
   val c=ins.targetContext
   val source=selected.source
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

 @Test fun z3ExplicitDownloadProducesVerifiedOfflineFile(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val rows=LiveNetworkRetry.dns{Catalog.search(c,"music","","all","z3",true)}.rows
  val t=rows.firstOrNull{it.source=="Z3.FM"&&PublicTrackStream.page(it)!=null}
  assertNotNull("No exact Z3 recording in catalog",t)
  val chosen=t!!
  val uri=Z3Download.save(c,chosen,false)
  assertTrue(Downloads.verifyAudio(c,uri))
  val saved=Library.of(c).dao().track("download:"+chosen.id)
  assertNotNull(saved)
  assertTrue(saved!!.local)
  assertEquals(uri.toString(),saved.uri)
 }

 @Test fun ukrtonePublicAttachmentProducesVerifiedOfflineFile(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val t=LiveNetworkRetry.dns{UkrToneCatalog.load("","all",null)}.tracks.firstOrNull()
  assertNotNull("No UKRtone recording available in this region",t)
  val chosen=t!!
  val uri=UkrToneDownload.save(c,chosen,false)
  assertTrue(Downloads.verifyAudio(c,uri))
  val saved=Library.of(c).dao().track("download:"+chosen.id)
  assertNotNull(saved)
  assertTrue(saved!!.local)
  assertEquals(uri.toString(),saved.uri)
 }

 @Test fun zaycevPublicMetadataKeepsPlaybackAndDownloadIndependent(){
  val t=Track("zaycev:/pages/123/456.shtml","Fixture","Artist","","Зайцев.NET",sourcePage="https://zaycev.net/pages/123/456.shtml")
  assertTrue(ZaycevPublicAudio.canCheck(t))
  assertFalse(Rules.playable(t))
  assertFalse(Rules.canSave(t))
  val meta="""{"tracks":[{"id":456,"streaming":"sample-play-key","download":""}]}"""
  assertEquals("sample-play-key",ZaycevPublicAudio.operationKey(meta,"456",false))
  assertNull(ZaycevPublicAudio.operationKey(meta,"456",true))
  assertNull(ZaycevPublicAudio.operationKey(meta,"457",false))
  val multi="""{"tracks":[{"id":999,"streaming":"other-key"},{"id":456,"streaming":"sample-play-key","download":""}]}"""
  assertEquals("sample-play-key",ZaycevPublicAudio.operationKey(multi,"456",false))
  assertNull(ZaycevPublicAudio.operationKey(meta.replace("sample-play-key","invalid/key"),"456",false))
  assertFalse(ZaycevPublicAudio.canCheck(t.copy(id="zaycev:/pages/123/457.shtml")))
  assertNull(ZaycevPublicAudio.media("https://zaycev.cdn.zerocdn.com.evil.example/test.mp3"))
  assertNotNull(ZaycevPublicAudio.media("https://zaycev.cdn.zerocdn.com/test.mp3"))
 }
 @Test fun zaycevExplicitDownloadProducesVerifiedOfflineFile(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val t=LiveNetworkRetry.dns{Catalog.search(c,"music","","all","zaycev",true)}.rows.asSequence().filter{ZaycevPublicAudio.canCheck(it)}.take(5).firstOrNull{LiveNetworkRetry.dns{ZaycevPublicAudio.downloadGranted(it)}}
  assertNotNull("No public Zaycev recording with an explicit download grant among 5 results",t)
  val chosen=t!!
  val uri=UkrToneDownload.save(c,chosen,false)
  assertTrue(Downloads.verifyAudio(c,uri))
  assertEquals(uri.toString(),Library.of(c).dao().track("download:"+chosen.id)?.uri)
 }

 @Test fun publicProviderTransportValidatesHostsAndMime(){
  fun url(raw:String)=okhttp3.HttpUrl.Builder().scheme("https").host(raw).build()
  assertTrue(PublicProviderMedia.redirectAllowed(url("dl.zaycev.net"),url("zaycev.midgard.zerocdn.com")))
  assertTrue(PublicProviderMedia.redirectAllowed(url("dl.zaycev.net"),url("zaycev.region-test.zerocdn.com")))
  assertFalse(PublicProviderMedia.redirectAllowed(url("dl.zaycev.net"),url("dl.zaycev.net.evil.example")))
  assertFalse(PublicProviderMedia.redirectAllowed(url("dl.zaycev.net"),url("other.region-test.zerocdn.com")))
  assertTrue(PublicProviderMedia.audioType("audio/mpeg, application/octet-stream"))
  assertFalse(PublicProviderMedia.audioType("audio/mpeg, text/html"))
  assertNull(ZaycevPublicAudio.operationKey("""{"tracks":[{"id":456,"streaming":"play-key","download":false}]}""","456",true))
 }
}
