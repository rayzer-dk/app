package dk.rayzer.nexplay

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var engine: ExoPlayer? = null
    private var source by mutableStateOf<Uri?>(null)
    private var displayName by mutableStateOf("")
    private var subtitle by mutableStateOf<Uri?>(null)
    private var error by mutableStateOf<String?>(null)
    private val prefs by lazy { getSharedPreferences("playback", Context.MODE_PRIVATE) }
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { persist(uri); load(uri) }
    }
    private val openSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = subtitleMime(nameOf(uri))
            if (mime == null) error = "Формат внешних субтитров не поддерживается"
            else { persist(uri); subtitle = uri; source?.let { load(it, uri, true) } }
        }
    }
    private fun persist(uri: Uri) {
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    private fun nameOf(uri: Uri): String =
        runCatching { contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Видео"
    private fun savePosition() {
        val uri = source ?: return
        val p = engine ?: return
        if (p.duration > 0) prefs.edit().putLong("position:" + uri.toString(), if (p.playbackState == Player.STATE_ENDED) 0 else p.currentPosition).apply()
    }
    private fun load(uri: Uri, text: Uri? = null, keepPosition: Boolean = false) {
        val p = engine ?: return
        val position = if (keepPosition) p.currentPosition else { savePosition(); prefs.getLong("position:" + uri.toString(), 0) }
        val autoplay = !keepPosition || p.playWhenReady
        source = uri; subtitle = text; displayName = nameOf(uri); error = null
        val item = MediaItem.Builder().setUri(uri)
        if (text != null) {
            val mime = subtitleMime(nameOf(text)) ?: return
            item.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(text).setMimeType(mime)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
        }
        p.setMediaItem(item.build(), position); p.prepare(); p.playWhenReady = autoplay
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true)).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { error = e.localizedMessage ?: "Ошибка воспроизведения" }
            })
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF91C4FF))) { Screen() } }
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let { load(it) }
        else savedInstanceState?.getString("source")?.let { load(Uri.parse(it), savedInstanceState.getString("subtitle")?.let(Uri::parse)) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let { load(it) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        savePosition()
        outState.putString("source", source?.toString())
        outState.putString("subtitle", subtitle?.toString())
        super.onSaveInstanceState(outState)
    }
    override fun onStop() { savePosition(); engine?.pause(); super.onStop() }
    override fun onDestroy() { engine?.release(); engine = null; super.onDestroy() }

    @Composable private fun Screen() {
        val p = engine ?: return
        var position by remember { mutableLongStateOf(0) }
        var duration by remember { mutableLongStateOf(0) }
        var playing by remember { mutableStateOf(false) }
        var controls by remember { mutableStateOf(true) }
        var locked by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        var dragging by remember { mutableStateOf(false) }
        var tracks by remember { mutableStateOf(p.currentTracks) }
        var selectType by remember { mutableStateOf<Int?>(null) }
        var urlDialog by remember { mutableStateOf(false) }
        var url by remember { mutableStateOf("") }
        var speed by remember { mutableFloatStateOf(1f) }
        var speedMenu by remember { mutableStateOf(false) }
        var controlsEpoch by remember { mutableIntStateOf(0) }
        DisposableEffect(p) {
            val listener = object : Player.Listener {
                override fun onTracksChanged(value: Tracks) { tracks = value }
                override fun onIsPlayingChanged(value: Boolean) { playing = value
                    if (value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                override fun onPlaybackStateChanged(state: Int) { duration = p.duration.coerceAtLeast(0L) }
            }
            p.addListener(listener)
            onDispose { p.removeListener(listener) }
        }
        LaunchedEffect(p, playing, source) {
            if (!dragging) position = p.currentPosition.coerceAtLeast(0L)
            duration = p.duration.coerceAtLeast(0L)
            while (playing) {
                if (!dragging) position = p.currentPosition.coerceAtLeast(0L)
                duration = p.duration.coerceAtLeast(0L); delay(400)
            }
        }
        LaunchedEffect(status) { if (status.isNotEmpty()) { delay(1200); status = "" } }
        LaunchedEffect(controlsEpoch, playing, controls, locked) {
            if (playing && controls && !locked) { delay(4500); controls = false }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101722)) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                if (source == null) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                        Text("NexPlay", style = MaterialTheme.typography.headlineLarge)
                        Text("Лёгкий видеоплеер", color = Color(0xFFB7C7DA))
                        Button(onClick = { openFile.launch(arrayOf("video/*", "audio/*", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) { Text("Открыть файл") }
                        OutlinedButton(onClick = { urlDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Открыть сетевой поток") }
                        Text("0.1.0 · Media3", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = p; useController = false; keepScreenOn = false } },
                            modifier = Modifier.fillMaxSize(), onRelease = { it.player = null })
                        if (!locked) Box(Modifier.fillMaxSize()
                            .pointerInput(p, source) {
                                detectTapGestures(
                                    onTap = { controls = !controls; controlsEpoch++ },
                                    onDoubleTap = { at ->
                                        if (at.x < size.width * 0.35f && p.isCurrentMediaItemSeekable) {
                                            p.seekTo(seekTarget(p.currentPosition, -10000, p.duration)); position = p.currentPosition; status = "−10 с"
                                        } else if (at.x > size.width * 0.65f && p.isCurrentMediaItemSeekable) {
                                            p.seekTo(seekTarget(p.currentPosition, 10000, p.duration)); position = p.currentPosition; status = "+10 с"
                                        } else { if (p.isPlaying) p.pause() else p.play() }
                                    })
                            }
                            .pointerInput(p, source) {
                                var x = 0f; var y = 0f; var mode = 0; var left = false
                                var startPosition = 0L; var startBrightness = 0.5f; var startVolume = 0
                                detectDragGestures(onDragStart = { at ->
                                    x = 0f; y = 0f; mode = 0; left = at.x < size.width / 2f
                                    startPosition = p.currentPosition; startVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    startBrightness = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                                }, onDragEnd = {
                                    if (mode == 1 && p.isCurrentMediaItemSeekable) p.seekTo(position)
                                    dragging = false; controlsEpoch++
                                }, onDragCancel = { dragging = false; position = p.currentPosition }) { change, amount ->
                                    change.consume(); x += amount.x; y += amount.y
                                    if (mode == 0 && (abs(x) > 12 || abs(y) > 12)) mode = if (abs(x) > abs(y)) 1 else 2
                                    if (mode == 1 && p.isCurrentMediaItemSeekable && p.duration > 0) {
                                        dragging = true
                                        position = seekTarget(startPosition, (x / size.width * 120000).toLong(), p.duration)
                                        status = time(position)
                                    } else if (mode == 2 && left) {
                                        val value = (startBrightness - y / size.height).coerceIn(0.02f, 1f)
                                        window.attributes = window.attributes.apply { screenBrightness = value }
                                        status = "Яркость ${(value * 100).roundToInt()}%"
                                    } else if (mode == 2) {
                                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        val value = (startVolume - y / size.height * max).roundToInt().coerceIn(0, max)
                                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                                        status = "Громкость ${if (max > 0) value * 100 / max else 0}%"
                                    }
                                }
                            })
                        if (status.isNotEmpty()) Surface(Modifier.align(Alignment.Center), color = Color(0xCC172236), shape = MaterialTheme.shapes.medium) {
                            Text(status, Modifier.padding(16.dp), color = Color.White)
                        }
                        if (locked) TextButton(onClick = { locked = false; controls = true; controlsEpoch++ }, modifier = Modifier.align(Alignment.TopEnd)) { Text("Разблокировать") }
                        if (controls && !locked) {
                            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xAA111722)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { savePosition(); p.stop(); p.clearMediaItems(); source = null; error = null }) { Text("Назад") }
                                Text(displayName, Modifier.weight(1f), maxLines = 1)
                                TextButton(onClick = { locked = true; controls = false }) { Text("Замок") }
                            }
                            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC111722)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Slider(value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f,1f) else 0f,
                                    onValueChange = { dragging = true; position = (it * duration).toLong(); controlsEpoch++ },
                                    onValueChangeFinished = { if (p.isCurrentMediaItemSeekable) p.seekTo(position); dragging = false; controlsEpoch++ },
                                    enabled = duration > 0 && p.isCurrentMediaItemSeekable)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(time(position)); Text(time(duration)) }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { if(p.isCurrentMediaItemSeekable) { p.seekTo(seekTarget(p.currentPosition,-10000,p.duration)); position = p.currentPosition }; controlsEpoch++ }) { Text("−10 с") }
                                    Button(onClick = { if (p.isPlaying) p.pause() else p.play(); controlsEpoch++ }) { Text(if (playing) "Пауза" else "Играть") }
                                    TextButton(onClick = { if(p.isCurrentMediaItemSeekable) { p.seekTo(seekTarget(p.currentPosition,10000,p.duration)); position = p.currentPosition }; controlsEpoch++ }) { Text("+10 с") }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    TextButton(onClick = { selectType = C.TRACK_TYPE_AUDIO; controlsEpoch++ }) { Text("Звук") }
                                    TextButton(onClick = { selectType = C.TRACK_TYPE_TEXT; controlsEpoch++ }) { Text("Субтитры") }
                                    Box {
                                        TextButton(onClick = { speedMenu = true; controlsEpoch++ }) { Text("${speed}x") }
                                        DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                                                DropdownMenuItem(text = { Text("${s}x") }, onClick = { speed = s; p.setPlaybackSpeed(s); speedMenu = false })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
            }
        }
        if (urlDialog) AlertDialog(onDismissRequest = { urlDialog = false }, title = { Text("Сетевой поток") },
            text = { OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("HTTPS или RTSP") }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                val u = Uri.parse(url.trim())
                if (u.scheme in listOf("https", "rtsp") && !u.host.isNullOrBlank()) { urlDialog = false; load(u) }
            }) { Text("Открыть") } },
            dismissButton = { TextButton(onClick = { urlDialog = false }) { Text("Отмена") } })
        selectType?.let { type ->
            AlertDialog(onDismissRequest = { selectType = null }, title = { Text(if (type == C.TRACK_TYPE_TEXT) "Субтитры" else "Аудиодорожки") },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (type == C.TRACK_TYPE_TEXT) {
                        TextButton(onClick = { selectType = null; openSubtitle.launch(arrayOf("*/*")) }) { Text("Подключить файл") }
                        TextButton(onClick = { p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type,true).clearOverridesOfType(type).build(); selectType = null }) { Text("Выключить") }
                    }
                    TextButton(onClick = { p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type,false).clearOverridesOfType(type).build(); selectType = null }) { Text("Автоматически") }
                    tracks.groups.filter { it.type == type }.forEach { group ->
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            if (group.isTrackSupported(i)) TextButton(onClick = {
                                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type,false)
                                    .clearOverridesOfType(type).addOverride(TrackSelectionOverride(group.mediaTrackGroup,i)).build()
                                selectType = null
                            }) { Text((if(group.isTrackSelected(i)) "✓ " else "") + (format.label ?: format.language ?: "Дорожка ${i+1}")) }
                        }
                    }
                } }, confirmButton = { TextButton(onClick = { selectType = null }) { Text("Закрыть") } })
        }
    }
    private fun time(ms: Long): String {
        val s = ms.coerceAtLeast(0L) / 1000
        return if(s >= 3600) "%d:%02d:%02d".format(s/3600,s/60%60,s%60) else "%d:%02d".format(s/60,s%60)
    }
}
