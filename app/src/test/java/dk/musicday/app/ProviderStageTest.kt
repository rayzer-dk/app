package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class ProviderStageTest{
 @Test fun soundCloudEndpointScope(){
  assertTrue(SoundCloudProvider.isStreamEndpoint("https://api.soundcloud.com/tracks/soundcloud%3Atracks%3A123/streams"))
  for(url in listOf("https://evil.example/tracks/123/streams","http://api.soundcloud.com/tracks/123/streams","https://api.soundcloud.com/tracks/123/streams?secret_token=x","https://api.soundcloud.com/tracks/abc/streams"))assertFalse(SoundCloudProvider.isStreamEndpoint(url))
 }
 @Test fun equalizerPresetsClampAndOff(){
  assertEquals(0,EqualizerPresets.level(0,0,5,-1000,1000))
  assertEquals(100,EqualizerPresets.level(2,0,5,-100,100))
  assertEquals(-100,EqualizerPresets.level(6,2,5,-1000,1000))
 }
 @Test fun suggestionsAreLocalAndBounded(){
  val tracks=listOf(Track("x","Dream","Example Artist","https://example.org/a.mp3","Test"))
  assertEquals(listOf("Dream","Example Artist Dream"),SearchSuggestions.match("dream",listOf("Dream"),tracks))
  assertTrue(SearchSuggestions.match("absent",emptyList(),tracks).isEmpty())
 }
}
