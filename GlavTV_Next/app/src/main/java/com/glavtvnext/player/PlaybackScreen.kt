package com.glavtvnext.player
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

internal fun playbackTime(ms: Long): String {
    val s = ms.coerceAtLeast(0L)/1000L
    return if(s>=3600) String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60)
    else String.format(Locale.ROOT,"%02d:%02d",s/60,s%60)
}
@Composable
private fun PlayerIcon(icon: Int, label: String, onClick: ()->Unit, modifier: Modifier=Modifier, enabled: Boolean=true, prominent:Boolean=false) {
    var focused by remember { mutableStateOf(false) }
    val accent=Color(0xFFFF8A24)
    IconButton(onClick=onClick,enabled=enabled,modifier=modifier.size(if(prominent)54.dp else 44.dp).onFocusChanged{focused=it.isFocused}.background(if(focused || prominent)accent else Color.Transparent,CircleShape)) {
        Icon(painterResource(icon),contentDescription=label,tint=if(!enabled)Color.Gray else if(focused||prominent)Color(0xFF201006) else Color.White,modifier=Modifier.size(if(prominent)30.dp else 21.dp))
    }
}
@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Playback(video:Video, preferred:String, store:Store,onQuality:(String)->Unit,close:()->Unit,playerChanged:(ExoPlayer?)->Unit,onOfficialFallback:(()->Unit)?=null){
    val context=LocalContext.current
    val player=remember(video.id){ExoPlayer.Builder(context).build()}
    var seekSeconds by remember { mutableIntStateOf(store.get("seekSeconds","10").toIntOrNull()?.coerceIn(5,60) ?: 10) }
    var speed by remember{mutableFloatStateOf(store.get("playerSpeed","1.0").toFloatOrNull()?.coerceIn(.5f,2f) ?: 1f)}
    var tracks by remember{mutableStateOf(Tracks.EMPTY)}
    var actual by remember{mutableStateOf(0)}
    var error by remember{mutableStateOf("")}
    var buffering by remember{mutableStateOf(true)}
    val configuration = LocalConfiguration.current
    val tv = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var full by remember{mutableStateOf(tv || landscape)}
    var zoom by remember{mutableStateOf(store.get("playerZoom","false")=="true")}
    var controls by remember{mutableStateOf(true)}
    var menu by remember{mutableStateOf("")}
    var touchVersion by remember{mutableIntStateOf(0)}
    var position by remember{mutableLongStateOf(store.position(video.id))}
    var duration by remember{mutableLongStateOf(0L)}
    var drag by remember{mutableStateOf<Float?>(null)}
    var seekable by remember{mutableStateOf(false)}
    var live by remember{mutableStateOf(false)}
    var boostActive by remember(player){mutableStateOf(false)}
    var playerAlive by remember(player){mutableStateOf(true)}
    val holdTimeout = androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis
    val rootFocus=remember{FocusRequester()}
    val playFocus=remember{FocusRequester()}
    val activity=context as? android.app.Activity
    val originalOrientation=remember{activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED}
    var forcedRotation by remember{mutableStateOf(false)}
    fun touch(){controls=true;touchVersion++}
    fun togglePlayback(){if(player.playWhenReady)player.pause() else {if(player.playbackState==Player.STATE_ENDED)player.seekTo(0);player.play()};touch()}
    fun seek(delta:Long){if(player.isCurrentMediaItemSeekable){player.seekTo((player.currentPosition+delta).coerceIn(0L,player.duration.takeIf{it>0}?:Long.MAX_VALUE));position=player.currentPosition};touch()}
    fun exitFull(){if(tv){close();return};full=false;if(forcedRotation){activity?.requestedOrientation=originalOrientation;forcedRotation=false};touch()}
    fun toggleFull(){if(full){exitFull();return};full=true;touch();if(!tv && !landscape && configuration.smallestScreenWidthDp<600 && activity!=null){forcedRotation=true;activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE}}
    var isPlaying by remember(player){mutableStateOf(false)}
    var keepAwake by remember(player){mutableStateOf(false)}
    var lastSaved by remember(player){mutableLongStateOf(store.position(video.id))}
    fun savePosition() {
        if (!player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable) {
            val pos = player.currentPosition.coerceAtLeast(0)
            if (pos != lastSaved) { store.position(video.id,pos); lastSaved = pos }
        }
    }
    BackHandler(enabled=full && !tv){exitFull()}
    DisposableEffect(player){
        val listener=object:Player.Listener{
            override fun onTracksChanged(value:Tracks){tracks=value}
            override fun onIsPlayingChanged(value:Boolean){isPlaying=value;if(!value)savePosition()}
            override fun onEvents(p:Player,events:Player.Events){
                buffering=p.playbackState==Player.STATE_BUFFERING
                seekable=p.isCurrentMediaItemSeekable;live=p.isCurrentMediaItemLive;duration=p.duration.coerceAtLeast(0);position=p.currentPosition.coerceAtLeast(0)
                if(p.playbackState==Player.STATE_ENDED)controls=true
                keepAwake=p.playWhenReady && (p.playbackState==Player.STATE_READY || p.playbackState==Player.STATE_BUFFERING)
            }
            override fun onVideoSizeChanged(size:VideoSize){actual=size.height}
            override fun onPlayerError(e:PlaybackException){error=e.errorCodeName;controls=true}
        }
        playerAlive=true;player.addListener(listener);playerChanged(player)
        player.setAudioAttributes(AudioAttributes.DEFAULT,true)
        player.setHandleAudioBecomingNoisy(true)
        val media=MediaItem.Builder().setUri(video.url).apply{val mime=resolveMediaMime(video.mime,video.url);if(mime.isNotBlank() && mediaKind(mime,video.url)!=MediaKind.IMAGE)setMimeType(mime)}.build()
        player.setPlaybackSpeed(speed)
        player.setMediaItem(media);player.seekTo(store.position(video.id));player.prepare();player.playWhenReady=true
        onDispose{playerAlive=false;savePosition();player.removeListener(listener);player.release();playerChanged(null);if(activity!=null&&activity.requestedOrientation!=originalOrientation)activity.requestedOrientation=originalOrientation}
    }
    LaunchedEffect(player,isPlaying){if(isPlaying)while(true){delay(15000);savePosition()}}
    LaunchedEffect(landscape){if(landscape && !tv)full=true}
    LaunchedEffect(player,controls,isPlaying){if(controls){position=player.currentPosition;duration=player.duration.coerceAtLeast(0);while(isPlaying){delay(500);position=player.currentPosition;duration=player.duration.coerceAtLeast(0)}}}
    LaunchedEffect(controls,isPlaying,touchVersion,menu){if(controls&&isPlaying&&menu.isEmpty()){delay(if(tv)6500 else 4200);controls=false}}
    LaunchedEffect(controls,tv,menu){if(tv && menu.isEmpty()){if(controls)playFocus.requestFocus() else rootFocus.requestFocus()}}
    val available=remember(tracks){tracks.groups.filter{it.type==C.TRACK_TYPE_VIDEO}.flatMap{group->(0 until group.length).filter{group.isTrackSupported(it)&&group.getTrackFormat(it).height>0}.map{Triple(group,it,group.getTrackFormat(it).height)}}}
    LaunchedEffect(preferred,tracks){
        applyPreferredHeight(player, tracks, preferred.removeSuffix("p").toIntOrNull())
    }
    val view = LocalView.current
    DisposableEffect(full,view) {
        val window = (context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it,view) }
        if(full) { controller?.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        onDispose { if(full) controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    val heights=remember(available){available.map{it.third}.distinct().sorted()}
    MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFFF8A24),surface=Color(0xFF211A16))){
        Column(Modifier.fillMaxSize().background(Color(0xFF100D0B)).then(if(full)Modifier else Modifier.systemBarsPadding())){
            if(!full)Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                PlayerIcon(R.drawable.p_back,"Назад",close)
                Text(video.title,Modifier.weight(1f).padding(horizontal=8.dp),color=Color.White,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Box((if(full)Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f/9f)).background(Color.Black).focusRequester(rootFocus).onPreviewKeyEvent{e->
                if(e.type!=KeyEventType.KeyDown)false else {
                    val code=e.nativeKeyEvent.keyCode
                    if(code in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)){
                        val wasHidden=!controls;touch();wasHidden
                    }else false
                }
            }.focusable(tv)){
                AndroidView(factory={PlayerView(it).apply{this.player=player;useController=false;keepScreenOn=false;isFocusable=false;isFocusableInTouchMode=false;resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FIT}},update={if(it.player!==player)it.player=player;it.keepScreenOn=keepAwake;it.resizeMode=if(zoom)AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT},onRelease={it.player=null;it.keepScreenOn=false},modifier=Modifier.fillMaxSize())
                if(video.mediaKind()==MediaKind.AUDIO)Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
                    MediaArtwork(videoArtwork(video),video.title,Modifier.size(180.dp),false)
                }
                Box(Modifier.fillMaxSize().pointerInput(player,holdTimeout,seekSeconds){
                    detectTapGestures(
                        onTap={controls=!controls;touchVersion++},
                        onDoubleTap={point->if(point.x<size.width/2f)seek(-seekSeconds*1000L)else seek(seekSeconds*1000L)},
                        onLongPress={},
                        onPress={
                            coroutineScope {
                                var previous: PlaybackParameters? = null
                                val job=launch {
                                    delay(holdTimeout)
                                    if(playerAlive && player.playWhenReady && !player.isCurrentMediaItemLive){
                                        val initial=player.playbackParameters
                                        previous=initial
                                        player.playbackParameters=PlaybackParameters(2f,initial.pitch)
                                        boostActive=true
                                        controls=false
                                    }
                                }
                                try { tryAwaitRelease() }
                                finally {
                                    job.cancel()
                                    if(playerAlive) previous?.let { player.playbackParameters=it }
                                    boostActive=false
                                }
                            }
                        }
                    )
                })
                if(boostActive) Surface(Modifier.align(Alignment.TopCenter).padding(top=16.dp),shape=RoundedCornerShape(20.dp),color=Color.Black.copy(alpha=.65f)){Row(Modifier.padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){Icon(painterResource(R.drawable.p_forward),contentDescription=null,tint=Color(0xFFFF8A24),modifier=Modifier.size(20.dp));Spacer(Modifier.width(6.dp));Text("2×",color=Color.White)}}
                if(buffering && error.isBlank() && !boostActive) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp),color=Color(0xFFFF8A24),strokeWidth=3.dp)
                if(controls){
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha=.78f),.30f to Color.Transparent,.63f to Color.Transparent,1f to Color.Black.copy(alpha=.88f))))
                    if(full)Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                        PlayerIcon(R.drawable.p_back,if(tv)"Назад" else "Выйти из полного экрана",{exitFull()})
                        Spacer(Modifier.weight(1f))
                        if(actual>0) Text("${actual}p",color=Color(0xFFFF8A24),style=MaterialTheme.typography.labelLarge)
                    }
                    Row(Modifier.align(Alignment.Center),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(full)20.dp else 8.dp)){
                        PlayerIcon(R.drawable.p_rewind,"Назад на $seekSeconds секунд",{seek(-seekSeconds*1000L)},enabled=seekable)
                        PlayerIcon(if(isPlaying)R.drawable.p_pause else R.drawable.p_play,if(isPlaying)"Пауза" else "Воспроизвести",{togglePlayback()},Modifier.focusRequester(playFocus),prominent=true)
                        PlayerIcon(R.drawable.p_forward,"Вперёд на $seekSeconds секунд",{seek(seekSeconds*1000L)},enabled=seekable)
                    }
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=10.dp,vertical=2.dp)){
                        if(seekable && duration>0){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                Text(playbackTime(drag?.let{(it*duration).toLong()}?:position),color=Color.White,style=MaterialTheme.typography.labelSmall)
                                Text(playbackTime(duration),color=Color.White,style=MaterialTheme.typography.labelSmall)
                            }
                            val fraction=(position.toDouble()/duration).toFloat().coerceIn(0f,1f)
                            Slider(value=drag?:fraction,onValueChange={drag=it;touch()},onValueChangeFinished={drag?.let{player.seekTo((it*duration).toLong());position=player.currentPosition};drag=null;touch()},modifier=Modifier.fillMaxWidth().height(24.dp),thumb={Box(Modifier.size(10.dp).background(Color(0xFFFF8A24),CircleShape))},track={state->Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha=.25f),CircleShape)){Box(Modifier.fillMaxWidth(state.value.coerceIn(0f,1f)).fillMaxHeight().background(Color(0xFFFF8A24),CircleShape))}})
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            if(live) Text("●",color=Color(0xFFFF8A24),modifier=Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                            TextButton(onClick={menu="quality";touch()},contentPadding=PaddingValues(horizontal=8.dp,vertical=0.dp)){Text(if(actual>0)"${actual}p" else "Авто",color=Color.White,style=MaterialTheme.typography.labelLarge)}
                            PlayerIcon(R.drawable.p_subtitles,"Субтитры",{menu="subtitles";touch()},enabled=tracks.groups.any{it.type==C.TRACK_TYPE_TEXT})
                            TextButton(onClick={menu="speed";touch()},contentPadding=PaddingValues(horizontal=8.dp,vertical=0.dp)){Text("${speed}×",color=Color.White,style=MaterialTheme.typography.labelLarge)}
                            PlayerIcon(R.drawable.p_settings,"Настройки воспроизведения",{menu="settings";touch()})
                            PlayerIcon(if(full)R.drawable.p_min else R.drawable.p_full,if(full)"Свернуть экран" else "Полноэкранный режим",{toggleFull()})
                        }
                    }
                }
                if(error.isNotBlank())Surface(Modifier.align(Alignment.Center).padding(12.dp),shape=RoundedCornerShape(12.dp)){
                    Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally){Text("Не удалось воспроизвести медиа");Text(error,style=MaterialTheme.typography.bodySmall);PlayerIcon(R.drawable.p_retry,"Повторить",{error="";player.prepare();player.play();touch()});if(onOfficialFallback!=null)TextButton(onClick=onOfficialFallback){Text("Официальный плеер")}}
                }
            }
            if(!full)Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text(video.title,color=Color.White,style=MaterialTheme.typography.titleMedium,maxLines=3,overflow=TextOverflow.Ellipsis)
                Text(video.category,color=Color(0xFFFF8A24),style=MaterialTheme.typography.labelLarge)
                val selected=chooseHeight(preferred.removeSuffix("p").toIntOrNull(),heights)
                if(selected!=null&&preferred!="Авто"&&preferred!="${selected}p")Text("Выбранное качество недоступно: ${selected}p",color=Color(0xFFFFCF85),style=MaterialTheme.typography.bodySmall)
                if(video.description.isNotBlank())Text(video.description,color=Color.LightGray,style=MaterialTheme.typography.bodyMedium)

            }
        }
        if(menu.isNotEmpty())AlertDialog(onDismissRequest={menu="";touch()},title={Text(when(menu){"quality"->"Качество видео";"audio"->"Звуковая дорожка";"subtitles"->"Субтитры";"speed"->"Скорость воспроизведения";"seek"->"Шаг перемотки";else->"Настройки плеера"})},text={
            Column(Modifier.heightIn(max=300.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)){
                when(menu){
                    "quality"->{
                        Text("Фактическое: "+if(actual>0)"${actual}p" else "определяется",style=MaterialTheme.typography.bodySmall)
                        if(heights.size<=1)Text("Поставщик передал только одно разрешение. Другие варианты недоступны.",style=MaterialTheme.typography.bodySmall)
                        (listOf("Авто")+heights.map{"${it}p"}).forEach{q->Row(Modifier.fillMaxWidth().clickable{onQuality(q);menu="";touch()},verticalAlignment=Alignment.CenterVertically){RadioButton(selected=if(q=="Авто")preferred=="Авто" else preferred!="Авто" && q=="${chooseHeight(preferred.removeSuffix("p").toIntOrNull(),heights)}p",onClick=null);Text(q,Modifier.padding(12.dp))}}
                    }
                    "speed"->{listOf(.5f,.75f,1f,1.25f,1.5f,1.75f,2f).forEach{v->TextButton(onClick={speed=v;store.set("playerSpeed",v.toString());player.setPlaybackSpeed(v);menu="";touch()}){Text("${v}×"+if(speed==v)" ✓" else "")}}}
                    "seek"->{listOf(5,10,15,20,30,60).forEach{v->TextButton(onClick={seekSeconds=v;store.set("seekSeconds",v.toString());menu="";touch()}){Text("$v сек."+if(seekSeconds==v)" ✓" else "")}}}
                    "audio","subtitles"->{
                        val type=if(menu=="audio")C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
                        TextButton(onClick={player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,type==C.TRACK_TYPE_TEXT).build();menu="";touch()}){Text(if(type==C.TRACK_TYPE_TEXT)"Выключить" else "Автоматически")}
                        tracks.groups.filter{it.type==type}.forEach{group->(0 until group.length).filter{group.isTrackSupported(it)}.forEach{i->
                            val f=group.getTrackFormat(i)
                            TextButton(onClick={player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,false).addOverride(TrackSelectionOverride(group.mediaTrackGroup,listOf(i))).build();menu="";touch()}){Text((f.label?:f.language?:"Дорожка ${i+1}")+if(group.isTrackSelected(i))" ✓" else "")}
                        }}
                    }
                    else->{
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                            PlayerIcon(R.drawable.p_quality,"Качество видео",{menu="quality"})
                            PlayerIcon(R.drawable.p_audio,"Звуковая дорожка",{menu="audio"})
                            PlayerIcon(R.drawable.p_subtitles,"Субтитры",{menu="subtitles"})
                            PlayerIcon(R.drawable.p_aspect,if(zoom)"Вписать видео" else "Заполнить экран",{zoom=!zoom;store.set("playerZoom",zoom.toString());menu="";touch()})
                        }
                        TextButton(onClick={menu="speed"}){Text("Скорость: ${speed}×")}
                        TextButton(onClick={menu="seek"}){Text("Шаг перемотки: $seekSeconds сек.")}
                    }
                }
            }
        },confirmButton={PlayerIcon(R.drawable.p_close,"Закрыть",{menu="";touch()})})
    }
}
