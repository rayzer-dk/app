package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class AdaptiveLoudnessTest {
 @Test fun loudAndQuietTracksConvergeWithoutCompressionWithinSong(){
  val l=AdaptiveLoudness()
  l.reset(8000,2)
  assertEquals(4000,render(l,4000,12))
  l.reset(8000,2)
  val loud=render(l,12000,12)
  assertTrue("Unexpected level $loud",loud in 4770..4785)
  val fixed=l.settledGain!!
  val quietPassage=render(l,2000,6)
  assertEquals((2000*fixed).toInt(),quietPassage)
  assertEquals(loud,render(l,12000,6))
  assertEquals(fixed,l.settledGain!!,0f)
 }
 @Test fun silenceDoesNotSetGainAndNoBoostOrClipping(){
  val l=AdaptiveLoudness()
  l.reset(8000,2)
  render(l,0,6)
  assertNull(l.settledGain)
  assertEquals(1f,l.beginFrame(),0f)
  render(l,32767,12)
  assertTrue(l.settledGain!! in 0.398f..0.399f)
  assertTrue(render(l,-32768,3) in -13050..-13040)
  render(l,0,4)
  assertEquals(0.39810717f,l.settledGain!!,0f)
 }
 @Test fun cachedGainStartsImmediatelyAndRemainsFixedAfterSeek(){
  val l=AdaptiveLoudness()
  l.reset(8000,2,0.5f)
  assertEquals(0.5f,l.beginFrame(),0f)
  assertEquals(8000,render(l,16000,12))
  assertEquals(500,render(l,1000,12))
  l.reset(8000,2)
  assertEquals(1f,l.beginFrame(),0f)
 }
 @Test fun validUnityReplayGainIsDistinctFromMissingTags(){
  assertNull(ReplayGain.taggedVolume(emptySequence()))
  assertNull(ReplayGain.taggedVolume(sequenceOf("REPLAYGAIN_TRACK_GAIN" to "NaN")))
  assertEquals(1f,ReplayGain.taggedVolume(sequenceOf("REPLAYGAIN_TRACK_GAIN" to "+3 dB"))!!,0f)
 }
 private fun render(l:AdaptiveLoudness,sample:Short,seconds:Int):Int{
  var output=0
  repeat(8000*seconds){
   val gain=l.beginFrame()
   assertTrue(gain in 0f..1f)
   output=(sample*gain).toInt()
   l.observe(sample,8000);l.observe(sample,8000)
  }
  return output
 }
}
