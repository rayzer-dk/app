package dk.musicday.app

/** Short independent fades, not overlapping crossfade. Unknown durations and radio are unchanged. */
internal object TrackFade {
 fun gain(position:Long,duration:Long,enabled:Boolean,isRadio:Boolean):Float{
  if(!enabled||isRadio||duration<2000L)return 1f
  val p=position.coerceIn(0L,duration)
  val fadeIn=minOf(650L,duration/4)
  val fadeOut=minOf(1200L,duration/4)
  val fraction=minOf(p.toDouble()/fadeIn,(duration-p).toDouble()/fadeOut,1.0).coerceIn(0.0,1.0)
  return (fraction*fraction*(3.0-2.0*fraction)).toFloat()
 }
}
