package dk.musicday.app

import android.app.SearchManager
import android.content.Context
import android.content.Intent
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
class SearchResetTest {
 private fun View.walk():Sequence<View> = sequence {
  yield(this@walk)
  if(this@walk is ViewGroup) for(i in 0 until childCount) yieldAll(getChildAt(i).walk())
 }
 private fun search(perform:(View)->Unit){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val prefs=c.getSharedPreferences("ui",Context.MODE_PRIVATE)
  val oldProvider=prefs.getString("provider",null)
  val oldLanguage=prefs.getString("content_language",null)
  val migrated=prefs.contains("zk_primary_v1")
  val oldMigrated=prefs.getBoolean("zk_primary_v1",false)
  prefs.edit().putString("provider","easyapps").putString("content_language","uk").putBoolean("zk_primary_v1",true).commit()
  try{
   val intent=Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").setClass(c,MainActivity::class.java).putExtra(SearchManager.QUERY,"Кажанна")
   ActivityScenario.launch<MainActivity>(intent).use{scenario->
    scenario.onActivity{a->
     fun named(s:String)=a.window.decorView.walk().filterIsInstance<TextView>().any{it.isShown&&it.text.toString()==s}
     assertTrue("Search intent did not populate the visible query",named("Кажанна"))
     perform(a.window.decorView)
     assertTrue(a.window.decorView.walk().any{it.isShown&&it.contentDescription=="Источники музыки"})
     assertFalse(named("Кажанна"))
     assertFalse(a.window.decorView.walk().any{it.isShown&&it.contentDescription=="Сбросить поиск"})
    }
   }
  }finally{prefs.edit().putString("provider",oldProvider).putString("content_language",oldLanguage).apply{
   if(migrated)putBoolean("zk_primary_v1",oldMigrated)else remove("zk_primary_v1")
  }.commit()}
 }
 @Test fun clearFromHeader(){search{root->assertTrue(root.walk().first{it.isShown&&it.contentDescription=="Сбросить поиск"}.performClick())}}
 @Test fun selectingAnotherCatalogClearsSearch(){search{root->assertTrue(root.walk().filterIsInstance<TextView>().first{it.isShown&&it.text.toString()=="Вся музыка"}.performClick())}}

 @Test fun sourcesRemainReachableAndCanReturnToZk(){
  val i=InstrumentationRegistry.getInstrumentation()
  val c=i.targetContext
  val prefs=c.getSharedPreferences("ui",Context.MODE_PRIVATE)
  val oldProvider=prefs.getString("provider",null)
  val hadMigration=prefs.contains("zk_primary_v1")
  val oldMigration=prefs.getBoolean("zk_primary_v1",false)
  prefs.edit().putString("provider","zaycev").putBoolean("zk_primary_v1",true).commit()
  try{
   ActivityScenario.launch(MainActivity::class.java).use{scenario->
    scenario.onActivity{a->
     val root=a.window.decorView
     assertFalse(root.walk().filterIsInstance<TextView>().any{it.isShown&&it.text.toString()=="Зайцев.NET · каталог"})
     assertTrue(root.walk().first{it.isShown&&it.contentDescription=="Источники музыки"}.performClick())
    }
    fun find(node:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo?{
     if(node==null)return null
     if(node.isVisibleToUser&&node.isClickable&&node.text?.toString()==label)return node
     for(n in 0 until node.childCount)find(node.getChild(n),label)?.let{return it}
     return null
    }
    val deadline=android.os.SystemClock.elapsedRealtime()+5_000
    var tapped=false
    while(!tapped&&android.os.SystemClock.elapsedRealtime()<deadline){
     i.waitForIdleSync()
     tapped=find(i.uiAutomation.rootInActiveWindow,"ЗК / Easy Apps")?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true
     if(!tapped)android.os.SystemClock.sleep(120)
    }
    assertTrue("The persistent source icon did not expose a selectable ZK entry",tapped)
    i.waitForIdleSync()
    assertEquals("easyapps",prefs.getString("provider",null))
    scenario.onActivity{a->assertTrue(a.window.decorView.walk().any{it.isShown&&it.contentDescription=="Источники музыки"})}
   }
  }finally{prefs.edit().putString("provider",oldProvider).apply{
   if(hadMigration)putBoolean("zk_primary_v1",oldMigration)else remove("zk_primary_v1")
  }.commit()}
 }
}
