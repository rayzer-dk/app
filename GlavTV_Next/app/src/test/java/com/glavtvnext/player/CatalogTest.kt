package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class CatalogTest {
 @Test fun httpsOnly(){assertTrue(httpsUrl("https://example.org/a"));assertFalse(httpsUrl("http://example.org/a"));assertFalse(httpsUrl("https://user@example.org/a"))}
 @Test fun playlist(){val entries=parseM3u("#EXTM3U\n#EXTINF:-1 group-title=\"Cinema, HD\",Film\n/video.mp4\nhttps://example.org/video.mp4\nhttp://example.org/no.mp4", "https://example.org/list.m3u");assertEquals(1,entries.size);assertEquals("Film",entries[0].title);assertEquals("Cinema, HD",entries[0].category)}
 @Test(expected=IllegalArgumentException::class) fun hlsIsNotCatalog(){parseM3u("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=200000\nvideo.m3u8", "https://example.org/list.m3u8")}
}
