package dk.musicday.app

import kotlin.math.sqrt

/** One bounded track-level RMS estimate, not a compressor or a continuous AGC.
 * Untagged audio uses at most one gentle correction. Subsequent dynamics are intact.
 * Silence is excluded. Optional quiet-archive boost uses measured peak headroom. */
internal class AdaptiveLoudness {
 private var rate=1
 private var windowSamples=1
 private var samples=0
 private var squares=0L
 private var activeWindows=0
 private var totalWindows=0
 private var energy=0.0
 private var peak=0
 private var boost=false
 private var attenuate=true
 private var target=1f
 private var applied=1f
 private var step=0f
 var settledGain:Float?=null
  private set
 fun reset(sampleRate:Int,channels:Int,knownGain:Float?=null,allowBoost:Boolean=false,allowAttenuation:Boolean=true){
  rate=sampleRate.coerceAtLeast(1)
  windowSamples=(rate*channels.coerceIn(1,32)/2).coerceAtLeast(1)
  samples=0;squares=0;activeWindows=0;totalWindows=0;energy=0.0
  peak=0;boost=allowBoost;attenuate=allowAttenuation
  settledGain=knownGain?.coerceIn(if(attenuate)MIN_GAIN else 1f,if(boost)MAX_GAIN else 1f)
  target=settledGain?:1f;applied=target;step=0f
 }
 fun beginFrame():Float{
  if(step!=0f){
   applied=if(step>0f)(applied+step).coerceAtMost(target)else (applied+step).coerceAtLeast(target)
   if(applied==target)step=0f
  }
  return applied
 }
 fun observe(sample:Short,sampleRate:Int){
  if(settledGain!=null)return
  val n=sample.toInt()
  if(boost)peak=maxOf(peak,kotlin.math.abs(n))
  squares+=n.toLong()*n
  if(++samples<windowSamples)return
  val mean=squares.toDouble()/samples
  samples=0;squares=0;totalWindows++
  if(mean>=SILENCE_RMS*SILENCE_RMS){energy+=mean;activeWindows++}
  // Eight seconds of non-silent samples, with a 20-second observation cap.
  // Never learn from a very short intro alone.
  if(activeWindows<(if(boost)8 else 16)&&totalWindows<(if(boost)24 else 40))return
  val rms=if(activeWindows>=4)sqrt(energy/activeWindows)else 0.0
  target=when{
   rms>TARGET_RMS&&attenuate->(TARGET_RMS/rms).toFloat().coerceIn(MIN_GAIN,1f)
   boost&&rms>=SILENCE_RMS&&rms<TARGET_RMS->minOf((TARGET_RMS/rms).toFloat(),MAX_GAIN,PEAK_HEADROOM/maxOf(peak,1)).coerceAtLeast(1f)
   else->1f
  }
  settledGain=target
  step=(target-applied)/(rate*2f)
 }
 companion object{
  const val MAX_GAIN=3.9810717f // +12 dB maximum, measured peak constrained.
  private const val PEAK_HEADROOM=29490f
  /** Memoryless soft knee only on boosted peaks; no compressor envelope or clipping wrap. */
  fun scale(sample:Short,gain:Float):Short{
   val x=sample*gain
   if(gain<=1f)return x.toInt().coerceIn(-32768,32767).toShort()
   val mag=kotlin.math.abs(x)
   val knee=29490f
   val span=32766f-knee
   val limited=if(mag<=knee)mag else knee+span*(1f-span/(span+mag-knee))
   return (if(x<0f)-limited else limited).toInt().coerceIn(-32767,32767).toShort()
  }
  const val TARGET_RMS=4630.0
  const val SILENCE_RMS=328.0
  const val MIN_GAIN=0.39810717f // -8 dB maximum correction for an estimate.
 }
}
