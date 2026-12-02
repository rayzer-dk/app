package dk.musicday.app

internal object SearchSuggestions{
 fun match(input:String,history:List<String>,tracks:List<Track>):List<String>{
  val q=SearchFusion.normalize(input)
  val values=history+tracks.flatMap{listOf(it.artist,it.title,listOf(it.artist,it.title).filter(String::isNotBlank).joinToString(" "))}
  return values.asSequence().map{it.trim().take(120)}.filter{it.isNotBlank()&&(q.isBlank()||SearchFusion.normalize(it).contains(q))}
   .distinctBy{SearchFusion.normalize(it)}.take(6).toList()
 }
}
