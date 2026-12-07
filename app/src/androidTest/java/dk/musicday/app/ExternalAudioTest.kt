package dk.musicday.app

import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=29)
class ExternalAudioTest{
 @Test fun viewAndShareAudioAreRegisteredAndUntrustedSchemesRejected(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val uri=Uri.parse("content://media/external/audio/media/1")
  for(action in listOf(Intent.ACTION_VIEW,Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE)){
   val i=Intent(action).setType("audio/mp4").setPackage(c.packageName)
   if(action==Intent.ACTION_VIEW)i.setDataAndType(uri,"audio/mp4")
   assertTrue("No registered "+action,c.packageManager.queryIntentActivities(i,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY).any{it.activityInfo.name==MainActivity::class.java.name})
  }
  assertTrue(ExternalAudio.incoming(Intent(Intent.ACTION_VIEW,Uri.parse("https://example.invalid/audio.mp3"))).isEmpty())
  assertTrue(ExternalAudio.incoming(Intent(Intent.ACTION_VIEW,Uri.parse("file:///data/local/tmp/audio.mp3"))).isEmpty())
 }
 @Test fun recorderFileOpenedFromSystemActuallyPlays(){
  val ins=InstrumentationRegistry.getInstrumentation();val c=ins.targetContext
  val resolver=c.contentResolver
  val uri=requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),ContentValues().apply{
   put(MediaStore.Audio.Media.DISPLAY_NAME,"Voice-"+UUID.randomUUID()+".m4a")
   put(MediaStore.Audio.Media.MIME_TYPE,"audio/mp4");put(MediaStore.Audio.Media.IS_PENDING,1)
  }))
  var imported:String?=null
  try{
   ins.context.assets.open("musicday-formats/tone.m4a").use{src->requireNotNull(resolver.openOutputStream(uri)).use{src.copyTo(it)}}
   resolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null)
   val intent=Intent(Intent.ACTION_VIEW).setDataAndType(uri,"audio/mp4").setClass(c,MainActivity::class.java).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
   ActivityScenario.launch<MainActivity>(intent).use{
    lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
    ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
    val p=future.get(20,TimeUnit.SECONDS)
    try{
     val end=SystemClock.elapsedRealtime()+20_000
     var played=false
     var observation=""
     while(!played&&SystemClock.elapsedRealtime()<end){
      ins.runOnMainSync{
       val id=p.currentMediaItem?.mediaId
       played=id?.startsWith("local:content://"+c.packageName+".provider.audio/imported_audio/")==true&&p.isPlaying&&p.currentPosition>250
       observation="state="+p.playbackState+" playing="+p.isPlaying+" position="+p.currentPosition+" error="+p.playerError?.errorCodeName
       if(played)imported=id
      }
      if(!played)SystemClock.sleep(80)
     }
     assertTrue("External recorder audio did not play: "+observation,played)
    }finally{ins.runOnMainSync{p.pause();p.clearMediaItems();MediaController.releaseFuture(future)}}
   }
  }finally{
   imported?.let{id->
    val row=Library.of(c).dao().track(id)
    row?.let{runCatching{resolver.delete(Uri.parse(it.uri),null,null)}}
    Library.of(c).openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id=?",arrayOf(id))
   }
   resolver.delete(uri,null,null)
  }
 }
}
