package dk.musicday.app

internal data class CatalogScrollTarget(val index:Int,val offset:Int)
internal data class CatalogScrollAnchor(val id:String?,val index:Int,val lastVisible:Int,val offset:Int){
 fun restore(ids:List<String>,playingId:String?):CatalogScrollTarget{
  if(ids.isEmpty())return CatalogScrollTarget(0,0)
  val anchor=id?.let{ids.indexOf(it)}?.takeIf{it>=0}?:index.coerceIn(ids.indices)
  val playing=playingId?.let{playing->ids.indexOfFirst{LibraryLinks.sameSong(it,playing)}}?:-1
  val span=(lastVisible-index).coerceAtLeast(0)
  // Keep the exact viewport if the selected song is already visible; otherwise
  // reveal the current song, but only when it belongs to this catalog.
  return if(playing>=0&&playing !in anchor..(anchor+span))CatalogScrollTarget(playing,0)
   else CatalogScrollTarget(anchor,offset)
 }
}
