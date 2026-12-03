package dk.musicday.app

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Z3LiveCatalogTest {
 @Test fun liveMobileCatalogMustReachNativeStorage(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  c.getSharedPreferences("z3_visible_catalog",Context.MODE_PRIVATE).edit().clear().commit()
  val intent=Intent(c,WebPlayerActivity::class.java).putExtra("site","z3")
   .putExtra("url","https://m.z3.fm/?sort=views").putExtra("title","Z3.FM")
   .putExtra("auto_catalog",true).putExtra("catalog_mode","all").putExtra("catalog_query","")
  ActivityScenario.launchActivityForResult<WebPlayerActivity>(intent).use { scenario ->
   val deadline=SystemClock.elapsedRealtime()+75_000
   var result:CatalogResult?=null
   while(SystemClock.elapsedRealtime()<deadline){
    result=Z3RenderedCatalog.read(c,"","all")
    if(result!=null&&result.rows.isNotEmpty())break
    SystemClock.sleep(500)
   }
   assertNotNull("Live Z3 website did not produce any importable native catalog rows in Android WebView",result)
   val rows=result!!.rows
   assertTrue("Expected at least 5 real distinct tracks",rows.size>=5)
   assertTrue(rows.all{it.title.isNotBlank()&&it.artist.isNotBlank()&&it.source=="Z3.FM"&&it.uri.isBlank()})
   assertEquals(rows.size,rows.map{it.id}.distinct().size)
   assertTrue(rows.all{WebPlaybackRoute.trackPage(it)!=null})
   assertEquals(android.app.Activity.RESULT_OK,scenario.result.resultCode)
  }
 }
}
