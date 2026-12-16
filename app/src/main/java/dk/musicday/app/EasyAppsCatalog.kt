package dk.musicday.app

import android.content.Context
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
 private data class Cooldown(val until:Long,val error:IOException,val staleAllowed:Boolean)
 private data class Fetch(val rows:List<Track>,val stale:Boolean=false)
 private val cooldown=mutableMapOf<String,Cooldown>()
 private val stateLock=Any()
 private val russianRequest=java.util.concurrent.locks.ReentrantLock()
 private val ukrainianRequest=java.util.concurrent.locks.ReentrantLock()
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
  // The explicitly downloadable file route is checked independently.
  // The public UK catalog returns this exact handler; its response is MP3.
  // Keep all other PHP handlers out.
  val ukrainianStream=it.host=="labs.easyapps.kz"&&path=="/apps/z3/uk/stream.php"
  providerPath&&if(forDownload)Rules.archiveAudioName(path)else
   (ukrainianStream||Rules.supportedAudio("",path)||path.substringAfterLast('/').let{part->part.isNotBlank()&&!part.contains('.')})
 }
 private val coverHosts=setOf("static.hitmcdn.com","hitmcdn.com","labs.easyapps.kz","eu.hitmotop.com")
 private val ukrainianCoverHosts=setOf("ukrtone.com","www.ukrtone.com")
 internal fun image(s:String,language:String):String{
  val allowedHosts=if(language=="uk")coverHosts+ukrainianCoverHosts else coverHosts
  val raw=s.trim()
  if(raw.isBlank()||raw.length>4096)return ""
  val base=(BASE+if(language=="uk")"uk/" else "data/").toHttpUrlOrNull()!!
  val resolved=if(raw.startsWith("//"))safe("https:"+raw)else if(raw.startsWith("https://",true))safe(raw)else if(raw.startsWith("http://",true))raw.toHttpUrlOrNull()?.takeIf{it.host in allowedHosts&&it.port==80&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null}?.newBuilder()?.scheme("https")?.port(443)?.build() else if(raw.startsWith("/")||raw.startsWith("images/")||raw.startsWith("covers/")||raw.startsWith("img/"))base.resolve(raw)?.let{safe(it.toString())}else null
  return resolved?.takeIf{it.host in allowedHosts&&it.encodedPath!="/"&&
   (it.host!="labs.easyapps.kz"||it.encodedPath.startsWith("/apps/z3/"))&&
   !Rules.supportedAudio("",it.encodedPath)&&!it.encodedPath.contains("/get/music/")&&!it.encodedPath.endsWith("/stream.php",true)&&
   (it.encodedPath.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in setOf("jpg","jpeg","png","webp","avif","gif")||it.host in setOf("static.hitmcdn.com","hitmcdn.com")||Regex("(?i)(?:^|/)(?:images?|covers?|artwork|thumbs?|thumbnails?|img|photos?)(?:/|[.]|$)").containsMatchIn(it.encodedPath))}?.toString().orEmpty()
 }
 private fun artwork(o:JSONObject,language:String):String{
  val fields=listOf("image","cover","artwork","imageUrl","image_url","coverUrl","cover_url","artwork_url","thumbnail","picture","photo")
  return fields.asSequence().flatMap{key->
   val value=o.opt(key)
   when(value){
    is String->sequenceOf(value)
    is JSONObject->sequenceOf("url","src","large","medium","small").map{value.text(it)}
    else->emptySequence()
   }
  }.map{image(it,language)}.firstOrNull{it.isNotBlank()}.orEmpty()
 }
 fun playable(t:Track)=t.source==SOURCE&&t.playbackBasis==BASIS&&t.id.startsWith("easyapps:")&&t.sourcePage==BASE&&audio(t.uri)!=null
 private fun publicFile(s:String)=safe(s)?.takeIf{u->
  val route=u.encodedPath
  u.host=="labs.easyapps.kz"&&u.queryParameterNames==setOf("u")&&u.querySize==1&&
   !u.queryParameter("u").isNullOrBlank()&&(route=="/apps/z3/uk/stream.php"||
    (route.substringBeforeLast('/')=="/apps/z3/data"&&route.endsWith(".mp3",true)))
 }
 fun publicSameFile(t:Track)=playable(t)&&t.downloadUrl==t.uri&&publicFile(t.downloadUrl)!=null
 fun downloadable(t:Track)=t.source==SOURCE&&t.playbackBasis==BASIS&&t.id.startsWith("easyapps:")&&t.sourcePage==BASE&&
  (if(t.downloadUrl==t.uri)publicSameFile(t) else audio(t.downloadUrl,true)!=null)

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
 internal fun decode(raw:String,language:String):List<Track> = decodeArray(JSONArray(raw),language)
 private fun decodeArray(arr:JSONArray,language:String):List<Track>{
  require(language in setOf("ru","uk"))
  if(arr.length()>500)throw IOException("Слишком большой список Easy Apps")
  return (0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val id=o.optLong("id",-1);val title=o.text("title").take(300);val artist=o.text("singer").take(300)
   if(id<=0||title.isBlank()||artist.isBlank())return@mapNotNull null
   // ZK's own downloader takes the selected media item's URL. Only the two
   // independently verified, anonymously accessible MP3 routes can reuse it here.
   // Preserve the supplied URL unchanged and honor an explicit refusal.
   val stream=if(o.opt("playbackAllowed")==false)"" else audio(o.text("url"))?.toString().orEmpty()
   val download=when{
    o.has("downloadAllowed")&&o.opt("downloadAllowed")!=true->""
    o.opt("downloadAllowed")==true&&o.text("downloadUrl").isNotBlank()->audio(o.text("downloadUrl"),true)?.toString().orEmpty()
    else->publicFile(stream)?.toString().orEmpty()
   }
   Track("easyapps:$language:$id",title,artist,stream,SOURCE,artwork=artwork(o,language),
    sourcePage=BASE,downloadUrl=download,durationLabel=o.text("duration").take(16),playbackBasis=BASIS,album=o.text("album").take(300))
  }.distinctBy{it.id}
 }
 internal fun decodeResponse(raw:String,mime:String,language:String):List<Track>{
  val type=mime.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  val payload=raw.trimStart().removePrefix("\uFEFF").trimStart()
  val knownText=type.isEmpty()||type.startsWith("text/")||type=="application/json"||type.endsWith("+json")||type=="application/octet-stream"
  if(!knownText)throw IOException("Easy Apps: неподдерживаемый Content-Type ("+type.take(80)+")")
  if(payload.startsWith("<"))throw IOException("Easy Apps: сервер вернул HTML/XML вместо каталога JSON (HTTP 200)")
  if(!payload.startsWith("["))throw IOException(if(payload.isBlank())"Easy Apps: пустой ответ" else "Easy Apps: ожидался JSON-массив, получен другой формат")
  val array=try{JSONArray(payload)}catch(_:org.json.JSONException){throw IOException("Easy Apps: некорректный JSON")}
  val rows=decodeArray(array,language)
  // Do not treat a nonempty array of unknown records as a successful empty catalog.
  if(rows.isEmpty()&&array.length()>0)throw IOException("Easy Apps: структура записей каталога не распознана")
  return rows
 }
 // Serialize requests to the same catalogue without blocking the other language.
 private fun fetch(context:Context,language:String,mode:String,page:Int,query:String,force:Boolean):Fetch{
  val lock=if(language=="uk")ukrainianRequest else russianRequest
  lock.lockInterruptibly()
  try{
   val url=requestUrl(language,mode,page,query)
   val legacyKey="easyapps-v1|"+url.toString()
   // Version only the Ukrainian image mapping. Preserve the old catalog for offline fallback.
   val key=if(language=="uk")"easyapps-v3|"+url.toString() else legacyKey
   val now=System.currentTimeMillis()
   val current=Catalog.easyCached(context,key)
   val previous=current?:if(key!=legacyKey)Catalog.easyCached(context,"easyapps-v2|"+url.toString())?:Catalog.easyCached(context,legacyKey)else null
   if(!force&&current!=null&&now-current.first<300000)return Fetch(current.second)
   fun stale(error:IOException,allowed:Boolean):Fetch{
    if(allowed&&previous!=null&&previous.second.isNotEmpty())return Fetch(previous.second,true)
    throw error
   }
   val scope=if(language=="ru"&&query.isNotBlank())"$language:search" else language
   val wait=synchronized(stateLock){listOfNotNull(cooldown[language],cooldown[scope]).filter{now<it.until}.maxByOrNull{it.until}}
   if(wait!=null&&now<wait.until&&(!force||!wait.staleAllowed))return stale(wait.error,wait.staleAllowed)
   val request=Request.Builder().url(url).header("Accept","application/json")
    .header("User-Agent","MusicDay/0.3.8 (Android)").build()
   fun once():List<Track> = client.newCall(request).execute().use{r->
    if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
    val b=r.body?:throw IOException("Пустой ответ Easy Apps")
    val type=b.contentType()
    val input=b.source()
    if(input.request(MAX+1))throw IOException("Слишком большой ответ Easy Apps")
    decodeResponse(input.readString(type?.charset(Charsets.UTF_8)?:Charsets.UTF_8),type?.toString().orEmpty(),language)
   }
   try{
    val rows=try{once()}catch(e:IOException){
     if(Thread.currentThread().isInterrupted||!DownloadRetry.temporary(e))throw e
     Thread.sleep(1000L);once()
    }
    Catalog.saveEasyCached(context,key,rows)
    synchronized(stateLock){cooldown.remove(scope)}
    return Fetch(rows)
   }catch(e:IOException){
    if(Thread.currentThread().isInterrupted)throw e
    val temporary=DownloadRetry.temporary(e)
    val delay=maxOf(if(e is CatalogHttp&&e.code==429)15*60_000L else if(temporary)15_000L else 60_000L,(e as? CatalogHttp)?.retryAfterMs?:0L)
    synchronized(stateLock){val key=if(e is CatalogHttp&&e.code in setOf(403,429))language else scope;cooldown[key]=Cooldown(System.currentTimeMillis()+delay,e,temporary)}
    return stale(e,temporary)
   }
  }finally{lock.unlock()}
 }
 internal fun artistMatch(t:Track,artist:String,language:String):Boolean{
  val lang=MusicLanguage.normalize(language)
  return t.source==SOURCE&&t.id.startsWith("easyapps:")&&(lang=="all"||t.id.startsWith("easyapps:$lang:"))&&ArtistQuery.matches(artist,t.artist)
 }
 internal fun artistRows(rows:List<Track>,artist:String,language:String)=rows.filter{artistMatch(it,artist,language)}.distinctBy{it.id}
 fun loadArtist(context:Context,artist:String,mode:String,cursor:String?,language:String,force:Boolean):CatalogResult{
  val page=Paging.page(cursor)
  val langs=when(MusicLanguage.normalize(language)){"uk"->listOf("uk");"ru"->listOf("ru");else->listOf("ru","uk")}
  val rows=mutableListOf<Track>()
  val notes=mutableListOf<String>()
  if(page==1)rows.addAll(Catalog.easyArtistCached(context,artist,language))
  var more=false
  var successes=0
  fun collect(lang:String,section:String,number:Int,query:String):Boolean{
   try{
    val fetched=fetch(context,lang,section,number,query,force)
    successes++
    rows.addAll(artistRows(fetched.rows,artist,language))
    if(fetched.stale)notes.add(lang.uppercase(java.util.Locale.ROOT)+": сохранённый каталог — временно нет связи")
    return fetched.rows.isNotEmpty()&&!fetched.stale
   }catch(e:Exception){
    if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e
    notes.add(lang.uppercase(java.util.Locale.ROOT)+": "+Catalog.describe(e))
    return false
   }
  }
  for(lang in langs){
   // The verified RU search route searches tracks; exact artist matching is local.
   // UK has no verified server-side search route. Browse actual public pages.
   if(lang=="ru"&&collect(lang,mode,page,artist))more=true
   // Look at both lists, even if the server search returns no matching artist.
   // The shared cache makes repeated visits cheap.
   for(section in listOf("popular","new")){
    if(collect(lang,section,page,""))more=true
   }
  }
  if(successes==0&&rows.isEmpty())throw IOException("Easy Apps: "+notes.distinct().joinToString(" · "))
  if("uk" in langs)notes.add("UK: поиск по страницам каталога")
  return CatalogResult(artistRows(rows,artist,language),notes.distinct().joinToString(" · "),"easyapps",if(more&&page<100)(page+1).toString()else null)
 }
 fun load(context:Context,query:String,mode:String,cursor:String?,language:String,force:Boolean):CatalogResult{
  val page=Paging.page(cursor)
  val langs=when(MusicLanguage.normalize(language)){"uk"->listOf("uk");"ru"->listOf("ru");else->listOf("ru","uk")}
  val rows=mutableListOf<Track>();val notes=mutableListOf<String>();var successes=0;var nonempty=false;var stalePage=false
  for(lang in langs){
   try{
    val result=fetch(context,lang,mode,page,query,force);val raw=result.rows;successes++;nonempty=nonempty||raw.isNotEmpty()
    if(result.stale){stalePage=true;notes.add(lang.uppercase(java.util.Locale.ROOT)+": сохранённый каталог — временно нет связи")}
    val terms=query.trim().split(Regex("\\s+")).filter{it.isNotBlank()}
    val selected=if(lang=="uk"&&query.isNotBlank())raw.filter{t->terms.all{(t.artist+" "+t.title).contains(it,true)}}else raw
    rows.addAll(selected)
   }catch(e:Exception){if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e;notes.add(lang.uppercase(java.util.Locale.ROOT)+": "+Catalog.describe(e))}
  }
  if(successes==0)throw IOException("Easy Apps: "+notes.joinToString(" · "))
  if("uk" in langs&&query.isNotBlank())notes.add("UK: поиск по загруженной странице")
  return CatalogResult(rows.distinctBy{it.id},notes.joinToString(" · "), "easyapps",if(nonempty&&!stalePage&&page<100)(page+1).toString()else null)
 }
}
