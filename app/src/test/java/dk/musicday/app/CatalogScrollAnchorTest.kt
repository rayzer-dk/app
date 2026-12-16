package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class CatalogScrollAnchorTest {
 private val ids=(0..60).map{"track:$it"}
 @Test fun preservesOffsetWhenPlayingSongIsVisible(){
  val anchor=CatalogScrollAnchor("track:20",20,28,-15)
  assertEquals(CatalogScrollTarget(20,-15),anchor.restore(ids,"track:25"))
 }
 @Test fun revealsPlayingSongAfterMovingToAnotherTab(){
  val anchor=CatalogScrollAnchor("track:20",20,28,-15)
  assertEquals(CatalogScrollTarget(43,0),anchor.restore(ids,"track:43"))
 }
 @Test fun unrelatedTrackNeverChangesSavedCatalogPosition(){
  val anchor=CatalogScrollAnchor("track:20",20,28,-15)
  assertEquals(CatalogScrollTarget(20,-15),anchor.restore(ids,"radio:5"))
 }
 @Test fun identifiesDownloadedCopyOfPlayingSong(){
  val anchor=CatalogScrollAnchor("track:20",20,28,-15)
  assertEquals(CatalogScrollTarget(43,0),anchor.restore(ids,"download:track:43"))
 }
 @Test fun artistPaginationContinuesPastThreeEmptyPagesButIsBounded(){
  assertNull(AutoPage.next("4",emptySet(),3))
  assertEquals("4",AutoPage.next("4",emptySet(),3,8))
  assertNull(AutoPage.next("9",emptySet(),8,8))
  assertNull(AutoPage.next("4",setOf("4"),2,8))
 }
}
