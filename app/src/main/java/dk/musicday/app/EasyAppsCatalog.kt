package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Experimental direct catalog client, based on the observed request and record
 * structure in zk 50.0. Does not impersonate that app or use its credentials.
 * Only ordinary successful HTTPS responses are usable. Media URLs are taken as
 * returned, not generated, rewritten, or resolved through a different provider.
 */
internal object EasyAppsCatalog {
 private const val BASE="https://labs.easyapps.kz/apps/z3/"
 private const val SOURCE="Easy Apps"
 private const val BASIS="easyapps-json-v1"
 private const val MAX=1_000_000L
 private val client=OkHttpClient.Builder()
  .connectTimeout(12,TimeUnit.SECONDS).readTimeout(12,TimeUnit.SECONDS)
  .callTimeout(25,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private data class Cached(val at:Long,val rows:List<Track>)
 private val cache=object:LinkedHashMap<String,Cached>(16,0.75f,true){
  override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Cached>?)=size>16
 }
 private val cooldown=mutableMapOf<String,Pair<Long,String>>()
 // The external host occurs in the original serialized track fixture.
 // Other domains must be separately established; no wildcard hosts.
 fun mediaHost(host:String)=host in setOf("labs.easyapps.kz","eu.hitmotop.com")
 private fun safe(s:String):HttpUrl?=s.takeIf{it.length<=4096}?.toHttpUrlOrNull()?.takeIf{
  it.isHttps&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null
 }
 private fun audio(s:String,forDownload:Boolean=false):HttpUrl?=safe(s.trim())?.takeIf{
  val path=it.encodedPath
  val providerPath=when(it.host){"labs.easyapps.kz"->path.startsWith("/apps/z3/")&&path!="/apps/z3/";"eu.hitmotop.com"->path.startsWith("/get/music/")&&path!="/get/music/";else->false}
  // An API may supply an opaque media URL. Its suffix alone cannot determine
  // the response format. Media3 still has to decode actual audio on playback.
  // Offline saving remains a separate explicit grant with a recognized file.
  // The public UK catalog returns this exact handler; its response is MP3.
  // Keep all other PHP handlers out, and never treat playback as a download grant.
  val ukrainianStream=it.host=="labs.easyapps.kz"&&path=="/apps/z3/uk/stream.php"
  providerPath&&if(forDownload)Rules.archiveAudioName(path)else
   (ukrainianStream||Rules.supportedAudio("",path)||path.substringAfterLast('/').let{part->part.isNotBlank()&&!part.contains('.')})
 }
 private fun image(s:String)=safe(s)?.takeIf{it.host in setOf("static.hitmcdn.com","hitmcdn.com","labs.easyapps.kz")&&it.encodedPath.substringAfterLast('.',"").lowercase(java.util.Locale.ROOT) in setOf("jpg","jpeg","png","webp")}?.toString().orEmpty()
 fun playable(t:Track)=t.source==SOURCE&&t.playbackBasis==BASIS&&t.id.startsWith("easyapps:")&&t.sourcePage==BASE&&audio(t.uri)!=null
 fun downloadable(t:Track)=t.source==SOURCE&&t.playbackBasis==BASIS&&t.id.startsWith("easyapps:")&&t.sourcePage==BASE&&audio(t.downloadUrl,true)!=null

 internal fun requestUrl(language:String,mode:String,page:Int,query:String):HttpUrl{
  require(language in setOf("ru","uk")&&page in 1..100)
  val b=BASE.toHttpUrlOrNull()!!.newBuilder()
  // RU search is present in the DEX. UK-specific server search has not been
  // established, so do not silently substitute the Russian search route.
  if(language=="ru"&&query.isNotBlank()){
   return b.addPathSegments("data/searchTracks").addPathSegment(query.trim().take(120))
    .addPathSegment("page").addPathSegment(page.toString()).build()
  }
  val section=if(mode=="new")"new" else "popular"
  return if(language=="uk")b.addPathSegments("uk/$section/page/$page").build()
  else b.addPathSegments("data/$section").addQueryParameter("page",page.toString()).build()
 }
 private fun JSONObject.text(key:String)=optString(key,"").takeUnless{it=="null"}.orEmpty().trim()
 internal fun streamReason(raw:String,denied:Boolean=false):String{
  if(denied)return "denied"
  if(raw.isBlank())return "missing"
  val u=safe(raw)?:return "invalid_https"
  if(!mediaHost(u.host))return "unverified_host"
  if(audio(raw)!=null)return "candidate"
  val family=when(u.host){"labs.easyapps.kz"->if(u.encodedPath.startsWith("/apps/z3/"))"api_namespace" else "other_api_path";"eu.hitmotop.com"->if(u.encodedPath.startsWith("/get/music/"))"media_namespace" else "other_media_path";else->"other"}
  val suffix=u.encodedPath.substringAfterLast('/').substringAfterLast('.',"").lowercase(java.util.Locale.ROOT)
  val format=if(suffix in setOf("mp3","mp4","m4a","aac","ogg","wav","flac","opus","m3u8","mpd","php","html","json"))suffix else "opaque"
  return "unsupported_"+family+"_"+format
 }
 internal fun streamSummary(raw:String):String{
  val arr=JSONArray(raw)
  val counts=linkedMapOf<String,Int>()
  for(i in 0 until arr.length()){
   val o=arr.optJSONObject(i)?:continue
   val reason=streamReason(o.text("url"),o.opt("playbackAllowed")==false)
   counts[reason]=(counts[reason]?:0)+1
  }
  return counts.entries.joinToString(", "){it.key+"="+it.value}
 }
 internal fun decode(raw:String,language:String):List<Track>{
  require(language in setOf("ru","uk"))
  val arr=JSONArray(raw)
  if(arr.length()>500)throw IOException("Слишком большой список Easy Apps")
  return (0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val id=o.optLong("id",-1);val title=o.text("title").take(300);val artist=o.text("singer").take(300)
   if(id<=0||title.isBlank()||artist.isBlank())return@mapNotNull null
   // Explicit denials are not ignored. The observed six-field record alone
   // does not establish a separate offline/download grant.
   val stream=if(o.opt("playbackAllowed")==false)"" else audio(o.text("url"))?.toString().orEmpty()
   val download=if(o.opt("downloadAllowed")==true)audio(o.text("downloadUrl"),true)?.toString().orEmpty()else ""
   Track("easyapps:$language:$id",title,artist,stream,SOURCE,artwork=image(o.text("image")),
    sourcePage=BASE,downloadUrl=download,durationLabel=o.text("duration").take(16),playbackBasis=BASIS)
  }.distinctBy{it.id}
 }
 internal fun decodeResponse(raw:String,mime:String,language:String):List<Track>{
  val type=mime.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  val payload=raw.trimStart().removePrefix("\uFEFF").trimStart()
  val knownText=type.isEmpty()||type.startsWith("text/")||type=="application/json"||type.endsWith("+json")||type=="application/octet-stream"
  if(!knownText)throw IOException("Easy Apps: неподдерживаемый Content-Type ("+type.take(80)+")")
  if(payload.startsWith("<"))throw IOException("Easy Apps: сервер вернул HTML/XML вместо каталога JSON (HTTP 200)")
  if(!payload.startsWith("["))throw IOException(if(payload.isBlank())"Easy Apps: пустой ответ" else "Easy Apps: ожидался JSON-массив, получен другой формат")
  val rows=try{decode(payload,language)}catch(_:org.json.JSONException){throw IOException("Easy Apps: некорректный JSON")}
  // Do not treat a nonempty array of unknown records as a successful empty catalog.
  if(rows.isEmpty()&&JSONArray(payload).length()>0)throw IOException("Easy Apps: структура записей каталога не распознана")
  return rows
 }
 @Synchronized private fun fetch(language:String,mode:String,page:Int,query:String,force:Boolean):List<Track>{
  val url=requestUrl(language,mode,page,query)
  val key=url.toString();val now=System.currentTimeMillis()
  val previous=cache[key]
  if(!force&&previous!=null&&now-previous.at<300000)return previous.rows
  val wait=cooldown[language]
  if(wait!=null&&now<wait.first)throw IOException(wait.second)
  val request=Request.Builder().url(url).header("Accept","application/json")
   .header("User-Agent","MusicDay/0.3.8 (Android)").build()
  try{
   return client.newCall(request).execute().use{r->
    if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
    val b=r.body?:throw IOException("Пустой ответ Easy Apps")
    val type=b.contentType()
    val input=b.source();if(input.request(MAX+1))throw IOException("Слишком большой ответ Easy Apps")
    val raw=input.readString(type?.charset(Charsets.UTF_8)?:Charsets.UTF_8)
    val rows=decodeResponse(raw,type?.toString().orEmpty(),language)
    android.util.Log.i("MusicDayCatalog","Easy Apps "+language+" rows="+rows.size+" "+streamSummary(raw.trimStart().removePrefix("\uFEFF").trimStart()))
    cache[key]=Cached(now,rows);cooldown.remove(language);rows
   }
  }catch(e:Exception){
   val delay=maxOf(if(e is CatalogHttp&&e.code==429)15*60_000L else 60_000L,(e as? CatalogHttp)?.retryAfterMs?:0L)
   cooldown[language]=(now+delay) to Catalog.describe(e)
   throw e
  }
 }
 fun load(query:String,mode:String,cursor:String?,language:String,force:Boolean):CatalogResult{
  val page=Paging.page(cursor)
  val langs=when(MusicLanguage.normalize(language)){"uk"->listOf("uk");"ru"->listOf("ru");else->listOf("ru","uk")}
  val rows=mutableListOf<Track>();val notes=mutableListOf<String>();var successes=0;var nonempty=false
  for(lang in langs){
   try{
    val raw=fetch(lang,mode,page,query,force);successes++;nonempty=nonempty||raw.isNotEmpty()
    val terms=query.trim().split(Regex("\\s+")).filter{it.isNotBlank()}
    val selected=if(lang=="uk"&&query.isNotBlank())raw.filter{t->terms.all{(t.artist+" "+t.title).contains(it,true)}}else raw
    rows.addAll(selected)
   }catch(e:Exception){if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e;notes.add(lang.uppercase(java.util.Locale.ROOT)+": "+Catalog.describe(e))}
  }
  if(successes==0)throw IOException("Easy Apps: "+notes.joinToString(" · "))
  if("uk" in langs&&query.isNotBlank())notes.add("UK: поиск по загруженной странице")
  val candidates=rows.count{playable(it)}
  notes.add("Easy Apps · адрес аудио получен для "+candidates+" из "+rows.size+" записей; звук проверяется при запуске")
  return CatalogResult(rows.distinctBy{it.id},notes.joinToString(" · "), "easyapps",if(nonempty&&page<100)(page+1).toString()else null)
 }
}
