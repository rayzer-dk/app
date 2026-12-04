package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class QueueAndArtistTest {
 @Test fun addNewSongAfterPlayingWithoutChangingCurrentSong() {
  assertEquals(PlayNextPlan(2,null),PlayNextPlan.target(listOf("played","active","original"),1,"wanted"))
 }
 @Test fun moveUpcomingSongRatherThanDuplicateAndLeaveCurrentPlaying() {
  val order=listOf("played","active","original","wanted")
  assertEquals(PlayNextPlan(2,3),PlayNextPlan.target(order,1,"wanted"))
  assertEquals(PlayNextPlan(2,2),PlayNextPlan.target(order,1,"original"))
  assertNull(PlayNextPlan.target(order,1,"active"))
  assertEquals(PlayNextPlan(0,null),PlayNextPlan.target(emptyList(),-1,"wanted"))
 }
 @Test fun artistMatchesCreditsNotTitleOrNameSubstrings() {
  assertTrue(ArtistQuery.matches("Океан Ельзи","  ОКЕАН  ЕЛЬЗИ "))
  assertTrue(ArtistQuery.matches("Океан Ельзи","Інший виконавець feat. Океан Ельзи"))
  assertFalse(ArtistQuery.matches("Океан","Океан Ельзи"))
  assertTrue(ArtistQuery.matches("AC/DC","AC/DC"))
  assertFalse(ArtistQuery.matches("","artist"))
 }
 @Test fun artistSearchKeepsTrackProvider() {
  assertEquals("easyapps",ArtistQuery.provider("Easy Apps"))
  assertNull(ArtistQuery.provider("Офлайн"))
 }
}
