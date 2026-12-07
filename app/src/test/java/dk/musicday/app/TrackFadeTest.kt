package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class TrackFadeTest {
 @Test fun fadeStartsAndEndsAtZeroWithoutAmplification(){
  val duration=10000L
  assertEquals(0f,TrackFade.gain(0,duration,true,false),0.0001f)
  assertTrue(TrackFade.gain(325,duration,true,false) in 0.49f..0.51f)
  assertEquals(1f,TrackFade.gain(650,duration,true,false),0.0001f)
  assertEquals(1f,TrackFade.gain(8800,duration,true,false),0.0001f)
  assertTrue(TrackFade.gain(9400,duration,true,false) in 0.49f..0.51f)
  assertEquals(0f,TrackFade.gain(duration,duration,true,false),0.0001f)
 }
 @Test fun radioUnknownDurationAndDisabledAreUnchanged(){
  assertEquals(1f,TrackFade.gain(0,10000,true,true),0f)
  assertEquals(1f,TrackFade.gain(0,-9223372036854775807L,true,false),0f)
  assertEquals(1f,TrackFade.gain(0,1500,true,false),0f)
  assertEquals(1f,TrackFade.gain(0,10000,false,false),0f)
 }
 @Test fun independentFadeSwitchesDoNotAffectMiddleOfSong(){
  assertEquals(1f,TrackFade.gain(0,10000,false,true,false),0f)
  assertEquals(1f,TrackFade.gain(10000,10000,true,false,false),0f)
  assertEquals(0f,TrackFade.gain(0,10000,true,false,false),0f)
  assertEquals(0f,TrackFade.gain(10000,10000,false,true,false),0f)
  assertEquals(1f,TrackFade.gain(5000,10000,true,true,false),0f)
 }
 @Test fun fadeIsMonotonicAndBounded(){
  val duration=3000L
  var previous=0f
  for(p in 0L..650L step 10){val next=TrackFade.gain(p,duration,true,false);assertTrue(next in previous..1f);previous=next}
  previous=1f
  for(p in 2250L..duration step 10){val next=TrackFade.gain(p,duration,true,false);assertTrue(next in 0f..previous);previous=next}
 }
}
