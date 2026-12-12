package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class VkLibraryTest {
    @Test fun ownLibraryCanonicalLinksAndPagination() {
        val data = """{"response":{"count":80,"items":[{"owner_id":123,"id":5,"title":"My video","description":"Example","files":{"mp4_720":"https://example.test/x.mp4"},"image":[{"width":120,"url":"https://a.userapi.com/a.jpg"}]},{"owner_id":123,"id":6,"title":"Private","is_private":1},{"owner_id":123,"id":7,"title":"Restricted","content_restricted":1}]}}"""
        val result = parseVkLibrary(data,1)
        assertEquals(1,result.items.size)
        assertEquals("https://vkvideo.ru/video123_5",result.items.single().url)
        assertEquals("https://a.userapi.com/a.jpg",result.items.single().image)
        assertTrue(result.next)
        assertTrue(validLookupBookmark("vkt",result.items.single().url))
        assertTrue(validLookupCredential("vkt","a".repeat(32)))
    }

    @Test fun apiErrorsDoNotLeakProviderPayload() {
        val result = runCatching { parseVkLibrary("""{"error":{"error_code":5,"error_msg":"private token"}}""",1) }
        assertEquals("VK API 5",result.exceptionOrNull()?.message)
    }
}
