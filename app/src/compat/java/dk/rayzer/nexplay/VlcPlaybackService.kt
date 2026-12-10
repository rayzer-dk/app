package dk.rayzer.nexplay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia

/** Owns the sole native VLC player. No Activity or video view is retained here. */
class VlcPlaybackService : Service() {
    companion object {
        private const val CHANNEL = "nexplay_vlc"
        private const val NOTIFICATION_ID = 3201
        private const val PROMOTE = "dk.rayzer.nexplay.vlc.PROMOTE"
        private const val TOGGLE = "dk.rayzer.nexplay.vlc.TOGGLE"
        private const val STOP = "dk.rayzer.nexplay.vlc.STOP"
    }
    inner class LocalBinder : Binder() { val service: VlcPlaybackService get() = this@VlcPlaybackService }
    private val binder = LocalBinder()
    private val handler = Handler(Looper.getMainLooper())
    private var core: LibVLC? = null
    private var mediaFd: ParcelFileDescriptor? = null
    var player by mutableStateOf<MediaPlayer?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var closed by mutableStateOf(false)
        private set
    private var uri: Uri? = null
    private var subtitle: Uri? = null
    private var title = "NexPlay"
    private var pendingPosition = 0L
    private var initialPlay = false
    private var ended = false
    private var visible = false
    private var foregroundActive = false
    private var startRequested = false
    private var savedVideoTrack: Int? = null
    private var focusHeld = false
    private var lastSessionUpdate = 0L
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val wakeLock by lazy { power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NexPlay:VlcAudio").apply { setReferenceCounted(false) } }
    private val prefs by lazy { getSharedPreferences("playback", MODE_PRIVATE) }
    internal val equalizer by lazy { VlcEqualizer(prefs) }
    private val backgroundEnabled get() = prefs.getBoolean("backgroundEnabled", false) &&
        !packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private lateinit var session: MediaSession
    private val focus by lazy { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener({ change -> if(change < 0) pause() }, handler)
        .build() }
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
            if (intent?.action == Intent.ACTION_SCREEN_OFF && !visible) applyBackgroundPolicy(false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "NexPlay · LibVLC", NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "NexPlayVLC")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = play()
            override fun onPause() = pause()
            override fun onStop() = closePlayback()
            override fun onSeekTo(pos: Long) {
                val p = player ?: return
                if(p.isSeekable && p.length > 0) p.setTime(pos.coerceIn(0L,p.length))
                updateSession()
            }
        }, handler)
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(noisy,filter)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun open(mediaUri: Uri, subtitleUri: Uri?, name: String, position: Long, force:Boolean=false, startPlaying:Boolean=true) {
        if (!force && player != null && uri == mediaUri && !closed) return
        releaseMedia()
        uri = mediaUri; subtitle = subtitleUri; title = name
        closed = false; failure = null; ended = false
        pendingPosition = position.coerceAtLeast(0L)
        try {
            val lib = LibVLC(applicationContext, arrayListOf("--no-video-title-show")).also { core = it }
            val p = MediaPlayer(lib).also { player = it }
            val media = if (mediaUri.scheme == "content") {
                mediaFd = contentResolver.openFileDescriptor(mediaUri,"r") ?: error("No file descriptor")
                Media(lib,requireNotNull(mediaFd).fileDescriptor)
            } else Media(lib,mediaUri)
            try {
                when(prefs.getString("vlcDecoder","auto")) {
                    "sw" -> media.setHWDecoderEnabled(false,false)
                    "hw" -> { media.setHWDecoderEnabled(true,true);media.addOption(":no-mediacodec-dr");media.addOption(":no-omxil-dr") }
                    "hwplus" -> media.setHWDecoderEnabled(true,true)
                    else -> media.setHWDecoderEnabled(true,false)
                }
                if (mediaUri.scheme in setOf("https", "rtsp", "smb")) {
                    media.addOption(":network-caching=" + prefs.getInt("vlcNetworkCache", 1000).coerceIn(1000, 5000))
                }
                p.media = media
            } finally { media.release() }
            p.setEventListener { event ->
                val type = event.type
                if (Looper.myLooper() == Looper.getMainLooper()) onEvent(p,type)
                else handler.post { onEvent(p,type) }
            }
            subtitleUri?.let { runCatching { p.addSlave(IMedia.Slave.Type.Subtitle,it,true) } }
            equalizer.attach(p)
            initialPlay = startPlaying
            updateSession()
        } catch (_: Exception) {
            releaseMedia(); failure = "Не удалось открыть файл в LibVLC"
        } catch (_: LinkageError) {
            releaseMedia(); failure = "LibVLC несовместим с устройством"
        }
    }

    fun changeDecoder(mode:String) {
        val current=player ?: return
        val mediaUri=uri ?: return
        if(mode==prefs.getString("vlcDecoder","auto")) return
        val resume=playing
        val at=current.time.coerceAtLeast(0L)
        prefs.edit().putString("vlcDecoder",mode).apply()
        open(mediaUri,subtitle,title,at,force=true,startPlaying=resume)
    }
    fun addSubtitle(uri:Uri):Boolean {
        val ok=player?.addSlave(IMedia.Slave.Type.Subtitle,uri,true)==true
        if(ok) subtitle=uri
        return ok
    }
    private fun onEvent(p: MediaPlayer,type: Int) {
        if (player !== p) return
        when(type) {
            MediaPlayer.Event.Playing -> {
                playing = true; ended = false
                if (p.isSeekable && pendingPosition > 0) { p.setTime(pendingPosition); pendingPosition = 0 }
                if (visible && backgroundEnabled) requestForeground()
                if (!visible && !power.isInteractive) applyBackgroundPolicy(false)
                updateSession()
            }
            MediaPlayer.Event.SeekableChanged -> if(p.isSeekable && pendingPosition > 0) { p.setTime(pendingPosition); pendingPosition = 0 }
            MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped, MediaPlayer.Event.EndReached -> {
                playing = false
                if(type == MediaPlayer.Event.EndReached) ended = true
                savePosition(); abandonFocus(); leaveForeground(); updateSession()
            }
            MediaPlayer.Event.EncounteredError -> {
                playing = false; failure = "LibVLC не смог воспроизвести файл"
                savePosition(); abandonFocus(); leaveForeground(); updateSession()
            }
            MediaPlayer.Event.TimeChanged -> if (foregroundActive && SystemClock.elapsedRealtime() - lastSessionUpdate >= 5000) updateSession()
        }
    }

    fun playInitial() {
        if (initialPlay) { initialPlay = false; play() }
    }

    fun play() {
        val p = player ?: return
        if (!visible && !foregroundActive) return
        if (!focusHeld) focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!focusHeld) { failure = "Не удалось получить аудиофокус"; return }
        failure = null
        if (ended && p.isSeekable) p.setTime(0L)
        p.play()
    }

    fun pause() {
        player?.pause()
        playing = false
        savePosition()
        abandonFocus()
        leaveForeground()
        updateSession()
    }

    fun setVisible(value: Boolean, pictureInPicture: Boolean = false) {
        visible = value
        if (value) {
            savedVideoTrack?.let { track -> player?.setVideoTrack(track) }
            savedVideoTrack = null
            if (wakeLock.isHeld) wakeLock.release()
            if (playing && backgroundEnabled) requestForeground()
        } else {
            savePosition()
            applyBackgroundPolicy(pictureInPicture && power.isInteractive)
        }
    }

    private fun applyBackgroundPolicy(visiblePip: Boolean) {
        val p = player ?: return
        if (visiblePip) { if (wakeLock.isHeld) wakeLock.release(); return }
        if (!backgroundEnabled || !playing || !foregroundActive || p.audioTrack < 0) {
            pause()
            return
        }
        if (savedVideoTrack == null && p.videoTrack >= 0) {
            val previous = p.videoTrack
            if (p.setVideoTrack(-1)) savedVideoTrack = previous
            else { pause(); return }
        }
        if (!wakeLock.isHeld) wakeLock.acquire(4 * 60 * 60 * 1000L)
    }

    fun refreshBackgroundPreference() { if(backgroundEnabled && playing && visible) requestForeground() else if(!backgroundEnabled) leaveForeground() }
    private fun requestForeground() {
        if (foregroundActive || startRequested || !visible || !backgroundEnabled) return
        startRequested = true
        try {
            startService(Intent(this,VlcPlaybackService::class.java).setAction(PROMOTE))
        } catch (_: Exception) { startRequested = false }
    }

    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        when(intent?.action) {
            STOP -> closePlayback()
            TOGGLE -> if (playing) pause() else play()
            PROMOTE -> {
                startRequested = false
                if (playing && backgroundEnabled && player != null) {
                    try {
                        startForeground(NOTIFICATION_ID,notification())
                        foregroundActive = true
                        updateSession()
                    } catch (_: Exception) { leaveForeground(); if (!visible) pause() }
                } else stopSelf()
            }
            else -> if(!playing) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun pendingAction(action: String, code: Int): PendingIntent =
        PendingIntent.getService(this,code,Intent(this,VlcPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun activityIntent(): PendingIntent {
        val intent = Intent(this,VlcActivity::class.java).setData(uri)
            .putExtra("title",title).putExtra("subtitle",subtitle?.toString())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notification(): Notification = Notification.Builder(this,CHANNEL)
        .setSmallIcon(R.drawable.ic_nexplay_mono)
        .setContentTitle(title).setContentText("NexPlay · LibVLC")
        .setContentIntent(activityIntent()).setOnlyAlertOnce(true).setOngoing(playing)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .addAction(Notification.Action.Builder(
            if(playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if(playing) "Пауза" else "Играть", pendingAction(TOGGLE,1)).build())
        .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Остановить",pendingAction(STOP,2)).build())
        .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0,1))
        .build()

    private fun updateSession() {
        if (!::session.isInitialized) return
        val p = player
        session.isActive = p != null && (playing || foregroundActive)
        session.setSessionActivity(activityIntent())
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,p?.length?.coerceAtLeast(0L) ?: 0L).build())
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if (p?.isSeekable == true) actions = actions or PlaybackState.ACTION_SEEK_TO
        session.setPlaybackState(PlaybackState.Builder().setActions(actions)
            .setState(if(playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                p?.time?.coerceAtLeast(0L) ?: 0L,if(playing) p?.rate ?: 1f else 0f,SystemClock.elapsedRealtime()).build())
        lastSessionUpdate = SystemClock.elapsedRealtime()
        // The active MediaSession supplies current position to system controls.
        // The foreground notification is posted only at promotion; pause removes it.
    }

    fun savePosition() {
        val p = player ?: return
        val source = uri ?: return
        if (source.scheme == "content" && p.length > 0) prefs.edit()
            .putLong("position:" + source.toString(),if(ended) 0L else p.time.coerceAtLeast(0L)).apply()
    }

    private fun abandonFocus() {
        if (focusHeld) { audio.abandonAudioFocusRequest(focus); focusHeld = false }
    }
    private fun leaveForeground() {
        if (wakeLock.isHeld) wakeLock.release()
        if (foregroundActive) stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundActive = false
        if (startRequested) startRequested = false
        stopSelf()
    }

    private fun releaseMedia() {
        savePosition()
        val p = player; player = null
        equalizer.detach()
        runCatching { p?.setEventListener(null) }
        runCatching { p?.detachViews() }
        runCatching { p?.stop() }
        runCatching { p?.release() }
        runCatching { core?.release() }; core = null
        runCatching { mediaFd?.close() }; mediaFd = null
        playing = false; initialPlay = false; savedVideoTrack = null
        abandonFocus(); leaveForeground()
        if (::session.isInitialized) session.isActive = false
    }

    fun closePlayback() { releaseMedia(); closed = true }
    override fun onTaskRemoved(rootIntent: Intent?) { closePlayback(); super.onTaskRemoved(rootIntent) }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(noisy) }
        releaseMedia()
        if (::session.isInitialized) session.release()
        super.onDestroy()
    }
}
