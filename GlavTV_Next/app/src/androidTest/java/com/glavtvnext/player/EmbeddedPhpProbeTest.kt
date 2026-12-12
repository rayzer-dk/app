package com.glavtvnext.player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmbeddedPhpProbeTest {
    @Test fun nativePhpExecutesTwoIndependentRequests(){
        assumeTrue(InstrumentationRegistry.getArguments().getString("requireEmbeddedPhp")=="true")
        for (page in 1..2) {
            val result=NativePhp86.probe(page)?.decodeToString() ?: error("PHP native probe failed")
            assertEquals("8.6.0",result.substringBefore('|'))
            val json=JSONObject(result.substringAfter('|'))
            assertEquals(page,json.getInt("page"))
            assertEquals(2,json.getInt("total"))
            android.util.Log.i("PHP_ABI_PROBE","PHP 8.6.0 native request "+page+" OK")
        }
    }
}
