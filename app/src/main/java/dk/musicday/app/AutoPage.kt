package dk.musicday.app

internal object AutoPage {
 fun nearEnd(count:Int,lastVisible:Int,canScrollDown:Boolean,fillViewportOnly:Boolean,canScrollUp:Boolean=false):Boolean {
  if(count==0)return true
  if(lastVisible<0)return false
  if(fillViewportOnly)return !canScrollDown&&!canScrollUp
  return !canScrollDown||lastVisible>=count-4
 }
 fun next(candidate:String?,visited:Set<String>,consecutiveEmpty:Int):String? =
  candidate?.takeIf{it.isNotBlank()&&it !in visited&&consecutiveEmpty<3}
}
