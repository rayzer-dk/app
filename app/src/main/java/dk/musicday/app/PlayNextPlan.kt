package dk.musicday.app

internal data class PlayNextPlan(val position:Int,val moveFrom:Int?){
 companion object{
  fun target(ids:List<String>,current:Int,id:String):PlayNextPlan?{
   if(id.isBlank()||(current in ids.indices&&ids[current]==id))return null
   val position=if(current in ids.indices)current+1 else 0
   val existing=(position until ids.size).firstOrNull{ids[it]==id}
   return PlayNextPlan(position,existing)
  }
 }
}
