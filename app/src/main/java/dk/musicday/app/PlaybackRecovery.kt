package dk.musicday.app

/** One bounded recovery pass over the existing queue. No library mutations. */
internal class PlaybackRecovery {
 private val skipped=mutableSetOf<String>()
 private val retries=mutableMapOf<String,Int>()
 private val fallbacks=mutableSetOf<String>()
 fun reset(){skipped.clear();retries.clear();fallbacks.clear()}
 fun unavailable(id:String)=id in skipped
 fun skip(id:String){skipped.add(id)}
 fun recovered(id:String){skipped.remove(id)}
 fun allowFallback(id:String)=fallbacks.add(id)
 fun retry(id:String):Long?{
  val count=retries[id]?:0
  if(count>=2)return null
  retries[id]=count+1
  return (count+1)*1000L
 }
 fun next(order:List<Pair<Int,String>>):Int?=order.firstOrNull{!unavailable(it.second)}?.first
 companion object{
  fun temporary(code:Int?,network:Boolean):Boolean=
   if(code!=null)code in setOf(408,500,502,503,504) else network
 }
}
