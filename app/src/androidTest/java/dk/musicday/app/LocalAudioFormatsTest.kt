package dk.musicday.app

import android.app.Instrumentation
import android.content.ComponentName
import android.content.ContentValues
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class LocalAudioFormatsTest {
    @Test fun mp3Plays() = assertPlayback("mp3", "audio/mpeg")
    @Test fun flacPlays() = assertPlayback("flac", "audio/flac")
    @Test fun oggVorbisPlays() = assertPlayback("ogg", "audio/ogg")
    @Test fun opusPlays() = assertPlayback("opus", "audio/opus")
    @Test fun mp4AacPlays() = assertPlayback("mp4", "audio/mp4")

    @Test fun wavRecorderPlays() = assertPlayback("wav", "audio/wav")
    @Test fun m4aRecorderPlays() = assertPlayback("m4a", "audio/mp4")
    @Test fun aacAdtsPlays() = assertPlayback("aac", "audio/aac")
    @Test fun threeGpRecorderPlays() = assertPlayback("3gp", "audio/3gpp")
    @Test fun iPhoneRingtonePlays() = assertPlayback("m4r", "audio/mp4")
    @Test fun appleLosslessPlays() = assertPlayback("m4a", "audio/mp4", "tone-alac.m4a")
    @Test fun ac3Plays() = assertPlayback("ac3", "audio/ac3")
    @Test fun ffmpegDecoderAvailable(){
        val library=Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary")
        assertTrue("Native FFmpeg decoder unavailable",library.getMethod("isAvailable").invoke(null)==true)
        assertTrue("ALAC decoder unavailable",library.getMethod("supportsFormat",String::class.java).invoke(null,"audio/alac")==true)
    }

    private fun assertPlayback(extension: String, mimeType: String, fixture: String="tone.$extension") {
        ActivityScenario.launch(MainActivity::class.java).use {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val app = instrumentation.targetContext
            val resolver = app.contentResolver
            val prefs = app.getSharedPreferences("ui",android.content.Context.MODE_PRIVATE)
            val hadLeveling = prefs.contains("replay_gain")
            val oldLeveling = prefs.getBoolean("replay_gain",false)
            val library = Library.of(app)
            val trackId = "local:acceptance-format:$extension"
            val uri = checkNotNull(resolver.insert(
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "MusicDayCodecTest.$extension")
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            ))
            try {
                if(extension=="mp3") assertTrue(prefs.edit().putBoolean("replay_gain",true).commit())
                instrumentation.context.assets.open("musicday-formats/$fixture").use { input ->
                    checkNotNull(resolver.openOutputStream(uri)).use { output -> input.copyTo(output) }
                }
                assertEquals("Publishing $extension in MediaStore", 1, resolver.update(
                    uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                    null, null
                ))
                val track = Track(
                    id = trackId,
                    title = "MusicDay codec test $extension",
                    uri = uri.toString(),
                    source = "Локальный файл",
                    local = true
                )
                library.dao().remember(track)
                val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                lateinit var future: ListenableFuture<MediaController>
                instrumentation.runOnMainSync {
                    future = MediaController.Builder(app, token).buildAsync()
                }
                try {
                    val controller = future.get(15, TimeUnit.SECONDS)
                    try {
                        instrumentation.runOnMainSync {
                            controller.setMediaItem(track.media())
                            controller.prepare()
                            controller.play()
                        }
                        assertProgress(instrumentation, controller, track.id)
                    } finally {
                        instrumentation.runOnMainSync {
                            controller.pause()
                            controller.clearMediaItems()
                        }
                    }
                } finally {
                    instrumentation.runOnMainSync { MediaController.releaseFuture(future) }
                }
            } finally {
                if(extension=="mp3") prefs.edit().apply{
                    if(hadLeveling) putBoolean("replay_gain",oldLeveling) else remove("replay_gain")
                }.commit()
                resolver.delete(uri, null, null)
                library.openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id = ?", arrayOf(trackId))
            }
        }
    }

    private fun assertProgress(
        instrumentation: Instrumentation, controller: MediaController, expectedId: String
    ) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        var firstPositionMs: Long? = null
        var observation = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            var advanced = false
            var error: String? = null
            instrumentation.runOnMainSync {
                val actualId = controller.currentMediaItem?.mediaId
                val position = controller.currentPosition
                val state = controller.playbackState
                val playing = controller.isPlaying
                error = controller.playerError?.errorCodeName
                observation = "id=$actualId position=$position state=$state playing=$playing error=$error"
                if (actualId == expectedId && state == Player.STATE_READY && playing) {
                    val first = firstPositionMs
                    if (first == null) firstPositionMs = position else advanced = position - first >= 250
                }
            }
            assertTrue("$expectedId failed: $observation", error == null)
            if (advanced) {
                println("$expectedId advanced at least 250 ms: $observation")
                return
            }
            SystemClock.sleep(50)
        }
        fail("$expectedId did not advance: $observation")
    }
}
