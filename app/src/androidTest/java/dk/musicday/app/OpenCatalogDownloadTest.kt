package dk.musicday.app

import android.app.DownloadManager
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real catalog -> permitted file -> local audio verification; never substitute another source. */
@RunWith(AndroidJUnit4::class)
class OpenCatalogDownloadTest {
 @Test fun openverseCatalogFile(){verify("openverse","Openverse")}
 @Test fun commonsCatalogFile(){verify("commons","Wikimedia Commons")}
 @Test fun archiveCatalogFile(){verify("archive","Internet Archive")}
 @Test fun audiusCatalogFile(){verify("audius","Audius")}
 private fun verify(provider:String,source:String){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val dao=Library.of(c).dao()
  val candidates=if(provider in setOf("openverse","audius")){
   val found=mutableListOf<Track>()
   for(page in 1..3){
    found.addAll(LiveNetworkRetry.dns{Catalog.downloadableCandidates(c,provider,"piano",page)})
    if(found.distinctBy{it.id}.size>=3)break
   }
   found.distinctBy{it.id}.filter{it.source==source&&Rules.canSave(it)}.take(3)
  }else LiveNetworkRetry.dns{Catalog.search(c,"music","piano","all",provider,true)}.rows
   .filter{it.source==source&&Rules.canSave(it)}.take(3)
  assertTrue("No eligible file in "+source,candidates.isNotEmpty())
  val dm=c.getSystemService(DownloadManager::class.java)
  val diagnostics=mutableListOf<String>()
  for(track in candidates){
   if(dao.track(LibraryLinks.offlineId(track.id))?.local==true)continue
   var id:Long?=null
   try{
    val requestId=Downloads.enqueue(c,if(source=="Audius")Catalog.refreshAudiusDownload(c,track) else track,false);id=requestId
    val end=SystemClock.elapsedRealtime()+35_000
    while(SystemClock.elapsedRealtime()<end){
     val status=dm.query(DownloadManager.Query().setFilterById(requestId)).use{cur->
      if(cur.moveToFirst())cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))else DownloadManager.STATUS_FAILED
     }
     if(status==DownloadManager.STATUS_SUCCESSFUL){
      Downloads.sync(c)
      val saved=dao.track(LibraryLinks.offlineId(track.id))
      if(saved!=null&&saved.local&&Downloads.verifyAudio(c,Uri.parse(saved.uri)))return
      diagnostics.add("invalid audio");break
     }
     if(status==DownloadManager.STATUS_FAILED){diagnostics.add("download failed");break}
     SystemClock.sleep(250)
    }
   }catch(e:Exception){diagnostics.add(e.javaClass.simpleName)}
   finally{
    val local=dao.track(LibraryLinks.offlineId(track.id))
    local?.let{runCatching{c.contentResolver.delete(Uri.parse(it.uri),null,null)}}
    id?.let{dm.remove(it)}
    Downloads.sync(c)
    Library.of(c).openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id=?",arrayOf(LibraryLinks.offlineId(track.id)))
    c.getSharedPreferences("downloads",android.content.Context.MODE_PRIVATE).edit().remove("last_error").apply()
   }
  }
  fail(source+": no verified local audio; "+diagnostics.joinToString())
 }
}
