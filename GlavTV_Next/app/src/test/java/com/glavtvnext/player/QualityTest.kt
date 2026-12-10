package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class QualityTest {
 @Test fun exact(){assertEquals(1080,chooseHeight(1080,listOf(480,720,1080)))}
 @Test fun lower(){assertEquals(720,chooseHeight(1080,listOf(480,720)));assertEquals(480,chooseHeight(720,listOf(480,1080)))}
 @Test fun higherOnly(){assertEquals(720,chooseHeight(480,listOf(720,1080)))}
 @Test fun autoAndEmpty(){assertNull(chooseHeight(null,listOf(720)));assertNull(chooseHeight(1080,emptyList()))}
 @Test fun invalidHeights(){assertEquals(2160,chooseHeight(1080,listOf(-1,0,2160)));assertNull(chooseHeight(1080,listOf(-1,0)))}
 @Test fun rtsp(){assertTrue(playableUrl("rtsp://example.org/live"));assertFalse(playableUrl("http://example.org/live"))}
}
