package com.glavtvnext.player

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativePhp86RuntimeTest {
    @Test fun actualEmbeddedRuntimeRepeatsRequests(){
        // Normal Kotlin APK has no native libraries; only the explicitly staged build runs this test.
        assumeTrue(InstrumentationRegistry.getArguments().getString("php86Native")=="true")
        val first=NativePhp86.check(1)
        assertNotNull("PHP native libraries did not load or execute",first)
        assertEquals("8.6.0|{\"page\":1,\"total\":2}",first)
        assertEquals("8.6.0|{\"page\":2,\"total\":2}",NativePhp86.check(2))
        assertEquals(first,NativePhp86.check(1))
        val report=requireNotNull(NativePhp86.check(3))
        assertTrue(report.startsWith("8.6.0|"))
        val capabilities=org.json.JSONObject(report.substringAfter("|"))
        assertEquals("127.0.0.1",capabilities.getString("loopback"))
        for(name in listOf("json","session","filter","zlib"))assertTrue("Missing "+name,capabilities.getBoolean(name))
        for(name in listOf("dns_records","dns_mx","dns_mx_alias"))assertFalse("Unsupported advanced DNS exposed: "+name,capabilities.getBoolean(name))
        assertTrue(capabilities.getBoolean("hostname_resolution"))
    }
}
