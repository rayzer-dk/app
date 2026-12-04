package dk.musicday.app

import android.app.DownloadManager
import android.content.ComponentName
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Independent real HTTPS transport check; never counted as success for Z3, Easy Apps or Zaycev. */
@RunWith(AndroidJUnit4::class)
class RemoteAudioAcceptanceTest {
 @Test fun cc0RemoteStreamAndDownload(){
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext
  // K6ka, CC0, original 3.7-second public sample from Commons.
  val track=Track("commons:acceptance:"+UUID.randomUUID(),"CC0 acceptance audio","K6ka",
   "https://upload.wikimedia.org/wikipedia/commons/e/e3/Example_sound_file_in_Ogg_Vorbis_format.ogg",
   "Wikimedia Commons",license="cc0",
   sourcePage="https://commons.wikimedia.org/wiki/File:Example_sound_file_in_Ogg_Vorbis_format.ogg",
   licenseUrl="https://creativecommons.org/publicdomain/zero/1.0/")
  assertTrue(Rules.playable(track))
  assertTrue(Rules.canSave(track))
  val dao=Library.of(c).dao()
  ActivityScenario.launch(MainActivity::class.java).use{
   dao.remember(track)
   lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
   ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
   val controller=future.get(20,TimeUnit.SECONDS)
   try{
    ins.runOnMainSync{controller.setMediaItem(track.media());controller.prepare();controller.play()}
    val end=SystemClock.elapsedRealtime()+25_000
    var position=0L;var error:String?=null
    while(SystemClock.elapsedRealtime()<end){
     ins.runOnMainSync{position=controller.currentPosition;error=controller.playerError?.errorCodeName}
     if(error!=null||position>=1000)break
     SystemClock.sleep(100)
    }
    assertNull(error)
    assertTrue("Remote audio did not advance: "+position,position>=1000)
   }finally{ins.runOnMainSync{controller.pause();controller.clearMediaItems();MediaController.releaseFuture(future)}}
   val dm=c.getSystemService(DownloadManager::class.java)
   val id=Downloads.enqueue(c,track,false)
   try{
    val deadline=SystemClock.elapsedRealtime()+45_000
    var status=DownloadManager.STATUS_PENDING
    var reason=0
    while(SystemClock.elapsedRealtime()<deadline){
     dm.query(DownloadManager.Query().setFilterById(id)).use{cur->
      if(cur.moveToFirst()){
       status=cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
       reason=cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
      }
     }
     if(status==DownloadManager.STATUS_SUCCESSFUL||status==DownloadManager.STATUS_FAILED)break
     SystemClock.sleep(200)
    }
    assertEquals("Download reason "+reason,DownloadManager.STATUS_SUCCESSFUL,status)
    Downloads.sync(c)
    val local=dao.track("download:"+track.id)
    assertNotNull("Download not stored in library",local)
    assertTrue(Downloads.verifyAudio(c,Uri.parse(local!!.uri)))
   }finally{dm.remove(id)}
  }
 }
}
