package dk.musicday.app

import okhttp3.*
import org.json.JSONObject
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.LinkedHashMap

object Catalog{
 private val client=OkHttpClient.Builder().connectTimeout(7,TimeUnit.SECONDS).readTimeout(12,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build()
 private data class Cached(val at:Long,val rows:List<Track>)
 private val cache=object:LinkedHashMap<String,Cached>(16,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Cached>?)=size>24}
 private fun enc(s:String)=URLEncoder.encode(s.take(100),"UTF-8")
 private fun get(url:String):String=client.newCall(Request.Builder().url(url).header("User-Agent","MusicDay/0.1.1 (Android audio player)").header("Accept","application/json").build()).execute().use{r->if(!r.isSuccessful)throw java.io.IOException("HTTP ${r.code}");val body=r.body?:error("Пустой ответ");body.string()}
 private fun JSONObject.str(k:String)=optString(k,"").takeUnless{it=="null"}.orEmpty()
 fun search(source:String,q:String,mode:String):List<Track>{
  val key="$source|${q.trim().lowercase()}|$mode";synchronized(cache){cache[key]?.let{if(System.currentTimeMillis()-it.at<300000)return it.rows}}
  val rows=if(source=="radio")radio(q,mode) else music(q,mode)
  synchronized(cache){cache[key]=Cached(System.currentTimeMillis(),rows)}
  return rows
 }
 private fun music(q:String,mode:String):List<Track>{
  val query=q.ifBlank{when(mode){"rock"->"rock";"jazz"->"jazz";"electronic"->"electronic";"classic"->"classical";else->"music"}}
  val url="https://api.openverse.org/v1/audio/?category=music&page_size=30&q="+enc(query)
  val arr=JSONObject(get(url)).optJSONArray("results")?:JSONArray()
  return (0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val uri=o.str("url");val lic=o.str("license");if(!Rules.https(uri)||!Rules.licensed(lic))return@mapNotNull null
   val id=o.str("id");if(id.isBlank())return@mapNotNull null
   Track("ov:$id",o.str("title").ifBlank{"Без названия"},o.str("creator"),uri,"Openverse",o.str("thumbnail"),lic,o.str("foreign_landing_url"),o.str("license_url"))
  }.distinctBy{it.id}
 }
 private fun radio(q:String,mode:String):List<Track>{
  val args="hidebroken=true&limit=40&order=clickcount&reverse=true"+if(q.isNotBlank())"&name="+enc(q) else if(mode!="all")"&tag="+enc(mode) else ""
  var error:Exception?=null
  for(host in listOf("de1.api.radio-browser.info","nl1.api.radio-browser.info")){
   try{
    val arr=JSONArray(get("https://$host/json/stations/search?$args"))
    return (0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val uri=o.str("url_resolved").ifBlank{o.str("url")};if(!Rules.https(uri))return@mapNotNull null
     val id=o.str("stationuuid");if(id.isBlank())return@mapNotNull null
     Track("radio:$id",o.str("name").trim(),o.str("country"),uri,"Радио",o.str("favicon"),sourcePage=o.str("homepage"))
    }.distinctBy{it.id}
   }catch(e:Exception){error=e}
  };throw error?:java.io.IOException("Радио недоступно")
 }
}
