package com.glavtvnext.player

import org.junit.Test
import org.junit.Assert.*

class BuiltinCatalogTest {
    @Test fun defaultSourcesAndDisable() {
        assertEquals(12,mergeBuiltinFeeds(emptyList(),emptySet()).size)
        val f=builtinFeeds.first()
        assertEquals(11,mergeBuiltinFeeds(emptyList(),setOf(f.id)).size)
        assertEquals(builtinFeeds.size,mergeBuiltinFeeds(listOf(f),emptySet()).size)
        assertTrue(builtinFeeds.filter{it.type==YOUTUBE_ATOM}.all { officialChannelFor(it)!=null })
        assertNull(officialChannelFor(f.copy(sourceId="peredelka")))
    }
    @Test fun originalYoutubeProviderSeparateStudioFeeds(){
        val feeds=builtinFeeds.filter{it.sourceId=="youtube"}
        assertEquals(3,feeds.size)
        assertEquals(3,feeds.map{it.id}.distinct().size)
        assertTrue(feeds.all{officialChannelFor(it)!=null && catalogKey(it)=="source:youtube"})
        val one=feeds.first()
        assertFalse(mergeBuiltinFeeds(emptyList(),setOf(one.id)).any{it.id==one.id})
        assertEquals(2,mergeBuiltinFeeds(emptyList(),setOf(one.id)).count{it.sourceId=="youtube"})
    }
    @Test fun officialWatchOnly() {
        assertTrue(youtubeWatchUrl("https://www.youtube.com/watch?v=abcdefghijk"))
        assertFalse(youtubeWatchUrl("https://www.youtube.com.evil.example/watch?v=abcdefghijk"))
        assertFalse(youtubeWatchUrl("https://www.youtube.com/watch?v=abcdefghijk&other=1"))
    }
    @Test fun atomUsesOfficialChannelAndCanonicalLink() {
        val x="""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/"><entry><yt:videoId>abcdefghijk</yt:videoId><yt:channelId>$MOSFILM_CHANNEL</yt:channelId><title>Film</title><link href="https://example.org/false"/><media:group><media:thumbnail url="https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"/></media:group></entry><entry><yt:videoId>lmnopqrstuv</yt:videoId><yt:channelId>UCother</yt:channelId><title>Other</title></entry></feed>"""
        val entry=parseYoutubeAtom(x,MOSFILM_CHANNEL).single()
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk",entry.url)
        assertEquals(YOUTUBE_PAGE,entry.mime)
        assertTrue(entry.image.startsWith("https://i.ytimg.com/"))
    }
    @Test(expected=IllegalArgumentException::class) fun rejectDtd(){
        parseYoutubeAtom("""<!DOCTYPE feed [<!ENTITY x SYSTEM "file:///etc/passwd">]><feed>&x;</feed>""",MOSFILM_CHANNEL)
    }
}
