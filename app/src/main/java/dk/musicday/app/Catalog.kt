package dk.musicday.app

import android.content.Context
import okhttp3.*
import org.json.JSONObject
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.LinkedHashMap
import java.util.Locale
import java.io.IOException

data class CatalogResult(val rows:List<Track>,val notice:String="",val provider:String="",val next:String?=null)
private data class Page(val rows:List<Track>,val next:String?)
class CatalogHttp(val code:Int):IOException("HTTP $code")
object Catalog{
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followSslRedirects(false).build()
 private data class Cached(val at:Long,val rows:List<Track>,val provider:String,val next:String?)
 private val cache=object:LinkedHashMap<String,Cached>(16,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Cached>?)=size>24}
 private val cooldown=mutableMapOf<String,Pair<Long,String>>()
 private val lock=Any()
 private fun enc(s:String)=URLEncoder.encode(s.take(120),"UTF-8")
 private fun JSONObject.str(k:String)=optString(k,"").takeUnless{it=="null"}.orEmpty()
 private fun get(url:String):String=client.newCall(Request.Builder().url(url).header("User-Agent","MusicDay/0.1.6 (Android; https://github.com/rayzer-dk/app)").header("Accept","application/json").build()).execute().use{r->
  if(!r.isSuccessful)throw CatalogHttp(r.code)
  val body=r.body?:throw IOException("Пустой ответ")
  val value=body.string()
  if(value.trimStart().startsWith("<"))throw IOException("HTML вместо JSON · возможна веб-защита")
  if(value.length>8_000_000)throw IOException("Слишком большой ответ")
  value
 }
 fun describe(e:Throwable):String=when(e){
  is CatalogHttp->when(e.code){401->"HTTP 401 · нужна авторизация";403->"HTTP 403 · доступ запрещён";429->"HTTP 429 · лимит запросов";in 500..599->"HTTP ${e.code} · ошибка сервера";else->"HTTP ${e.code}"}
  is java.net.UnknownHostException->"DNS · сервер не найден"
  is java.net.SocketTimeoutException,is java.io.InterruptedIOException->"Таймаут соединения"
  is javax.net.ssl.SSLException->"Ошибка TLS"
  is org.json.JSONException->"Некорректный формат ответа"
  else->e.message?.take(600)?: "Ошибка сети"
 }
 private fun pack(rows:List<Track>):JSONArray=JSONArray().apply{rows.forEach{t->put(JSONObject().put("id",t.id).put("title",t.title).put("artist",t.artist).put("uri",t.uri).put("source",t.source).put("artwork",t.artwork).put("license",t.license).put("sourcePage",t.sourcePage).put("licenseUrl",t.licenseUrl).put("downloadUrl",t.downloadUrl))}}
 private fun unpack(arr:JSONArray):List<Track> = (0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val id=o.str("id");val u=o.str("uri");if(id.isBlank()||!Rules.https(u))null else Track(id,o.str("title"),o.str("artist"),u,o.str("source"),o.str("artwork"),o.str("license"),o.str("sourcePage"),o.str("licenseUrl"),downloadUrl=o.str("downloadUrl"))}
 private fun diskKey(key:String)="c_"+java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it)}
 private fun readDisk(c:Context,key:String):Cached?=runCatching{val p=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE);val o=JSONObject(p.getString(diskKey(key),null)?:return null);val at=o.optLong("at");if(System.currentTimeMillis()-at>7*86_400_000L)return null;Cached(at,unpack(o.getJSONArray("rows")),o.str("provider"),o.str("next").takeIf{it.isNotBlank()})}.getOrNull()
 private fun writeDisk(c:Context,key:String,item:Cached){
  val p=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE)
  val k=diskKey(key);val edit=p.edit().putString(k,JSONObject().put("at",item.at).put("rows",pack(item.rows)).put("provider",item.provider).put("next",item.next.orEmpty()).toString())
  val old=p.all.entries.filter{it.key!=k}.sortedByDescending{runCatching{JSONObject(it.value.toString()).optLong("at")}.getOrDefault(0)}
  old.drop(23).forEach{edit.remove(it.key)};edit.apply()
 }
 fun search(c:Context,source:String,q:String,mode:String,provider:String="auto",force:Boolean=false,cursor:String?=null):CatalogResult=synchronized(lock){
  val key="v3|$source|$provider|${q.trim().lowercase(Locale.ROOT)}|$mode|${cursor.orEmpty()}";val now=System.currentTimeMillis()
  val previous=cache[key]?:readDisk(c,key)
  if(!force&&previous!=null&&now-previous.at<300000)return@synchronized CatalogResult(previous.rows,provider=previous.provider,next=previous.next)
  val order=if(source=="radio")listOf("radio") else when(provider){"audius"->listOf("audius");"openverse"->listOf("openverse");"commons"->listOf("commons");"jamendo"->listOf("jamendo");else->listOf("openverse","commons","audius")}
  val notes=mutableListOf<String>();var successfulEmpty=false
  for(p in order){
   val name=when(p){"audius"->"Audius";"openverse"->"Openverse";"commons"->"Wikimedia Commons";"jamendo"->"Jamendo";else->"Radio Browser"}
   val wait=cooldown[p]
   if(wait!=null&&now<wait.first){notes.add("$name: ${wait.second}");continue}
   try{
    val page=when(p){"audius"->audius(q,mode,cursor);"openverse"->openverse(q,mode,cursor);"commons"->commons(q,mode,cursor);"jamendo"->jamendo(c,q,mode,cursor);else->radio(q,mode,cursor)};val rows=page.rows
    if(rows.isEmpty()&&cursor==null&&page.next==null){successfulEmpty=true;notes.add("$name: нет результатов");continue}
    val item=Cached(now,rows,p,page.next);cache[key]=item;writeDisk(c,key,item);cooldown.remove(p)
    return@synchronized CatalogResult(rows,notes.joinToString(" · "),p,page.next)
   }catch(e:Exception){val message=describe(e);cooldown[p]=(now+if(e is CatalogHttp&&e.code==429)15*60_000L else 60_000L) to message;notes.add("$name: $message")}
  }
  if(previous!=null&&previous.rows.isNotEmpty())return@synchronized CatalogResult(previous.rows,"Сохранённый каталог · "+notes.joinToString(" · "),previous.provider,previous.next)
  if(successfulEmpty)return@synchronized CatalogResult(emptyList(),notes.joinToString(" · "))
  throw IOException(notes.joinToString(" · ").ifBlank{"Источники недоступны"})
 }
 private fun keyword(q:String,mode:String)=q.trim().ifBlank{when(mode){"rock"->"rock";"jazz"->"jazz";"electronic"->"electronic";"classic","classical"->"classical";"pop"->"pop";"new"->"music";else->"music"}}
 private fun audius(q:String,mode:String,cursor:String?):Page{
  val base="https://api.audius.co/v1/tracks/"
  val path=if(q.isNotBlank())"search?query="+enc(q)+"&limit=30" else if(mode=="new")"latest?limit=30" else if(mode=="all")"trending?limit=30" else "search?query="+enc(keyword(q,mode))+"&limit=30"
  val offset=Paging.offset(cursor);val obj=JSONObject(get(base+path+"&app_name=MusicDay&offset="+offset));return Page(parseAudius(obj),Paging.nextOffset(offset,obj.optJSONArray("data")?.length()?:0,30))
 }
 internal fun parseAudius(obj:JSONObject):List<Track>{
  val arr=obj.optJSONArray("data")?:throw IOException("Не найден список data")
  return (0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val id=o.str("id").takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,100}"))}?:return@mapNotNull null
   // Only publicly streamable tracks. A provider rejection is final; no bypass of restrictions.
   if(!o.optBoolean("is_streamable",false)||o.optBoolean("is_unlisted",false)||o.optBoolean("is_delete",false)||o.optBoolean("is_scheduled_release",false)||o.optBoolean("is_stream_gated",false)||(!o.isNull("stream_conditions"))||(!o.isNull("access_authorities")&&o.optJSONArray("access_authorities")?.length()!=0))return@mapNotNull null
   val title=o.str("title").takeIf{it.isNotBlank()}?:return@mapNotNull null
   val art=o.optJSONObject("artwork");val user=o.optJSONObject("user")
   val permalink=o.str("permalink");val page=if(permalink.startsWith("/")&&!permalink.startsWith("//"))"https://audius.co$permalink" else "https://audius.co/"
   Track("audius:$id",title,user?.str("name").orEmpty(),"https://api.audius.co/v1/tracks/$id/stream?app_name=MusicDay","Audius",art?.str("480x480").orEmpty(),sourcePage=page)
  }.distinctBy{it.id}
 }
 private fun openverse(q:String,mode:String,cursor:String?):Page{
  val page=Paging.page(cursor);val url="https://api.openverse.org/v1/audio/?category=music&page_size=20&page=$page&q="+enc(keyword(q,mode))
  val obj=JSONObject(get(url));val arr=obj.optJSONArray("results")?:throw IOException("Не найден список results")
  val rows=(0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val uri=o.str("url");val lic=o.str("license");if(!Rules.https(uri)||!Rules.licensed(lic))return@mapNotNull null
   val id=o.str("id");if(id.isBlank())return@mapNotNull null
   Track("ov:$id",o.str("title").ifBlank{"Без названия"},o.str("creator"),uri,"Openverse",o.str("thumbnail"),lic,o.str("foreign_landing_url"),o.str("license_url"))
  }.distinctBy{it.id}
  return Page(rows,if(!obj.isNull("next")&&page<100)(page+1).toString() else null)
 }
 private fun commons(q:String,mode:String,cursor:String?):Page{
  val query="filetype:audio "+keyword(q,mode)
  val url="https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=25&gsrsearch="+enc(query)+"&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&format=json&formatversion=2"
  val continuation=cursor?.let{JSONObject(it)};val args=continuation?.let{data->data.keys().asSequence().filter{it in setOf("continue","gsroffset","iicontinue")}.joinToString(""){k->"&"+k+"="+enc(data.getString(k))}}.orEmpty();val obj=JSONObject(get(url+args));if(obj.has("error"))throw IOException("Ошибка API Wikimedia")
  return Page(parseCommons(obj),obj.optJSONObject("continue")?.toString())
 }
 internal fun parseCommons(obj:JSONObject):List<Track>{
  val arr=obj.optJSONObject("query")?.optJSONArray("pages")?:JSONArray()
  return (0 until arr.length()).mapNotNull{i->
   val page=arr.optJSONObject(i)?:return@mapNotNull null;val info=page.optJSONArray("imageinfo")?.optJSONObject(0)?:return@mapNotNull null
   val uri=info.str("url");if(!Rules.https(uri)||!Rules.supportedAudio(info.str("mime"),uri))return@mapNotNull null
   val meta=info.optJSONObject("extmetadata")?:return@mapNotNull null
   fun field(k:String)=meta.optJSONObject(k)?.str("value").orEmpty()
   val license=Rules.commonsLicense(field("LicenseShortName"),field("LicenseUrl"))?:return@mapNotNull null
   val id=page.optLong("pageid");if(id<=0)return@mapNotNull null
   val title=page.str("title").removePrefix("File:").substringBeforeLast('.').replace('_',' ')
   val artist=android.text.Html.fromHtml(field("Artist"),android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim().take(200)
   val link=info.str("descriptionurl").takeIf{Rules.https(it)}?:return@mapNotNull null
   Track("commons:$id",title,artist,uri,"Wikimedia Commons",license=license,sourcePage=link,licenseUrl=field("LicenseUrl"))
  }.distinctBy{it.id}
 }
 private fun jamendo(context:Context,q:String,mode:String,cursor:String?):Page{
  val key=context.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("jamendo_client","").orEmpty().trim()
  if(key.isBlank())throw IOException("Укажите собственный Jamendo Client ID в настройках источников")
  val search=if(q.isNotBlank())"&search="+enc(q) else if(mode!="all"&&mode!="new")"&tags="+enc(keyword(q,mode)) else if(mode=="new")"&order=releasedate_desc" else "&order=popularity_week"
  val offset=Paging.offset(cursor);val data=JSONObject(get("https://api.jamendo.com/v3.0/tracks/?client_id="+enc(key)+"&format=json&limit=30&offset=$offset&audioformat=mp31&audiodlformat=mp32&imagesize=300"+search))
  val headers=data.optJSONObject("headers")
  if(headers?.str("status")!="success")throw IOException("Jamendo API: код "+(headers?.optInt("code")?:-1))
  val arr=data.optJSONArray("results")?:JSONArray()
  val rows=(0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val id=o.str("id").takeIf{it.matches(Regex("[0-9]+"))}?:return@mapNotNull null
   val uri=o.str("audio");if(!Rules.https(uri))return@mapNotNull null
   val page=o.str("shareurl").takeIf{Rules.https(it)}?: "https://www.jamendo.com/track/$id"
   val lic=o.str("license_ccurl")
   val download=o.str("audiodownload").takeIf{o.optBoolean("audiodownload_allowed",false)&&Rules.https(it)}.orEmpty()
   Track("jamendo:$id",o.str("name"),o.str("artist_name"),uri,"Jamendo",o.str("image"),Rules.commonsLicense("",lic).orEmpty(),page,lic,downloadUrl=download)
  }.distinctBy{it.id}
  return Page(rows,Paging.nextOffset(offset,arr.length(),30))
 }
 private fun radio(q:String,mode:String,cursor:String?):Page{
  val offset=Paging.offset(cursor);val args="hidebroken=true&limit=40&offset=$offset&order=clickcount&reverse=true"+if(q.isNotBlank())"&name="+enc(q) else if(mode!="all")"&tag="+enc(mode) else ""
  var error:Exception?=null
  for(host in listOf("de1.api.radio-browser.info","nl1.api.radio-browser.info")){
   try{
    val arr=JSONArray(get("https://$host/json/stations/search?$args"))
    val rows=(0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val uri=o.str("url_resolved").ifBlank{o.str("url")};if(!Rules.https(uri))return@mapNotNull null
     val id=o.str("stationuuid");if(id.isBlank())return@mapNotNull null
     Track("radio:$id",o.str("name").trim(),o.str("country"),uri,"Радио",o.str("favicon"),sourcePage=o.str("homepage"))
    }.distinctBy{it.id}
    return Page(rows,Paging.nextOffset(offset,arr.length(),40))
   }catch(e:Exception){error=e;if(e is CatalogHttp&&(e.code==403||e.code==429))throw e}
  };throw error?:IOException("Радио недоступно")
 }
}
