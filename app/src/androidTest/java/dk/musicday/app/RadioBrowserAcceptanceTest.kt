package dk.musicday.app

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioBrowserAcceptanceTest {
 private fun View.walk():Sequence<View> = sequence {
  yield(this@walk)
  val group=this@walk as? ViewGroup
  if(group!=null)for(i in 0 until group.childCount)yieldAll(group.getChildAt(i).walk())
 }
 @Test fun controlsVisibleOnRadioTab(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   scenario.onActivity{a->
    fun views()=a.window.decorView.walk().filter{it.isShown}
    val tab=views().filterIsInstance<TextView>().first{it.text.toString()=="Радио"}
    assertTrue(tab.performClick())
    for(desc in listOf("Страна радио","Поиск радиостанций","Жанры и сортировка радио"))
     assertTrue(desc,views().any{it.contentDescription==desc&&it.isClickable})
   }
  }
 }
 @Test fun stationSearchAndCountryWorkTogether(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val options=RadioBrowse.mode("all","DK",true)
  val hits=LiveNetworkRetry.dns{Catalog.search(c,"radio","DR P3",options,"radio",true)}.rows
  assertTrue("No playable Danish stations were returned",hits.isNotEmpty())
  assertTrue(hits.any{it.title.contains("DR P3",ignoreCase=true)})
  assertTrue(hits.all{it.artist==RadioBrowse.countryName("DK")&&it.source=="Радио"})
 }
}
