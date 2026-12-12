package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class OriginalCoreCompatibilityTest{
    private val base="http://127.0.0.1:19090/GlavTV/"
    // Produced by the actual Channel/Item/Pager/XmlTools classes from the provided full archive.
    @Test fun originalSerializedFields(){
        val xml="""<channel>
    <title>Compatibility test</title>
    <optDisplayParams><![CDATA[translation]]></optDisplayParams>
    <template>icon-table</template>
    <searchUrl>/GlavTV/?srv=example&amp;req=search</searchUrl>
    <pager><current>1</current><perPage>10</perPage><pages>3</pages><total>25</total></pager>
    <items><item><title>Sample</title><description>Test</description>
        <thumbnail>https://example.org/poster.jpg</thumbnail>
        <quality>1080p</quality><translation>Original</translation>
        <enclosures><enclosure url="https://example.org/demo.m3u8" type="application/x-mpegURL" /></enclosures>
    </item></items>
</channel>"""
        val page=parseLegacyPage(xml,base)
        val node=page.nodes.single()
        assertEquals(3,page.totalPages)
        assertEquals("1080p",node.quality)
        assertEquals("Original",node.translation)
        assertEquals("https://example.org/poster.jpg",node.image)
        assertEquals(MediaKind.VIDEO,node.media.single().mediaKind())
        assertTrue(node.media.single().description.contains("1080p"))
    }
    @Test fun audioPhotoAndVideoInOriginalFormat(){
        val p=parseLegacyPage("""<channel><item><title>Media</title><enclosures>
        <enclosure url="https://example.org/music.flac" type="audio/flac"/>
        <enclosure url="https://example.org/photo.webp" type="image/webp"/>
        <enclosure url="https://example.org/video.mp4" type="video/mp4"/>
        <enclosure url="https://example.org/rejected.mp4" type="command"/>
        <enclosure url="https://example.org/another.mp4" type="video/mp4" headers="Cookie,secret"/>
        </enclosures></item></channel>""",base)
        val media=p.nodes.single().media
        assertEquals(listOf(MediaKind.AUDIO,MediaKind.IMAGE,MediaKind.VIDEO),media.map{it.mediaKind()})
        assertEquals("https://example.org/photo.webp",media[1].image)
    }
}
