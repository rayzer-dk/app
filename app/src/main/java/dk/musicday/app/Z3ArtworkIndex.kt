package dk.musicday.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Cover-only cache shared between all Z3 lists; survives process restarts. */
internal object Z3ArtworkIndex {
 private const val PREFS="z3_artwork_index_v2"
 private var initialized=false
 private var saved=""
 private fun decode(o:JSONObject):Track?{
  val id=o.optString("id")
  val title=o.optString("title")
  val artist=o.optString("artist")
  val art=Z3Catalog.knownArtwork(o.optString("artwork"))?:return null
  if(id.isBlank()||title.isBlank()||artist.isBlank()||o.optString("source")!="Z3.FM")return null
  return Track(id,title,artist,"","Z3.FM",art,sourcePage=o.optString("sourcePage"),durationLabel=o.optString("durationLabel"))
 }
 private fun rows(array:JSONArray):List<Track> = (0 until minOf(array.length(),2048)).mapNotNull{array.optJSONObject(it)?.let(::decode)}
 @Synchronized fun apply(c:Context,tracks:List<Track>):List<Track>{
  val p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
  if(!initialized){
   saved=p.getString("rows","").orEmpty()
   val restored=runCatching{rows(JSONArray(saved))}.getOrDefault(emptyList())
   Z3Catalog.reuseArtwork(restored)
   // Retain genuine artwork from the previous version's bounded catalog cache.
   if(restored.isEmpty()){
    val old=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE)
    for((key,value) in old.all){
     if(!key.startsWith("c_")||value !is String)continue
     runCatching{
      val item=JSONObject(value)
      if(item.optString("provider")=="z3")Z3Catalog.reuseArtwork(rows(item.getJSONArray("rows")))
     }
    }
   }
   initialized=true
  }
  val result=Z3Catalog.reuseArtwork(tracks)
  val encoded=JSONArray().apply{
   Z3Catalog.artworkSnapshot().forEach{t->put(JSONObject().put("id",t.id).put("title",t.title).put("artist",t.artist).put("source","Z3.FM").put("artwork",t.artwork).put("sourcePage",t.sourcePage).put("durationLabel",t.durationLabel))}
  }.toString()
  if(encoded!=saved){saved=encoded;p.edit().putString("rows",encoded).apply()}
  return result
 }
}
