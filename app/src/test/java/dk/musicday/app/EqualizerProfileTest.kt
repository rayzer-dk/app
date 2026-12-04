package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class EqualizerProfileTest {
 @Test fun restoresCustomBandLevelsWithinDeviceRange(){
  assertArrayEquals(intArrayOf(-300,75,300),EqualizerPresets.profile(EqualizerPresets.MANUAL,3,-300,300,"-1000,75,500"))
  assertArrayEquals(intArrayOf(0,0,0),EqualizerPresets.profile(EqualizerPresets.MANUAL,3,-300,300,"-1000,invalid"))
 }
 @Test fun rejectsBadBandOrGain(){
  assertTrue(EqualizerPresets.validBand(4,5,200,-1000,1000))
  assertFalse(EqualizerPresets.validBand(5,5,200,-1000,1000))
  assertFalse(EqualizerPresets.validBand(4,5,2000,-1000,1000))
 }
 @Test fun bassPresetClampsAndFlatStaysFlat(){
  val bass=EqualizerPresets.profile(2,5,-300,300,null)
  assertTrue(bass.first()>bass.last())
  assertTrue(bass.all{it in -300..300})
  assertArrayEquals(IntArray(5),EqualizerPresets.profile(1,5,-300,300,null))
 }
}
