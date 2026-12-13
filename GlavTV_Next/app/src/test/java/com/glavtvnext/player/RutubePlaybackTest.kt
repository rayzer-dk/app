package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class RutubePlaybackTest {
    private val url="https://rutube.ru/video/0123456789abcdef0123456789abcdef/"
    @Test fun onlyCanonicalPublisherPagesArePlayable(){
        val video=Video(videoId(url),"Fixture",url,mime=RUTUBE_PAGE)
        assertTrue(officialPagePlayback(video))
        assertEquals(MediaKind.VIDEO,video.mediaKind())
        assertFalse(officialPagePlayback(video.copy(url=url+"?token=example")))
        assertFalse(officialPagePlayback(video.copy(url=url.replace("rutube.ru","example.org"))))
        assertFalse(officialPagePlayback(video.copy(url="https://rutube.ru/")))
    }
}
