package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class MediaFormatsTest {
    @Test fun caseInsensitiveExtensionAndMime(){
        assertEquals("video/x-matroska",mimeFromUrl("https://example.test/Film.MKV?x=1"))
        assertEquals("application/x-mpegURL",resolveMediaMime("application/vnd.apple.mpegurl; charset=utf-8","https://example.test/live"))
        assertEquals("audio/flac",resolveMediaMime("application/octet-stream","https://example.test/a.flac"))
        assertEquals("image/svg+xml",mimeFromUrl("https://example.test/logo.svg"))
        assertEquals("",resolveMediaMime("text/html","https://example.test/a.mp4"))
        assertEquals("",resolveMediaMime("input","https://example.test/a.mp4"))
        assertEquals("application/vnd.ms-sstr+xml",mimeFromUrl("https://example.test/video.ism/Manifest"))
    }
    @Test fun mixedJsonPreservesArtworkAndType(){
        val rows=parseJson("""[{"title":"Music","url":"/song.ogg","poster":"/cover.webp","mime":"audio/ogg"},{"name":"Picture","src":"/photo.avif"},{"title":"Movie","url":"/movie","contentType":"video/webm","preview":"/preview.png"}]""","https://example.test/catalog.json")
        assertEquals(listOf(MediaKind.AUDIO,MediaKind.IMAGE,MediaKind.VIDEO),rows.map{it.mediaKind()})
        assertEquals("https://example.test/cover.webp",rows[0].image)
        assertEquals(rows[1].url,videoArtwork(rows[1]))
        assertEquals("video/webm",rows[2].mime)
        assertEquals("https://example.test/preview.png",rows[2].image)
    }
    @Test fun playlistAndOriginalXmlSupportAudioImages(){
        val m3u="#EXTM3U\n#EXTINF:-1 tvg-logo=\"/logo.svg\",Radio\n/song.mp3\n#EXTINF:-1,Photo\n/photo.jpg"
        val rows=parseM3u(m3u,"https://example.test/list.m3u")
        assertEquals(listOf(MediaKind.AUDIO,MediaKind.IMAGE),rows.map{it.mediaKind()})
        assertEquals("https://example.test/logo.svg",rows.first().image)
        val xml="""<channel><item><title>Radio</title><enclosure type="audio/x-flac" url="/song.flac"/></item><item><title>Photo</title><enclosure type="image/webp" url="/photo.webp"/></item><item><title>Page</title><enclosure type="input" url="/x.mp4"/></item></channel>"""
        assertEquals(listOf(MediaKind.AUDIO,MediaKind.IMAGE),parseGlavXml(xml,"https://example.test/catalog.xml").map{it.mediaKind()})
    }
    @Test fun htmlExplicitTagsOnly(){
        val html="""<html><video title="Film" poster="https://example.test/p.jpg"><source src="https://example.test/movie.webm" type="video/webm"></video><audio title="Music" src="https://example.test/s.mp3"></audio><img alt="Photo" src="https://example.test/a.png"><iframe src="https://example.test/secret.mp4"></iframe><script>var x='https://example.test/hidden.mp4'</script><img src="http://example.test/no.jpg"></html>"""
        val rows=parseLocalMediaHtml(html)
        assertEquals(listOf(MediaKind.VIDEO,MediaKind.AUDIO,MediaKind.IMAGE),rows.map{it.mediaKind()})
        assertEquals("https://example.test/p.jpg",rows.first().image)
    }
    @Test fun resolverTypesAndArtworkStayCompatible(){
        assertEquals(RADIOPOTOK_PAGE,resolveMediaMime(RADIOPOTOK_PAGE,"https://example.test/radio"))
        assertEquals(MediaKind.AUDIO,mediaKind(RADIOPOTOK_PAGE,"https://example.test/radio"))
        assertEquals(MediaKind.VIDEO,mediaKind(YOUTUBE_PAGE,"https://example.test/watch"))
        assertEquals("https://example.test/logo.svg",safeMetadataImage("https://example.test/logo.svg"))
        assertEquals("https://example.test/p.avif",safeMetadataImage("https://example.test/p.avif"))
        assertEquals("",safeMetadataImage("https://example.test/a.svg?token=secret"))
    }
}
