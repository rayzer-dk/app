package dk.rayzer.nexplay

import android.app.PendingIntent
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    companion object { const val LOCAL_BIND = "dk.rayzer.nexplay.LOCAL_PLAYBACK" }
    private var session: MediaSession? = null
    private lateinit var playback: ExoPlayer
    private val audioEqualizer by lazy { PlaybackEqualizer(getSharedPreferences("playback", MODE_PRIVATE)) }
    inner class LocalBinder : Binder() {
        val player: ExoPlayer get() = playback
        internal val equalizer: PlaybackEqualizer get() = audioEqualizer
    }
    private fun refreshEqualizer() {
        if (!::playback.isInitialized) return
        val audio = playback.currentTracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        audioEqualizer.refresh(playback.audioSessionId,
            audio && playback.playbackState != Player.STATE_IDLE && playback.playbackState != Player.STATE_ENDED)
    }
    private val localBinder = LocalBinder()
    private fun savePosition() {
        val uri = playback.currentMediaItem?.localConfiguration?.uri ?: return
        if (uri.scheme != "content" || playback.duration <= 0) return
        getSharedPreferences("playback", MODE_PRIVATE).edit().putLong("position:" + uri.toString(),
            if (playback.playbackState == Player.STATE_ENDED) 0L else playback.currentPosition.coerceAtLeast(0L)).apply()
    }
    override fun onCreate() {
        super.onCreate()
        val prefs=getSharedPreferences("playback", MODE_PRIVATE)
        val selector=MediaCodecSelector { mime,secure,tunneling ->
            val decoders=MediaCodecSelector.DEFAULT.getDecoderInfos(mime,secure,tunneling)
            if(!mime.startsWith("video/")) decoders else when(prefs.getString("media3Decoder","auto")) {
                "hw" -> decoders.sortedByDescending { it.hardwareAccelerated }
                "sw" -> decoders.filter { it.softwareOnly }
                else -> decoders
            }
        }
        playback = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setMediaCodecSelector(selector).setEnableDecoderFallback(true)).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) savePosition() }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) savePosition()
                    refreshEqualizer()
                }
                override fun onAudioSessionIdChanged(audioSessionId: Int) { refreshEqualizer() }
                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { refreshEqualizer() }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) { audioEqualizer.close() }
            })
        }
        val activity = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, playback).setSessionActivity(activity).build()
        addSession(requireNotNull(session))
    }
    override fun onBind(intent: Intent?): IBinder? {
        val controller = super.onBind(intent)
        return if (intent?.action == LOCAL_BIND) localBinder else controller
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        playback.pause()
        playback.clearMediaItems()
        stopSelf()
    }
    override fun onDestroy() {
        savePosition()
        session?.release(); session = null
        audioEqualizer.close()
        playback.release()
        super.onDestroy()
    }
}
