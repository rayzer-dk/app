package dk.rayzer.nexplay

import android.app.PictureInPictureParams
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.util.Rational
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

class VlcActivity : ComponentActivity() {
    private var service by mutableStateOf<VlcPlaybackService?>(null)
    private val player get() = service?.player
    private val playing get() = service?.playing == true
    private var localFailure by mutableStateOf<String?>(null)
    private var failure: String?
        get() = localFailure ?: service?.failure
        set(value) { localFailure = value }
    private var pip by mutableStateOf(false)
    private var uiVisible by mutableStateOf(false)
    private val isTv by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }
    private var bound = false
    private var attached = false
    private var videoLayout: VLCVideoLayout? = null
    private var holdPlayback: MediaPlayer? = null
    private var holdOriginalRate=1f
    private var holdWasPlaying=false
    private fun beginHold(p:MediaPlayer,rate:Float):Boolean {
        if(holdPlayback!=null || failure!=null)return false
        holdPlayback=p;holdOriginalRate=p.rate;holdWasPlaying=playing
        return runCatching {p.rate=validHoldSpeed(rate);if(!holdWasPlaying)service?.play();true}.getOrElse {endHold();false}
    }
    private fun endHold() {
        val p=holdPlayback ?: return
        val rate=holdOriginalRate;val resume=holdWasPlaying
        holdPlayback=null
        runCatching {p.rate=rate;if(!resume&&player===p)service?.pause()}
    }
    private var initialPosition = 0L
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName, binder: android.os.IBinder) {
            val playback = (binder as VlcPlaybackService.LocalBinder).service
            service = playback
            val uri = intent.data ?: run { finish(); return }
            playback.setVisible(uiVisible)
            playback.open(uri,intent.getStringExtra("subtitle")?.let(Uri::parse),intent.getStringExtra("title") ?: "Видео",initialPosition)
        }
        override fun onServiceDisconnected(name: android.content.ComponentName) {
            service = null; attached = false; failure = "Сервис LibVLC отключён"
        }
    }
    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && service?.addSubtitle(uri) != true)
            android.widget.Toast.makeText(this,"Не удалось подключить субтитры",android.widget.Toast.LENGTH_SHORT).show()
    }
    private fun playWithFocus(p: MediaPlayer) { if (p === player) service?.play() }
    private fun attachVideo() {
        val p = player ?: return
        val layout = videoLayout ?: return
        if (!attached) { p.attachViews(layout,null,true,false); attached = true }
        service?.playInitial()
    }
    private fun detachVideo() {
        if (attached) { runCatching { player?.detachViews() }; attached = false }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(intent.data == null) { finish(); return }
        initialPosition = savedInstanceState?.getLong("position") ?: intent.getLongExtra("position",0L)
        bound = bindService(android.content.Intent(this,VlcPlaybackService::class.java),connection,Context.BIND_AUTO_CREATE)
        if(!bound) failure = "Не удалось запустить LibVLC"
        setContent { MaterialTheme(colorScheme = nexColors(true)) { Screen() } }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("position", player?.time?.coerceAtLeast(0L) ?: initialPosition)
        super.onSaveInstanceState(outState)
    }
    private fun startPip() {
        if (isTv || !getSharedPreferences("playback", MODE_PRIVATE).getBoolean("pipEnabled", false) ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) || player == null) return
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
    }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (playing && !isInPictureInPictureMode) startPip() }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig); pip = isInPictureInPictureMode
        if (pip) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    override fun onStart() {
        super.onStart(); uiVisible = true
        service?.setVisible(true); attachVideo()
    }
    override fun onStop() {
        endHold()
        uiVisible = false; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        service?.setVisible(false,isInPictureInPictureMode)
        if(!isInPictureInPictureMode) detachVideo()
        super.onStop()
    }
    override fun onDestroy() {
        endHold()
        detachVideo(); videoLayout = null
        if (isFinishing) service?.closePlayback()
        if (bound) { unbindService(connection); bound = false }
        service = null
        super.onDestroy()
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val p = player
        if (isTv && p != null && event.keyCode in TV_MEDIA_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val step = getSharedPreferences("playback", MODE_PRIVATE).getInt("seekSeconds",10)*1000L
                when(event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (playing) service?.pause() else playWithFocus(p)
                    KeyEvent.KEYCODE_MEDIA_PLAY -> playWithFocus(p)
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> service?.pause()
                    KeyEvent.KEYCODE_MEDIA_STOP -> { service?.pause(); if(p.isSeekable) p.setTime(0L) }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if(p.isSeekable && p.length>0) p.setTime(seekTarget(p.time,step,p.length))
                    KeyEvent.KEYCODE_MEDIA_REWIND -> if(p.isSeekable && p.length>0) p.setTime(seekTarget(p.time,-step,p.length))
                }
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isTv && player != null && keyCode in TV_MEDIA_KEYS) return true
        return super.onKeyUp(keyCode, event)
    }
    @Composable private fun Screen() {
        val p = player
        val tv = isTv
        val playback = service
        LaunchedEffect(playback?.closed) { if(playback?.closed == true) finish() }
        LaunchedEffect(p,playing,uiVisible,pip) {
            if(uiVisible && playing && !pip && (p?.videoTracksCount ?: 0) > 0) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val playbackFocus = remember { FocusRequester() }
        LaunchedEffect(tv, pip, p) { if(tv && !pip && p != null) runCatching { playbackFocus.requestFocus() } }
        var position by remember { mutableLongStateOf(0) }
        var length by remember { mutableLongStateOf(0) }
        var seekable by remember { mutableStateOf(false) }
        var drag by remember { mutableStateOf(false) }
        var controls by remember { mutableStateOf(true) }
        val prefs=remember { getSharedPreferences("playback",MODE_PRIVATE) }
        var controlsEpoch by remember { mutableIntStateOf(0) }
        var fullscreen by remember { mutableStateOf(prefs.getBoolean("fullscreen",true)) }
        var videoMode by remember { mutableStateOf(prefs.getString("videoMode","fit") ?: "fit") }
        var aspectDialog by remember { mutableStateOf(false) }
        var orientationDialog by remember { mutableStateOf(false) }
        var decoderDialog by remember { mutableStateOf(false) }
        var orientation by remember { mutableStateOf(prefs.getString("playerOrientation","auto") ?: "auto") }
        var decoder by remember { mutableStateOf(prefs.getString("vlcDecoder","auto") ?: "auto") }
        var backgroundEnabled by remember { mutableStateOf(prefs.getBoolean("backgroundEnabled",false)) }
        var pipEnabled by remember { mutableStateOf(prefs.getBoolean("pipEnabled",false)) }
        LaunchedEffect(orientation,tv,pip) {if(!tv&&!pip)applyOrientation(this@VlcActivity,orientation)}
        var locked by remember { mutableStateOf(false) }
        var holding by remember { mutableStateOf(false) }
        var holdSpeed by remember { mutableFloatStateOf(validHoldSpeed(prefs.getFloat("holdSpeed",2f))) }
        LaunchedEffect(uiVisible,pip,p) {if(!uiVisible||pip||p==null){endHold();holding=false}}
        DisposableEffect(p) {onDispose{endHold()}}
        LaunchedEffect(fullscreen,uiVisible,pip) {if(uiVisible)setImmersive(this@VlcActivity,fullscreen&&!pip)}
        LaunchedEffect(p,videoMode,uiVisible,playing,pip) {
            if(p!=null&&uiVisible) p.setVideoScale(when(if(pip)"fit" else videoMode) {
                "zoom" -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                "stretch" -> MediaPlayer.ScaleType.SURFACE_FILL
                else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            })
        }
        var status by remember { mutableStateOf("") }
        var menu by remember { mutableStateOf(false) }
        var eqDialog by remember { mutableStateOf(false) }
        var tracks by remember { mutableStateOf(0) }
        var delayUs by remember { mutableLongStateOf(0) }
        var speed by remember { mutableFloatStateOf(1f) }
        val step = remember { getSharedPreferences("playback", MODE_PRIVATE).getInt("seekSeconds", 10) * 1000L }
        val gestures = remember { getSharedPreferences("playback", MODE_PRIVATE).getBoolean("gestures", true) }
        fun seek(delta: Long) {
            if (p != null && p.isSeekable && p.length > 0) {
                val target = seekTarget(p.time.coerceAtLeast(0L), delta, p.length)
                p.setTime(target); position = target; status=clock(target);controlsEpoch++
            }
        }
        fun toggle() { if (p != null) { if (playing) service?.pause() else playWithFocus(p);controlsEpoch++ } }
        LaunchedEffect(p, playing, controls, uiVisible, pip) {
            if (p != null) {
                do {
                    if (!drag) position = p.time.coerceAtLeast(0L)
                    length = p.length.coerceAtLeast(0L); seekable = p.isSeekable
                    if (playing && shouldPollProgress(uiVisible, controls || tv, pip)) delay(500)
                } while (playing && shouldPollProgress(uiVisible, controls || tv, pip))
            }
        }
        LaunchedEffect(status) { if (status.isNotEmpty()) { delay(1200); status = "" } }
        LaunchedEffect(controlsEpoch,playing,controls,uiVisible,pip,tv,locked,drag,menu,tracks,eqDialog,aspectDialog,holding,orientationDialog,decoderDialog) {
            if(playing&&controls&&uiVisible&&!pip&&!tv&&!locked&&!drag&&!menu&&tracks==0&&!eqDialog&&!aspectDialog&&!orientationDialog&&!decoderDialog&&!holding){delay(3000);controls=false}
        }
        LaunchedEffect(pip) { if (pip) { tracks = 0; menu = false; eqDialog = false; aspectDialog=false;orientationDialog=false;decoderDialog=false;holding=false;endHold();controls = false } else {controls = true;controlsEpoch++} }
        androidx.activity.compose.BackHandler(locked){locked=false;controls=true;controlsEpoch++}
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Box(if (pip || fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
                if (p != null && failure == null) {
                    key(p) { AndroidView(factory = { ctx -> VLCVideoLayout(ctx).also { layout ->
                        videoLayout = layout; attachVideo();p.setVideoScale(when(videoMode){"zoom"->MediaPlayer.ScaleType.SURFACE_FIT_SCREEN;"stretch"->MediaPlayer.ScaleType.SURFACE_FILL;else->MediaPlayer.ScaleType.SURFACE_BEST_FIT})
                    } }, modifier = Modifier.fillMaxSize(), onReset = null, onRelease = {
                        if(videoLayout===it){detachVideo();videoLayout=null}
                    }) }
                    if (!pip && !tv && !locked) Box(Modifier.fillMaxSize()
                        .playerTaps(gestures,true,onTap={controls=!controls;controlsEpoch++},
                            onDouble={side->if(side==0)toggle()else seek(side*step)},
                            onHold={if(beginHold(p,holdSpeed)){holding=true;controls=false;status=""}},onHoldEnd={if(holding){endHold();holding=false;controlsEpoch++}})
                        .pointerInput(p, gestures) {
                            if (!gestures) return@pointerInput
                            var x = 0f; var y = 0f; var mode = 0; var left = false
                            var start = 0L; var volume = 0; var brightness = 0.5f
                            detectDragGestures(onDragStart = { at ->
                                x = 0f; y = 0f; mode = 0; left = at.x < size.width/2f
                                start = p.time.coerceAtLeast(0L); volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                brightness = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                            }, onDragEnd = { if (mode == 1 && p.isSeekable && drag) p.setTime(position); drag = false;controlsEpoch++ },
                                onDragCancel = { drag = false; position = p.time.coerceAtLeast(0L) }) { change, amount ->
                                change.consume(); x += amount.x; y += amount.y
                                if (mode == 0 && (abs(x)>12 || abs(y)>12)) mode = if(abs(x)>abs(y)) 1 else 2
                                if (mode == 1 && p.isSeekable && p.length > 0) { drag = true; position = seekTarget(start,(x/size.width*120000).toLong(),p.length); status = clock(position) }
                                else if (mode == 2 && left) { val b = (brightness-y/size.height).coerceIn(0.02f,1f); window.attributes = window.attributes.apply { screenBrightness=b }; status = "Яркость ${(b*100).roundToInt()}%" }
                                else if (mode == 2) { val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); val v = (volume-y/size.height*max).roundToInt().coerceIn(0,max)
                                    audio.setStreamVolume(AudioManager.STREAM_MUSIC,v,0); status = "Громкость ${if(max>0) v*100/max else 0}%" }
                            }
                        })
                }
                if (p == null && failure == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.Center).padding(20.dp)) }
                if (!pip && status.isNotEmpty()) Text(status, color = Color.White, modifier = Modifier.align(Alignment.Center).background(Color(0xCC182238)).padding(16.dp))
                if(!pip && locked) GlassButton(Glyph.UNLOCK,"Разблокировать",{locked=false;controls=true;controlsEpoch++},modifier=Modifier.align(Alignment.TopEnd).padding(12.dp))
                if(!pip && holding) HoldSpeedIndicator(holdSpeed,Modifier.align(Alignment.TopCenter).padding(top=24.dp))
                if (!pip && !locked && !holding && (controls || tv || failure != null)) {
                    PlayerTop(intent.getStringExtra("title") ?: "Видео",{finish()},{menu=true;controlsEpoch++},Modifier.align(Alignment.TopCenter).padding(6.dp).fillMaxWidth(),tv,onSettings={menu=true;controlsEpoch++})
                    if(p!=null&&failure==null) {
                        if(!drag&&status.isEmpty()) PlayerCenter(playing,(step/1000).toInt(),seekable,::seek,::toggle,Modifier.align(Alignment.Center),tv,Modifier.focusRequester(playbackFocus))
                        Column(Modifier.align(Alignment.BottomCenter).padding(6.dp).widthIn(max=680.dp).fillMaxWidth().glassPanel().padding(horizontal=8.dp,vertical=2.dp)) {
                            NexSlider(if(length>0)position.toFloat()/length else 0f,{drag=true;position=(it*length).toLong()},
                                {if(seekable)p.setTime(position);drag=false;controlsEpoch++},seekable,Modifier.fillMaxWidth(),compact=true)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(clock(position),color=Color.White,style=MaterialTheme.typography.labelSmall);Text(clock(length),color=Color.White,style=MaterialTheme.typography.labelSmall)}
                            PlayerToolRow {
                                GlassButton(Glyph.SOUND,"Аудиодорожки",{tracks=1},tv=tv,diameter=40.dp,bare=true)
                                GlassButton(Glyph.CC,"Субтитры",{tracks=2},tv=tv,diameter=40.dp,bare=true)
                                GlassButton(Glyph.SPEED,"Скорость и эквалайзер",{menu=true},tv=tv,diameter=40.dp,bare=true)
                                if(!tv)GlassButton(Glyph.ROTATE,"Поворот экрана",{orientationDialog=true;controlsEpoch++},diameter=40.dp,bare=true)
                                GlassButton(Glyph.DECODER,"Декодер",{decoderDialog=true;controlsEpoch++},selected=decoder!="auto",tv=tv,diameter=40.dp,bare=true)
                                GlassButton(Glyph.ASPECT,"Масштаб видео",{aspectDialog=true},tv=tv,diameter=40.dp,bare=true)
                                GlassButton(if(fullscreen)Glyph.EXIT_FULL else Glyph.FULL,"Полноэкранный режим",{fullscreen=!fullscreen;prefs.edit().putBoolean("fullscreen",fullscreen).apply();controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                            }
                        }
                    }
                }
            }
        }
        if(orientationDialog) PlayerChoiceDialog("Ориентация экрана",orientation,orientationChoices,{orientation=it;prefs.edit().putString("playerOrientation",it).apply()},{orientationDialog=false;controlsEpoch++})
        if(decoderDialog) PlayerChoiceDialog("Декодер LibVLC",decoder,vlcDecoderChoices,{mode->
            if(mode!=decoder){endHold();holding=false;detachVideo();videoLayout=null;decoder=mode;playback?.changeDecoder(mode)}
        },{decoderDialog=false;controlsEpoch++},description="HW+ использует прямой вывод аппаратного декодера. HW отключает прямой вывод. SW отключает аппаратное ускорение.")
        if(aspectDialog) VideoModeDialog(videoMode,{videoMode=it;prefs.edit().putString("videoMode",it).apply()},{aspectDialog=false;controlsEpoch++},extended=false)
        if (p != null && tracks != 0) AlertDialog(onDismissRequest={ tracks=0 },
            title={ Text(if(tracks==1) "Аудиодорожки" else "Субтитры") },
            text={ Column(Modifier.verticalScroll(rememberScrollState())) {
                if(tracks==2) {
                    TextButton(onClick={ tracks=0; runCatching { subtitlePicker.launch(arrayOf("*/*")) }.onFailure { android.widget.Toast.makeText(this@VlcActivity,"Файловый менеджер недоступен",android.widget.Toast.LENGTH_SHORT).show() } }) { Text("Подключить файл") }
                    TextButton(onClick={ p.setSpuTrack(-1); tracks=0 }) { Text("Выключить") }
                    Text("Задержка: ${delayUs/1000} мс")
                    Row { TextButton(onClick={ val next=delayUs-250000; if(p.setSpuDelay(next)) delayUs=next }) { Text("−250") }
                        TextButton(onClick={ if(p.setSpuDelay(0)) delayUs=0 }) { Text("Сброс") }
                        TextButton(onClick={ val next=delayUs+250000; if(p.setSpuDelay(next)) delayUs=next }) { Text("+250") } }
                }
                val options=if(tracks==1) p.audioTracks else p.spuTracks
                options?.forEach { t -> TextButton(onClick={ if(tracks==1) p.setAudioTrack(t.id) else p.setSpuTrack(t.id); tracks=0 }) { Text(t.name ?: "Дорожка") } }
            } },confirmButton={ TextButton(onClick={ tracks=0 }) { Text("Закрыть") } })
        if (eqDialog && playback != null) VlcEqualizerDialog(playback.equalizer) { eqDialog = false }
        if (p != null && menu) AlertDialog(onDismissRequest={ menu=false },title={Text("Настройки воспроизведения")},
            containerColor=Color(0xED30241D), text={ Column(Modifier.verticalScroll(rememberScrollState())) {
                if(!tv)TextButton(onClick={menu=false;locked=true;controls=false}){Text("Заблокировать")}
                SettingLabel(Glyph.SPEED,"Скорость при удержании",subtitle="С любой стороны экрана")
                SettingChoices(holdSpeedOptions.map{it.toString() to speedLabel(it)},holdSpeed.toString()){value->holdSpeed=validHoldSpeed(value.toFloat());prefs.edit().putFloat("holdSpeed",holdSpeed).apply()}
                TextButton(onClick={menu=false;aspectDialog=true}) {Text("Масштаб видео")}
                TextButton(onClick={menu=false;decoderDialog=true}) {Text("Декодер")}
                if(!tv) {
                    TextButton(onClick={menu=false;orientationDialog=true}) {Text("Ориентация экрана")}
                    Row(verticalAlignment=Alignment.CenterVertically){SettingLabel(Glyph.HEADPHONES,"Фоновое воспроизведение",Modifier.weight(1f));Switch(backgroundEnabled,{backgroundEnabled=it;prefs.edit().putBoolean("backgroundEnabled",it).apply();playback?.refreshBackgroundPreference()})}
                    Row(verticalAlignment=Alignment.CenterVertically){SettingLabel(Glyph.PIP,"Картинка в картинке",Modifier.weight(1f));Switch(pipEnabled,{pipEnabled=it;prefs.edit().putBoolean("pipEnabled",it).apply()},enabled=packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))}
                }
                if (getSharedPreferences("playback", MODE_PRIVATE).getBoolean("pipEnabled", false)) TextButton(onClick = { menu = false; startPip() }) { Text("Картинка в картинке") }
                TextButton(onClick = { menu = false; eqDialog = true }) { Text("Эквалайзер") }
                Text("Скорость: ${speed}x")
                Row { listOf(0.5f,1f,1.5f,2f).forEach { s -> TextButton(onClick={p.rate=s;speed=s}) { Text("${s}x") } } }
            } },confirmButton={ TextButton(onClick={menu=false}){Text("Готово")} })
    }
    private fun clock(ms:Long):String { val s=ms.coerceAtLeast(0L)/1000; return "%d:%02d:%02d".format(s/3600,s/60%60,s%60) }
}
