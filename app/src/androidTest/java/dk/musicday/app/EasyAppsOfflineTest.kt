package dk.musicday.app

import android.app.DownloadManager
import android.content.ComponentName
import android.net.Uri
import android.os.SystemClock
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Verify only MusicDay's explicit save action for the two public catalogue routes. */
@RunWith(AndroidJUnit4::class)
class EasyAppsOfflineTest {
 @Test fun savesAndPlaysRussianMp3(){check("ru")}
 @Test fun savesAndPlaysUkrainianMp3(){check("uk")}
 private fun check(language:String){
  val test=InstrumentationRegistry.getInstrumentation()
  val c=test.targetContext
  val track=LiveNetworkRetry.dns{Catalog.search(c,"music","","all","easyapps",true,language=language)}
   .also{assertFalse("Cached catalog is not a live check",it.notice.contains("сохранённый каталог"))}.rows.firstOrNull{EasyAppsCatalog.publicSameFile(it)}?:error("No public MP3 file on "+language+" catalogue")
  val dm=c.getSystemService(DownloadManager::class.java)
  val id=Downloads.enqueue(c,track,false)
  val deadline=SystemClock.elapsedRealtime()+60_000
  val dao=Library.of(c).dao()
  var local:Track?=null
  try{
   while(SystemClock.elapsedRealtime()<deadline){
    Downloads.sync(c)
    local=dao.track("download:"+track.id)
    if(local!=null||c.getSharedPreferences("downloads",android.content.Context.MODE_PRIVATE).getString("last_error",null)!=null)break
    SystemClock.sleep(300)
   }
   assertNotNull("No offline file for "+language,local)
   val saved=requireNotNull(local)
   val uri=Uri.parse(saved.uri)
   assertEquals("content",uri.scheme)
   assertTrue("Shared Downloads folder was not used",uri.authority=="media")
   assertTrue(Downloads.verifyAudio(c,uri))
   lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
   test.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
   val ctl=future.get(20,TimeUnit.SECONDS)
   try{
    test.runOnMainSync{ctl.setMediaItem(saved.media());ctl.prepare();ctl.play()}
    val limit=SystemClock.elapsedRealtime()+15_000
    var position=0L
    var error:String?=null
    while(SystemClock.elapsedRealtime()<limit){
     test.runOnMainSync{position=ctl.currentPosition;error=ctl.playerError?.errorCodeName}
     if(error!=null||position>=1000)break
     SystemClock.sleep(150)
    }
    assertNull(error)
    assertTrue("The local MP3 did not play",position>=1000)
   }finally{test.runOnMainSync{ctl.pause();ctl.clearMediaItems();MediaController.releaseFuture(future)}}
  }finally{
   local?.let{c.contentResolver.delete(Uri.parse(it.uri),null,null)}
   dm.remove(id)
   c.getSharedPreferences("downloads",android.content.Context.MODE_PRIVATE).edit().remove("last_error").commit()
  }
 }
}
