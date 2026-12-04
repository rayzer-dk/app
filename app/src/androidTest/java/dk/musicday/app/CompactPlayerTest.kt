package dk.musicday.app

import android.content.ComponentName
import android.content.ContentValues
import android.provider.MediaStore
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class CompactPlayerTest {
 private fun View.walk():Sequence<View> = sequence {
  yield(this@walk)
  val parent=this@walk as? ViewGroup
  if(parent!=null)for(i in 0 until parent.childCount)yieldAll(parent.getChildAt(i).walk())
 }
 private fun control(a:MainActivity,label:String)=a.window.decorView.walk().first{
  it.isShown&&it.contentDescription==label
 }
 @Test fun iconNavigationUsesOneRow(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   scenario.onActivity{a->
    val nodes=listOf("Музыка","Радио","Медиатека","Поиск","Другие действия").map{control(a,it)}
    assertTrue(nodes.all{it.isClickable})
    fun y(v:View)=IntArray(2).also{v.getLocationOnScreen(it)}[1]
    assertEquals("Primary icons should occupy one row",1,nodes.map{y(it)}.distinct().size)
    assertTrue(nodes.first().isSelected)
    nodes[1].performClick()
    assertTrue(control(a,"Радио").isSelected)
    assertTrue(control(a,"Страна радио").isClickable)
   }
  }
 }
 @Test fun miniTimelineSeeksWithoutOpeningTrackCard(){
  val i=InstrumentationRegistry.getInstrumentation()
  val c=i.targetContext
  val resolver=c.contentResolver
  val uri=requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),ContentValues().apply{
   put(MediaStore.Audio.Media.DISPLAY_NAME,"MusicDay Mini Seek Test.mp3")
   put(MediaStore.Audio.Media.MIME_TYPE,"audio/mpeg")
   put(MediaStore.Audio.Media.IS_PENDING,1)
  }))
  val track=Track("local:mini-seek-test","Mini seek test",uri=uri.toString(),source="Локальный файл",local=true)
  val library=Library.of(c)
  try{
   i.context.assets.open("musicday-formats/tone.mp3").use{input->
    requireNotNull(resolver.openOutputStream(uri)).use{output->input.copyTo(output)}
   }
   assertEquals(1,resolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null))
   library.dao().remember(track)
   ActivityScenario.launch(MainActivity::class.java).use{scenario->
    lateinit var future:com.google.common.util.concurrent.ListenableFuture<MediaController>
    i.runOnMainSync{future=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()}
    val p=future.get(20,TimeUnit.SECONDS)
    try{
     i.runOnMainSync{
      p.setMediaItem(track.media())
      p.prepare();p.pause()
     }
     var ready=false
     var state=""
     val until=SystemClock.elapsedRealtime()+12_000
     while(!ready&&SystemClock.elapsedRealtime()<until){
      scenario.onActivity{a->
       val slider=control(a,"Перемотка в мини-плеере") as SeekBar
       state="id=${p.currentMediaItem?.mediaId}, duration=${p.duration}, state=${p.playbackState}, error=${p.playerError?.errorCodeName}"
       ready=slider.isEnabled&&slider.width>0&&p.playbackState==Player.STATE_READY
       if(ready){
        val from=slider.paddingLeft+(slider.width-slider.paddingLeft-slider.paddingRight)*.22f
        val to=slider.paddingLeft+(slider.width-slider.paddingLeft-slider.paddingRight)*.72f
        val y=slider.height/2f;val now=SystemClock.uptimeMillis()
        for((action,x) in listOf(MotionEvent.ACTION_DOWN to from,MotionEvent.ACTION_MOVE to to,MotionEvent.ACTION_UP to to)){
         MotionEvent.obtain(now,now,action,x,y,0).also{event->slider.dispatchTouchEvent(event);event.recycle()}
        }
       }
      }
      if(!ready)SystemClock.sleep(120)
     }
     assertTrue("Mini timeline stayed disabled on a seekable file: "+state,ready)
     var position=0L
     val seekUntil=SystemClock.elapsedRealtime()+4_000
     while(position<1800&&SystemClock.elapsedRealtime()<seekUntil){
      i.runOnMainSync{position=p.currentPosition}
      if(position<1800)SystemClock.sleep(100)
     }
     assertTrue("Seek did not move the paused file to 72%: "+position,position in 1800..2600)
     scenario.onActivity{a->
      val download=control(a,"Мини-плеер: скачивание недоступно")
      assertFalse("A local file must not offer a download",download.isEnabled)
      control(a,"Медиатека").performClick()
      a.window.decorView.walk().filterIsInstance<android.widget.TextView>()
       .first{it.isShown&&it.text.toString()=="Моя музыка"}.performClick()
     }
     var favoriteTapped=false
     var marked=false
     val markerUntil=SystemClock.elapsedRealtime()+7_000
     while((!favoriteTapped||!marked)&&SystemClock.elapsedRealtime()<markerUntil){
      scenario.onActivity{a->
       val tree=a.window.decorView.walk()
       marked=tree.any{it.isShown&&it.contentDescription=="Текущий трек на паузе"}
       if(!favoriteTapped){
        favoriteTapped=a.window.decorView.walk().firstOrNull{
         it.isShown&&it.isEnabled&&it.contentDescription=="Мини-плеер: в избранное"
        }?.performClick()==true
       }
      }
      if(!favoriteTapped||!marked)SystemClock.sleep(120)
     }
     assertTrue("The current track must stay marked while paused",marked)
     assertTrue("Mini-player heart was not usable",favoriteTapped)
     val favoriteUntil=SystemClock.elapsedRealtime()+5_000
     while(library.dao().track(track.id)?.favorite!=true&&SystemClock.elapsedRealtime()<favoriteUntil)SystemClock.sleep(100)
     assertTrue("Mini-player heart did not save the favorite",library.dao().track(track.id)?.favorite==true)

    }finally{i.runOnMainSync{p.clearMediaItems();MediaController.releaseFuture(future)}}
   }
  }finally{
   resolver.delete(uri,null,null)
   library.openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id = ?",arrayOf(track.id))
  }
 }
}
