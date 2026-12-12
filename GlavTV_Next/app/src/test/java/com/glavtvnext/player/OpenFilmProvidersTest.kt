package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class OpenFilmProvidersTest {
    private val id="12345678-1234-1234-1234-123456789abc"
    private fun blender()=JSONObject().put("uuid",id).put("name","Film").put("isLocal",true).put("nsfw",false)
        .put("privacy",JSONObject().put("id",1)).put("licence",JSONObject().put("id",1).put("label","CC BY"))
        .put("channel",JSONObject().put("name","blender_open_movies").put("host","video.blender.org"))
        .put("thumbnailPath","/lazy-static/thumbnails/film.jpg")
    @Test fun blenderCatalogOnlyOfficialPublicChannel(){
        val obj=JSONObject().put("total",40).put("data",JSONArray().put(blender()).put(blender().put("nsfw",true)).put(blender().put("isLocal",false)))
        val rows=parseBlenderVideos("blender_movies",obj.toString(),1)
        assertEquals(1,rows.items.size)
        assertTrue(rows.next)
        assertTrue(validLookupBookmark("blender_movies",rows.items.single().url))
        assertTrue(parseBlenderVideos("blender_studio",obj.toString(),1).items.isEmpty())
    }
    @Test fun blenderStreamOnlyPublicPublisherMedia(){
        val obj=blender().put("streamingPlaylists",JSONArray().put(JSONObject().put("playlistUrl","https://evil.test/a.m3u8"))
            .put(JSONObject().put("playlistUrl","https://video.blender.org/static/a.m3u8")))
        assertEquals(OpenStream("https://video.blender.org/static/a.m3u8","application/x-mpegURL"),blenderStream("blender_movies",obj.toString(),id))
        assertNull(blenderStream("blender_movies",obj.put("privacy",JSONObject().put("id",2)).toString(),id))
    }
    @Test fun archiveRequiresExplicitLicenceAndCollection(){
        val row=JSONObject().put("identifier","Film_1").put("title","Historical film").put("mediatype","movies")
            .put("collection",JSONArray().put("prelinger")).put("licenseurl","http://creativecommons.org/licenses/publicdomain/")
        val response=JSONObject().put("response",JSONObject().put("numFound",40).put("docs",JSONArray().put(row).put(JSONObject(row.toString()).put("licenseurl","https://evil.test/publicdomain/"))))
        val film=parsePrelingerVideos(response.toString(),1).items.single()
        assertTrue(validLookupBookmark("prelinger",film.url))
        assertEquals(film.image,safeMetadataImage(film.image))
        assertEquals(listOf(film),decodeLookupFavorites("prelinger",encodeLookupFavorites("prelinger",listOf(film))))
        assertFalse(isPublicDomainLicence("https://creativecommons.org.evil.test/publicdomain/zero/1.0/"))
        assertTrue(openFilmUrl("prelinger","history",2).contains("page=2"))
    }
}
