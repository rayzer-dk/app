package dk.musicday.app

import kotlin.math.sqrt

/** One bounded track-level RMS estimate, not a compressor or a continuous AGC.
 * Untagged audio uses at most one gentle correction. Subsequent dynamics are intact.
 * Silence is excluded from the estimate. No digital boost or clipping is introduced. */
internal class AdaptiveLoudness {
 private var rate=1
 private var windowSamples=1
 private var samples=0
 private var squares=0L
 private var activeWindows=0
 private var totalWindows=0
 private var energy=0.0
 private var target=1f
 private var applied=1f
 private var step=0f
 var settledGain:Float?=null
  private set
 fun reset(sampleRate:Int,channels:Int,knownGain:Float?=null){
  rate=sampleRate.coerceAtLeast(1)
  windowSamples=(rate*channels.coerceIn(1,32)/2).coerceAtLeast(1)
  samples=0;squares=0;activeWindows=0;totalWindows=0;energy=0.0
  settledGain=knownGain?.coerceIn(MIN_GAIN,1f)
  target=settledGain?:1f;applied=target;step=0f
 }
 fun beginFrame():Float{
  if(step<0f){
   applied=(applied+step).coerceAtLeast(target)
   if(applied<=target)step=0f
  }
  return applied
 }
 fun observe(sample:Short,sampleRate:Int){
  if(settledGain!=null)return
  val n=sample.toInt()
  squares+=n.toLong()*n
  if(++samples<windowSamples)return
  val mean=squares.toDouble()/samples
  samples=0;squares=0;totalWindows++
  if(mean>=SILENCE_RMS*SILENCE_RMS){energy+=mean;activeWindows++}
  // Eight seconds of non-silent samples, with a 20-second observation cap.
  // Never learn from a very short intro alone.
  if(activeWindows<16&&totalWindows<40)return
  val rms=if(activeWindows>=4)sqrt(energy/activeWindows)else 0.0
  target=if(rms>TARGET_RMS)(TARGET_RMS/rms).toFloat().coerceIn(MIN_GAIN,1f)else 1f
  settledGain=target
  step=(target-applied)/(rate*2f)
 }
 private companion object{
  const val TARGET_RMS=4630.0
  const val SILENCE_RMS=328.0
  const val MIN_GAIN=0.39810717f // -8 dB maximum correction for an estimate.
 }
}
