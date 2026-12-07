package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class CatalogContinuationTest {
 private fun state()=CatalogContinuation(CatalogQueueScope("easyapps","","all","ru",null,"2"),listOf("a","b"))
 @Test fun followsPagesWithoutDuplicateTracksOrRepeatedCursor(){
  val s=state()
  assertEquals(listOf("c","d"),s.accept("2","3",listOf("a","c","c","d")))
  assertEquals("3",s.cursor)
  assertEquals(listOf("e"),s.accept("3","2",listOf("d","e")))
  assertNull(s.cursor)
 }
 @Test fun stopsAfterThreePagesWithoutNewTracks(){
  val s=state()
  for(i in 2..4)assertTrue(s.accept(i.toString(),(i+1).toString(),listOf("a","b")).isEmpty())
  assertNull(s.cursor)
 }
 @Test fun transientPageFailuresAreBoundedAndDoNotConsumeCursor(){
  val s=state()
  assertEquals(15000L,s.failed());assertEquals("2",s.cursor)
  assertEquals(60000L,s.failed());assertEquals("2",s.cursor)
  assertEquals(listOf("c"),s.accept("2","3",listOf("c")))
  assertEquals(0,s.failures)
  assertEquals(15000L,s.failed());assertEquals(60000L,s.failed());assertNull(s.failed())
  assertNull(s.cursor)
 }
 @Test fun historyKeepsRecentTracks(){
  val s=state()
  repeat(40){s.markPlayed(it.toString())}
  assertEquals((0..9).map{it.toString()}.toSet(),s.removableHistory(30))
 }
}
