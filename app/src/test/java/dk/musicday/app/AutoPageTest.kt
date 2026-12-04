package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class AutoPageTest {
 @Test fun scrollingLoadsOnlyNearEnd() {
  assertFalse(AutoPage.nearEnd(30,12,true,false))
  assertTrue(AutoPage.nearEnd(30,26,true,false))
 }
 @Test fun automaticallyFillsShortViewportButDoesNotWalkScrollableLists() {
  assertTrue(AutoPage.nearEnd(0,-1,false,true))
  assertTrue(AutoPage.nearEnd(2,1,false,true))
  assertFalse(AutoPage.nearEnd(30,29,false,true,true))
  assertFalse(AutoPage.nearEnd(15,-1,false,true))
 }
 @Test fun repeatedCursorsAndThreeEmptyPagesCannotLoop() {
  assertEquals("3",AutoPage.next("3",setOf("1","2"),2))
  assertNull(AutoPage.next("1",setOf("1","2"),0))
  assertNull(AutoPage.next("3",setOf("1","2"),3))
  assertNull(AutoPage.next("",emptySet(),0))
 }
}
