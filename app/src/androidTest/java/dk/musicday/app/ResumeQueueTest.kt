package dk.musicday.app

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ResumeQueueTest{
 @Test fun savedIdentityPositionAndCatalogResumeWithoutAutoplay(){
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext;val dao=Library.of(c).dao()
  val prefs=c.getSharedPreferences("playback",android.content.Context.MODE_PRIVATE)
  val ui=c.getSharedPreferences("ui",android.content.Context.MODE_PRIVATE)
  val oldEnabled=ui.getBoolean("resume_playback",true)
  val oldHas=ui.contains("resume_playback")
  val name="resume:"+UUID.randomUUID()
  val audio=File.createTempFile("sonora-resume-",".mp3",c.cacheDir)
  val original=Track(name,"Resume fixture","Artist","https://example.invalid/fixture.mp3","Fixture")
  val local=original.copy(id=LibraryLinks.offlineId(name),uri=Uri.fromFile(audio).toString(),source="Офлайн",local=true)
  val missing=local.copy(id="resume:missing:"+name,uri=Uri.fromFile(File(c.cacheDir,"missing-"+name)).toString())
  val next=local.copy(id="resume:next:"+name,title="Next")
  try{
   ins.context.assets.open("musicday-formats/tone.mp3").use{src->audio.outputStream().use{src.copyTo(it)}}
   dao.putAll(listOf(original,local,missing,next))
   ui.edit().putBoolean("resume_playback",true).commit()
   ActivityScenario.launch(MainActivity::class.java).use{
    lateinit var future:ListenableFuture<MediaController>
    ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
    val p=future.get(20,TimeUnit.SECONDS)
    try{
     fun waitFor(condition:()->Boolean):Boolean{
      val until=SystemClock.elapsedRealtime()+10_000
      while(SystemClock.elapsedRealtime()<until){
       var ok=false;ins.runOnMainSync{ok=condition()}
       if(ok)return true
       SystemClock.sleep(80)
      }
      return false
     }
     ins.runOnMainSync{p.pause();p.clearMediaItems()}
     assertTrue(waitFor{p.mediaItemCount==0})
     ins.waitForIdleSync()
     val scope=JSONObject().put("provider","easyapps").put("query","saved query").put("mode","new").put("language","uk").put("cursor","3")
     prefs.edit().putString("queue",JSONArray(listOf(missing.id,name,next.id)).toString()).putString("last_id",name).putInt("index",0).putLong("position",400L).putString("catalog_scope",scope.toString()).putBoolean("shuffle",false).putInt("repeat",Player.REPEAT_MODE_ONE).commit()
     lateinit var result:ListenableFuture<androidx.media3.session.SessionResult>
     ins.runOnMainSync{result=p.sendCustomCommand(SessionCommand("dk.musicday.RESTORE_QUEUE",Bundle.EMPTY),Bundle.EMPTY)}
     assertEquals(0,result.get(20,TimeUnit.SECONDS).resultCode)
     assertTrue("Wrong saved identity or position",waitFor{p.mediaItemCount==2&&p.currentMediaItem?.mediaId==name&&p.currentPosition==400L&&!p.playWhenReady})
     assertEquals("3",JSONObject(prefs.getString("catalog_scope","{}")!!).getString("cursor"))
     ins.runOnMainSync{p.prepare();p.play()}
     assertTrue("Offline copy did not play",waitFor{p.currentMediaItem?.mediaId==name&&p.isPlaying})
     ins.runOnMainSync{p.pause()}
     assertTrue(waitFor{!p.playWhenReady})
     assertTrue(prefs.getLong("position",0)>=400L)
     assertEquals(name,prefs.getString("last_id",null))
    }finally{ins.runOnMainSync{p.pause();p.clearMediaItems();MediaController.releaseFuture(future)}}
   }
  }finally{
   audio.delete()
   listOf(original,local,missing,next).forEach{Library.of(c).openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id=?",arrayOf(it.id))}
   prefs.edit().remove("queue").remove("last_id").remove("index").remove("position").remove("catalog_scope").apply()
   ui.edit().apply{if(oldHas)putBoolean("resume_playback",oldEnabled)else remove("resume_playback")}.apply()
  }
 }
}
