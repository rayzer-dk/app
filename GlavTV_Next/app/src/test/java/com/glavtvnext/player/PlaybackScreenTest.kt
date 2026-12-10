package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class PlaybackScreenTest {
 @Test fun elapsedTime(){assertEquals("00:00",playbackTime(0));assertEquals("02:44",playbackTime(164000));assertEquals("1:02:03",playbackTime(3723000));assertEquals("00:00",playbackTime(-1))}
}
