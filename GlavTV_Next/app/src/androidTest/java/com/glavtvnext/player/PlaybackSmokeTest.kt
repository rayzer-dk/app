package com.glavtvnext.player

import android.os.SystemClock
import android.view.SurfaceView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackSmokeTest {
    private fun play(sample: PublicSample, target: Int?, expectedHeight: Int?) {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val frame = AtomicBoolean(false)
        val error = AtomicReference<String?>(null)
        var player: ExoPlayer? = null
        try {
            scenario.onActivity { activity ->
                val surface = SurfaceView(activity)
                activity.setContentView(surface)
                val p = ExoPlayer.Builder(activity).build()
                player = p
                p.setVideoSurfaceView(surface)
                p.volume = 0f
                p.addListener(object : Player.Listener {
                    override fun onTracksChanged(tracks: Tracks) { applyPreferredHeight(p, tracks, target) }
                    override fun onRenderedFirstFrame() { frame.set(true) }
                    override fun onPlayerError(e: PlaybackException) { error.set(e.errorCodeName) }
                })
                p.setMediaItem(MediaItem.Builder().setUri(sample.url).setMimeType(sample.mime).build())
                p.prepare()
                p.play()
            }
            val deadline = SystemClock.elapsedRealtime() + 90_000
            var height = 0
            var position = 0L
            var playing = false
            while (SystemClock.elapsedRealtime() < deadline && error.get() == null) {
                scenario.onActivity {
                    val p = requireNotNull(player)
                    height = p.videoSize.height
                    position = p.currentPosition
                    playing = p.isPlaying
                }
                if (frame.get() && playing && position >= 1000 && height > 0 && (expectedHeight == null || height == expectedHeight)) break
                Thread.sleep(250)
            }
            assertNull("Playback error: "+sample.name,error.get())
            assertTrue("No video frame: "+sample.name,frame.get())
            assertTrue("Playback did not progress: "+sample.name,position >= 1000)
            assertTrue("No decoded video dimensions",height > 0)
            if (expectedHeight != null) assertEquals("Unexpected actual resolution",expectedHeight,height)
            println("PLAYBACK_OK: "+sample.name+" actual="+height+"p position="+position)
        } finally {
            scenario.onActivity { player?.release() }
            scenario.close()
        }
    }
    @Test fun hls1080() = play(publicSamples[0],1080,1080)
    @Test fun hls720() = play(publicSamples[0],720,720)
    @Test fun hls480() = play(publicSamples[0],480,480)
    @Test fun hlsFallback480() = play(publicSamples[1],1080,480)
    @Test fun dashAuto() = play(publicSamples[2],null,null)
    @Test fun ntvActualPlayback(){
        val entries=runBlocking{loadNtvCatalog()}
        assertTrue(entries.isNotEmpty())
        val resolved=runBlocking{resolveNtv(entries.first())}
        play(PublicSample("NTV public episode",resolved.url,resolved.mime),null,null)
    }
    @Test fun realOpenFilmPlayback(){
        // Real licensed film from the same existing catalogue and resolver used by the UI.
        // Never substitute a generic sample if a live catalogue or stream is unavailable.
        val entries=loadOpenFilms("blender_movies","library",1).items
        assertTrue("Real film catalogue is empty",entries.isNotEmpty())
        val resolved=runBlocking{
            var result:Video?=null
            for(row in entries.take(8)){
                try{result=resolveOpenFilm("blender_movies",row);if(result!=null)break}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){}
            }
            result
        }?:throw AssertionError("No authorized stream in real film catalogue")
        assertEquals("blender_movies",resolved.sourceId)
        play(PublicSample("Real open film: "+resolved.title,resolved.url,resolved.mime),720,null)
    }
    @Test fun firstChannelActualPlayback() {
        // Test a real public catalog entry, using the same adapter as the application.
        // No login, region changes or access-control workarounds.
        val entries = runBlocking { loadFirstChannel() }
        assertTrue("Public catalog is empty", entries.isNotEmpty())
        // A publisher collection can contain articles or episodes without a public
        // media enclosure. Try a bounded set of actual entries; never bypass access
        // controls and never substitute a sample stream for this live-provider test.
        val failures = mutableListOf<String>()
        val resolved = runBlocking {
            var playable: Video? = null
            for (item in entries.take(8)) {
                try {
                    playable = resolveFirstChannel(item)
                    break
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures.add(e.javaClass.simpleName)
                }
            }
            playable
        } ?: throw AssertionError("No public media in first ${minOf(entries.size,8)} publisher entries: $failures")
        assertTrue("No playable HTTPS stream", httpsUrl(resolved.url))
        assertTrue("Unsupported media", resolved.mime in setOf("application/x-mpegURL","application/dash+xml","video/mp4"))
        play(PublicSample("First Channel public episode", resolved.url, resolved.mime), null, null)
    }
}
