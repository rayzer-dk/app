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
   val preset=resumePrefs.getInt("equalizer",0)
   val enabled=eq.enabled
   SessionResult(SessionResult.RESULT_SUCCESS,android.os.Bundle().apply{
    putInt("preset",if(enabled)preset else 0)
    putInt("min",range[0].toInt());putInt("max",range[1].toInt())
    putIntArray("freqs",IntArray(n){eq.getCenterFreq(it.toShort())})
    putIntArray("levels",IntArray(n){if(enabled)eq.getBandLevel(it.toShort()).toInt() else 0})
   })
  }.getOrElse{clearEqualizer();SessionResult(SessionError.ERROR_NOT_SUPPORTED)}
 }
 private fun equalizerRequest(args:android.os.Bundle):SessionResult{
  val id=player.audioSessionId
  when(args.getString("action","preset")){
   "state"->return equalizerState(id)
   "preset"->{
    val preset=args.getInt("preset",-1)
    if(preset !in EqualizerPresets.names.indices)return SessionResult(SessionError.ERROR_BAD_VALUE)
    if(!applyEqualizer(id,preset))return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
    resumePrefs.edit().putInt("equalizer",preset).apply()
   }
   "band"->{
    val eq=equalizerFor(id)?:return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
    val band=args.getInt("band",-1);val value=args.getInt("level",Int.MIN_VALUE)
    val n=eq.numberOfBands.toInt();val range=eq.bandLevelRange
    if(n !in 1..32||!EqualizerPresets.validBand(band,n,value,range[0].toInt(),range[1].toInt()))return SessionResult(SessionError.ERROR_BAD_VALUE)
    val saved=runCatching{
     val levels=IntArray(n){if(eq.enabled)eq.getBandLevel(it.toShort()).toInt() else 0}
     levels[band]=value
     for(i in levels.indices)eq.setBandLevel(i.toShort(),levels[i].coerceIn(range[0].toInt(),range[1].toInt()).toShort())
     eq.enabled=true
     check(eq.enabled)
     levels.joinToString(",")
    }.getOrElse{clearEqualizer();return SessionResult(SessionError.ERROR_NOT_SUPPORTED)}
    resumePrefs.edit().putInt("equalizer",EqualizerPresets.MANUAL).putString("equalizer_custom",saved).apply()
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
  val enabled=uiPrefs.getBoolean("track_fade",true)
  val radio=player.currentMediaItem?.mediaId?.startsWith("radio:")==true
  val position=player.currentPosition.coerceAtLeast(0L)
  val duration=player.duration
  val target=(replayGainScale*TrackFade.gain(position,duration,enabled,radio)).coerceIn(0f,1f)
  if(kotlin.math.abs(player.volume-target)>0.001f)player.volume=target
  if(enabled&&!radio&&player.isPlaying){
   val delay=if(duration<2000L)500L else if(position<700L||duration-position<1400L)40L else minOf(500L,(duration-position-1250L).coerceAtLeast(40L))
   handler.postDelayed(fadeTick,delay)
  }
 }
 private val uiPrefs by lazy{getSharedPreferences("ui",MODE_PRIVATE)}
 private val replayGainListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
  if(key=="replay_gain"||key==null)updateReplayGain()
  else if(key=="track_fade")updateFadeSchedule()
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
  val taggedScale=if(enabled&&local)ReplayGain.taggedVolume(tags) else null
  val isSong=item!=null&&!item.mediaId.startsWith("radio:")&&
   (local||scheme=="https"||scheme=="http")
  musicLoudness.setAdaptive(enabled&&isSong&&taggedScale==null,startNewTrack)
  replayGainScale=taggedScale?:1f
  updateFadeSchedule()
 }
 private var widgetSignature=""
 private data class ResumeState(val ids:List<String>,val index:Int,val position:Long)
 private var lastResumeState:ResumeState?=null
 private fun persist(){
  if(!::player.isInitialized||player.mediaItemCount==0)return
  val state=ResumeState((0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId},player.currentMediaItemIndex,player.currentPosition.coerceAtLeast(0))
  if(lastResumeState==state)return
  lastResumeState=state
  val encoded=org.json.JSONArray(state.ids).toString()
  resumePrefs.edit().putString("queue",encoded).putInt("index",state.index).putLong("position",state.position).apply()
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
   val network=scheme=="https"||scheme=="http"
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
    return StreamResolver.resolve(this@PlaybackService,spec)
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
    val transient=PlaybackRecovery.temporary(error?.responseCode,causes.any{it is java.io.InterruptedIOException||it is java.net.SocketException||it is java.net.UnknownHostException})
    val retryAfter=error?.headerFields?.entries?.firstOrNull{it.key.equals("Retry-After",ignoreCase=true)}?.value?.firstOrNull()?.let(AudiusNetwork::retryAfter)
    if(native&&info.errorCount==1&&transient&&(retryAfter?:0L)<=1000L)return maxOf(500L,retryAfter?:0L)
    return C.TIME_UNSET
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
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(result.availableSessionCommands.buildUpon().add(sleepCommand).add(eqCommand).build()).setAvailablePlayerCommands(result.availablePlayerCommands).build()
   }
   override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,customCommand:SessionCommand,args:android.os.Bundle):ListenableFuture<SessionResult>{
    if(controller.packageName!=packageName)return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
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
   override fun onPlaybackResumption(session:MediaSession,controller:MediaSession.ControllerInfo):ListenableFuture<MediaSession.MediaItemsWithStartPosition> = task{
    val arr=org.json.JSONArray(resumePrefs.getString("queue","[]"));val oldIndex=resumePrefs.getInt("index",0);val ids=(0 until arr.length()).map{i->arr.optString(i)};val saved=itemsFor(ids);val tracks=ids.mapIndexedNotNull{i,id->saved[id]?.let{i to it}}
    require(tracks.isNotEmpty()){ "Нет сохранённой очереди" };val index=tracks.indexOfFirst{it.first>=oldIndex}.let{if(it<0)0 else it};val position=if(tracks[index].first==oldIndex)resumePrefs.getLong("position",0).coerceAtLeast(0)else 0L
    MediaSession.MediaItemsWithStartPosition(tracks.map{it.second},index,position)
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
    if(ids!=queueIds){queueIds=ids;recovery.reset();recoverySerial++;exhausted=false}
   }
   override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
    if(!playWhenReady)recoverySerial++
    else if(exhausted){exhausted=false;recovery.reset();recoverySerial++}
   }
   override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
    recoverySerial++
    lastPlayedId=null
    if(mediaItem!=null&&reason in setOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)&&recovery.unavailable(mediaItem.mediaId)){
     val serial=recoverySerial
     handler.post{if(!destroyed&&serial==recoverySerial&&player.currentMediaItem==mediaItem&&player.playWhenReady)skipUnavailable()}
    }
   }
   override fun onIsPlayingChanged(isPlaying:Boolean){
    if(!isPlaying)return
    val id=player.currentMediaItem?.mediaId?:return
    recoverySerial++;recovery.recovered(id);exhausted=false
    if(lastPlayedId!=id){lastPlayedId=id;io.execute{dao.played(id,System.currentTimeMillis())}}
   }
   override fun onEvents(p:Player,events:Player.Events){
    if(events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_TRACKS_CHANGED))
     updateReplayGain(startNewTrack=events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
    else if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_POSITION_DISCONTINUITY,Player.EVENT_TIMELINE_CHANGED))updateFadeSchedule()
    if(events.containsAny(Player.EVENT_TIMELINE_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_POSITION_DISCONTINUITY)||
     (events.contains(Player.EVENT_IS_PLAYING_CHANGED)&&!p.isPlaying)||
     (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)&&p.playbackState==Player.STATE_ENDED))persist()
    if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_MEDIA_METADATA_CHANGED))updateWidget()
   }
  })
 }
 override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaLibrarySession=session
 private fun updateWidget(){val signature=listOf(player.mediaMetadata.title,player.mediaMetadata.artist,player.isPlaying).joinToString("|");if(signature==widgetSignature)return;widgetSignature=signature;val prefs=getSharedPreferences("widget",MODE_PRIVATE);prefs.edit().putString("title",player.mediaMetadata.title?.toString()?:"Sonora").putString("artist",player.mediaMetadata.artist?.toString()?:"").putBoolean("playing",player.isPlaying).apply();MusicWidget.updateAll(this)}
 override fun onDestroy(){destroyed=true;recoverySerial++;uiPrefs.unregisterOnSharedPreferenceChangeListener(replayGainListener);persist();handler.removeCallbacksAndMessages(null);session.release();runCatching{equalizer?.release()};equalizer=null;player.release();io.shutdown();super.onDestroy()}
}
