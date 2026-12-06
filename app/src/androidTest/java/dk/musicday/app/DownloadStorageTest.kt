package dk.musicday.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=29)
class DownloadStorageTest {
 @Test fun savesValidatedFileToSharedDownloadsWithoutNetwork(){
  val i=InstrumentationRegistry.getInstrumentation()
  val c=i.targetContext
  val t=EasyAppsCatalog.decode("""[{"id":9990021,"singer":"Fixture","title":"Public MP3 sample","url":"https://labs.easyapps.kz/apps/z3/uk/stream.php?u=fixture"}]""","uk").single()
  assertTrue(EasyAppsCatalog.publicSameFile(t))
  val staged=File(c.cacheDir,"musicday-download-test.mp3")
  val invalid=File(c.cacheDir,"musicday-download-invalid.mp3")
  val dao=Library.of(c).dao()
  var exported:Uri?=null
  try{
   val resolver=c.contentResolver
   val bytes=i.context.assets.open("musicday-formats/tone.mp3").use{it.readBytes()}
   staged.writeBytes(bytes)
   invalid.writeText("<html>refused</html>")
   assertNull(Downloads.storeVerified(c,t,Uri.fromFile(invalid),"text/html",invalid.length()))
   assertNull(dao.track("download:"+t.id))
   val selected=t.copy(favorite=true,album="Fixture album")
   dao.put(selected)
   val output=requireNotNull(Downloads.storeVerified(c,selected,Uri.fromFile(staged),"application/octet-stream",staged.length()))
   exported=output
   assertEquals("media",output.authority)
   resolver.query(output,arrayOf("_display_name","relative_path"),null,null,null)?.use{cur->
    assertTrue(cur.moveToFirst())
    assertTrue(cur.getString(0).endsWith(".mp3"))
    assertTrue(cur.getString(1).startsWith("Download/Sonora"))
   }?:fail("The save did not create a MediaStore row")
   assertEquals(output.toString(),dao.track("download:"+t.id)?.uri)
   assertTrue(dao.track("download:"+t.id)?.local==true)
   assertFalse(dao.track("download:"+t.id)?.favorite==true)
   assertEquals(listOf(t.id),dao.favorites().filter{LibraryLinks.sameSong(it.id,t.id)}.map{it.id})
   assertFalse(dao.toggle(t))
   assertFalse(dao.favorites().any{LibraryLinks.sameSong(it.id,t.id)})
   assertTrue(dao.track("download:"+t.id)?.local==true)
   staged.delete()
   val savedBytes=requireNotNull(resolver.openInputStream(output)?.use{it.readBytes()})
   fun audio(data:ByteArray):ByteArray{
    val tag=data.size>=10&&String(data,0,3,Charsets.US_ASCII)=="ID3"
    val offset=if(tag)10+(6..9).fold(0){n,i->(n shl 7)+(data[i].toInt() and 127)}else 0
    return data.copyOfRange(offset,data.size)
   }
   assertArrayEquals(audio(bytes),audio(savedBytes))
   val meta=OfflineArtwork.read(c,output)
   assertEquals("Fixture album",meta.album)
   assertEquals(selected.title,meta.title)
   assertEquals(selected.artist,meta.artist)
   assertTrue(Downloads.verifyAudio(c,output))
   assertTrue(resolver.delete(output,null,null)>0)
   staged.writeBytes(bytes)
   val replacement=requireNotNull(Downloads.storeVerified(c,t,Uri.fromFile(staged),"application/octet-stream",staged.length()))
   exported=replacement
   assertNotEquals(output,replacement)
   assertEquals(replacement.toString(),dao.track("download:"+t.id)?.uri)
   assertTrue(Downloads.verifyAudio(c,replacement))
  }finally{
   exported?.let{c.contentResolver.delete(it,null,null)}
   staged.delete();invalid.delete()
   Library.of(c).openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id IN (?, ?)",arrayOf(t.id,"download:"+t.id))
  }
 }
}
