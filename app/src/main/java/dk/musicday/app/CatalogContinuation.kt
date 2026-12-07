package dk.musicday.app

import android.os.Bundle

/** Frozen browsing context: browsing a different screen cannot redirect playback. */
internal data class CatalogQueueScope(val provider:String,val query:String,val mode:String,val language:String,val artist:String?,val cursor:String){
 fun bundle()=Bundle().apply{
  putString("provider",provider);putString("query",query);putString("mode",mode)
  putString("language",language);putString("artist",artist);putString("cursor",cursor)
 }
 companion object{
  const val COMMAND="dk.musicday.START_CATALOG_QUEUE"
  private val providers=setOf("easyapps","z3","zaycev","ukrtone","muzportal","pisniua","auto","audius","openverse","commons","archive","jamendo","soundcloud")
  fun read(b:Bundle,allowEnded:Boolean=false):CatalogQueueScope?{
   val p=b.getString("provider").orEmpty()
   val cursor=b.getString("cursor").orEmpty()
   val q=b.getString("query").orEmpty();val mode=b.getString("mode").orEmpty()
   val artist=b.getString("artist")
   val lang=b.getString("language","all")?:"all"
   if(p !in providers||(!allowEnded&&cursor.isBlank())||cursor.length>8192||q.length>300||mode.length>300||(artist?.length?:0)>300||lang !in setOf("all","ru","uk","international"))return null
   return CatalogQueueScope(p,q,mode,lang,artist,cursor)
  }
 }
}

/** Cursor and ID tracking only; owned by the playback service main thread. */
internal class CatalogContinuation(val scope:CatalogQueueScope,initialIds:Collection<String>){
 var cursor:String?=scope.cursor.takeIf{it.isNotBlank()}
  private set
 private val seen=HashSet(initialIds)
 private val visited=HashSet<String>()
 private val played=LinkedHashSet<String>()
 private var emptyPages=0
 var failures=0
  private set
 fun snapshot():CatalogQueueScope=scope.copy(cursor=cursor.orEmpty())
 fun knows(id:String)=id in seen
 fun hasPlayed(id:String)=id in played
 fun markPlayed(id:String){played.add(id)}
 fun removableHistory(keep:Int)=played.toList().dropLast(keep).toSet()
 fun accept(request:String,next:String?,ids:List<String>):List<String>{
  if(cursor!=request)return emptyList()
  val fresh=ids.filter{seen.add(it)}
  visited.add(request)
  emptyPages=if(fresh.isEmpty())emptyPages+1 else 0
  failures=0
  cursor=next?.takeIf{it.isNotBlank()&&it.length<=8192&&it !in visited&&emptyPages<3&&visited.size<500}
  return fresh
 }
 fun failed():Long?{
  failures++
  return when(failures){1->15_000L;2->60_000L;else->{cursor=null;null}}
 }
 companion object{
  const val PREFETCH=8
  const val HISTORY=30
 }
}
