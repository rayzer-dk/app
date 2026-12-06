package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class PlaybackRecoveryTest {
 @Test fun skippedTracksAreIgnoredInSuppliedShuffleOrder(){
  val state=PlaybackRecovery()
  state.skip("a");state.skip("b")
  assertEquals(2,state.next(listOf(0 to "a",3 to "b",2 to "c",1 to "d")))
  state.skip("c");state.skip("d")
  assertNull(state.next(listOf(0 to "a",3 to "b",2 to "c",1 to "d")))
  state.reset()
  assertEquals(0,state.next(listOf(0 to "a")))
 }
 @Test fun recoveryAttemptsAreBoundedPerTrack(){
  val state=PlaybackRecovery()
  assertEquals(1000L,state.retry("a"))
  assertEquals(2000L,state.retry("a"))
  assertNull(state.retry("a"))
  assertEquals(1000L,state.retry("b"))
  assertTrue(state.allowFallback("a"));assertFalse(state.allowFallback("a"))
  state.reset();assertEquals(1000L,state.retry("a"));assertTrue(state.allowFallback("a"))
 }
 @Test fun nativeReadRetryIsBoundedAndRespectsServerDenials(){
  assertEquals(500L,PlaybackRecovery.nativeReadDelay(true,1,null,true,null))
  assertEquals(1000L,PlaybackRecovery.nativeReadDelay(true,1,503,false,1000L))
  assertNull(PlaybackRecovery.nativeReadDelay(true,2,null,true,null))
  assertNull(PlaybackRecovery.nativeReadDelay(false,1,null,true,null))
  assertNull(PlaybackRecovery.nativeReadDelay(true,1,503,true,60000L))
  for(code in listOf(401,403,404,410,429))assertNull(PlaybackRecovery.nativeReadDelay(true,1,code,true,null))
 }
 @Test fun permanentFailuresAreNotRetried(){
  for(code in listOf(401,403,404,410,429))assertFalse(PlaybackRecovery.temporary(code,true))
  for(code in listOf(408,500,502,503,504))assertTrue(PlaybackRecovery.temporary(code,false))
  assertTrue(PlaybackRecovery.temporary(null,true))
  assertFalse(PlaybackRecovery.temporary(null,false))
 }
}
