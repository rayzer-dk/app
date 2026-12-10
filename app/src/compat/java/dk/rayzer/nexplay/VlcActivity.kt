package dk.rayzer.nexplay

import android.app.PictureInPictureParams
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.util.Rational
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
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
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

class VlcActivity : ComponentActivity() {
    private var lib: LibVLC? = null
    private var player: MediaPlayer? = null
    private var mediaFd: ParcelFileDescriptor? = null
    private var failure by mutableStateOf<String?>(null)
    private var pip by mutableStateOf(false)
    private var uiVisible by mutableStateOf(false)
    private val isTv by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }
    private var playing by mutableStateOf(false)
    private var pendingPosition = 0L
    private var ended = false
    private var attached = false
    private var focusHeld = false
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val focus by lazy { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener { change -> if (change < 0) { player?.pause(); playing = false } }
        .build() }
    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && player?.addSlave(IMedia.Slave.Type.Subtitle, uri, true) != true) failure = "Не удалось подключить субтитры"
    }
    private fun playWithFocus(p: MediaPlayer) {
        focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (focusHeld) p.play() else failure = "Звук занят другим приложением"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: run { finish(); return }
        pendingPosition = savedInstanceState?.getLong("position") ?: intent.getLongExtra("position",0L)
        try {
            lib = LibVLC(this, arrayListOf("--no-video-title-show"))
            val core = requireNotNull(lib)
            val p = MediaPlayer(core).also { player = it }
            val media = if (uri.scheme == "content") {
                mediaFd = contentResolver.openFileDescriptor(uri, "r") ?: error("No file descriptor")
                Media(core, requireNotNull(mediaFd).fileDescriptor)
            } else Media(core, uri)
            try {
                media.setHWDecoderEnabled(true, false)
                p.media = media
            } finally { media.release() }
            p.setEventListener { e -> runOnUiThread {
                if (player !== p || isFinishing) return@runOnUiThread
                when(e.type) {
                    MediaPlayer.Event.Playing -> {
                        playing = true; ended = false
                        if (uiVisible && !pip && p.videoTracksCount > 0) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        if (pendingPosition > 0 && p.isSeekable) { p.setTime(pendingPosition); pendingPosition = 0 }
                    }
                    MediaPlayer.Event.SeekableChanged -> if (p.isSeekable && pendingPosition > 0) { p.setTime(pendingPosition); pendingPosition = 0 }
                    MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped, MediaPlayer.Event.EndReached -> {
                        playing = false
                        if (e.type == MediaPlayer.Event.EndReached) ended = true
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    MediaPlayer.Event.EncounteredError -> { playing = false; failure = "LibVLC не смог воспроизвести файл"; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                }
            } }
            intent.getStringExtra("subtitle")?.let { runCatching { p.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(it), true) } }
        } catch (e: Exception) { failure = "Не удалось открыть файл в LibVLC" }
        catch (e: LinkageError) { failure = "LibVLC несовместим с устройством" }
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF91C4FF))) { Screen() } }
    }
    private fun save() {
        val p = player ?: return
        val uri = intent.data ?: return
        if (uri.scheme == "content" && p.length > 0) getSharedPreferences("playback", MODE_PRIVATE).edit()
            .putLong("position:" + uri.toString(), if (ended) 0L else p.time.coerceAtLeast(0L)).apply()
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putLong("position", player?.time?.coerceAtLeast(0L) ?: pendingPosition); super.onSaveInstanceState(outState) }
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
    override fun onStart() { super.onStart(); uiVisible = true }
    override fun onStop() {
        uiVisible = false; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        save()
        if (!isInPictureInPictureMode) {
            player?.pause()
            if (focusHeld) { audio.abandonAudioFocusRequest(focus); focusHeld = false }
        }
        super.onStop()
    }
    override fun onDestroy() {
        if (focusHeld) { audio.abandonAudioFocusRequest(focus); focusHeld = false }
        val p = player; player = null
        runCatching { p?.setEventListener(null) }; runCatching { p?.stop() }; runCatching { if (attached) p?.detachViews() }; attached = false
        runCatching { p?.release() }; runCatching { lib?.release() }; runCatching { mediaFd?.close() }
        super.onDestroy()
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val p = player
        if (isTv && p != null && event.keyCode in TV_MEDIA_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val step = getSharedPreferences("playback", MODE_PRIVATE).getInt("seekSeconds",10)*1000L
                when(event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (playing) p.pause() else playWithFocus(p)
                    KeyEvent.KEYCODE_MEDIA_PLAY -> playWithFocus(p)
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> p.pause()
                    KeyEvent.KEYCODE_MEDIA_STOP -> { p.pause(); if(p.isSeekable) p.setTime(0L) }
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
        val playbackFocus = remember { FocusRequester() }
        LaunchedEffect(tv, pip) { if(tv && !pip) runCatching { playbackFocus.requestFocus() } }
        var position by remember { mutableLongStateOf(0) }
        var length by remember { mutableLongStateOf(0) }
        var seekable by remember { mutableStateOf(false) }
        var drag by remember { mutableStateOf(false) }
        var controls by remember { mutableStateOf(true) }
        var status by remember { mutableStateOf("") }
        var menu by remember { mutableStateOf(false) }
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
        LaunchedEffect(pip) { if (pip) { tracks = 0; menu = false; controls = false } else controls = true }
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Box(if (pip) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
                if (p != null && failure == null) {
                    AndroidView(factory = { ctx -> VLCVideoLayout(ctx).also { layout ->
                        p.attachViews(layout,null,true,false); attached = true; playWithFocus(p)
                    } }, modifier = Modifier.fillMaxSize(), onReset = null, onRelease = {
                        if (attached && player === p) { p.detachViews(); attached = false }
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
                    TextButton(onClick={ tracks=0; runCatching { subtitlePicker.launch(arrayOf("*/*")) }.onFailure { failure = "Файловый менеджер недоступен" } }) { Text("Подключить файл") }
                    TextButton(onClick={ p.setSpuTrack(-1); tracks=0 }) { Text("Выключить") }
                    Text("Задержка: ${delayUs/1000} мс")
                    Row { TextButton(onClick={ val next=delayUs-250000; if(p.setSpuDelay(next)) delayUs=next }) { Text("−250") }
                        TextButton(onClick={ if(p.setSpuDelay(0)) delayUs=0 }) { Text("Сброс") }
                        TextButton(onClick={ val next=delayUs+250000; if(p.setSpuDelay(next)) delayUs=next }) { Text("+250") } }
                }
                val options=if(tracks==1) p.audioTracks else p.spuTracks
                options?.forEach { t -> TextButton(onClick={ if(tracks==1) p.setAudioTrack(t.id) else p.setSpuTrack(t.id); tracks=0 }) { Text(t.name ?: "Дорожка") } }
            } },confirmButton={ TextButton(onClick={ tracks=0 }) { Text("Закрыть") } })
        if (p != null && menu) AlertDialog(onDismissRequest={ menu=false },title={Text("Воспроизведение")},
            text={ Column {
                if (getSharedPreferences("playback", MODE_PRIVATE).getBoolean("pipEnabled", false)) TextButton(onClick = { menu = false; startPip() }) { Text("Картинка в картинке") }
                Text("Скорость: ${speed}x")
                Row { listOf(0.5f,1f,1.5f,2f).forEach { s -> TextButton(onClick={p.rate=s;speed=s}) { Text("${s}x") } } }
            } },confirmButton={ TextButton(onClick={menu=false}){Text("Готово")} })
    }
    private fun clock(ms:Long):String { val s=ms.coerceAtLeast(0L)/1000; return "%d:%02d:%02d".format(s/3600,s/60%60,s%60) }
}
