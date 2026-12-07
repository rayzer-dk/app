package dk.musicday.app

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class MusicLoudnessAudioProcessorTest {
    @Test fun media3PipelineCanPollBeforeAudioAndAfterFlush() {
        val processor = MusicLoudnessAudioProcessor()
        val pipeline = AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(processor))
        val format = AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, pipeline.configure(format))
        pipeline.flush()
        // getOutput polls the processor with the shared empty buffer before the
        // first actual decoded input. Do not copy that buffer into itself.
        assertFalse(pipeline.output.hasRemaining())
        val firstFrame = ByteBuffer.allocateDirect(format.bytesPerFrame).order(ByteOrder.nativeOrder())
        firstFrame.putShort(1_000).putShort(-1_000).flip()
        pipeline.queueInput(firstFrame)
        val out = pipeline.output
        assertEquals(1_000, out.short.toInt())
        assertEquals(-1_000, out.short.toInt())
        pipeline.flush()
        processor.setAdaptive(enabled = true, startNewTrack = true)
        assertFalse(pipeline.output.hasRemaining())
    }

    @Test fun levelsPcmWithoutLosingFramesAndBypassesOrResetsImmediately() {
        val processor = MusicLoudnessAudioProcessor()
        val rate = 8_000
        val samples = rate * 2 * 12
        val format = AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush()

        fun audio(frames: Int): ByteBuffer =
            ByteBuffer.allocateDirect(frames * format.bytesPerFrame).order(ByteOrder.nativeOrder()).apply {
                repeat(frames) {
                    putShort(16_000)
                    putShort(-16_000)
                }
                flip()
            }

        val input = audio(rate * 12)
        processor.setAdaptive(enabled = true, startNewTrack = true, trackId = "test-loud")
        processor.queueInput(input)
        val output = processor.output
        assertEquals(0, input.remaining())
        assertEquals(samples * Short.SIZE_BYTES, output.remaining())
        assertEquals(16_000, output.short.toInt())
        assertEquals(-16_000, output.short.toInt())
        assertTrue(output.getShort(output.limit() - 4).toInt() in 6_360..6_380)
        assertTrue(output.getShort(output.limit() - 2).toInt() in -6_380..-6_360)
        output.position(output.limit())

        processor.setAdaptive(enabled = true, startNewTrack = true, trackId = "test-loud")
        processor.queueInput(audio(1))
        assertTrue(processor.output.short.toInt() in 6_360..6_380)
        processor.setAdaptive(enabled = true, startNewTrack = true, trackId = "test-next")
        processor.queueInput(audio(1))
        assertEquals(16_000, processor.output.short.toInt())

        processor.setAdaptive(enabled = false, startNewTrack = false)
        val bypass = audio(10)
        processor.queueInput(bypass.duplicate())
        assertEquals(bypass, processor.output)
    }
}
