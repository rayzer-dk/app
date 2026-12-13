package com.glavtvnext.player

import org.junit.Assert.*
import org.junit.Test

class OriginalPackTest {
    private val prefix="GlavTV_FULL/www/GlavTV/"
    @Test fun normalizesOriginalCaseMismatch(){
        assertEquals("services/kinovod/kinovodService.inc",originalPackPath(prefix+"services/kinovod/KinovodService.inc"))
    }
    @Test fun excludesPrivateStateAndUnsafePaths(){
        assertNull(originalPackPath("GlavTV_FULL/www/GlavTV-cfg/auth.ini"))
        assertNull(originalPackPath(prefix+"services/mosfilm/setting.json"))
        assertNull(originalPackPath(prefix+"services/mosfilm/local.ini"))
        assertNull(originalPackPath(prefix+"services/mosfilm/../../index.php"))
        assertNull(originalPackPath(prefix+"services/unknown/unknownService.inc"))
        assertNull(originalPackPath(prefix+"identifier.sqlite"))
        assertNull(originalPackPath(prefix+"update_5.0.6_2.zip"))
        assertEquals("services/mosfilm/mosfilmService.inc",originalPackPath(prefix+"services/mosfilm/mosfilmService.inc"))
    }
    @Test fun reportsMissingOriginalImplementationsWithoutInventingThem(){
        val omitted=setOf("kinogo","chto_gde_kogda","peredelka","svoyaigra")
        val ids=(originalSources+additionalSources).map{it.id}.filterNot{it in omitted}
        val files=ids.map{"services/$it/${it}Service.inc"}.toSet()
        val report=originalPackReport(files)
        assertEquals(56,report.implementations)
        assertEquals(omitted,report.missing.toSet())
        assertEquals(0,report.descriptors)
    }
}
