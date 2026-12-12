package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class OfficialPagePlayerTest{
    @Test fun explicitApprovedPagesOnly(){
        val radio=Video("1","Radio","https://radiopotok.ru/radio/1323",mime=RADIOPOTOK_PAGE)
        assertTrue(officialPagePlayback(radio))
        assertFalse(officialPagePlayback(radio.copy(url="http://radiopotok.ru/radio/1323")))
        assertFalse(officialPagePlayback(radio.copy(url="https://radiopotok.ru.evil.test/radio/1323")))
        assertFalse(officialPagePlayback(radio.copy(url="https://radiopotok.ru/radio/1323?token=x")))
        assertTrue(officialPagePlayback(Video("2","TV","https://www.1tv.ru/shows/chto-gde-kogda/vypuski/example",mime=FIRST_CHANNEL_PAGE)))
        assertFalse(officialPagePlayback(Video("3","Other","https://www.1tv.ru/news/",mime=FIRST_CHANNEL_PAGE)))
        assertTrue(officialPagePlayback(Video("4","NTV","https://www.ntv.ru/peredacha/svoya_igra/m123/o456/video",mime=NTV_PAGE)))
    }
    @Test fun pageNavigationRemainsOnPublisher(){
        val root="https://www.radiopotok.ru/radio/1323"
        assertTrue(officialPageNavigation(root,"https://radiopotok.ru/radio/2"))
        assertFalse(officialPageNavigation(root,"https://other.radiopotok.ru/radio/2"))
        assertFalse(officialPageNavigation(root,"https://evil.test/"))
        assertFalse(officialPageNavigation(root,"file:///data/local/tmp/test"))
        assertFalse(officialPageNavigation(root,"http://radiopotok.ru/radio/2"))
        assertFalse(officialPageNavigation(root,"https://radiopotok.ru:8443/radio/2"))
    }
    @Test fun radioPagingAndDeclaredAudio(){
        assertTrue(supportsCataloguePaging(radioPotokFeed))
        assertTrue(runCatching{parseRadioPotokCatalog("<html></html>",2)}.isFailure)
        val media=radioPotokMedia("""<audio><source src="https://example.test/live" type="audio/flac"></audio>""","https://radiopotok.ru/radio/1323")
        assertEquals("audio/flac",media?.second)
    }
}
