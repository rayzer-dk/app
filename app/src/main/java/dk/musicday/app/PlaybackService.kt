package dk.musicday.app

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executors

class PlaybackService:MediaLibraryService(){
 private lateinit var player:ExoPlayer
 private lateinit var session:MediaLibrarySession
 private val io=Executors.newSingleThreadExecutor()
 private val handler=Handler(Looper.getMainLooper())
 private var sleepEnd=0L
 private val timer=Runnable{player.pause();sleepEnd=0;updateWidget()}
 private val sleepCommand=SessionCommand("dk.musicday.SLEEP",android.os.Bundle.EMPTY)
 private val dao get()=Library.of(this).dao()
 private fun folder(id:String,title:String)=MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).build()).build()
 private fun <T> task(block:()->T):ListenableFuture<T>{val future=SettableFuture.create<T>();io.execute{try{future.set(block())}catch(e:Exception){future.setException(e)}};return future}
 override fun onCreate(){
  super.onCreate()
  player=ExoPlayer.Builder(this).build()
  player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
  player.setHandleAudioBecomingNoisy(true)
  player.setWakeMode(C.WAKE_MODE_NETWORK)
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  session=MediaLibrarySession.Builder(this,player,object:MediaLibrarySession.Callback{
   override fun onConnect(session:MediaSession,controller:MediaSession.ControllerInfo):MediaSession.ConnectionResult{
    val result=super.onConnect(session,controller)
    if(controller.packageName!=packageName)return result
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(result.availableSessionCommands.buildUpon().add(sleepCommand).build()).setAvailablePlayerCommands(result.availablePlayerCommands).build()
   }
   override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,customCommand:SessionCommand,args:android.os.Bundle):ListenableFuture<SessionResult>{
    if(controller.packageName!=packageName||customCommand.customAction!=sleepCommand.customAction)return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
    val minutes=args.getInt("minutes").coerceIn(0,180);handler.removeCallbacks(timer);sleepEnd=if(minutes==0)0 else android.os.SystemClock.elapsedRealtime()+minutes*60000L
    if(minutes>0)handler.postDelayed(timer,minutes*60000L)
    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
   }
   override fun onGetLibraryRoot(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,params:LibraryParams?):ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(folder("root","MusicDay"),params))
   override fun onGetChildren(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,parentId:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = task{
    val items=when(parentId){
     "root"->listOf(folder("local","Моя музыка"),folder("favorites","Избранное"),folder("history","История"),folder("playlists","Плейлисты"))
     "local"->dao.local().map{it.media()};"favorites"->dao.favorites().map{it.media()};"history"->dao.history().map{it.media()};"playlists"->dao.playlists().map{folder("list:"+it.name,it.name)}
     else->if(parentId.startsWith("list:"))dao.items(parentId.removePrefix("list:")).map{it.media()}else emptyList()
    }
    val start=(page.toLong().coerceAtLeast(0)*pageSize.coerceAtLeast(1)).coerceAtMost(items.size.toLong()).toInt()
    LibraryResult.ofItemList(items.drop(start).take(pageSize.coerceIn(1,500)),params)
   }
   override fun onAddMediaItems(session:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:List<MediaItem>):ListenableFuture<List<MediaItem>> = task{
    mediaItems.mapNotNull{item->
     val saved=dao.track(item.mediaId)
     if(saved!=null&&(Rules.https(saved.uri)||saved.uri.startsWith("content://")))saved.media() else null
    }
   }
  }).setSessionActivity(open).build()
  player.addListener(object:Player.Listener{
   override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){mediaItem?.mediaId?.let{id->io.execute{dao.played(id,System.currentTimeMillis())}};updateWidget()}
   override fun onIsPlayingChanged(isPlaying:Boolean){updateWidget()}
   override fun onPlaybackStateChanged(playbackState:Int){updateWidget()}
   override fun onMediaMetadataChanged(mediaMetadata:MediaMetadata){updateWidget()}
  })
 }
 override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaLibrarySession=session
 private fun updateWidget(){val prefs=getSharedPreferences("widget",MODE_PRIVATE);prefs.edit().putString("title",player.mediaMetadata.title?.toString()?:"MusicDay").putString("artist",player.mediaMetadata.artist?.toString()?:"").putBoolean("playing",player.isPlaying).apply();MusicWidget.updateAll(this)}
 override fun onDestroy(){handler.removeCallbacksAndMessages(null);session.release();player.release();io.shutdown();super.onDestroy()}
}
