package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test

class BundledChannelMetadataTest {
    @Test fun onlyPlainDirectoryMetadata() {
        val raw="""{"tivix":[["TV","Новости"],["https://example.test/stream","TV"],["Restricted","18+"],["TV","Новости"]]}"""
        val row=parseBundledChannels("tivix",raw).single()
        assertEquals("TV",row.title)
        assertEquals("Новости",row.genre)
        assertTrue(row.description.isEmpty())
        assertTrue(runCatching{parseBundledChannels("unknown",raw)}.isFailure)
    }
}
