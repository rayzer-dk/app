package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Z3LiveCatalogTest {
 @Test fun liveNativeCatalogMustReturnRealTracksWithoutWebView(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val raw=LiveNetworkRetry.dns{Z3Catalog.load("","all",null)}
  assertTrue("Native HTTP loader returned fewer than 5 real tracks: "+raw.entries.size,raw.entries.size>=5)
  assertTrue(raw.entries.all{it.title.isNotBlank()&&it.artist.isNotBlank()})
  assertEquals(raw.entries.size,raw.entries.map{it.id}.distinct().size)
  val result=Catalog.search(c,"music","","all","z3",true)
  assertEquals("z3",result.provider)
  assertTrue("Native catalog screen data source is empty",result.rows.size>=5)
  assertTrue(result.rows.all{it.source=="Z3.FM"&&WebPlaybackRoute.trackPage(it)!=null})
 }
}
