package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class ArchivePlaybackTest {
    @Test fun archiveChecksItemRightsAndFile(){
        val meta=JSONObject().put("identifier","Film_1").put("mediatype","movies").put("collection",JSONArray().put("feature_films"))
            .put("licenseurl","https://creativecommons.org/publicdomain/zero/1.0/")
        val good=JSONObject().put("name","Film 1.mp4").put("format","MPEG4").put("size","1000")
        val root=JSONObject().put("metadata",meta).put("files",JSONArray().put(good)
            .put(JSONObject(good.toString()).put("private","true").put("size","100")))
        assertEquals("https://archive.org/download/Film_1/Film%201.mp4",archiveMp4("archive_films",root.toString(),"Film_1"))
        assertNull(archiveMp4("archive_animation",root.toString(),"Film_1"))
        meta.put("access-restricted-item","true")
        assertNull(archiveMp4("archive_films",root.toString(),"Film_1"))
    }
    @Test fun commonsRechecksLicenseBeforePlayback(){
        val url="https://commons.wikimedia.org/wiki/File:River.webm"
        val info=JSONObject().put("descriptionurl",url).put("url","https://upload.wikimedia.org/river.webm").put("mime","video/webm")
            .put("extmetadata",JSONObject().put("LicenseShortName",JSONObject().put("value","Public domain")))
        val root=JSONObject().put("query",JSONObject().put("pages",JSONArray().put(JSONObject().put("imageinfo",JSONArray().put(info)))))
        assertEquals(OpenStream("https://upload.wikimedia.org/river.webm","video/webm"),commonsPublicStream(root.toString(),url))
        info.put("url","https://other.example/river.webm")
        assertNull(commonsPublicStream(root.toString(),url))
    }
    @Test fun studioPublicPageWithoutLicenseDoesNotResolve(){
        val id="12345678-1234-1234-1234-123456789abc"
        val item=JSONObject().put("uuid",id).put("name","Studio").put("isLocal",true).put("nsfw",false)
            .put("privacy",JSONObject().put("id",1)).put("channel",JSONObject().put("name","blender_studio").put("host","video.blender.org"))
        val page=JSONObject().put("total",1).put("data",JSONArray().put(item))
        assertEquals(1,parseBlenderVideos("blender_studio",page.toString(),1).items.size)
        assertNull(blenderStream("blender_studio",item.toString(),id))
    }
    @Test fun separateArchiveCollections(){
        assertEquals(4,archiveCollections.size)
        assertTrue(openFilmUrl("archive_animation","animation",2).contains("collection%3Aanimationandcartoons"))
        assertTrue(validLookupBookmark("archive_films","https://archive.org/details/Film_1"))
    }
}
