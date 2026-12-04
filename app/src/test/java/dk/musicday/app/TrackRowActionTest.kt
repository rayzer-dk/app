package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class TrackRowActionTest {
 @Test fun directAndCheckAreExplicitlyDifferent() {
  assertEquals(TrackRowAction.DOWNLOAD,TrackRowAction.forTrack(true,false,false))
  assertEquals(TrackRowAction.CHECK_DOWNLOAD,TrackRowAction.forTrack(false,true,true))
 }
 @Test fun unsupportedSourcesNeverTurnDownloadIntoPlaybackAction() {
  assertEquals(TrackRowAction.UNAVAILABLE,TrackRowAction.forTrack(false,false,true))
  assertEquals(TrackRowAction.HIDDEN,TrackRowAction.forTrack(false,false,false))
 }
}
