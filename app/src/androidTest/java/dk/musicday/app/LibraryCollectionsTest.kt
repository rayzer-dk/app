package dk.musicday.app

import androidx.room.Room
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
}
