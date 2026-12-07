package dk.musicday.app

import android.content.ComponentName
import android.content.ContentValues
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A real Media3 service and local WAVs with deterministic cached catalogue pages.
 * Stops the Activity and releases its controller before reaching the prefetch threshold. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=29)
class BackgroundCatalogQueueTest {
 private val ins get()=InstrumentationRegistry.getInstrumentation()
 private val c get()=ins.targetContext
 private fun connect():ListenableFuture<MediaController>{
  lateinit var f:ListenableFuture<MediaController>
  ins.runOnMainSync{f=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
  return f
 }
 private fun waitFor(condition:()->Boolean):Boolean{
  val end=SystemClock.elapsedRealtime()+20_000
  while(SystemClock.elapsedRealtime()<end){
   var ok=false;ins.runOnMainSync{ok=condition()}
   if(ok)return true
   SystemClock.sleep(100)
  }
  return false
 }
 @Test fun continuesBeyondFiftyWithActivityStopped(){
  val resolver=c.contentResolver;val dao=Library.of(c).dao()
  val uri=requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),ContentValues().apply{
   put(MediaStore.Audio.Media.DISPLAY_NAME,"SonoraContinuation-"+UUID.randomUUID()+".wav")
   put(MediaStore.Audio.Media.MIME_TYPE,"audio/wav");put(MediaStore.Audio.Media.IS_PENDING,1)
  }))
  val q="continuation-"+UUID.randomUUID()
  val base=SystemClock.elapsedRealtime()*1000L+100000L
  val raw=JSONArray()
  repeat(53){n->raw.put(JSONObject().put("id",base+n).put("singer","Fixture").put("title","Track "+(n+1)).put("url","https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=fixture-"+n))}
  val rows=EasyAppsCatalog.decode(raw.toString(),"ru")
  val first=rows.take(50);val later=rows.drop(50)
  val scope=CatalogQueueScope("easyapps",q,"all","ru",null,"2")
  var future:ListenableFuture<MediaController>?=null
  try{
   val rate=16000;val samples=rate*2
   val bytes=ByteBuffer.allocate(44+samples*2).order(ByteOrder.LITTLE_ENDIAN)
   bytes.put("RIFF".toByteArray()).putInt(36+samples*2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate*2).putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(samples*2)
   repeat(samples){i->bytes.putShort((kotlin.math.sin(2.0*Math.PI*440*i/rate)*1000).toInt().toShort())}
   resolver.openOutputStream(uri)!!.use{it.write(bytes.array())}
   resolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null)
   dao.putAll(rows+rows.map{it.copy(id=LibraryLinks.offlineId(it.id),uri=uri.toString(),source="Офлайн",local=true)})
   Catalog.saveEasyCached(c,"easyapps-v1|"+EasyAppsCatalog.requestUrl("ru","all",2,q),listOf(first.last())+later)
   Catalog.saveEasyCached(c,"easyapps-v1|"+EasyAppsCatalog.requestUrl("ru","all",3,q),emptyList())
   ActivityScenario.launch(MainActivity::class.java).use{scenario->
    val initial=connect();future=initial
    val p=initial.get(20,TimeUnit.SECONDS)
    lateinit var command:ListenableFuture<androidx.media3.session.SessionResult>
    ins.runOnMainSync{
     p.repeatMode=Player.REPEAT_MODE_OFF;p.shuffleModeEnabled=false
     val args=scope.bundle().apply{putStringArrayList("ids",ArrayList(first.map{it.id}));putString("selected",first[40].id);putBoolean("shuffle",false)}
     command=p.sendCustomCommand(SessionCommand(CatalogQueueScope.COMMAND,Bundle.EMPTY),args)
    }
    assertEquals(0,command.get(20,TimeUnit.SECONDS).resultCode)
    assertTrue("Initial 50-song queue never started",waitFor{p.mediaItemCount==50&&p.isPlaying&&p.currentMediaItem?.mediaId==first[40].id})
    scenario.moveToState(Lifecycle.State.CREATED)
    ins.runOnMainSync{MediaController.releaseFuture(initial)}
    future=null
    // First page has only ten songs remaining; page 2 must be appended by the service.
    SystemClock.sleep(19_000)
    val next=connect();future=next
    val resumed=next.get(20,TimeUnit.SECONDS)
    assertTrue("Background playback did not reach track 51+",waitFor{
     resumed.mediaItemCount==53&&resumed.isPlaying&&resumed.currentMediaItem?.mediaId in later.map{it.id}&&resumed.currentPosition>=100
    })
    ins.runOnMainSync{
     assertEquals(53,(0 until resumed.mediaItemCount).map{resumed.getMediaItemAt(it).mediaId}.distinct().size)
     resumed.pause();resumed.clearMediaItems()
    }
   }
  }finally{
   future?.let{f->ins.runOnMainSync{
    if(f.isDone&&!f.isCancelled)runCatching{f.get().pause();f.get().clearMediaItems()}
    MediaController.releaseFuture(f)
   }}
   resolver.delete(uri,null,null)
   rows.forEach{row->Library.of(c).openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id IN (?,?)",arrayOf(row.id,LibraryLinks.offlineId(row.id)))}
  }
 }
}
