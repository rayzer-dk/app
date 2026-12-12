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
    }
}
