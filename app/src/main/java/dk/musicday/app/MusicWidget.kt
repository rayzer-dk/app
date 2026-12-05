package dk.musicday.app
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import androidx.media3.session.*
import androidx.core.content.ContextCompat

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MusicWidget:AppWidgetProvider(){
 override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray){ids.forEach{render(c,m,it)}}
 override fun onReceive(c:Context,i:Intent){super.onReceive(c,i);val action=i.action?:return;if(action !in setOf("dk.musicday.TOGGLE","dk.musicday.NEXT","dk.musicday.PREV"))return
  val pending=goAsync()
  val f=MediaController.Builder(c,SessionToken(c,ComponentName(c,PlaybackService::class.java))).buildAsync()
  f.addListener({try{val p=f.get();when(action){"dk.musicday.TOGGLE"->if(p.playWhenReady)p.pause() else p.play();"dk.musicday.NEXT"->p.seekToNextMediaItem();else->p.seekToPreviousMediaItem()}}catch(_:Exception){}finally{MediaController.releaseFuture(f);pending.finish()}},ContextCompat.getMainExecutor(c))
 }
 companion object{
  fun updateAll(c:Context){val m=AppWidgetManager.getInstance(c);m.getAppWidgetIds(ComponentName(c,MusicWidget::class.java)).forEach{render(c,m,it)}}
  private fun render(c:Context,m:AppWidgetManager,id:Int){
   val p=c.getSharedPreferences("widget",Context.MODE_PRIVATE);val v=RemoteViews(c.packageName,R.layout.music_widget)
   v.setTextViewText(R.id.widget_title,p.getString("title","Sonora")?.let{if(it=="MusicDay")"Sonora" else it});v.setTextViewText(R.id.widget_artist,p.getString("artist","Откройте плеер"));v.setImageViewResource(R.id.widget_toggle,if(p.getBoolean("playing",false))R.drawable.lucide_pause else R.drawable.lucide_play)
   for((i,act) in listOf(R.id.widget_toggle to "TOGGLE",R.id.widget_next to "NEXT",R.id.widget_prev to "PREV"))v.setOnClickPendingIntent(i,PendingIntent.getBroadcast(c,i,Intent(c,MusicWidget::class.java).setAction("dk.musicday.$act"),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
   v.setOnClickPendingIntent(R.id.widget_title,PendingIntent.getActivity(c,id,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE));m.updateAppWidget(id,v)
  }
 }
}
