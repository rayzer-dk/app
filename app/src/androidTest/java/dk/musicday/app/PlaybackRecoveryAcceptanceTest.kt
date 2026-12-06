package dk.musicday.app

import android.content.ComponentName
import android.content.ContentValues
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=29)
class PlaybackRecoveryAcceptanceTest {
 private val ins get()=InstrumentationRegistry.getInstrumentation()
 private val context get()=ins.targetContext
 private val dao get()=Library.of(context).dao()
 private fun withController(block:(MediaController)->Unit){
  ActivityScenario.launch(MainActivity::class.java).use{
   lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
   ins.runOnMainSync{future=MediaController.Builder(context,SessionToken(context,ComponentName(context,PlaybackService::class.java))).buildAsync()}
   val p=future.get(20,TimeUnit.SECONDS)
   try{block(p)}finally{ins.runOnMainSync{p.pause();p.clearMediaItems();MediaController.releaseFuture(future)}}
  }
 }
 private fun withAudio(block:(Track)->Unit){
  val resolver=context.contentResolver
  val uri=resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),ContentValues().apply{
   put(MediaStore.Audio.Media.DISPLAY_NAME,"SonoraRecovery-"+UUID.randomUUID()+".wav")
   put(MediaStore.Audio.Media.MIME_TYPE,"audio/wav");put(MediaStore.Audio.Media.IS_PENDING,1)
  })!!
  try{
   val rate=16000;val samples=rate*6
   val bytes=ByteBuffer.allocate(44+samples*2).order(ByteOrder.LITTLE_ENDIAN)
   bytes.put("RIFF".toByteArray()).putInt(36+samples*2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate*2).putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(samples*2)
   repeat(samples){i->bytes.putShort((kotlin.math.sin(2.0*Math.PI*440*i/rate)*1000).toInt().toShort())}
   resolver.openOutputStream(uri)!!.use{it.write(bytes.array())}
   resolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null)
   block(Track("local:recovery-"+UUID.randomUUID(),"Recovery test tone",uri=uri.toString(),source="Локальный файл",local=true))
  }finally{resolver.delete(uri,null,null)}
 }
 private fun missing()=Track("local:missing-"+UUID.randomUUID(),"Unavailable favorite",uri="content://media/external/audio/media/999999999",source="Локальный файл",local=true,favorite=true)
 private fun waitFor(condition:()->Boolean):Boolean{
  val deadline=SystemClock.elapsedRealtime()+20_000
  while(SystemClock.elapsedRealtime()<deadline){
   var ok=false;ins.runOnMainSync{ok=condition()}
   if(ok)return true
   SystemClock.sleep(100)
  }
  return false
 }
 @Test fun missingFavoritesAdvanceToRealAudioEvenWithRepeatOne(){
  withAudio{good->withController{p->
   val a=missing();val b=missing();val tracks=listOf(a,b,good)
   dao.putAll(tracks)
   ins.runOnMainSync{p.shuffleModeEnabled=false;p.repeatMode=Player.REPEAT_MODE_ONE;p.setMediaItems(tracks.map{it.media()},0,0L);p.prepare();p.play()}
   assertTrue("Queue never reached valid local audio",waitFor{p.currentMediaItem?.mediaId==good.id&&p.isPlaying&&p.currentPosition>=300})
   assertTrue(dao.track(a.id)?.favorite==true);assertTrue(dao.track(b.id)?.favorite==true)
  }}
 }
 @Test fun allUnavailableStopsWithShuffleAndRepeat(){
  withController{p->
   val tracks=listOf(missing(),missing());dao.putAll(tracks)
   ins.runOnMainSync{p.shuffleModeEnabled=true;p.repeatMode=Player.REPEAT_MODE_ALL;p.setMediaItems(tracks.map{it.media()},0,0L);p.prepare();p.play()}
   assertTrue("Unavailable queue kept retrying",waitFor{p.mediaItemCount==2&&!p.playWhenReady&&p.playbackState==Player.STATE_IDLE})
   SystemClock.sleep(800)
   ins.runOnMainSync{assertFalse(p.playWhenReady);assertEquals(2,p.mediaItemCount)}
   tracks.forEach{assertTrue(dao.track(it.id)?.favorite==true)}
  }
 }
 @Test fun savedCopyPlaysWithOriginalFavoriteIdentity(){
  withAudio{good->withController{p->
   val original=Track("recovery-online:"+UUID.randomUUID(),"Saved favorite",uri="https://example.invalid/unavailable.wav",source="Fixture",favorite=true)
   val local=good.copy(id=LibraryLinks.offlineId(original.id),title=original.title,source="Офлайн")
   dao.putAll(listOf(original,local))
   ins.runOnMainSync{p.shuffleModeEnabled=false;p.repeatMode=Player.REPEAT_MODE_OFF;p.setMediaItem(original.media());p.prepare();p.play()}
   assertTrue("Downloaded copy did not play",waitFor{p.currentMediaItem?.mediaId==original.id&&p.isPlaying&&p.currentPosition>=300})
   assertTrue(dao.track(original.id)?.favorite==true)
  }}
 }
}
