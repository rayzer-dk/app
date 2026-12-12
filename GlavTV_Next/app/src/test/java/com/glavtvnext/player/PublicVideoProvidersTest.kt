package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test

class PublicVideoProvidersTest {
    @Test fun nasaSearchAndMedia(){
        val raw="""{"collection":{"metadata":{"total_hits":40},"items":[{"data":[{"nasa_id":"ABC 1","media_type":"video","title":"Space"}],"links":[{"href":"https://images-assets.nasa.gov/video/ABC/preview.jpg"}]}]}}"""
        val result=parseNasaVideos(raw,1)
        assertEquals("Space",result.items.single().title)
        assertTrue(result.next)
        assertTrue(validLookupBookmark("nasa_video",result.items.single().url))
        assertEquals("https://images-assets.nasa.gov/video/ABC/abc~medium.mp4",nasaVideoAsset("""{"collection":{"items":[{"href":"https://evil.test/a.mp4"},{"href":"https://images-assets.nasa.gov/video/ABC/abc~medium.mp4"}]}}"""))
    }
    @Test fun locVideoOnly(){
        val raw="""{"pagination":{"total":3},"results":[{"title":"History","url":"https://www.loc.gov/item/abc/","online_format":["video"],"image_url":["//cdn.loc.gov/a.jpg"]},{"title":"Book","url":"https://www.loc.gov/item/b/","online_format":["text"]}]}"""
        val item=parseLocVideos(raw,1).items.single()
        assertEquals("https://cdn.loc.gov/a.jpg",item.image)
        assertTrue(validLookupBookmark("loc_video",item.url))
    }
    @Test fun commonsPublicDomainAndImages(){
        val raw="""{"query":{"pages":[{"title":"File:River.webm","imageinfo":[{"mime":"video/webm","descriptionurl":"https://commons.wikimedia.org/wiki/File:River.webm","thumburl":"https://upload.wikimedia.org/thumb/a.jpg","extmetadata":{"LicenseShortName":{"value":"Public domain"}}}]},{"title":"File:Other.webm","imageinfo":[{"mime":"video/webm","descriptionurl":"https://commons.wikimedia.org/wiki/File:Other.webm","extmetadata":{"LicenseShortName":{"value":"Unknown"}}}]}]}}"""
        val row=parseCommonsVideos(raw,1).items.single()
        assertEquals("River",row.title)
        assertTrue(validLookupBookmark("commons_video",row.url))
        assertFalse(validLookupBookmark("commons_video","https://evil.test/wiki/File:River.webm"))
    }
}
