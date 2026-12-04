package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class DownloadProgressTest {
 @Test fun unknownSizeIsIndeterminate(){
  assertNull(Downloads.progressPercent(100,-1))
  assertNull(Downloads.progressPercent(0,0))
 }
 @Test fun percentIsBoundedAndDoesNotOverflow(){
  assertEquals(0,Downloads.progressPercent(-1,100))
  assertEquals(50,Downloads.progressPercent(50,100))
  assertEquals(100,Downloads.progressPercent(120,100))
  assertEquals(100,Downloads.progressPercent(Long.MAX_VALUE,Long.MAX_VALUE))
 }
}
