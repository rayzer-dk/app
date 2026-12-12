package com.glavtvnext.player

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmbeddedPhpProbeTest {
    @Test fun nativePhpExecutesTwoIndependentRequests(){
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("requireEmbeddedPhp")=="true")
        val context=inst.targetContext
        for(page in 1..2){
            val xml=EmbeddedPhpProbe.run(context,page)
            val catalogue=parseLegacyPage(xml,LOCAL_COMPATIBILITY_ROOT)
            assertEquals("PHP ABI probe",catalogue.title)
            assertEquals(page,catalogue.currentPage)
            assertEquals("8.2.29",catalogue.nodes.single().title)
            android.util.Log.i("PHP_ABI_PROBE","PHP 8.2.29 native page "+page+" OK")
        }
    }
}
