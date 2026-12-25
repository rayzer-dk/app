package dk.musicday.app

import android.content.ContentValues
import android.content.ComponentName
import android.provider.MediaStore
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.SdkSuppress
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=29)
class NativePlaybackTest {
 @Test fun originalLocalAudioActuallyAdvances(){
  androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use{testPlayback()}
 }
 private fun testPlayback(){
  val ins=InstrumentationRegistry.getInstrumentation()
  val c=ins.targetContext
  val sampleRate=16000
  val samples=sampleRate*4
  val bytes=ByteBuffer.allocate(44+samples*2).order(ByteOrder.LITTLE_ENDIAN)
  bytes.put("RIFF".toByteArray()).putInt(36+samples*2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(sampleRate).putInt(sampleRate*2).putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(samples*2)
  repeat(samples){i->bytes.putShort((kotlin.math.sin(2.0*Math.PI*440*i/sampleRate)*1000).toInt().toShort())}
  val resolver=c.contentResolver
  val values=ContentValues().apply{put(MediaStore.Audio.Media.DISPLAY_NAME,"MusicDayAcceptance.wav");put(MediaStore.Audio.Media.MIME_TYPE,"audio/wav");put(MediaStore.Audio.Media.IS_PENDING,1)}
  val uri=resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),values)!!
  try{
   resolver.openOutputStream(uri)!!.use{it.write(bytes.array())}
   resolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null)
   assertTrue("Downloaded audio validation rejected a real WAV",Downloads.verifyAudio(c,uri))
   val track=Track("local:acceptance-wav","MusicDay original test tone",uri=uri.toString(),source="Локальный файл",local=true)
   Library.of(c).dao().remember(track)
   lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
   ins.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
   val controller=future.get(20,TimeUnit.SECONDS)
   try{
    ins.runOnMainSync{controller.setMediaItem(track.media());controller.prepare();controller.play()}
    val deadline=SystemClock.elapsedRealtime()+20_000
    var playing=false
    var position=0L
    var error:String?=null
    while(SystemClock.elapsedRealtime()<deadline){
     ins.runOnMainSync{playing=controller.isPlaying;position=controller.currentPosition;error=controller.playerError?.errorCodeName}
     if(error!=null||(playing&&position>=250))break
     SystemClock.sleep(100)
    }
    assertNull(error)
    assertTrue("Native playback never advanced: "+position,playing&&position>=250)
    val next=track.copy(id="local:acceptance-next",title="MusicDay next test tone")
    Library.of(c).dao().remember(next)
    ins.runOnMainSync{
     val plan=PlayNextPlan.target(listOf(track.id),controller.currentMediaItemIndex,next.id)!!
     controller.addMediaItem(plan.position,next.media())
     assertEquals("Queuing a song interrupted playback",track.id,controller.currentMediaItem?.mediaId)
    }
    val nextDeadline=SystemClock.elapsedRealtime()+12_000
    var nextActive=false
    while(SystemClock.elapsedRealtime()<nextDeadline){
     ins.runOnMainSync{nextActive=controller.currentMediaItem?.mediaId==next.id&&controller.isPlaying&&controller.currentPosition>=200}
     if(nextActive)break
     SystemClock.sleep(100)
    }
    assertTrue("Queued song never advanced automatically",nextActive)
    checkEqualizerIfAvailable(controller,ins)
   }finally{ins.runOnMainSync{controller.pause();controller.clearMediaItems();MediaController.releaseFuture(future)}}
  }finally{resolver.delete(uri,null,null)}
 }
 private fun checkEqualizerIfAvailable(c:MediaController,ins:android.app.Instrumentation){
  fun call(action:String,fill:android.os.Bundle.()->Unit={}):androidx.media3.session.SessionResult{
   lateinit var reply:com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult>
   val args=android.os.Bundle().apply{putString("action",action);fill()}
   ins.runOnMainSync{reply=c.sendCustomCommand(androidx.media3.session.SessionCommand("dk.musicday.EQUALIZER",android.os.Bundle.EMPTY),args)}
   return reply.get(10,TimeUnit.SECONDS)
  }
  val start=call("state")
  assertEquals("Android equalizer hardware unavailable; native EQ cannot be certified",0,start.resultCode)
  try{
   val data=start.extras
   val frequencies=data.getIntArray("freqs")!!
   val low=data.getInt("min");val high=data.getInt("max")
   assertTrue(frequencies.isNotEmpty()&&low<high)
   val wanted=100.coerceIn(low,high)
   // Band edits are intentionally rejected while the effect is disabled.
   // Establish the disabled → enabled lifecycle before verifying manual bands.
   val disabled=call("enabled"){putBoolean("enabled",false)}
   assertEquals(0,disabled.resultCode)
   assertFalse(disabled.extras.getBoolean("enabled"))
   val rejected=call("band"){putInt("band",0);putInt("level",wanted)}
   assertEquals(androidx.media3.session.SessionError.ERROR_BAD_VALUE,rejected.resultCode)
   val enabled=call("enabled"){putBoolean("enabled",true)}
   val errorCode=enabled.resultCode
   assertEquals("Android equalizer failed to enable",0,errorCode)
   assertTrue(enabled.extras.getBoolean("enabled"))
   val changed=call("band"){putInt("band",0);putInt("level",wanted)}
   assertEquals(0,changed.resultCode)
   assertEquals(EqualizerPresets.MANUAL,changed.extras.getInt("preset"))
   assertTrue(kotlin.math.abs(changed.extras.getIntArray("levels")!![0]-wanted)<=100)
   val after=call("state")
   assertEquals(EqualizerPresets.MANUAL,after.extras.getInt("preset"))
   println("Android equalizer hardware: manual band applied and state verified")
  }finally{call("enabled"){putBoolean("enabled",false)}}
 }

}
