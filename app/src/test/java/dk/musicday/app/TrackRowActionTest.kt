package dk.musicday.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackRowActionTest {
 @Test fun explicitDownloadTakesPriorityAndCannotBeReplacedByPlayback() {
  assertEquals(TrackRowAction.DOWNLOAD, TrackRowAction.forTrack(true, true, true, false))
  assertEquals(TrackRowAction.DOWNLOAD, TrackRowAction.forTrack(true, false, false, true))
 }
 @Test fun zkOnlineAndCatalogOnlyRowsShowUnavailableWithoutQueuing() {
  assertEquals(TrackRowAction.UNAVAILABLE, TrackRowAction.forTrack(false, true, true, false))
  assertEquals(TrackRowAction.UNAVAILABLE, TrackRowAction.forTrack(false, true, false, false))
 }
 @Test fun existingActionsFromOtherSourcesArePreserved() {
  assertEquals(TrackRowAction.HIDDEN, TrackRowAction.forTrack(false, false, true, false))
  assertEquals(TrackRowAction.CHECK_PLAYBACK, TrackRowAction.forTrack(false, false, false, true))
  assertEquals(TrackRowAction.SEARCH, TrackRowAction.forTrack(false, false, false, false))
 }
}
