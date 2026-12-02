package dk.musicday.app

import java.text.Normalizer
import java.util.Locale

internal object SearchFusion {
 fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('ё','е').replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
 fun exact(a:Track,b:Track):Boolean {
  val artist=normalize(a.artist)
  val title=normalize(a.title)
  return artist.isNotBlank()&&title.isNotBlank()&&artist==normalize(b.artist)&&title==normalize(b.title)
 }
 fun rank(rows:List<Track>,query:String):List<Track>{
  val q=normalize(query);val terms=q.split(" ").filter{it.isNotBlank()}.distinct()
  fun score(t:Track):Int {
   val title=normalize(t.title);val artist=normalize(t.artist);val combined="$artist $title"
   return when{title==q||combined==q||"$title $artist"==q->1000;else->terms.count{it in combined.split(" ")}*10+if(combined.contains(q))5 else 0}
  }
  return rows.distinctBy{it.id}.sortedByDescending{score(it)}.take(Paging.MAX_ROWS)
 }
}
