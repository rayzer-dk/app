package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EasyAppsCacheTest {
 @Test fun languagePagesAndAlbumMetadataAreCachedSeparately(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val raw="""[{"id":123,"singer":"Artist","title":"Track","album":"Album","url":"https://labs.easyapps.kz/apps/z3/data/stream.mp3?u=fixture"}]"""
  val ru=EasyAppsCatalog.decode(raw,"ru")
  val uk=EasyAppsCatalog.decode(raw,"uk")
  val key="easyapps-test:"+java.util.UUID.randomUUID()
  Catalog.saveEasyCached(c,key+":ru",ru)
  Catalog.saveEasyCached(c,key+":uk",uk)
  assertEquals(ru,Catalog.easyCached(c,key+":ru")?.second)
  assertEquals(uk,Catalog.easyCached(c,key+":uk")?.second)
  assertEquals("Album",Catalog.easyCached(c,key+":ru")?.second?.single()?.album)
  assertNull(Catalog.easyCached(c,key+":other"))
  assertTrue(DownloadRetry.temporary(java.net.SocketTimeoutException()))
  assertFalse(DownloadRetry.temporary(CatalogHttp(403)))
  assertFalse(DownloadRetry.temporary(CatalogHttp(429)))
 }
}
