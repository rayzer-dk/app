package dk.rayzer.nexplay

import android.app.PictureInPictureParams
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.Rational
import android.content.Context
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Build
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.Bitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var engine: ExoPlayer? by mutableStateOf(null)
    private var audioEqualizer: PlaybackEqualizer? by mutableStateOf(null)
    private var bound = false
    private var uiVisible by mutableStateOf(false)
    private var suspended = false
    private val isTv by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }
    private var pendingOpen: Uri? = null
    private var restoreSubtitle: Uri? = null
    private var restorePaused = false
    private var holdPlayback: ExoPlayer? = null
    private var holdOriginalParameters: PlaybackParameters? = null
    private var holdWasPlaying = false
    private fun beginHold(p:ExoPlayer,rate:Float):Boolean {
        if(holdPlayback!=null || p.currentMediaItem==null || p.playbackState==Player.STATE_ENDED || p.playbackState==Player.STATE_IDLE)return false
        holdPlayback=p;holdOriginalParameters=p.playbackParameters;holdWasPlaying=p.playWhenReady
        return runCatching {p.setPlaybackSpeed(validHoldSpeed(rate));p.play();true}.getOrElse {endHold();false}
    }
    private fun endHold() {
        val p=holdPlayback ?: return
        val original=holdOriginalParameters
        val resume=holdWasPlaying
        holdPlayback=null;holdOriginalParameters=null
        runCatching {if(original!=null)p.playbackParameters=original;if(!resume)p.pause()}
    }
    private var pickerActive = false
    private var pendingFresh = false
    private val playerListener = object : Player.Listener {
        override fun onPlayerError(e: PlaybackException) {
            error = "Ошибка воспроизведения: " + e.errorCodeName
            val failed = source
            if (CompatibilityEngine.available && prefs.getString("media3Decoder","auto") != "sw" && prefs.getBoolean("autoCompat", true) && e.errorCode in setOf(
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)) {
                window.decorView.post { if (failed != null && source == failed && uiVisible && !isFinishing && !pip) switchEngine() }
            }
        }
        override fun onVideoSizeChanged(videoSize: VideoSize) { updatePipParams(); updateScreenAwake() }
        override fun onIsPlayingChanged(isPlaying: Boolean) { updatePipParams(); updateScreenAwake() }
        override fun onTracksChanged(tracks: Tracks) { updateScreenAwake() }
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val local = binder as PlaybackService.LocalBinder
            val p = local.player
            audioEqualizer = local.equalizer
            engine = p
            p.addListener(playerListener)
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
            if (pendingOpen != null) drainPendingOpen()
            else if (p.currentMediaItem != null) restoreFromPlayer(p)
            updatePipParams(); updateScreenAwake()
        }
        override fun onServiceDisconnected(name: ComponentName) { engine = null; audioEqualizer = null; error = "Сервис воспроизведения отключён" }
    }
    private fun updateScreenAwake() {
        val p = engine
        val video = p?.currentTracks?.groups?.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } == true
        if (uiVisible && p?.isPlaying == true && video && !pip)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    private fun launchPicker(message:String, launch:()->Unit) {
        if(pickerActive) return
        pickerActive=true;error=null
        runCatching { launch() }.onFailure { pickerActive=false;error=message }
    }
    private fun pickMedia() = launchPicker("На устройстве нет файлового менеджера. Можно открыть сетевой поток.") {
        openFile.launch(arrayOf("video/*","audio/*","application/octet-stream"))
    }
    private fun pickFolder() = launchPicker("Выбор папки недоступен на этом устройстве.") { openFolder.launch(folderUri) }
    private fun pickSubtitle() = launchPicker("Нет доступного файлового менеджера.") { openSubtitle.launch(arrayOf("*/*")) }

    // ActivityResult may be delivered during the START transition, before the service
    // binder is available. Do not lose the selected URI in either callback order.
    private fun requestOpen(uri:Uri,text:Uri?=null,paused:Boolean=false) {
        pendingOpen=uri;restoreSubtitle=text;restorePaused=paused;pendingFresh=true
        error=null
        if(uiVisible) { connectPlayback();drainPendingOpen() }
    }
    private fun drainPendingOpen() {
        val p=engine ?: return
        if(!uiVisible) return
        val uri=pendingOpen ?: return
        val text=restoreSubtitle
        val paused=restorePaused
        val fresh=pendingFresh
        pendingOpen=null;restoreSubtitle=null;restorePaused=false;pendingFresh=false
        if(!fresh && uri==p.currentMediaItem?.localConfiguration?.uri) restoreFromPlayer(p)
        else load(uri,text,autoplayOverride=if(paused)false else null)
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val p = engine
        if (source != null && p != null && isTv && event.keyCode in TV_MEDIA_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND)) {
                val step = prefs.getInt("seekSeconds", 10) * 1000L
                when(event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (p.playWhenReady) p.pause() else p.play()
                    KeyEvent.KEYCODE_MEDIA_PLAY -> p.play()
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> p.pause()
                    KeyEvent.KEYCODE_MEDIA_STOP -> { p.pause(); if (p.isCurrentMediaItemSeekable) p.seekTo(0) }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (p.isCurrentMediaItemSeekable && p.duration > 0) p.seekTo(seekTarget(p.currentPosition, step, p.duration))
                    KeyEvent.KEYCODE_MEDIA_REWIND -> if (p.isCurrentMediaItemSeekable && p.duration > 0) p.seekTo(seekTarget(p.currentPosition, -step, p.duration))
                }
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (source != null && engine != null && isTv && keyCode in TV_MEDIA_KEYS) return true
        return super.onKeyUp(keyCode, event)
    }
    private fun restoreFromPlayer(p: ExoPlayer) {
        val item = p.currentMediaItem ?: return
        val config = item.localConfiguration ?: return
        source = config.uri
        subtitle = config.subtitleConfigurations.firstOrNull()?.uri
        displayName = item.mediaMetadata.title?.toString() ?: nameOf(config.uri)
    }
    private var source by mutableStateOf<Uri?>(null)
    private var displayName by mutableStateOf("")
    private var subtitle by mutableStateOf<Uri?>(null)
    private var error by mutableStateOf<String?>(null)
    private var themeMode by mutableStateOf("system")
    private var recent by mutableStateOf<List<Uri>>(emptyList())
    private val prefs by lazy { getSharedPreferences("playback", Context.MODE_PRIVATE) }
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var folderUri by mutableStateOf<Uri?>(null)
    private var deviceLibrary by mutableStateOf(false)
    private var mediaPermissionEpoch by mutableIntStateOf(0)
    private val requestMediaAccess = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        deviceLibrary = hasMediaPermission(false) || hasMediaPermission(true)
        if (!deviceLibrary) error = "Доступ к видео и музыке не разрешён. Можно выбрать папку вручную."
        mediaPermissionEpoch++
    }
    private fun openDeviceLibrary() {
        if (hasMediaPermission(false) || hasMediaPermission(true)) { deviceLibrary = true; mediaPermissionEpoch++ }
        else requestMediaAccess.launch(mediaPermissions())
    }
    private var pip by mutableStateOf(false)
    private val openFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickerActive=false
        if (uri != null) {
            persist(uri)
            if (contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) {
                folderUri = uri
                prefs.edit().putString("folder", uri.toString()).apply()
            } else error = "Не удалось сохранить доступ к папке"
        }
    }
    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickerActive=false
        if (uri != null) { persist(uri); requestOpen(uri) }
    }
    private val openSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickerActive=false
        if (uri != null) {
            val mime = subtitleMime(nameOf(uri))
            if (mime == null) error = "Формат внешних субтитров не поддерживается"
            else { persist(uri); subtitle = uri; source?.let { load(it, uri, true) } }
        }
    }
    private fun canReadPersistently(uri: Uri): Boolean =
        canReadIndexed(uri) || contentResolver.persistedUriPermissions.any {
            it.isReadPermission && (it.uri == uri || runCatching {
                android.provider.DocumentsContract.isTreeUri(it.uri) &&
                    android.provider.DocumentsContract.isTreeUri(uri) &&
                    it.uri.authority == uri.authority &&
                    android.provider.DocumentsContract.getTreeDocumentId(it.uri) == android.provider.DocumentsContract.getTreeDocumentId(uri)
            }.getOrDefault(false))
        }
    private fun rememberRecent(uri: Uri) {
        if (uri.scheme != "content" || !canReadPersistently(uri)) return
        recent = (listOf(uri) + recent.filter { it != uri }).take(20)
        prefs.edit().putString("recent", recent.joinToString("\n")).apply()
    }
    private fun persist(uri: Uri) {
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    private fun nameOf(uri: Uri): String =
        if (uri.scheme != "content") uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Сетевой поток"
        else runCatching { contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Видео"
    private fun savePosition() {
        val uri = source ?: return
        val p = engine ?: return
        if (uri.scheme == "content" && p.duration > 0) prefs.edit().putLong("position:" + uri.toString(), if (p.playbackState == Player.STATE_ENDED) 0 else p.currentPosition).apply()
    }
    private fun switchEngine() {
        endHold()
        val uri = source ?: return
        val p = engine ?: return
        if (!CompatibilityEngine.available || pip || isFinishing) return
        val position = p.currentPosition.coerceAtLeast(0L)
        val text = subtitle
        val title = displayName
        savePosition()
        p.stop(); p.clearMediaItems()
        source = null; subtitle = null; error = null
        window.attributes = window.attributes.apply { screenBrightness = -1f }
        runCatching { CompatibilityEngine.open(this, uri, text, title, position) }.onFailure {
            load(uri, text)
            error = "Не удалось открыть резервный движок"
        }
    }
    private fun load(uri: Uri, text: Uri? = null, keepPosition: Boolean = false, autoplayOverride: Boolean? = null) {
        val p = engine ?: run { requestOpen(uri,text,autoplayOverride==false);return }
        val position = if (keepPosition) p.currentPosition else { savePosition(); if (uri.scheme == "content") prefs.getLong("position:" + uri.toString(), 0) else 0L }
        val autoplay = autoplayOverride ?: (!keepPosition || p.playWhenReady)
        suspended = false
        source = uri; subtitle = text; displayName = nameOf(uri); error = null
        if (!keepPosition) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).clearOverridesOfType(C.TRACK_TYPE_TEXT).clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
            rememberRecent(uri)
        }
        val item = MediaItem.Builder().setUri(uri).setMediaMetadata(MediaMetadata.Builder().setTitle(displayName).build())
        if (text != null) {
            val mime = subtitleMime(nameOf(text))
            if(mime!=null) {
                item.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(text).setMimeType(mime)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
                p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
            } else { subtitle=null;error="Формат субтитров не поддерживается. Видео открывается без них." }
        }
        runCatching {
            p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,false).build()
            p.setMediaItem(item.build(),position);p.playWhenReady=autoplay;p.prepare()
        }.onFailure { error="Не удалось открыть выбранный файл. Проверьте доступ к файлу или попробуйте другой декодер." }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeMode = prefs.getString("theme", "system") ?: "system"
        folderUri = prefs.getString("folder", null)?.let(Uri::parse)?.takeIf { canReadPersistently(it) }
        recent = prefs.getString("recent", "").orEmpty().lineSequence().filter { it.isNotBlank() }.map { Uri.parse(it) }.filter { uri -> canReadPersistently(uri) }.take(20).toList()
        setContent {
            val dark = themeMode == "dark" || (themeMode == "system" && isSystemInDarkTheme())
            MaterialTheme(colorScheme = nexColors(dark)) {
                if (engine == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (error == null) CircularProgressIndicator() else Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(24.dp)) {Text(error ?: "");TextButton(onClick={error=null;connectPlayback()}){Text("Повторить")}}
                } else Screen()
            }
        }
        pendingOpen = savedInstanceState?.getString("source")?.let(Uri::parse) ?: if(intent.action==Intent.ACTION_VIEW)intent.data else null
        restoreSubtitle = savedInstanceState?.getString("subtitle")?.let(Uri::parse)
        pendingFresh=savedInstanceState?.getBoolean("pendingFresh",false) ?: (intent.action==Intent.ACTION_VIEW)
        restorePaused = savedInstanceState != null && !pendingFresh
        pickerActive=savedInstanceState?.getBoolean("pickerActive",false) ?: false
        connectPlayback()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let { requestOpen(it) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        savePosition()
        outState.putString("source",(pendingOpen ?: source)?.toString())
        outState.putString("subtitle",(if(pendingOpen!=null)restoreSubtitle else subtitle)?.toString())
        outState.putBoolean("pendingFresh",pendingFresh)
        outState.putBoolean("pickerActive",pickerActive)
        super.onSaveInstanceState(outState)
    }
    private fun pipParams(): PictureInPictureParams? {
        val p = engine ?: return null
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) || p.videoSize.width <= 0 || p.videoSize.height <= 0) return null
        val ratio = (p.videoSize.width.toFloat() / p.videoSize.height).coerceIn(1f / 2.39f, 2.39f)
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(false)
        return builder.build()
    }
    private fun updatePipParams() { pipParams()?.let { runCatching { setPictureInPictureParams(it) } } }
    private fun startPip() {
        if (isTv || !prefs.getBoolean("pipEnabled", false)) return
        val params = pipParams() ?: return
        runCatching { enterPictureInPictureMode(params) }.onFailure { error = "Режим картинка в картинке недоступен" }
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!pickerActive && engine?.isPlaying == true && source != null && !isInPictureInPictureMode) startPip()
    }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
        updateScreenAwake()
    }
    override fun onStart() {
        super.onStart(); uiVisible = true
        connectPlayback()
        engine?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
            if (suspended && p.currentMediaItem != null) { suspended = false; p.prepare() }
        }
        drainPendingOpen()
        updateScreenAwake()
    }
    override fun onStop() {
        endHold()
        uiVisible = false; savePosition()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isInPictureInPictureMode) engine?.let { p ->
            if (!isTv && prefs.getBoolean("backgroundEnabled", false) && p.playWhenReady && p.playbackState != Player.STATE_ENDED) {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            } else {
                p.pause()
                if (p.currentMediaItem != null && p.playbackState != Player.STATE_IDLE) { p.stop(); suspended = true }
            }
        }
        if (!isInPictureInPictureMode && !pickerActive && source == null && pendingOpen == null) releaseBinding()
        super.onStop()
    }
    private fun connectPlayback() {
        if (bound) return
        bound = bindService(Intent(this, PlaybackService::class.java).setAction(PlaybackService.LOCAL_BIND), connection, Context.BIND_AUTO_CREATE)
        if (!bound) error = "Не удалось подключить сервис воспроизведения"
    }
    private fun releaseBinding() {
        endHold()
        engine?.removeListener(playerListener)
        if (bound) { unbindService(connection); bound = false }
        engine = null; audioEqualizer = null
    }
    override fun onDestroy() {
        releaseBinding()
        super.onDestroy()
    }

    @Composable private fun Screen() {
        val p = engine ?: return
        val tv = isTv
        val screenWidth = LocalConfiguration.current.screenWidthDp
        val homePadding = if (tv) 48.dp else if (screenWidth >= 600) 32.dp else 20.dp
        val firstFocus = remember { FocusRequester() }
        val playbackFocus = remember { FocusRequester() }
        var position by remember { mutableLongStateOf(0) }
        var duration by remember { mutableLongStateOf(0) }
        var playing by remember(p) { mutableStateOf(p.isPlaying) }
        var controls by remember { mutableStateOf(true) }
        var locked by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        var dragging by remember { mutableStateOf(false) }
        var tracks by remember { mutableStateOf(p.currentTracks) }
        var selectType by remember { mutableStateOf<Int?>(null) }
        var urlDialog by remember { mutableStateOf(false) }
        var url by remember { mutableStateOf("") }
        var networkError by remember { mutableStateOf<String?>(null) }
        var networkCache by remember { mutableIntStateOf(prefs.getInt("vlcNetworkCache",1000)) }
        var speed by remember { mutableFloatStateOf(1f) }
        var speedMenu by remember { mutableStateOf(false) }
        var controlsEpoch by remember { mutableIntStateOf(0) }
        var settings by remember { mutableStateOf(false) }
        var captionSize by remember { mutableFloatStateOf(prefs.getFloat("captionSize", 0.0533f)) }
        var captionYellow by remember { mutableStateOf(prefs.getBoolean("captionYellow", false)) }
        var captionBackground by remember { mutableStateOf(prefs.getBoolean("captionBackground", false)) }
        var captionBottom by remember { mutableFloatStateOf(prefs.getFloat("captionBottom", 0.08f)) }
        var gestures by remember { mutableStateOf(prefs.getBoolean("gestures", true)) }
        var seekSeconds by remember { mutableIntStateOf(prefs.getInt("seekSeconds", 10)) }
        var maxHeight by remember { mutableIntStateOf(prefs.getInt("maxHeight", 0)) }
        var videoMode by remember { mutableStateOf(prefs.getString("videoMode","fit") ?: "fit") }
        var aspectDialog by remember { mutableStateOf(false) }
        var orientationDialog by remember { mutableStateOf(false) }
        var decoderDialog by remember { mutableStateOf(false) }
        var orientation by remember { mutableStateOf(prefs.getString("playerOrientation","auto") ?: "auto") }
        var decoder by remember { mutableStateOf(prefs.getString("media3Decoder","auto") ?: "auto") }
        LaunchedEffect(source,orientation,tv,pip) {
            if(!tv && !pip) applyOrientation(this@MainActivity,if(source==null)"auto" else orientation)
        }
        fun selectDecoder(mode:String) {
            if(mode==decoder) return
            decoder=mode; prefs.edit().putString("media3Decoder",mode).apply()
            val item=p.currentMediaItem ?: return
            val resume=p.playWhenReady
            val at=p.currentPosition.coerceAtLeast(0L)
            p.stop()
            p.setMediaItem(item,at)
            p.prepare();p.playWhenReady=resume
            error=null
        }
        var fullscreen by remember { mutableStateOf(prefs.getBoolean("fullscreen",true)) }
        var holding by remember { mutableStateOf(false) }
        var holdSpeed by remember { mutableFloatStateOf(validHoldSpeed(prefs.getFloat("holdSpeed",2f))) }
        LaunchedEffect(uiVisible,pip,source) {if(!uiVisible || pip || source==null){endHold();holding=false}}
        DisposableEffect(p) {onDispose {endHold()}}
        val resize = when(videoMode) {
            "width" -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
            "height" -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
            "zoom" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            "stretch" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        LaunchedEffect(source,fullscreen,pip,uiVisible) { if(uiVisible) setImmersive(this@MainActivity,source != null && fullscreen && !pip) }
        var moreMenu by remember { mutableStateOf(false) }
        var qualityMenu by remember { mutableStateOf(false) }
        var autoCompat by remember { mutableStateOf(prefs.getBoolean("autoCompat", true)) }
        var pipEnabled by remember { mutableStateOf(prefs.getBoolean("pipEnabled", false)) }
        var backgroundEnabled by remember { mutableStateOf(prefs.getBoolean("backgroundEnabled", false)) }
        var mediaInfo by remember { mutableStateOf(false) }
        var equalizerDialog by remember { mutableStateOf(false) }
        var previewEnabled by remember { mutableStateOf(prefs.getBoolean("framePreview", false)) }
        val previewPosition = position / 1000L * 1000L
        var folderFiles by remember { mutableStateOf<List<FolderEntry>>(emptyList()) }
        var deviceFiles by remember { mutableStateOf<List<FolderEntry>>(emptyList()) }
        var deviceLoading by remember { mutableStateOf(false) }
        var deviceMessage by remember { mutableStateOf<String?>(null) }
        var recursive by remember { mutableStateOf(prefs.getBoolean("recursiveFolders", true)) }
        var mediaType by remember { mutableStateOf("all") }
        var folderLoading by remember { mutableStateOf(false) }
        var folderError by remember { mutableStateOf<String?>(null) }
        var folderSearch by remember { mutableStateOf("") }
        var reloadFolder by remember { mutableIntStateOf(0) }
        var scannedFolder by remember { mutableStateOf<Triple<Uri,Int,Boolean>?>(null) }
        var scannedDeviceEpoch by remember { mutableIntStateOf(-1) }
        var autoSidecar by remember { mutableStateOf(prefs.getBoolean("autoSidecar", true)) }
        var embeddedStyles by remember { mutableStateOf(prefs.getBoolean("embeddedStyles", true)) }
        var pipAvailable by remember(p) { mutableStateOf(p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) }
        val frame by produceState<Bitmap?>(null, source, dragging, previewPosition, previewEnabled, uiVisible, pip, pipAvailable) {
            value = null
            val uri = source
            if (previewEnabled && dragging && uiVisible && !pip && pipAvailable && uri?.scheme == "content") {
                delay(300)
                value = previewFrame(applicationContext, uri, previewPosition)
            }
        }
        LaunchedEffect(tv, source, pip) {
            if (tv && !pip) runCatching { if (source == null) firstFocus.requestFocus() else playbackFocus.requestFocus() }
        }
        LaunchedEffect(folderUri, reloadFolder, recursive, uiVisible, source == null) {
            if (folderUri == null) { folderFiles = emptyList(); folderError = null; scannedFolder = null; return@LaunchedEffect }
            if (!uiVisible || source != null) return@LaunchedEffect
            val folder = folderUri ?: return@LaunchedEffect
            val key = Triple(folder, reloadFolder, recursive)
            if (scannedFolder == key) return@LaunchedEffect
            folderFiles = emptyList(); folderError = null
            folderLoading = true
            try {
                val result = withContext(Dispatchers.IO) { readFolder(contentResolver, folder, recursive) }
                folderFiles = result.entries
                scannedFolder = key
                if (result.limited || result.skipped > 0) folderError = "Список может быть неполным: ограничение объёма или недоступные папки."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { folderError = "Не удалось прочитать папку. Проверьте доступ." }
            finally { folderLoading = false }
        }
        LaunchedEffect(deviceLibrary, mediaPermissionEpoch, uiVisible, source == null) {
            if (!deviceLibrary) { deviceFiles = emptyList(); deviceMessage = null; scannedDeviceEpoch = -1; return@LaunchedEffect }
            if (!uiVisible || source != null) return@LaunchedEffect
            if (scannedDeviceEpoch == mediaPermissionEpoch) return@LaunchedEffect
            deviceLoading = true; deviceMessage = null
            try {
                val result = withContext(Dispatchers.IO) { scanDeviceMedia(this@MainActivity) }
                deviceFiles = result.entries
                scannedDeviceEpoch = mediaPermissionEpoch
                if (result.limited || result.skipped > 0) deviceMessage = "Список может быть неполным."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { deviceMessage = "Не удалось получить список файлов." }
            finally { deviceLoading = false }
        }
        fun playFolder(entry: FolderEntry) {
            val sidecar = if (autoSidecar) findSidecar(entry, folderFiles) else null
            load(entry.uri, sidecar?.uri)
        }
        val mediaFiles = remember(folderFiles) { folderFiles.filter { it.media } }
        val combinedFiles = remember(mediaFiles, deviceFiles) { (mediaFiles + deviceFiles).distinctBy { it.uri } }
        val visibleFiles = remember(combinedFiles, folderSearch, mediaType) {
            combinedFiles.filter { (mediaType == "all" || it.mime.startsWith(mediaType + "/")) &&
                (folderSearch.isBlank() || it.name.contains(folderSearch, ignoreCase = true) || it.parent.contains(folderSearch,ignoreCase = true)) }
        }
        LaunchedEffect(pip) {
            if (pip) { aspectDialog=false; orientationDialog=false; decoderDialog=false; holding=false;endHold(); settings = false; selectType = null; moreMenu = false; qualityMenu = false; mediaInfo = false; speedMenu = false; equalizerDialog = false; controls = false }
            else { controls = true; controlsEpoch++ }
        }
        fun closeMedia() {
            endHold();holding=false;savePosition(); p.stop(); p.clearMediaItems(); suspended = false; source = null; subtitle = null; error = null; locked = false; controls = true
            window.attributes = window.attributes.apply { screenBrightness = -1f }
        }
        BackHandler(enabled = source != null) {
            if (locked) { locked = false; controls = true } else closeMedia()
        }
        LaunchedEffect(maxHeight) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, if (maxHeight == 0) Int.MAX_VALUE else maxHeight)
                .build()
        }
        DisposableEffect(p) {
            val listener = object : Player.Listener {
                override fun onTracksChanged(value: Tracks) { tracks = value; pipAvailable = value.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } }
                override fun onIsPlayingChanged(value: Boolean) { playing = value
                    updateScreenAwake()
                }
                override fun onPlaybackStateChanged(state: Int) { duration = p.duration.coerceAtLeast(0L) }
            }
            p.addListener(listener)
            onDispose { p.removeListener(listener) }
        }
        LaunchedEffect(p, playing, source, pip, controls, uiVisible) {
            if (!dragging) position = p.currentPosition.coerceAtLeast(0L)
            duration = p.duration.coerceAtLeast(0L)
            while (playing && shouldPollProgress(uiVisible, controls || tv, pip)) {
                if (!dragging) position = p.currentPosition.coerceAtLeast(0L)
                duration = p.duration.coerceAtLeast(0L); delay(500)
            }
        }
        LaunchedEffect(status) { if (status.isNotEmpty()) { delay(1200); status = "" } }
        LaunchedEffect(controlsEpoch, playing, controls, locked, tv, uiVisible, dragging, settings, selectType, moreMenu, qualityMenu, speedMenu, mediaInfo, holding,aspectDialog,equalizerDialog,orientationDialog,decoderDialog) {
            if (!tv && uiVisible && playing && controls && !locked && !dragging && !holding && !settings && selectType == null && !moreMenu && !qualityMenu && !speedMenu && !mediaInfo && !aspectDialog && !equalizerDialog && !orientationDialog && !decoderDialog) { delay(3000); controls = false }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(if (pip || (source != null && fullscreen)) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
                if (source == null) {
                    LazyColumn(Modifier.widthIn(max = 920.dp).fillMaxSize().align(Alignment.CenterHorizontally), contentPadding = PaddingValues(homePadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                Image(painterResource(R.drawable.ic_nexplay),contentDescription=null,modifier=Modifier.size(58.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("NexPlay",style=MaterialTheme.typography.headlineMedium)
                                    Text(if(CompatibilityEngine.available)"Compat · ${BuildConfig.VERSION_NAME}" else "Lite · ${BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                GlassButton(Glyph.SETTINGS,"Настройки",{settings=true},tv=tv,diameter=46.dp)
                            }
                        }
                        item {
                            HomeAction(Glyph.FILE,"Открыть файл","Видео или музыка",{pickMedia()},Modifier.fillMaxWidth().focusRequester(firstFocus),true,tv)
                        }
                        item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            HomeAction(Glyph.FOLDER,"Папка / USB","Накопители",{pickFolder()},Modifier.weight(1f),false,tv)
                            HomeAction(Glyph.NETWORK,"Сеть","Потоки и NAS",{urlDialog=true},Modifier.weight(1f),false,tv)
                        } }
                        item { HomeAction(Glyph.LIBRARY,"Медиатека","Видео и музыка на устройстве",{openDeviceLibrary()},Modifier.fillMaxWidth(),false,tv) }
                        if(error!=null) item {
                            Surface(color=MaterialTheme.colorScheme.errorContainer,shape=MaterialTheme.shapes.medium) {
                                Text(error.orEmpty(),Modifier.fillMaxWidth().padding(12.dp),color=MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                        if (recent.isNotEmpty()) {
                            item { Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Недавние файлы", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { recent = emptyList(); prefs.edit().remove("recent").apply() }) { Text("Очистить") }
                            } }
                            items(recent.take(5), key = { "recent:" + it.toString() }) { uri ->
                                val name by produceState("Файл", uri) { value = withContext(Dispatchers.IO) { nameOf(uri) } }
                                val saved = remember(uri, source) { prefs.getLong("position:" + uri.toString(), 0) }
                                Card(Modifier.fillMaxWidth().tvFocus(tv).clickable { val entry = folderFiles.firstOrNull { it.uri == uri }; if (entry != null) playFolder(entry) else load(uri) }) {
                                    Column(Modifier.padding(12.dp)) { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (saved > 0) Text("Продолжить с " + time(saved), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                        if (folderUri != null || deviceLibrary) {
                            item { Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Медиатека", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { reloadFolder++; mediaPermissionEpoch++ }) { Text("Обновить") }
                                TextButton(onClick = { folderUri = null; deviceLibrary = false; prefs.edit().remove("folder").apply() }) { Text("Убрать") }
                            } }
                            if (folderLoading || deviceLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                            deviceMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                            folderError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                            item { OutlinedTextField(folderSearch, { folderSearch = it }, Modifier.fillMaxWidth(), label = { Text("Поиск файлов и папок") }, singleLine = true) }
                            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("all" to "Все", "video" to "Видео", "audio" to "Музыка").forEach { (type,title) ->
                                    FilterChip(selected = mediaType == type, onClick = { mediaType = type }, label = { Text(title) })
                                }
                            } }
                            if (folderUri != null) item { Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Вложенные папки", Modifier.weight(1f))
                                Switch(recursive, { recursive = it; prefs.edit().putBoolean("recursiveFolders",it).apply() })
                            } }
                            item { Text("Найдено: " + visibleFiles.size, style = MaterialTheme.typography.labelMedium) }
                            items(visibleFiles, key = { "folder:" + it.uri.toString() }) { entry ->
                                Card(Modifier.fillMaxWidth().tvFocus(tv).clickable { playFolder(entry) }) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (entry.parent.isNotBlank()) Text(entry.parent, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                        Text(entry.mime.substringAfter('/') + if (entry.bytes > 0) " · " + (entry.bytes / 1048576) + " МБ" else "", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }

                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = p; useController = false; keepScreenOn = false } },
                            modifier = Modifier.fillMaxSize(), onReset = null, onRelease = { it.player = null },
                            update = { view ->
                                view.resizeMode = resize
                                view.subtitleView?.apply {
                                    setApplyEmbeddedStyles(embeddedStyles); setApplyEmbeddedFontSizes(embeddedStyles)
                                    setFractionalTextSize(captionSize); setBottomPaddingFraction(captionBottom)
                                    setStyle(CaptionStyleCompat(if (captionYellow) android.graphics.Color.YELLOW else android.graphics.Color.WHITE,
                                        if (captionBackground) 0xCC000000.toInt() else android.graphics.Color.TRANSPARENT,
                                        android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null))
                                }
                            })
                        fun jump(delta:Long) {
                            if(p.isCurrentMediaItemSeekable && p.duration > 0) {
                                val target=seekTarget(p.currentPosition,delta,p.duration)
                                p.seekTo(target);position=target; status=time(target)
                            }
                            controlsEpoch++
                        }
                        if (!locked && !pip && !tv) Box(Modifier.fillMaxSize()
                            .playerTaps(gestures,p.currentMediaItem!=null,
                                onTap={ controls=!controls; controlsEpoch++ },
                                onDouble={ side -> if(side==0){if(p.playWhenReady)p.pause() else p.play()} else jump(side*seekSeconds*1000L) },
                                onHold={if(beginHold(p,holdSpeed)){holding=true;controls=false;status=""}},
                                onHoldEnd={if(holding){endHold();holding=false;controlsEpoch++}})
                            .pointerInput(p, source, gestures) {
                                if (!gestures) return@pointerInput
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
                        if (!pip && dragging && frame != null) Surface(Modifier.align(Alignment.Center), color = Color(0xDD172236), shape = MaterialTheme.shapes.medium) {
                            Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                frame?.let { Image(it.asImageBitmap(), contentDescription = "Кадр при перемотке", modifier = Modifier.width(160.dp).height(90.dp), contentScale = ContentScale.Fit) }
                                Text(time(position), color = Color.White)
                            }
                        }
                        if (!pip && status.isNotEmpty() && !(dragging && frame != null)) Surface(Modifier.align(Alignment.Center), color = Color(0xCC172236), shape = MaterialTheme.shapes.medium) {
                            Text(status, Modifier.padding(16.dp), color = Color.White)
                        }
                        if (!pip && locked) GlassButton(Glyph.UNLOCK,"Разблокировать",{locked=false;controls=true;controlsEpoch++},modifier=Modifier.align(Alignment.TopEnd).padding(12.dp))
                        if (!pip && holding) HoldSpeedIndicator(holdSpeed,Modifier.align(Alignment.TopCenter).padding(top=24.dp))
                        if ((controls || tv) && !locked && !pip && !holding) {
                            Box(Modifier.align(Alignment.TopCenter).padding(6.dp).fillMaxWidth()) {
                                PlayerTop(displayName,{closeMedia()},{moreMenu=true;controlsEpoch++},Modifier.fillMaxWidth(),tv,onSettings={settings=true;controlsEpoch++})
                                Box(Modifier.align(Alignment.TopEnd)) {
                                    DropdownMenu(expanded=moreMenu,onDismissRequest={moreMenu=false},containerColor=Color(0xF32D221B)) {
                                        if(!tv)DropdownMenuItem(text={Text("Заблокировать")},leadingIcon={NexIcon(Glyph.LOCK)},onClick={moreMenu=false;locked=true;controls=false})
                                        if(!tv&&pipEnabled&&pipAvailable)DropdownMenuItem(text={Text("Картинка в картинке")},leadingIcon={NexIcon(Glyph.PIP)},onClick={moreMenu=false;startPip()})
                                        DropdownMenuItem(text={Text("Масштаб видео")},leadingIcon={NexIcon(Glyph.ASPECT)},onClick={moreMenu=false;aspectDialog=true})
                                        if(CompatibilityEngine.available) DropdownMenuItem(text={Text("Открыть в LibVLC")},onClick={moreMenu=false;switchEngine()})
                                        DropdownMenuItem(text={Text("Эквалайзер")},leadingIcon={NexIcon(Glyph.SOUND)},onClick={moreMenu=false;equalizerDialog=true})
                                        DropdownMenuItem(text={Text("Информация о файле")},onClick={moreMenu=false;mediaInfo=true})
                                        DropdownMenuItem(text={Text("Качество видео")},onClick={moreMenu=false;qualityMenu=true})
                                        DropdownMenuItem(text={Text("Настройки")},leadingIcon={NexIcon(Glyph.SETTINGS)},onClick={moreMenu=false;settings=true})
                                    }
                                }
                            }
                            if (!dragging && status.isEmpty()) PlayerCenter(playing,seekSeconds,p.isCurrentMediaItemSeekable && duration>0,
                                ::jump,{if(p.playWhenReady)p.pause()else p.play();controlsEpoch++},Modifier.align(Alignment.Center),tv,Modifier.focusRequester(playbackFocus))
                            Column(Modifier.align(Alignment.BottomCenter).padding(6.dp).widthIn(max=680.dp).fillMaxWidth().glassPanel().padding(horizontal=8.dp,vertical=2.dp)) {
                                NexSlider(if(duration>0)position.toFloat()/duration else 0f,
                                    {dragging=true;position=(it*duration).toLong();controlsEpoch++},
                                    {if(p.isCurrentMediaItemSeekable)p.seekTo(position);dragging=false;controlsEpoch++},
                                    duration>0&&p.isCurrentMediaItemSeekable,Modifier.fillMaxWidth(),compact=true)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(position),color=Color.White,style=MaterialTheme.typography.labelSmall);Text(time(duration),color=Color.White,style=MaterialTheme.typography.labelSmall)}
                                PlayerToolRow {
                                    GlassButton(Glyph.SOUND,"Аудиодорожки",{selectType=C.TRACK_TYPE_AUDIO;controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                                    GlassButton(Glyph.CC,"Субтитры",{selectType=C.TRACK_TYPE_TEXT;controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                                    Box {
                                        GlassButton(Glyph.SPEED,"Скорость",{speedMenu=true;controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                                        DropdownMenu(expanded=speedMenu,onDismissRequest={speedMenu=false},containerColor=Color(0xF32D221B)) {
                                            listOf(.5f,.75f,1f,1.25f,1.5f,2f).forEach{s->DropdownMenuItem(text={Text("${if(speed==s)"✓ " else ""}${s}×")},onClick={speed=s;p.setPlaybackSpeed(s);speedMenu=false})}
                                        }
                                    }
                                    if(!tv) GlassButton(Glyph.ROTATE,"Поворот экрана",{orientationDialog=true;controlsEpoch++},diameter=40.dp,bare=true)
                                    GlassButton(Glyph.DECODER,"Декодер",{decoderDialog=true;controlsEpoch++},selected=decoder!="auto",tv=tv,diameter=40.dp,bare=true)
                                    GlassButton(Glyph.ASPECT,"Масштаб видео",{aspectDialog=true;controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                                    GlassButton(if(fullscreen)Glyph.EXIT_FULL else Glyph.FULL,"Полноэкранный режим",{fullscreen=!fullscreen;prefs.edit().putBoolean("fullscreen",fullscreen).apply();controlsEpoch++},tv=tv,diameter=40.dp,bare=true)
                                }
                            }
                        }
                    }
                }
                if(source!=null)error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
            }
        }
        if(orientationDialog) PlayerChoiceDialog("Ориентация экрана",orientation,orientationChoices,{orientation=it;prefs.edit().putString("playerOrientation",it).apply()},{orientationDialog=false;controlsEpoch++})
        if(decoderDialog) PlayerChoiceDialog("Декодер Media3",decoder,media3DecoderChoices,::selectDecoder,{decoderDialog=false;controlsEpoch++},description="HW отдаёт приоритет аппаратному декодеру. SW требует доступного программного кодека и может сильнее нагружать процессор.",extra=if(CompatibilityEngine.available) {{TextButton(onClick={decoderDialog=false;switchEngine()}){Text("Открыть в LibVLC",color=NexOrange)}}} else null)
        if(aspectDialog) VideoModeDialog(videoMode,{videoMode=it;prefs.edit().putString("videoMode",it).apply()},{aspectDialog=false;controlsEpoch++})
        if (equalizerDialog) audioEqualizer?.let { eq ->
            val state by eq.state.collectAsState()
            AlertDialog(onDismissRequest = { eq.save(); equalizerDialog = false }, title = { Text("Эквалайзер Media3") },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Включить эквалайзер", Modifier.weight(1f))
                        Switch(state.enabled, { eq.setEnabled(it) })
                    }
                    if (state.enabled && state.bands.isEmpty()) Text(if (state.unavailable) "Аудиоэффект недоступен для текущего устройства или аудиоформата." else "Откройте медиафайл со звуком для настройки частот.")
                    if (state.bands.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("flat" to "Ровно", "bass" to "Бас").forEach { (id,title) -> TextButton(onClick = { eq.preset(id) }) { Text(title) } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("voice" to "Голос", "treble" to "Высокие").forEach { (id,title) -> TextButton(onClick = { eq.preset(id) }) { Text(title) } }
                        }
                        state.bands.forEachIndexed { index, band ->
                            Text("${band.hz} Гц · ${"%.1f".format(band.gain / 100f)} дБ")
                            Slider(band.gain.toFloat(), { eq.updateBand(index, it.roundToInt()) },
                                valueRange = state.min.toFloat()..state.max.toFloat(), onValueChangeFinished = { eq.save() })
                        }
                    }
                } }, confirmButton = { TextButton(onClick = { eq.save(); equalizerDialog = false }) { Text("Готово") } })
        }
        if (settings) NexSettingsDialog(close={settings=false},player=source!=null) {
                SettingLabel(Glyph.PALETTE,"Оформление")
                SettingChoices(listOf("system" to "Система","light" to "Светлая","dark" to "Тёмная"),themeMode) {mode->themeMode=mode;prefs.edit().putString("theme",mode).apply()}
                HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=.35f))
                Text("Управление",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) { SettingLabel(Glyph.ROTATE,"Управление жестами",Modifier.weight(1f)); Switch(gestures, { gestures = it; prefs.edit().putBoolean("gestures", it).apply() }) }
                SettingLabel(Glyph.SPEED,"Скорость при удержании",subtitle="С любой стороны экрана")
                SettingChoices(holdSpeedOptions.map{it.toString() to speedLabel(it)},holdSpeed.toString()){value->holdSpeed=validHoldSpeed(value.toFloat());prefs.edit().putFloat("holdSpeed",holdSpeed).apply()}
                SettingLabel(Glyph.FORWARD,"Шаг перемотки: $seekSeconds с")
                SettingChoices(listOf(5,10,15,30).map{it.toString() to "$it с"},seekSeconds.toString()){value->seekSeconds=value.toInt();prefs.edit().putInt("seekSeconds",seekSeconds).apply()}
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingLabel(Glyph.LIBRARY,"Предпросмотр кадров",Modifier.weight(1f),"Только локальные видео")
                    Switch(previewEnabled, { previewEnabled = it; prefs.edit().putBoolean("framePreview", it).apply() })
                }
                TextButton(onClick = { settings = false; equalizerDialog = true }) { NexIcon(Glyph.SOUND,Modifier.size(20.dp),NexOrange);Spacer(Modifier.width(10.dp));Text("Эквалайзер Media3") }
                HorizontalDivider()
                SettingLabel(Glyph.LAYERS,"Многозадачность")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingLabel(Glyph.PIP,"Картинка в картинке",Modifier.weight(1f),"Плавающее окно при выходе")
                    Switch(pipEnabled, { pipEnabled = it; prefs.edit().putBoolean("pipEnabled", it).apply() }, enabled = !tv && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingLabel(Glyph.HEADPHONES,"Фоновое воспроизведение",Modifier.weight(1f),"Звук при выключенном экране")
                    Switch(backgroundEnabled, { backgroundEnabled = it; prefs.edit().putBoolean("backgroundEnabled", it).apply() }, enabled = !tv)
                }
                if (CompatibilityEngine.available) Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingLabel(Glyph.LAYERS,"LibVLC при ошибке декодирования",Modifier.weight(1f))
                    Switch(autoCompat, { autoCompat = it; prefs.edit().putBoolean("autoCompat", it).apply() })
                }
                if (CompatibilityEngine.available) {
                    SettingLabel(Glyph.NETWORK,"Сетевой буфер LibVLC: ${networkCache / 1000} с")
                    SettingChoices(listOf(1000,3000,5000).map{it.toString() to "${it/1000} с"},networkCache.toString()){value->networkCache=value.toInt();prefs.edit().putInt("vlcNetworkCache",networkCache).apply()}
                }
                HorizontalDivider()
                Text("Субтитры",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) { SettingLabel(Glyph.SEARCH,"Автопоиск субтитров",Modifier.weight(1f)); Switch(autoSidecar, { autoSidecar = it; prefs.edit().putBoolean("autoSidecar", it).apply() }) }
                Row(verticalAlignment = Alignment.CenterVertically) { SettingLabel(Glyph.CC,"Сохранять стили ASS/SSA",Modifier.weight(1f)); Switch(embeddedStyles, { embeddedStyles = it; prefs.edit().putBoolean("embeddedStyles", it).apply() }) }
                SettingLabel(Glyph.TEXT,"Размер субтитров")
                NexSlider(captionSize,{captionSize=it},{prefs.edit().putFloat("captionSize",captionSize).apply()},modifier=Modifier.fillMaxWidth(),range=0.025f..0.10f)
                SettingLabel(Glyph.OFFSET,"Отступ снизу")
                NexSlider(captionBottom,{captionBottom=it},{prefs.edit().putFloat("captionBottom",captionBottom).apply()},modifier=Modifier.fillMaxWidth(),range=0.01f..0.30f)
                Row(verticalAlignment = Alignment.CenterVertically) { SettingLabel(Glyph.PALETTE,"Жёлтый текст",Modifier.weight(1f)); Switch(captionYellow, { captionYellow = it; prefs.edit().putBoolean("captionYellow", it).apply() }) }
                Row(verticalAlignment = Alignment.CenterVertically) { SettingLabel(Glyph.CC,"Тёмный фон текста",Modifier.weight(1f)); Switch(captionBackground, { captionBackground = it; prefs.edit().putBoolean("captionBackground", it).apply() }) }
        }
        if (mediaInfo) AlertDialog(onDismissRequest = { mediaInfo = false }, title = { Text("Информация о файле") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(displayName)
                Text("Длительность: " + time(duration))
                tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO || it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_TEXT }.forEach { group ->
                    for (i in 0 until group.length) if (group.isTrackSelected(i)) {
                        val f = group.getTrackFormat(i)
                        Text(listOfNotNull(f.sampleMimeType, f.codecs, if (f.width > 0 && f.height > 0) "${f.width} × ${f.height}" else null,
                            if (f.frameRate > 0) "${f.frameRate} FPS" else null,
                            if (f.bitrate > 0) "${f.bitrate / 1000} кбит/с" else null, f.language).joinToString(" · "))
                    }
                }
            } }, confirmButton = { TextButton(onClick = { mediaInfo = false }) { Text("Закрыть") } })
        if (qualityMenu) AlertDialog(onDismissRequest = { qualityMenu = false }, title = { Text("Предпочтительное качество") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Для адаптивных потоков. Если качество недоступно, движок выбирает подходящую дорожку.")
                listOf(0, 480, 720, 1080, 1440, 2160).forEach { height ->
                    TextButton(onClick = { maxHeight = height; prefs.edit().putInt("maxHeight", height).apply(); qualityMenu = false }) {
                        Text((if (maxHeight == height) "✓ " else "") + if (height == 0) "Авто" else "${height}p")
                    }
                }
            } }, confirmButton = { TextButton(onClick = { qualityMenu = false }) { Text("Закрыть") } })
        if (urlDialog) AlertDialog(onDismissRequest = { urlDialog = false; url = ""; networkError = null }, title = { Text("Сетевой поток") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = url, onValueChange = { url = it; networkError = null },
                    label = { Text(if (CompatibilityEngine.available) "HTTPS, RTSP или SMB" else "HTTPS или RTSP") }, singleLine = true)
                if (CompatibilityEngine.available) Text("SMB: прямой путь к доступному файлу на NAS или компьютере. Пока без авторизации.", style = MaterialTheme.typography.bodySmall)
                networkError?.let { Text(it,color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(onClick = {
                val u = Uri.parse(url.trim())
                val target = networkEngine(u.scheme, !u.host.isNullOrBlank(), !u.userInfo.isNullOrEmpty(), CompatibilityEngine.available)
                when(target) {
                    "media3" -> { urlDialog = false; url = ""; networkError = null; load(u) }
                    "vlc" -> {
                        savePosition()
                        p.stop(); p.clearMediaItems(); source = null; subtitle = null
                        runCatching { CompatibilityEngine.open(this@MainActivity,u,null,nameOf(u),0L) }
                            .onSuccess { urlDialog = false; url = ""; networkError = null }
                            .onFailure { networkError = "Не удалось запустить LibVLC" }
                    }
                    else -> networkError = "Введите поддерживаемый адрес без логина и пароля."
                }
            }) { Text("Открыть") } },
            dismissButton = { TextButton(onClick = { urlDialog = false; url = ""; networkError = null }) { Text("Отмена") } })
        selectType?.let { type ->
            AlertDialog(onDismissRequest = { selectType = null }, title = { Text(if (type == C.TRACK_TYPE_TEXT) "Субтитры" else "Аудиодорожки") },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (type == C.TRACK_TYPE_TEXT) {
                        TextButton(onClick = { selectType = null; pickSubtitle() }) { Text("Подключить файл") }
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
