package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test

class MetadataArtworkTest {
    @Test fun originalImageAliasesAndSafety(){
        assertEquals("ntv",originalChannelLogo("НТВ HD"))
        assertEquals("ort",originalChannelLogo("Первый канал"))
        assertNull(originalChannelLogo("НТВ Плюс"))
        assertEquals("https://mults.info/a.jpg",safeMetadataImage("/a.jpg","https://mults.info/"))
        assertEquals("",safeMetadataImage("http://example.test/a.jpg"))
        assertEquals("",safeMetadataImage("https://example.test/a.jpg?token=secret"))
        assertEquals("",safeMetadataImage("https://example.test/video.mp4"))
    }
    @Test fun oldCatalogPosterFields(){
        val movie=parseProviderMetadata("zona","""[{"name":"Film","year":2024,"coverUrl":"https://example.test/cover.jpg"}]""").single()
        assertEquals("https://example.test/cover.jpg",movie.image)
        val f=parseProviderMetadata("filmix2","""[{"title":"Movie","poster":"https://example.test/poster.png"}]""").single()
        assertEquals("https://example.test/poster.png",f.image)
        val tv=parseProviderMetadata("tivix","""{"Tivix.co channels id list":{"1":{"title":"TV","image_url":"https://example.test/logo.png"}}}""").single()
        assertEquals("https://example.test/logo.png",tv.image)
    }
    @Test fun favoriteRetainsCover(){
        val row=LookupItem("Space","https://images.nasa.gov/details/ABC","https://images-assets.nasa.gov/preview.jpg","Description")
        assertEquals(listOf(row),decodeLookupFavorites("nasa_video",encodeLookupFavorites("nasa_video",listOf(row))))
    }
}
