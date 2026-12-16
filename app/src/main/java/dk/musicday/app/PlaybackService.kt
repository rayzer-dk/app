package dk.musicday.app

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executors

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService:MediaLibraryService(){
 private lateinit var player:ExoPlayer
 private lateinit var session:MediaLibrarySession
 private val io=Executors.newSingleThreadExecutor()
 private val handler=Handler(Looper.getMainLooper())
 private val recovery=PlaybackRecovery()
 private val catalogWorker=Executors.newSingleThreadExecutor()
 private val catalogCommand=SessionCommand(CatalogQueueScope.COMMAND,android.os.Bundle.EMPTY)
 private val restoreCommand=SessionCommand("dk.musicday.RESTORE_QUEUE",android.os.Bundle.EMPTY)
 private var continuation:CatalogContinuation?=null
 private var catalogWork:java.util.concurrent.Future<*>?=null
 private var catalogBusy=false
 private var catalogWaiting=false
 private var catalogStartSerial=0L
 private var catalogRetryAt=0L
 private val catalogRetry=Runnable{maybeContinueCatalog()}
 private fun clearCatalogQueue(){
  catalogStartSerial++
  continuation=null;catalogBusy=false;catalogWaiting=false;catalogRetryAt=0L
  handler.removeCallbacks(catalogRetry)
  catalogWork?.cancel(true);catalogWork=null
 }
 private fun queueCatalogItems(rows:List<Track>,language:String):List<MediaItem>{
  val stored=dao.lookupTracks(rows.flatMap{listOf(it.id,LibraryLinks.offlineId(it.id))})
  return rows.distinctBy{it.id}.mapNotNull{row->
   val offline=stored[LibraryLinks.offlineId(row.id)]
   if(!row.local&&offline!=null&&readableLocal(offline))offline.media().buildUpon().setMediaId(row.id).build()
   else LazyCatalogPlayback.media(row,language)
  }
 }
 private fun startCatalogQueue(args:android.os.Bundle):ListenableFuture<SessionResult>{
  val scope=CatalogQueueScope.read(args)?:return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
  val ids=args.getStringArrayList("ids")?.take(Paging.MAX_ROWS)?.distinct().orEmpty()
  val selected=args.getString("selected").orEmpty()
  if(ids.isEmpty()||selected !in ids)return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
  clearCatalogQueue()
  val serial=catalogStartSerial
  val result=SettableFuture.create<SessionResult>()
  val loaded=task{
   val saved=dao.lookupTracks(ids)
   queueCatalogItems(ids.mapNotNull{saved[it]},scope.language)
  }
  loaded.addListener({
   if(destroyed||serial!=catalogStartSerial){result.set(SessionResult(SessionError.ERROR_BAD_VALUE));return@addListener}
   val items=runCatching{loaded.get()}.getOrNull().orEmpty()
   val index=items.indexOfFirst{it.mediaId==selected}
   if(index<0){result.set(SessionResult(SessionError.ERROR_BAD_VALUE));return@addListener}
   recovery.reset();recoverySerial++;exhausted=false
   if(args.containsKey("shuffle"))player.shuffleModeEnabled=args.getBoolean("shuffle")
   player.setMediaItems(items,index,0L)
   continuation=CatalogContinuation(scope,items.map{it.mediaId})
   player.prepare();player.play()
   maybeContinueCatalog()
   result.set(SessionResult(SessionResult.RESULT_SUCCESS))
  },java.util.concurrent.Executor{handler.post(it)})
  return result
 }
 private fun upcomingCount():Int{
  val timeline=player.currentTimeline
  if(timeline.isEmpty)return 0
  var index=player.currentMediaItemIndex;var count=0
  val seen=mutableSetOf(index)
  while(index in 0 until player.mediaItemCount&&count<CatalogContinuation.PREFETCH){
   index=timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,player.shuffleModeEnabled)
   if(index !in 0 until player.mediaItemCount||!seen.add(index))break
   if(!recovery.unavailable(player.getMediaItemAt(index).mediaId))count++
  }
  return count
 }
 private fun trimCatalogHistory(state:CatalogContinuation){
  if(player.mediaItemCount<=200)return
  val current=player.currentMediaItemIndex
  if(!player.shuffleModeEnabled&&player.repeatMode==Player.REPEAT_MODE_OFF){
   val remove=(current-CatalogContinuation.HISTORY).coerceAtLeast(0)
   if(remove>0)player.removeMediaItems(0,remove)
  }else if(player.repeatMode==Player.REPEAT_MODE_OFF){
   val removable=state.removableHistory(CatalogContinuation.HISTORY)
   for(i in player.mediaItemCount-1 downTo 0)if(i!=current&&player.getMediaItemAt(i).mediaId in removable)player.removeMediaItem(i)
  }
 }
 private fun finishCatalogWait(){
  if(!catalogWaiting)return
  catalogWaiting=false
  exhausted=true;player.pause();player.stop();persist();updateWidget()
 }
 private fun maybeContinueCatalog(){
  val state=continuation?:return
  if(destroyed||catalogBusy||!player.playWhenReady||player.repeatMode==Player.REPEAT_MODE_ONE)return
  if(player.mediaItemCount==0){clearCatalogQueue();return}
  val ended=player.playbackState==Player.STATE_ENDED
  if(ended&&player.shuffleModeEnabled){
   val next=(0 until player.mediaItemCount).firstOrNull{!state.hasPlayed(player.getMediaItemAt(it).mediaId)&&!recovery.unavailable(player.getMediaItemAt(it).mediaId)}
   if(next!=null){player.seekTo(next,0L);player.prepare();return}
  }
  val cursor=state.cursor?:run{finishCatalogWait();return}
  if(!ended&&!catalogWaiting&&upcomingCount()>=CatalogContinuation.PREFETCH)return
  if(!ended&&!catalogWaiting&&player.repeatMode==Player.REPEAT_MODE_ALL&&player.mediaItemCount>=Paging.MAX_ROWS)return
  val delay=catalogRetryAt-android.os.SystemClock.elapsedRealtime()
  if(delay>0){handler.removeCallbacks(catalogRetry);handler.postDelayed(catalogRetry,delay);return}
  catalogBusy=true
  val scope=state.scope
  // Capture queue identity on the app thread; network and database work stay off it.
  val existing=(0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId}.toHashSet()
  catalogWork=catalogWorker.submit{
   val outcome=runCatching{
    val page=Catalog.search(applicationContext,"music",scope.query,scope.mode,scope.provider,false,cursor,scope.language,scope.artist)
    if(page.notice.contains("сохранённый каталог",true))throw java.io.IOException("Сохранённый каталог: следующая страница недоступна")
    if(page.provider.isNotBlank()&&page.provider!=scope.provider)throw java.io.IOException("Источник очереди изменился")
    val rows=page.rows.filter{it.id !in existing&&(scope.artist==null||ArtistQuery.matches(scope.artist,it.artist))}
    dao.rememberAll(rows)
    page.next to queueCatalogItems(rows,scope.language)
   }
   handler.post{
    if(destroyed||continuation!==state)return@post
    catalogWork=null
    outcome.onSuccess{(next,items)->
     val freshIds=state.accept(cursor,next,items.map{it.mediaId}).toHashSet()
     val queued=(0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId}.toHashSet()
     val additions=items.filter{it.mediaId in freshIds&&it.mediaId !in queued}
     val resume=player.playbackState==Player.STATE_ENDED||catalogWaiting
     if(additions.isNotEmpty()){
      val start=player.mediaItemCount
      player.addMediaItems(additions)
      if(resume){
       catalogWaiting=false
       player.seekTo(start,0L);player.prepare()
      }
      trimCatalogHistory(state)
     }
     catalogRetryAt=0L
    }.onFailure{
     val wait=state.failed()
     android.util.Log.w("SonoraQueue","catalog continuation failed: "+it.javaClass.simpleName)
     catalogRetryAt=if(wait==null)0L else android.os.SystemClock.elapsedRealtime()+wait
    }
    catalogBusy=false
    persist()
    if(state.cursor==null&&catalogWaiting)finishCatalogWait()
    else if(player.playWhenReady)maybeContinueCatalog()
   }
  }
 }
 private var recoverySerial=0L
 private var queueIds=emptyList<String>()
 private var exhausted=false
 private var destroyed=false
 private var lastPlayedId:String?=null
 private var sleepEnd=0L
 private val timer=Runnable{player.pause();sleepEnd=0;updateWidget()}
 private val sleepCommand=SessionCommand("dk.musicday.SLEEP",android.os.Bundle.EMPTY)
 private val eqCommand=SessionCommand("dk.musicday.EQUALIZER",android.os.Bundle.EMPTY)
 private var equalizer:android.media.audiofx.Equalizer?=null
 private var eqSession=0
 private fun clearEqualizer(){
  runCatching{equalizer?.release()};equalizer=null;eqSession=0
 }
 private fun equalizerFor(audioSessionId:Int):android.media.audiofx.Equalizer?{
  if(audioSessionId<=0)return null
  if(equalizer!=null&&eqSession==audioSessionId)return equalizer
  clearEqualizer()
  return runCatching{android.media.audiofx.Equalizer(0,audioSessionId).also{equalizer=it;eqSession=audioSessionId}}.getOrNull()
 }
 private fun applyEqualizer(audioSessionId:Int,preset:Int):Boolean{
  if(preset==0){clearEqualizer();return true}
  val eq=equalizerFor(audioSessionId)?:return false
  return runCatching{
   val range=eq.bandLevelRange;val bands=eq.numberOfBands.toInt()
   val profile=EqualizerPresets.profile(preset,bands,range[0].toInt(),range[1].toInt(),resumePrefs.getString("equalizer_custom",null))
   for(i in profile.indices)eq.setBandLevel(i.toShort(),profile[i].toShort())
   eq.enabled=true;eq.enabled
  }.getOrElse{clearEqualizer();false}
 }
 private fun equalizerState(audioSessionId:Int):SessionResult{
  val eq=equalizerFor(audioSessionId)?:return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
  return runCatching{
   val n=eq.numberOfBands.toInt()
   val range=eq.bandLevelRange
   require(n in 1..32&&range[0]<range[1])
   val active=resumePrefs.getInt("equalizer",0)
   val preset=if(active!=0)active else resumePrefs.getInt("equalizer_last",1).coerceIn(1,EqualizerPresets.MANUAL)
   val enabled=eq.enabled&&active!=0
   val profile=EqualizerPresets.profile(preset,n,range[0].toInt(),range[1].toInt(),resumePrefs.getString("equalizer_custom",null))
   SessionResult(SessionResult.RESULT_SUCCESS,android.os.Bundle().apply{
    putInt("preset",preset);putBoolean("enabled",enabled)
    putInt("min",range[0].toInt());putInt("max",range[1].toInt())
    putIntArray("freqs",IntArray(n){eq.getCenterFreq(it.toShort())})
    putIntArray("levels",IntArray(n){if(enabled)eq.getBandLevel(it.toShort()).toInt() else profile[it]})
   })
  }.getOrElse{clearEqualizer();SessionResult(SessionError.ERROR_NOT_SUPPORTED)}
 }
 private fun equalizerRequest(args:android.os.Bundle):SessionResult{
  val id=player.audioSessionId
  when(args.getString("action","preset")){
   "state"->return equalizerState(id)
   "preset"->{
    val preset=args.getInt("preset",-1)
    if(preset !in 1 until EqualizerPresets.names.size)return SessionResult(SessionError.ERROR_BAD_VALUE)
    val enabled=resumePrefs.getInt("equalizer",0)!=0
    if(enabled&&!applyEqualizer(id,preset))return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
    resumePrefs.edit().putInt("equalizer",if(enabled)preset else 0).putInt("equalizer_last",preset).apply()
   }
   "enabled"->{
    val enable=args.getBoolean("enabled")
    val active=resumePrefs.getInt("equalizer",0)
    val last=if(active!=0)active else resumePrefs.getInt("equalizer_last",1).coerceIn(1,EqualizerPresets.MANUAL)
    if(!applyEqualizer(id,if(enable)last else 0))return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
    resumePrefs.edit().putInt("equalizer",if(enable)last else 0).putInt("equalizer_last",last).apply()
   }
   "band"->{
    val eq=equalizerFor(id)?:return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
    val band=args.getInt("band",-1);val value=args.getInt("level",Int.MIN_VALUE)
    val n=eq.numberOfBands.toInt();val range=eq.bandLevelRange
    if(n !in 1..32||!EqualizerPresets.validBand(band,n,value,range[0].toInt(),range[1].toInt()))return SessionResult(SessionError.ERROR_BAD_VALUE)
    if(resumePrefs.getInt("equalizer",0)==0)return SessionResult(SessionError.ERROR_BAD_VALUE)
    val saved=runCatching{
     val levels=IntArray(n){eq.getBandLevel(it.toShort()).toInt()}
     levels[band]=value
     for(i in levels.indices)eq.setBandLevel(i.toShort(),levels[i].coerceIn(range[0].toInt(),range[1].toInt()).toShort())
     eq.enabled=true
     check(eq.enabled)
     levels.joinToString(",")
    }.getOrElse{clearEqualizer();return SessionResult(SessionError.ERROR_NOT_SUPPORTED)}
    resumePrefs.edit().putInt("equalizer",EqualizerPresets.MANUAL).putInt("equalizer_last",EqualizerPresets.MANUAL).putString("equalizer_custom",saved).apply()
   }
   else->return SessionResult(SessionError.ERROR_BAD_VALUE)
  }
  return equalizerState(id)
 }
 private val dao get()=Library.of(this).dao()
 private val resumePrefs get()=getSharedPreferences("playback",MODE_PRIVATE)
 private val musicLoudness=MusicLoudnessAudioProcessor()
 private var replayGainScale=1f
 private val fadeTick=Runnable{updateFadeSchedule()}
 private fun updateFadeSchedule(){
  handler.removeCallbacks(fadeTick)
  if(destroyed||!::player.isInitialized)return
  val fadeIn=uiPrefs.getBoolean("track_fade_in",uiPrefs.getBoolean("track_fade",false))
  val fadeOut=uiPrefs.getBoolean("track_fade_out",uiPrefs.getBoolean("track_fade",false))
  val radio=player.currentMediaItem?.mediaId?.startsWith("radio:")==true
  val position=player.currentPosition.coerceAtLeast(0L)
  val duration=player.duration
  val target=(replayGainScale*TrackFade.gain(position,duration,fadeIn,fadeOut,radio)).coerceIn(0f,1f)
  if(kotlin.math.abs(player.volume-target)>0.001f)player.volume=target
  if((fadeIn||fadeOut)&&!radio&&player.isPlaying){
   val delay=if(duration<2000L)500L else if(position<700L||duration-position<1400L)40L else minOf(500L,(duration-position-1250L).coerceAtLeast(40L))
   handler.postDelayed(fadeTick,delay)
  }
 }
 private val uiPrefs by lazy{getSharedPreferences("ui",MODE_PRIVATE)}
 private val replayGainListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
  if(key=="replay_gain"||key=="commons_quiet_boost"||key==null)updateReplayGain()
  else if(key in setOf("track_fade","track_fade_in","track_fade_out"))updateFadeSchedule()
  else if(key=="resume_playback"){
   if(!uiPrefs.getBoolean("resume_playback",true)){handler.removeCallbacks(saveTick);lastResumeState=null;resumePrefs.edit().remove("queue").remove("last_id").remove("catalog_scope").remove("index").remove("position").apply()}
   else scheduleResumeSave()
  }
 }
 @Suppress("DEPRECATION") // The 1.6.1 Vorbis class extends this type for legacy extractor output.
 private fun updateReplayGain(startNewTrack:Boolean=false){
  val item=player.currentMediaItem
  val scheme=item?.localConfiguration?.uri?.scheme
  val local=scheme=="content"||scheme=="file"
  val enabled=uiPrefs.getBoolean("replay_gain",false)
  val tags=if(local&&enabled)sequence{
   for(group in player.currentTracks.groups){
    if(group.type!=C.TRACK_TYPE_AUDIO)continue
    for(track in 0 until group.length){
     if(!group.isTrackSelected(track))continue
     val metadata=group.getTrackFormat(track).metadata?:continue
     for(i in 0 until metadata.length()){
      when(val entry=metadata.get(i)){
       is TextInformationFrame->if(entry.id=="TXXX"||entry.id=="TXX"){
        entry.description?.let{key->entry.values.forEach{yield(key to it)}}
       }
       is androidx.media3.extractor.metadata.flac.VorbisComment->yield(entry.key to entry.value)
       is InternalFrame->if(entry.domain.equals("com.apple.iTunes",true))yield(entry.description to entry.text)
       else->Unit
      }
     }
    }
   }
  }else emptySequence()
  val boost=item?.mediaId?.let{LibraryLinks.originalId(it).startsWith("commons:")}==true&&uiPrefs.getBoolean("commons_quiet_boost",true)
  val taggedScale=if(enabled&&local&&!boost)ReplayGain.taggedVolume(tags) else null
  val isSong=item!=null&&!item.mediaId.startsWith("radio:")&&
   (local||scheme=="https"||scheme=="http")
  musicLoudness.setAdaptive((enabled||boost)&&isSong&&taggedScale==null,startNewTrack,item?.mediaId,boost=boost,attenuate=enabled)
  replayGainScale=taggedScale?:1f
  updateFadeSchedule()
 }
 private var widgetSignature=""
 private data class ResumeState(val ids:List<String>,val index:Int,val position:Long,val scope:CatalogQueueScope?,val shuffle:Boolean,val repeat:Int)
 private data class Restored(val items:List<MediaItem>,val index:Int,val position:Long,val scope:CatalogQueueScope?,val shuffle:Boolean,val repeat:Int)
 private var lastResumeState:ResumeState?=null
 private val saveTick=Runnable{scheduleResumeSave()}
 private fun scheduleResumeSave(){
  handler.removeCallbacks(saveTick)
  if(destroyed)return
  persist()
  if(player.isPlaying&&uiPrefs.getBoolean("resume_playback",true))handler.postDelayed(saveTick,15_000L)
 }
 private fun persist(){
  if(!::player.isInitialized||player.mediaItemCount==0||!uiPrefs.getBoolean("resume_playback",true))return
  val index=player.currentMediaItemIndex
  val position=if(player.isCurrentMediaItemLive||player.currentMediaItem?.mediaId?.startsWith("radio:")==true)0L else player.currentPosition.coerceAtLeast(0)
  val state=ResumeState((0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId},index,position,continuation?.snapshot(),player.shuffleModeEnabled,player.repeatMode)
  if(lastResumeState==state)return
  val previous=lastResumeState;lastResumeState=state
  val edit=resumePrefs.edit().putInt("index",state.index).putString("last_id",state.ids.getOrNull(index).orEmpty()).putLong("position",state.position).putBoolean("shuffle",state.shuffle).putInt("repeat",state.repeat)
  if(previous?.ids!=state.ids)edit.putString("queue",org.json.JSONArray(state.ids).toString())
  if(previous==null||previous.scope!=state.scope){
   val scope=state.scope
   if(scope==null)edit.remove("catalog_scope")
   else edit.putString("catalog_scope",org.json.JSONObject().put("provider",scope.provider).put("query",scope.query).put("mode",scope.mode).put("language",scope.language).put("artist",scope.artist).put("cursor",scope.cursor).toString())
  }
  edit.apply()
 }
 private fun readResume():Restored?{
  if(!uiPrefs.getBoolean("resume_playback",true))return null
  val snapshot=resumePrefs.all
  val arr=runCatching{org.json.JSONArray(snapshot["queue"] as? String?:"[]")}.getOrNull()?:return null
  val ids=(0 until minOf(arr.length(),Paging.MAX_ROWS+200)).map{arr.optString(it)}
  if(ids.isEmpty())return null
  val selected=snapshot["last_id"] as? String
  val oldIndex=selected?.let{ids.indexOf(it)}?.takeIf{it>=0}?:((snapshot["index"] as? Int)?:0).coerceIn(0,ids.lastIndex)
  val scope=runCatching{
   val json=org.json.JSONObject(snapshot["catalog_scope"] as? String?:"{}")
   CatalogQueueScope.read(android.os.Bundle().apply{for(key in listOf("provider","query","mode","language","artist","cursor"))if(!json.isNull(key))putString(key,json.optString(key))},allowEnded=true)
  }.getOrNull()
  val stored=dao.lookupTracks(ids.flatMap{listOf(it,LibraryLinks.offlineId(it))})
  val indexed=ids.mapIndexedNotNull{i,id->
   val row=stored[id]?:return@mapIndexedNotNull null
   val local=stored[LibraryLinks.offlineId(id)]
   val item=when{
    !row.local&&local!=null&&readableLocal(local)->local.media().buildUpon().setMediaId(id).build()
    row.local->row.takeIf{readableLocal(it)}?.media()
    Rules.playable(row)->row.media()
    scope!=null->LazyCatalogPlayback.media(row,scope.language)
    else->null
   }?:return@mapIndexedNotNull null
   i to item
  }
  if(indexed.isEmpty())return null
  val index=indexed.indexOfFirst{it.first>=oldIndex}.takeIf{it>=0}?:0
  val position=if(indexed[index].first==oldIndex&&!indexed[index].second.mediaId.startsWith("radio:"))((snapshot["position"] as? Long)?:0L).coerceAtLeast(0L)else 0L
  return Restored(indexed.map{it.second},index,position,scope,(snapshot["shuffle"] as? Boolean)?:false,((snapshot["repeat"] as? Int)?:0).coerceIn(0,2))
 }
 private fun restoreQueue():ListenableFuture<SessionResult>{
  if(player.mediaItemCount>0||!uiPrefs.getBoolean("resume_playback",true))return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
  val serial=++catalogStartSerial
  val result=SettableFuture.create<SessionResult>()
  val loaded=task{readResume()}
  loaded.addListener({
   if(!destroyed&&serial==catalogStartSerial&&player.mediaItemCount==0&&uiPrefs.getBoolean("resume_playback",true)){
    val saved=runCatching{loaded.get()}.getOrNull()
    if(saved!=null){
     player.playWhenReady=false
     player.shuffleModeEnabled=saved.shuffle;player.repeatMode=saved.repeat
     player.setMediaItems(saved.items,saved.index,saved.position)
     continuation=saved.scope?.let{CatalogContinuation(it,saved.items.map{m->m.mediaId})}
     persist();updateWidget()
    }
   }
   result.set(SessionResult(SessionResult.RESULT_SUCCESS))
  },java.util.concurrent.Executor{handler.post(it)})
  return result
 }
 // A downloaded file is matched by its original library ID, never by title.
 // Check only on the IO executor; do not open files on the player thread.
 private fun readableLocal(t:Track)=readableOffline(this,t)
 private fun preferredItem(t:Track,stored:Map<String,Track>):MediaItem?{
  val offline=stored[LibraryLinks.offlineId(t.id)]
  if(!t.local&&offline!=null&&readableLocal(offline))
   return offline.media().buildUpon().setMediaId(t.id).build()
  return t.takeIf{Rules.playable(it)||(it.local&&readableLocal(it))}?.media()
 }
 private fun itemsFor(ids:List<String>):Map<String,MediaItem>{
  val stored=dao.lookupTracks(ids.flatMap{listOf(it,LibraryLinks.offlineId(it))})
  return ids.distinct().mapNotNull{id->stored[id]?.let{t->preferredItem(t,stored)?.let{id to it}}}.toMap()
 }
 private fun skipUnavailable(){
  if(destroyed||!player.playWhenReady)return
  val current=player.currentMediaItem?:return
  recovery.skip(current.mediaId)
  continuation?.markPlayed(current.mediaId)
  recoverySerial++
  val timeline=player.currentTimeline
  val count=player.mediaItemCount
  val order=mutableListOf<Pair<Int,String>>()
  val seen=mutableSetOf(player.currentMediaItemIndex)
  // Follow Media3's actual shuffle order; repeat-one must not repeat a failed track.
  val repeat=if(player.repeatMode==Player.REPEAT_MODE_OFF)Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
  var index=player.currentMediaItemIndex
  while(!timeline.isEmpty&&index in 0 until count){
   index=timeline.getNextWindowIndex(index,repeat,player.shuffleModeEnabled)
   if(index !in 0 until count||!seen.add(index))break
   order.add(index to player.getMediaItemAt(index).mediaId)
  }
  val next=recovery.next(order)
  if(next==null){
   continuation?.markPlayed(current.mediaId)
   if(continuation?.cursor!=null&&player.repeatMode!=Player.REPEAT_MODE_ONE){catalogWaiting=true;maybeContinueCatalog();return}
   exhausted=true;player.pause();player.stop();persist();updateWidget();return
  }
  player.seekTo(next,0L);player.prepare()
  // Keep the original playWhenReady intent; no automatic playback after pause.
  updateWidget()
 }
 private fun handlePlaybackError(error:PlaybackException){
  val item=player.currentMediaItem?:return
  val index=player.currentMediaItemIndex
  val position=player.currentPosition.coerceAtLeast(0L)
  val serial=++recoverySerial
  fun active()=!destroyed&&serial==recoverySerial&&player.playWhenReady&&player.currentMediaItemIndex==index&&player.currentMediaItem==item&&player.playerError==error
  handler.post{
   if(!active())return@post
   val chain=generateSequence<Throwable>(error){it.cause}.toList()
   val code=chain.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    ?:chain.filterIsInstance<CatalogHttp>().firstOrNull()?.code
   val scheme=item.localConfiguration?.uri?.scheme
   val network=scheme=="https"||scheme=="http"||scheme==LazyCatalogPlayback.SCHEME
   val transient=network&&PlaybackRecovery.temporary(code,
    error.errorCode in setOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
     ||chain.any{it is java.io.InterruptedIOException||it is java.net.SocketException||it is java.net.UnknownHostException})
   fun continueAfterCheck(replacement:MediaItem?){
    if(!active())return
    if(replacement!=null&&replacement.localConfiguration?.uri!=item.localConfiguration?.uri){
     player.replaceMediaItem(index,replacement);player.seekTo(index,0L);player.prepare();return
    }
    // Audius already has its own single gateway retry and alternate route.
    val ownRetry=item.localConfiguration?.uri?.host=="api.audius.co"&&code in setOf(502,503,504)
    val delay=if(transient&&!ownRetry)recovery.retry(item.mediaId) else null
    if(delay!=null){
     handler.postDelayed({if(active()){player.seekTo(index,position);player.prepare()}},delay)
    }else skipUnavailable()
   }
   if(recovery.allowFallback(item.mediaId)){
    io.execute{
     val replacement=runCatching{
      val original=dao.track(item.mediaId)
      val offline=dao.track(LibraryLinks.offlineId(item.mediaId))
      if(network&&offline!=null&&readableLocal(offline))offline.media().buildUpon().setMediaId(item.mediaId).build()
      else if(!network&&original!=null&&!original.local&&Rules.playable(original))original.media()
      else null
     }.getOrNull()
     handler.post{continueAfterCheck(replacement)}
    }
   }else continueAfterCheck(null)
  }
 }
 private fun folder(id:String,title:String)=MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).build()).build()
 private fun <T> task(block:()->T):ListenableFuture<T>{val future=SettableFuture.create<T>();io.execute{try{future.set(block())}catch(e:Exception){future.setException(e)}};return future}
 override fun onCreate(){
  super.onCreate()
  val http=androidx.media3.datasource.DefaultHttpDataSource.Factory().setUserAgent("MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)").setConnectTimeoutMs(8000).setReadTimeoutMs(15000).setAllowCrossProtocolRedirects(false)
  val standard=androidx.media3.datasource.DefaultDataSource.Factory(this,http)
  val upstream=androidx.media3.datasource.DataSource.Factory{Z3AudioDataSource(standard)}
  val alternateStreams=java.util.concurrent.ConcurrentHashMap<String,Long>()
  val resolver=androidx.media3.datasource.ResolvingDataSource.Factory(upstream,object:androidx.media3.datasource.ResolvingDataSource.Resolver{
   override fun resolveDataSpec(spec:androidx.media3.datasource.DataSpec):androidx.media3.datasource.DataSpec{
    val uri=spec.uri
    if(uri.scheme=="https"&&uri.host=="api.audius.co"&&uri.path.orEmpty().endsWith("/stream")){
     val key=getSharedPreferences("ui",MODE_PRIVATE).getString("audius_key","").orEmpty().trim()
     val path=uri.path.orEmpty()
     val now=android.os.SystemClock.elapsedRealtime()
     alternateStreams.entries.removeAll{it.value<=now}
     val target=uri.buildUpon().apply{if((alternateStreams[path]?:0L)>now)authority("discoveryprovider.audius.co");if(key.isNotBlank()&&uri.getQueryParameter("api_key")==null)appendQueryParameter("api_key",key)}.build()
     return spec.withUri(target)
    }
    return if(uri.scheme==LazyCatalogPlayback.SCHEME)LazyCatalogPlayback.resolve(this@PlaybackService,spec) else StreamResolver.resolve(this@PlaybackService,spec)
   }
  })
  val renderers=object:DefaultRenderersFactory(this){
   override fun buildAudioSink(context:android.content.Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink =
    DefaultAudioSink.Builder(context)
     .setEnableFloatOutput(enableFloatOutput)
     .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
     .setAudioProcessors(arrayOf(musicLoudness))
     .build()
  }.setEnableDecoderFallback(true).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
  val errorPolicy=object:androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(){
   override fun getRetryDelayMsFor(info:androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo):Long{
    val uri=info.loadEventInfo.dataSpec.uri
    val error=generateSequence<Throwable>(info.exception){it.cause}.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val providerError=generateSequence<Throwable>(info.exception){it.cause}.filterIsInstance<CatalogHttp>().firstOrNull()
    if(providerError!=null)return C.TIME_UNSET
    if(EasyAppsCatalog.mediaHost(uri.host.orEmpty())&&error?.responseCode in setOf(401,403,429))return C.TIME_UNSET
    if(uri.host=="api.audius.co"&&error!=null){
     val retryAfter=error.headerFields.entries.firstOrNull{it.key.equals("Retry-After",ignoreCase=true)}?.value?.firstOrNull()
     val delay=AudiusNetwork.retryDelay(error.responseCode,AudiusNetwork.retryAfter(retryAfter),info.errorCount)
     if(delay!=null&&error.responseCode in setOf(502,503,504)&&uri.path.orEmpty().matches(Regex("/v1/tracks/[A-Za-z0-9_-]+/stream")))alternateStreams[uri.path.orEmpty()]=android.os.SystemClock.elapsedRealtime()+60_000L
     return delay?:C.TIME_UNSET
    }
    // A native media read can recover in place without dropping the current buffer.
    // Keep at most one loader retry; queue recovery remains bounded separately.
    val host=uri.host.orEmpty()
    val native=EasyAppsCatalog.mediaHost(host)||UkrToneCatalog.playRoute(uri.toString())!=null||ZaycevPublicAudio.media(uri.toString())!=null
    val causes=generateSequence<Throwable>(info.exception){it.cause}.toList()
    val networkError=causes.any{it is java.io.InterruptedIOException||it is java.net.SocketException||it is java.net.UnknownHostException}
    val retryAfter=error?.headerFields?.entries?.firstOrNull{it.key.equals("Retry-After",ignoreCase=true)}?.value?.firstOrNull()?.let(AudiusNetwork::retryAfter)
    return PlaybackRecovery.nativeReadDelay(native,info.errorCount,error?.responseCode,networkError,retryAfter)?:C.TIME_UNSET
   }
  }
  player=ExoPlayer.Builder(this,renderers).setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(resolver).setLoadErrorHandlingPolicy(errorPolicy)).build()
  player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
  player.setHandleAudioBecomingNoisy(true)
  player.setWakeMode(C.WAKE_MODE_NETWORK)
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  session=MediaLibrarySession.Builder(this,player,object:MediaLibrarySession.Callback{
   override fun onConnect(session:MediaSession,controller:MediaSession.ControllerInfo):MediaSession.ConnectionResult{
    val result=super.onConnect(session,controller)
    if(controller.packageName!=packageName)return if(controller.isTrusted)result else MediaSession.ConnectionResult.reject()
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(result.availableSessionCommands.buildUpon().add(sleepCommand).add(eqCommand).add(catalogCommand).add(restoreCommand).build()).setAvailablePlayerCommands(result.availablePlayerCommands).build()
   }
   override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,customCommand:SessionCommand,args:android.os.Bundle):ListenableFuture<SessionResult>{
    if(controller.packageName!=packageName)return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
    if(customCommand.customAction==catalogCommand.customAction)return startCatalogQueue(args)
    if(customCommand.customAction==restoreCommand.customAction)return restoreQueue()
    if(customCommand.customAction==eqCommand.customAction){
     val result=runCatching{equalizerRequest(args)}.getOrElse{clearEqualizer();SessionResult(SessionError.ERROR_NOT_SUPPORTED)}
     return Futures.immediateFuture(result)
    }
    if(customCommand.customAction!=sleepCommand.customAction)return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
    val minutes=args.getInt("minutes").coerceIn(0,180);handler.removeCallbacks(timer);sleepEnd=if(minutes==0)0 else android.os.SystemClock.elapsedRealtime()+minutes*60000L
    if(minutes>0)handler.postDelayed(timer,minutes*60000L)
    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
   }
   override fun onGetLibraryRoot(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,params:LibraryParams?):ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(folder("root","Sonora"),params))
   override fun onGetChildren(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,parentId:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = task{
    val items=when(parentId){
     "root"->listOf(folder("local","Моя музыка"),folder("favorites","Избранное"),folder("history","История"),folder("playlists","Плейлисты"))
     "local"->dao.local().map{it.media()};"favorites"->dao.favorites().filter{Rules.playable(it)}.map{it.media()};"history"->dao.history().map{it.media()};"playlists"->dao.playlists().map{folder("list:"+it.name,it.name)}
     else->if(parentId.startsWith("list:"))dao.items(parentId.removePrefix("list:")).filter{Rules.playable(it)}.map{it.media()}else emptyList()
    }
    val start=(page.toLong().coerceAtLeast(0)*pageSize.coerceAtLeast(1)).coerceAtMost(items.size.toLong()).toInt()
    LibraryResult.ofItemList(items.drop(start).take(pageSize.coerceIn(1,500)),params)
   }
   override fun onPlaybackResumption(session:MediaSession,controller:MediaSession.ControllerInfo):ListenableFuture<MediaSession.MediaItemsWithStartPosition>{
    val serial=++catalogStartSerial
    val result=SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
    val loaded=task{readResume()}
    loaded.addListener({
     val saved=runCatching{loaded.get()}.getOrNull()
     if(destroyed||serial!=catalogStartSerial||saved==null){result.setException(IllegalStateException("Нет сохранённой очереди"));return@addListener}
     continuation=saved.scope?.let{CatalogContinuation(it,saved.items.map{m->m.mediaId})}
     player.shuffleModeEnabled=saved.shuffle;player.repeatMode=saved.repeat
     result.set(MediaSession.MediaItemsWithStartPosition(saved.items,saved.index,saved.position))
    },java.util.concurrent.Executor{handler.post(it)})
    return result
   }
   override fun onSetMediaItems(session:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:List<MediaItem>,startIndex:Int,startPositionMs:Long):ListenableFuture<MediaSession.MediaItemsWithStartPosition>{
    clearCatalogQueue()
    return super.onSetMediaItems(session,controller,mediaItems,startIndex,startPositionMs)
   }
   override fun onAddMediaItems(session:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:List<MediaItem>):ListenableFuture<List<MediaItem>> = task{
    val stored=itemsFor(mediaItems.map{it.mediaId})
    mediaItems.mapNotNull{stored[it.mediaId]}
   }
  }).setSessionActivity(open).build()
  uiPrefs.registerOnSharedPreferenceChangeListener(replayGainListener)
  player.addListener(object:Player.Listener{
   override fun onAudioSessionIdChanged(audioSessionId:Int){applyEqualizer(audioSessionId,resumePrefs.getInt("equalizer",0))}
   override fun onPlayerError(error:PlaybackException){handlePlaybackError(error);updateWidget()}
   override fun onTimelineChanged(timeline:Timeline,reason:Int){
    if(reason!=Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)return
    val ids=(0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId}
    if(ids!=queueIds){
     queueIds=ids
     if(ids.isEmpty()){
      clearCatalogQueue();lastResumeState=null
      resumePrefs.edit().remove("queue").remove("last_id").remove("catalog_scope").remove("index").remove("position").apply()
     }
     if(continuation==null){recovery.reset();recoverySerial++;exhausted=false}
    }
   }
   override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
    if(!playWhenReady)recoverySerial++
    else if(exhausted){exhausted=false;recovery.reset();recoverySerial++}
   }
   override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
    recoverySerial++
    lastPlayedId=null
    if(player.isPlaying)mediaItem?.mediaId?.let{continuation?.markPlayed(it)}
    if(mediaItem!=null&&reason in setOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)&&recovery.unavailable(mediaItem.mediaId)){
     val serial=recoverySerial
     handler.post{if(!destroyed&&serial==recoverySerial&&player.currentMediaItem==mediaItem&&player.playWhenReady)skipUnavailable()}
    }
   }
   override fun onIsPlayingChanged(isPlaying:Boolean){
    if(!isPlaying)return
    val id=player.currentMediaItem?.mediaId?:return
    recoverySerial++;recovery.recovered(id);exhausted=false
    continuation?.markPlayed(id)
    if(lastPlayedId!=id){lastPlayedId=id;io.execute{dao.played(id,System.currentTimeMillis())}}
   }
   override fun onEvents(p:Player,events:Player.Events){
    if(events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_TRACKS_CHANGED))
     updateReplayGain(startNewTrack=events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
    else if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_POSITION_DISCONTINUITY,Player.EVENT_TIMELINE_CHANGED))updateFadeSchedule()
    if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_PLAY_WHEN_READY_CHANGED))scheduleResumeSave()
    if(events.containsAny(Player.EVENT_TIMELINE_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_POSITION_DISCONTINUITY,Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)||
     (events.contains(Player.EVENT_IS_PLAYING_CHANGED)&&!p.isPlaying)||
     (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)&&p.playbackState==Player.STATE_ENDED))persist()
    if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_MEDIA_METADATA_CHANGED))updateWidget()
    if(events.containsAny(Player.EVENT_TIMELINE_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_PLAY_WHEN_READY_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))maybeContinueCatalog()
   }
  })
 }
 override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaLibrarySession=session
 private fun updateWidget(){val signature=listOf(player.mediaMetadata.title,player.mediaMetadata.artist,player.isPlaying).joinToString("|");if(signature==widgetSignature)return;widgetSignature=signature;val prefs=getSharedPreferences("widget",MODE_PRIVATE);prefs.edit().putString("title",player.mediaMetadata.title?.toString()?:"Sonora").putString("artist",player.mediaMetadata.artist?.toString()?:"").putBoolean("playing",player.isPlaying).apply();MusicWidget.updateAll(this)}
 override fun onDestroy(){persist();destroyed=true;clearCatalogQueue();catalogWorker.shutdownNow();recoverySerial++;uiPrefs.unregisterOnSharedPreferenceChangeListener(replayGainListener);handler.removeCallbacksAndMessages(null);session.release();runCatching{equalizer?.release()};equalizer=null;player.release();io.shutdown();super.onDestroy()}
}
