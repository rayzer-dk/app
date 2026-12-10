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
import org.videolan.libvlc.interfaces.IMedia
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
        if (uri != null && player?.addSlave(IMedia.Slave.Type.Subtitle, uri, true) != true)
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
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF91C4FF))) { Screen() } }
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
        uiVisible = false; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        service?.setVisible(false,isInPictureInPictureMode)
        if(!isInPictureInPictureMode) detachVideo()
        super.onStop()
    }
    override fun onDestroy() {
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
                p.setTime(target); position = target
            }
        }
        fun toggle() { if (p != null) { if (playing) p.pause() else playWithFocus(p) } }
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
        LaunchedEffect(pip) { if (pip) { tracks = 0; menu = false; eqDialog = false; controls = false } else controls = true }
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Box(if (pip) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
                if (p != null && failure == null) {
                    AndroidView(factory = { ctx -> VLCVideoLayout(ctx).also { layout ->
                        videoLayout = layout; attachVideo()
                    } }, modifier = Modifier.fillMaxSize(), onReset = null, onRelease = {
                        detachVideo(); videoLayout = null
                    })
                    if (!pip && !tv) Box(Modifier.fillMaxSize()
                        .pointerInput(p, gestures) {
                            detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { at ->
                                if (gestures) { if (at.x < size.width * 0.35f) seek(-step) else if (at.x > size.width * 0.65f) seek(step) else toggle() }
                            })
                        }
                        .pointerInput(p, gestures) {
                            if (!gestures) return@pointerInput
                            var x = 0f; var y = 0f; var mode = 0; var left = false
                            var start = 0L; var volume = 0; var brightness = 0.5f
                            detectDragGestures(onDragStart = { at ->
                                x = 0f; y = 0f; mode = 0; left = at.x < size.width/2f
                                start = p.time.coerceAtLeast(0L); volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                brightness = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                            }, onDragEnd = { if (mode == 1 && p.isSeekable && drag) p.setTime(position); drag = false },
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
                if (!pip && (controls || tv || failure != null)) {
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xCC111722)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { finish() }) { Text("Назад") }
                        Text(intent.getStringExtra("title") ?: "Видео", color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("LibVLC", color = Color.White)
                    }
                    if (p != null && failure == null) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xDD111722)).padding(8.dp)) {
                        Slider(if(length>0) (position.toFloat()/length).coerceIn(0f,1f) else 0f,
                            { drag=true; position=(it*length).toLong() }, enabled=seekable,
                            onValueChangeFinished={ if(seekable) p.setTime(position); drag=false })
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(clock(position),color=Color.White); Text(clock(length),color=Color.White) }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                            TextButton(onClick={ seek(-step) }) { Text("−${step/1000} с") }
                            Button(onClick={ toggle() }, modifier=Modifier.focusRequester(playbackFocus).tvFocus(tv)) { Text(if(playing) "Пауза" else "Играть") }
                            TextButton(onClick={ seek(step) }) { Text("+${step/1000} с") }
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                            TextButton(onClick={ tracks=1 }) { Text("Звук") }
                            TextButton(onClick={ tracks=2 }) { Text("Субтитры") }
                            TextButton(onClick={ menu=true }) { Text("Ещё") }
                        }
                    }
                }
            }
        }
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
        if (p != null && menu) AlertDialog(onDismissRequest={ menu=false },title={Text("Воспроизведение")},
            text={ Column {
                if (getSharedPreferences("playback", MODE_PRIVATE).getBoolean("pipEnabled", false)) TextButton(onClick = { menu = false; startPip() }) { Text("Картинка в картинке") }
                TextButton(onClick = { menu = false; eqDialog = true }) { Text("Эквалайзер") }
                Text("Скорость: ${speed}x")
                Row { listOf(0.5f,1f,1.5f,2f).forEach { s -> TextButton(onClick={p.rate=s;speed=s}) { Text("${s}x") } } }
            } },confirmButton={ TextButton(onClick={menu=false}){Text("Готово")} })
    }
    private fun clock(ms:Long):String { val s=ms.coerceAtLeast(0L)/1000; return "%d:%02d:%02d".format(s/3600,s/60%60,s%60) }
}
