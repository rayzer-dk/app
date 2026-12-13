package com.glavtvnext.player
import org.junit.Assert.*
import org.junit.Test
class NativePhp86DiagnosticsTest {
    @Test fun missingRuntimeIsNotAdvertisedAsReady(){
        assertTrue(describeNativePhp86(null).contains("не запущен"))
        assertTrue(describeNativePhp86("broken").contains("некорректный"))
    }
    @Test fun actualCapabilitiesReportListsMissingExtensions(){
        val text=describeNativePhp86("""8.6.0|{"provider_extensions":["mbstring","sqlite3"]}""")
        assertTrue(text.contains("PHP 8.6.0 запущен"))
        assertTrue(text.contains("curl"))
        assertTrue(text.contains("openssl"))
        assertFalse(text.contains("mbstring"))
        assertFalse(text.contains("sqlite3"))
    }
    @Test fun capabilitiesDoNotClaimProviderSuccess(){
        val extensions=legacyPhpExtensions.joinToString(","){ "\""+it+"\"" }
        val text=describeNativePhp86("""8.6.0|{"provider_extensions":[$extensions]}""")
        assertTrue(text.contains("Работа поставщиков ещё не подтверждена"))
    }
}
