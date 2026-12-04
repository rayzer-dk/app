package dk.musicday.app

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryCollectionsTest {
 private val favorite=Track(id="fav:track",title="Favorite",uri="https://example.org/a.mp3",source="Test")
 @Test fun favoritesPersistWhenCatalogMetadataRefreshes() {
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val db=Room.inMemoryDatabaseBuilder(c,Library::class.java).build()
  try {
   val dao=db.dao()
   assertTrue(dao.toggle(favorite))
   dao.remember(favorite.copy(title="Refreshed",favorite=false))
   assertEquals(listOf("Refreshed"),dao.favorites().map{it.title})
   assertFalse(dao.toggle(favorite))
   assertTrue(dao.favorites().isEmpty())
  } finally { db.close() }
 }
 @Test fun catalogOnlyTrackCanBeAddedOnceAndFoundUnderNamedPlaylist() {
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val db=Room.inMemoryDatabaseBuilder(c,Library::class.java).build()
  try {
   val dao=db.dao()
   val row=Track(id="catalog:row",title="Catalog track",uri="",source="Easy Apps")
   dao.add("Test playlist",row)
   dao.add("Test playlist",row)
   assertEquals(listOf("Test playlist"),dao.playlists().map{it.name})
   assertEquals(listOf(row.id),dao.items("Test playlist").map{it.id})
   dao.remove("Test playlist",row.id)
   assertTrue(dao.items("Test playlist").isEmpty())
  } finally { db.close() }
 }
 @Test fun bulkQueueLookupPreservesLocalStateAndHandlesMoreThanOneChunk(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val db=Room.inMemoryDatabaseBuilder(c,Library::class.java).build()
  try {
   val dao=db.dao()
   val local=favorite.copy(local=true,favorite=true,lastPlayed=120,savedAt=100)
   dao.put(local)
   val batch=(1..925).map{i->favorite.copy(id="fixture:"+i,title="Song "+i)}
   dao.rememberAll(listOf(favorite.copy(title="First"))+batch+favorite.copy(title="Refreshed"))
   val lookup=dao.lookupTracks(batch.map{it.id}+listOf(local.id,local.id,"missing"))
   assertEquals(926,lookup.size)
   assertEquals(local.copy(title="Refreshed"),lookup[local.id])
   assertEquals("Song 925",lookup["fixture:925"]?.title)
   assertEquals(listOf(local.id),dao.favorites().map{it.id})
  } finally { db.close() }
 }
 @Test fun folderRefreshRetainsFavoritesAndPlaylistOnDisappearingFile(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val db=Room.inMemoryDatabaseBuilder(c,Library::class.java).build()
  try {
   val dao=db.dao()
   val uri="content://fixture/tree/root"
   val a=favorite.copy(id="folder:a",local=true,sourcePage=uri)
   val b=favorite.copy(id="folder:b",local=true,sourcePage=uri)
   dao.replaceFolder(uri,listOf(a,b),true)
   dao.toggle(a)
   dao.add("On the phone",a)
   dao.replaceFolder(uri,listOf(b),false)
   assertEquals(setOf(a.id,b.id),dao.folder(uri).map{it.id}.toSet())
   dao.replaceFolder(uri,listOf(b),true)
   assertEquals(listOf(b.id),dao.folder(uri).map{it.id})
   assertEquals(listOf(a.id),dao.favorites().map{it.id})
   assertEquals(listOf(a.id),dao.items("On the phone").map{it.id})
   dao.replaceFolder(uri,listOf(a,b),true)
   assertEquals(setOf(a.id,b.id),dao.folder(uri).map{it.id}.toSet())
   assertTrue(dao.track(a.id)!!.favorite)
  } finally { db.close() }
 }
 @Test fun exactDownloadedCopySharesFavoriteWithoutMergingOtherRecordings(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val db=androidx.room.Room.inMemoryDatabaseBuilder(c,Library::class.java).build()
  try{
   val dao=db.dao()
   val song=Track("easyapps:ru:111","Одна песня","Исполнитель","https://example.test/one.mp3","Easy Apps",favorite=true,savedAt=20)
   val local=song.copy(id="download:"+song.id,uri="content://media/downloads/111",source="Офлайн",local=true)
   val rendition=song.copy(id="easyapps:ru:222",savedAt=5)
   dao.putAll(listOf(song,local,rendition))
   assertEquals(listOf(song.id,rendition.id),dao.favorites().map{it.id})
   assertFalse(dao.toggle(local))
   assertEquals(listOf(rendition.id),dao.favorites().map{it.id})
   assertTrue(dao.toggle(song))
   assertEquals(setOf(song.id,rendition.id),dao.favorites().map{it.id}.toSet())
   assertTrue(dao.track(local.id)!!.local)
   assertTrue(dao.track(song.id)!!.favorite)
   assertFalse(dao.track(local.id)!!.favorite)
   assertEquals(listOf(local.id),dao.local().map{it.id})
   assertFalse(dao.toggle(song))
   assertEquals(listOf(rendition.id),dao.favorites().map{it.id})
   assertEquals(listOf(local.id),dao.local().map{it.id})
  }finally{db.close()}
 }
 @Test fun tapHeartShowsSavedTrackInFavoritesAfterRecreation(){
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  val c=instrumentation.targetContext
  val dao=Library.of(c).dao()
  val row=Track(id="ci:favorite-ui",title="MusicDay Favorites Test",artist="Test artist",uri="content://dk.musicday.app/ci-favorite",source="Офлайн",local=true)
  dao.put(row)
  try {
   ActivityScenario.launch(MainActivity::class.java).use{ activity ->
    tapText(activity,"Медиатека")
    tapText(activity,"Моя музыка")
    tapTrackHeart(activity,row.title,"В избранное")
    waitFor(activity,"Saved heart did not turn green"){root->
     val button=heart(root,row.title,"Убрать из избранного") as? com.google.android.material.button.MaterialButton
     button?.iconTint?.defaultColor in setOf(android.graphics.Color.parseColor("#58DC88"),android.graphics.Color.parseColor("#187745"))
    }
    tapText(activity,"Избранное")
    waitFor(activity,"Saved track absent from Favorites"){root->heart(root,row.title,"Убрать из избранного")!=null}
    activity.recreate()
    waitFor(activity,"Saved track lost after recreation"){root->heart(root,row.title,"Убрать из избранного")!=null}
    runCatching { instrumentation.uiAutomation.takeScreenshot()?.let{ bitmap ->
     try {
      val out=java.io.File(c.getExternalFilesDir(null),"musicday-favorites.png")
      out.outputStream().use{ bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
     }finally{bitmap.recycle()}
    } }
    tapTrackHeart(activity,row.title,"Убрать из избранного")
    waitFor(activity,"Track stayed in Favorites after removal"){root->
     views(root).any{it is TextView&&it.text.toString().startsWith("Пока пусто")}
    }
    assertFalse(dao.favorites().any{it.id==row.id})
   }
  }finally{dao.put(row.copy(local=false,favorite=false))}
 }
 private fun views(root:View):Sequence<View> = sequence{
  yield(root)
  if(root is ViewGroup)for(i in 0 until root.childCount)yieldAll(views(root.getChildAt(i)))
 }
 private fun heart(root:View,title:String,description:String):View?{
  val list=views(root).filterIsInstance<RecyclerView>().firstOrNull()?:return null
  for(i in 0 until list.childCount){
   val item=list.getChildAt(i)
   if(views(item).any{it is TextView&&it.text.toString()==title})
    return views(item).firstOrNull{it.isShown&&it.isClickable&&it.contentDescription?.toString()==description}
  }
  return null
 }
 private fun tapText(activity:ActivityScenario<MainActivity>,label:String){
  waitFor(activity,"Missing action "+label){root->
   views(root).firstOrNull{it.isShown&&it.isClickable&&(it.contentDescription==label||it is TextView&&it.text.toString()==label)}?.performClick()==true
  }
 }
 private fun tapTrackHeart(activity:ActivityScenario<MainActivity>,title:String,description:String){
  waitFor(activity,"Missing heart action "+description){root->heart(root,title,description)?.performClick()==true}
 }
 private fun waitFor(activity:ActivityScenario<MainActivity>,message:String,predicate:(View)->Boolean){
  val deadline=SystemClock.elapsedRealtime()+15_000
  do{
   var found=false
   activity.onActivity{found=predicate(it.window.decorView)}
   if(found)return
   SystemClock.sleep(100)
  }while(SystemClock.elapsedRealtime()<deadline)
  fail(message)
 }

}
