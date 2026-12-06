package dk.musicday.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class OfflineArtworkTest {
 @Test fun coverIsBoundedEmbeddedAndReadableWithoutNetwork(){
  val i=InstrumentationRegistry.getInstrumentation()
  val c=i.targetContext
  val raw=ByteArrayOutputStream()
  val image=Bitmap.createBitmap(1000,800,Bitmap.Config.ARGB_8888)
  try{image.eraseColor(android.graphics.Color.BLUE);assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,raw))}finally{image.recycle()}
  val cover=requireNotNull(OfflineArtwork.jpeg(raw.toByteArray()))
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  BitmapFactory.decodeByteArray(cover,0,cover.size,bounds)
  assertEquals(500,bounds.outWidth);assertEquals(400,bounds.outHeight)
  assertNull(OfflineArtwork.jpeg("not an image".toByteArray()))
  val file=File.createTempFile("sonora-tagged-",".mp3",c.cacheDir)
  val second=File.createTempFile("sonora-retag-",".mp3",c.cacheDir)
  try{
   i.context.assets.open("musicday-formats/tone.mp3").use{src->file.outputStream().use{Mp3Tags.write(src,it,"Назва","Виконавець","Альбом",cover)}}
   val tags=OfflineArtwork.read(c,Uri.fromFile(file))
   assertEquals("Назва",tags.title);assertEquals("Виконавець",tags.artist);assertEquals("Альбом",tags.album)
   assertArrayEquals(cover,tags.picture)
   assertTrue(Downloads.verifyAudio(c,Uri.fromFile(file)))
   file.inputStream().use{src->second.outputStream().use{Mp3Tags.write(src,it,"Other","Other","Other",null)}}
   val original=OfflineArtwork.read(c,Uri.fromFile(second))
   assertArrayEquals(cover,original.picture);assertEquals(tags.title,original.title)
   val local=requireNotNull(OfflineArtwork.localUri(c,cover))
   assertTrue(OfflineArtwork.isLocal(local))
   assertArrayEquals(cover,c.contentResolver.openInputStream(Uri.parse(local))?.use{it.readBytes()})
   assertEquals(local,OfflineArtwork.localUri(c,cover))
  }finally{file.delete();second.delete()}
 }
}
