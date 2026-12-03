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
  ActivityScenario.launch(MainActivity::class.java).use{
   val rows=LiveNetworkRetry.dns{Catalog.search(c,"music","","all",provider,true,language=language)}.rows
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
}
