package dk.musicday.app

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
class CatalogHttp(val code:Int,val retryAfterMs:Long?=null):IOException("HTTP $code")
object Catalog{
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followSslRedirects(false).build()
 private val audiusClient=client.newBuilder().followRedirects(false).build()
 private data class Cached(val at:Long,val rows:List<Track>,val provider:String,val next:String?)
 private val cache=object:LinkedHashMap<String,Cached>(16,0.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,Cached>?)=size>24}
 private val cooldown=java.util.concurrent.ConcurrentHashMap<String,Pair<Long,String>>()
 private val providerLocks=java.util.concurrent.ConcurrentHashMap<String,Any>()
 private val searchPool=java.util.concurrent.Executors.newFixedThreadPool(4)
 private val lock=Any()
 private fun enc(s:String)=URLEncoder.encode(s.take(120),"UTF-8")
 private fun JSONObject.str(k:String)=optString(k,"").takeUnless{it=="null"}.orEmpty()
 private fun get(url:String,audiusKey:String?=null,retryArchiveSearch:Boolean=false):String{
  val request=Request.Builder().url(url).header("User-Agent","MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)").header("Accept","application/json")
  if(audiusKey!=null){require(request.build().url.host=="api.audius.co");if(audiusKey.isNotBlank())request.header("x-api-key",audiusKey)}
  val http=if(audiusKey==null)client else audiusClient
  val req=request.build()
  fun once():String=http.newCall(req).execute().use{r->
  if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
  val body=r.body?:throw IOException("Пустой ответ")
  val input=body.source()
  if(input.request(8_000_001L))throw IOException("Слишком большой ответ")
  val value=input.readString(body.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8).removePrefix("\uFEFF")
  if(value.trimStart().startsWith("<"))throw IOException("HTML вместо JSON · возможна веб-защита")
  value
  }
  try{return once()}catch(e:CatalogHttp){
   val delay=when{
    audiusKey!=null->AudiusNetwork.retryDelay(e.code,e.retryAfterMs,1)
    retryArchiveSearch&&req.url.host=="archive.org"&&req.url.encodedPath=="/advancedsearch.php"&&e.code in setOf(502,503,504)&&
     (e.retryAfterMs?:0L)<=2_000L->maxOf(750L,e.retryAfterMs?:0L)
    else->null
   }
   if(delay==null)throw e
   Thread.sleep(delay)
   return once()
  }
 }
 fun describe(e:Throwable):String=when(e){
  is CatalogHttp->when(e.code){401->"HTTP 401 · нужна авторизация";403->"HTTP 403 · доступ запрещён";429->"HTTP 429 · лимит запросов";in 500..599->"HTTP ${e.code} · ошибка сервера";else->"HTTP ${e.code}"}
  is java.net.UnknownHostException->"DNS · сервер не найден"
  is java.net.SocketTimeoutException,is java.io.InterruptedIOException->"Таймаут соединения"
  is javax.net.ssl.SSLException->"Ошибка TLS"
  is org.json.JSONException->"Некорректный формат ответа"
  else->e.message?.take(600)?: "Ошибка сети"
 }
 private fun pack(rows:List<Track>):JSONArray=JSONArray().apply{rows.forEach{t->put(JSONObject().put("id",t.id).put("title",t.title).put("artist",t.artist).put("uri",t.uri).put("source",t.source).put("artwork",t.artwork).put("license",t.license).put("sourcePage",t.sourcePage).put("licenseUrl",t.licenseUrl).put("downloadUrl",t.downloadUrl).put("durationLabel",t.durationLabel).put("playbackBasis",t.playbackBasis).put("album",t.album))}}
 private fun unpack(arr:JSONArray):List<Track> = (0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val id=o.str("id");val u=o.str("uri");if(id.isBlank()||(!Rules.https(u)&&!(Rules.catalogOnlyId(id,o.str("source"))&&u.isEmpty())))null else Track(id,o.str("title"),o.str("artist"),u,o.str("source"),o.str("artwork"),o.str("license"),o.str("sourcePage"),o.str("licenseUrl"),downloadUrl=o.str("downloadUrl"),durationLabel=o.str("durationLabel"),playbackBasis=o.str("playbackBasis"),album=o.str("album"))}
 private fun diskKey(key:String)="c_"+java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it)}
 private fun readDisk(c:Context,key:String):Cached?=runCatching{val p=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE);val o=JSONObject(p.getString(diskKey(key),null)?:return null);val at=o.optLong("at");if(System.currentTimeMillis()-at>7*86_400_000L)return null;Cached(at,unpack(o.getJSONArray("rows")),o.str("provider"),o.str("next").takeIf{it.isNotBlank()})}.getOrNull()
 private val cachedAtPrefix=Regex("^\\s*\\{\\s*\"at\"\\s*:\\s*(\\d+)")
 private fun writeDisk(c:Context,key:String,item:Cached){
  val p=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE)
  val k=diskKey(key)
  val json=JSONObject().put("at",item.at).put("rows",pack(item.rows)).put("provider",item.provider).put("next",item.next.orEmpty()).toString()
  synchronized(lock){
   cache[key]=item
   val all=p.all
   fun stamp(cacheKey:String)="t_"+cacheKey.removePrefix("c_")
   val edit=p.edit().putString(k,json).putLong(stamp(k),item.at)
   val old=all.entries.filter{it.key.startsWith("c_")&&it.key!=k}.sortedByDescending{
    (all[stamp(it.key)] as? Long) ?: cachedAtPrefix.find(it.value as? String ?: "")?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
   }
   old.drop(23).forEach{edit.remove(it.key).remove(stamp(it.key))}
   edit.apply()
  }
 }
 internal fun easyCached(c:Context,key:String):Pair<Long,List<Track>>?=(synchronized(lock){cache[key]}?:readDisk(c,key))?.takeIf{it.provider=="easyapps"&&System.currentTimeMillis()-it.at in 0..7*86_400_000L}?.let{it.at to it.rows}
 internal fun saveEasyCached(c:Context,key:String,rows:List<Track>){writeDisk(c,key,Cached(System.currentTimeMillis(),rows,"easyapps",null))}
 // Artist results can use real tracks already received from every cached Easy Apps page.
 internal fun easyArtistCached(c:Context,artist:String,language:String):List<Track>{
  val now=System.currentTimeMillis()
  val disk=c.getSharedPreferences("catalog_cache",Context.MODE_PRIVATE).all
  val recent=disk.entries.filter{it.key.startsWith("c_")&&it.value is String}.take(24)
  val rows=mutableListOf<Track>()
  fun add(tracks:List<Track>){rows.addAll(tracks.filter{EasyAppsCatalog.artistMatch(it,artist,language)})}
  synchronized(lock){cache.values.filter{it.provider=="easyapps"&&now-it.at in 0..7*86_400_000L}.forEach{add(it.rows)}}
  for(entry in recent)runCatching{
   val item=JSONObject(entry.value as String)
   if(item.str("provider")=="easyapps"&&now-item.optLong("at") in 0..7*86_400_000L)add(unpack(item.getJSONArray("rows")))
  }
  return rows.distinctBy{it.id}.take(Paging.MAX_ROWS)
 }
 fun search(c:Context,source:String,q:String,mode:String,provider:String="auto",force:Boolean=false,cursor:String?=null,language:String="all",artist:String?=null):CatalogResult{
  if(source=="music"&&provider=="easyapps")return if(!artist.isNullOrBlank())EasyAppsCatalog.loadArtist(c,artist,mode,cursor,language,force) else EasyAppsCatalog.load(c,q,mode,cursor,language,force)
  if(source=="music"&&provider=="ukrtone"){
   if(language=="ru")return CatalogResult(emptyList(),"UKRtone — украинский каталог. Выберите другую площадку для русской музыки.","ukrtone")
   return searchRaw(c,source,q,if(language=="uk")"uk" else mode,provider,force,cursor)
  }
  val lang=MusicLanguage.normalize(language)
  if(source=="music"&&provider in setOf("z3","zaycev")){
   ProviderNetworkAdapter.configuredCatalog(c,provider)?.let{endpoint->
    val loaded=ProviderNetworkAdapter.loadCatalog(provider,endpoint,q,mode,lang,cursor)
    return if(provider=="z3")loaded.copy(rows=Z3ArtworkIndex.apply(c,loaded.rows)) else loaded
   }
  }
  // For a fresh automatic language browse, ask the public search APIs for
  // relevant titles instead of filtering the unrelated global trending page.
  val actualMode=if(source=="music"&&provider=="auto"&&q.isBlank()&&lang!="all"&&mode=="all")lang else mode
  val result=searchRaw(c,source,q,actualMode,provider,force,cursor)
  return if(source=="music")MusicLanguage.apply(if(provider=="z3")result.copy(rows=Z3ArtworkIndex.apply(c,result.rows)) else result,lang) else result
 }
 private fun searchRaw(c:Context,source:String,q:String,mode:String,provider:String,force:Boolean,cursor:String?):CatalogResult{
  if(source=="music"&&provider=="z3"&&cursor==null){
   val loaded=try{searchSingle(c,source,q,mode,provider,force,cursor)}catch(e:Exception){if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e;Z3RenderedCatalog.read(c,q,mode)?:throw e}
   return loaded.copy(rows=loaded.rows.map{it.copy(title=Z3Catalog.cleanTitle(it.title,it.artist))}.distinctBy{Z3Catalog.id(it.title,it.artist)})
  }
  if(source=="music"&&provider=="auto")return searchAll(c,q,mode,force,cursor)
  return searchSingle(c,source,q,mode,provider,force,cursor)
 }
 private fun searchAll(c:Context,q:String,mode:String,force:Boolean,cursor:String?):CatalogResult{
  val configured=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("jamendo_client","").orEmpty().isNotBlank()
  val providers=listOf("openverse","commons","audius","archive")+(if(configured)listOf("jamendo") else emptyList())+(if(SoundCloudProvider.enabled(c))listOf("soundcloud") else emptyList())
  val state=cursor?.let{JSONObject(it)}
  val active=providers.filter{state==null||state.has(it)}
  val jobs=active.map{p->java.util.concurrent.Callable{
   runCatching{searchSingle(c,"music",q,mode,p,force,state?.optString(p)?.takeIf{it.isNotBlank()})}
  }}
  val futures=searchPool.invokeAll(jobs,22,TimeUnit.SECONDS)
  val rows=mutableListOf<Track>();val notes=mutableListOf<String>();val next=JSONObject();var successes=0
  for(i in active.indices){
   val p=active[i];val future=futures[i]
   val result=if(future.isCancelled)Result.failure<CatalogResult>(IOException("Таймаут"))else runCatching{future.get()}.fold({it},{Result.failure<CatalogResult>(it)})
   result.onSuccess{page->successes++;rows.addAll(page.rows.filter{Rules.playable(it)});page.next?.let{next.put(p,it)};if(page.rows.isEmpty()&&page.notice.isNotBlank())notes.add(page.notice)}
    .onFailure{notes.add("$p: "+describe(it))}
  }
  if(successes==0)throw IOException(notes.joinToString(" · ").ifBlank{"Источники недоступны"})
  return CatalogResult(SearchFusion.rank(rows,q),notes.distinct().joinToString(" · ").take(600),"auto",if(next.length()>0)next.toString()else null)
 }
 fun alternatives(c:Context,track:Track,explicit:Boolean=false):List<Track>{
  if(!explicit&&(WebPlaybackRoute.key(track.source)!=null||track.source=="Easy Apps"))return emptyList()
  val q=listOf(track.artist,track.title).filter{it.isNotBlank()}.joinToString(" ").take(120)
  return searchAll(c,q,"all",false,null).rows.filter{it.source!=track.source&&SearchFusion.exact(track,it)&&Rules.playable(it)}
 }
 private fun searchSingle(c:Context,source:String,q:String,mode:String,provider:String,force:Boolean,cursor:String?):CatalogResult=synchronized(providerLocks.computeIfAbsent(if(source=="radio")"radio" else provider){Any()}){
  if(provider=="soundcloud"&&source=="music")return@synchronized SoundCloudProvider.search(c,keyword(q,mode),cursor)
  val audiusKey=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("audius_key","").orEmpty().trim()
  val jamendoClient=if(provider=="jamendo"&&source=="music")c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("jamendo_client","").orEmpty().trim() else ""
  if(provider=="jamendo"&&source=="music"&&jamendoClient.isBlank())throw IOException("Jamendo требует Client ID")
  val authScope=if(provider=="jamendo")diskKey(jamendoClient) else diskKey(audiusKey)
  val schema=when(provider){"z3"->"v14";"ukrtone"->"v11";"commons","auto"->"v12";else->"v10"}
  val key="$schema|$source|$provider|${if(provider in setOf("audius","auto","jamendo"))authScope else ""}|${q.trim().lowercase(Locale.ROOT)}|$mode|${cursor.orEmpty()}";val now=System.currentTimeMillis()
  val current=synchronized(lock){cache[key]}?:readDisk(c,key)
  val previous=current?:if(provider=="z3")listOf("v13","v10","v9","v8","v7").firstNotNullOfOrNull{v->readDisk(c,key.replaceFirst("$schema|",v+"|"))?.takeIf{it.provider=="z3"&&it.rows.isNotEmpty()}} else if(schema!="v10")readDisk(c,key.replaceFirst("$schema|","v10|")) else null
  if(!force&&previous!=null&&(schema=="v10"||current!=null)&&now-previous.at<300000)return@synchronized CatalogResult(previous.rows,if(previous.provider in setOf("z3","zaycev"))"Нажмите на песню для проверки прямого аудио" else if(PublicMusicCatalog.supports(previous.provider))"Поиск по загруженному каталогу" else "",provider=previous.provider,next=previous.next)
  val order=if(source=="radio")listOf("radio") else when(provider){"z3","pisniua","muzportal","zaycev","ukrtone"->listOf(provider);"audius"->listOf("audius");"openverse"->listOf("openverse");"commons"->listOf("commons");"jamendo"->listOf("jamendo");"archive"->listOf("archive");else->listOf("openverse","commons","archive","audius")}
  val notes=mutableListOf<String>();var successfulEmpty=false
  for(p in order){
   val name=when(p){"ukrtone"->"UKRtone";"pisniua"->"PisniUA";"muzportal"->"Музпортал";"zaycev"->"Зайцев.NET";"z3"->"Z3.FM";"audius"->"Audius";"openverse"->"Openverse";"commons"->"Wikimedia Commons";"jamendo"->"Jamendo";"archive"->"Internet Archive";else->"Radio Browser"}
   val cooldownKey=if(p in setOf("audius","jamendo"))"$p:$authScope" else p
   val wait=cooldown[cooldownKey]
   if(wait!=null&&now<wait.first){notes.add("$name: ${wait.second}");continue}
   try{
    val page=when(p){"ukrtone"->{val result=UkrToneCatalog.load(q,mode,cursor);Page(result.tracks,result.next)};"pisniua","muzportal","zaycev"->{val result=PublicMusicCatalog.load(p,q,mode,cursor);Page(result.tracks,result.next)};"z3"->z3(q,mode,cursor);"audius"->audius(q,mode,cursor,audiusKey);"openverse"->openverse(q,mode,cursor);"commons"->commons(q,mode,cursor);"jamendo"->jamendo(jamendoClient,q,mode,cursor);"archive"->archive(q,mode,cursor);else->radio(q,mode,cursor)};val rows=page.rows
    if(rows.isEmpty()&&cursor==null&&page.next==null){successfulEmpty=true;notes.add("$name: нет результатов");continue}
    val item=Cached(now,rows,p,page.next);writeDisk(c,key,item);cooldown.remove(cooldownKey)
    return@synchronized CatalogResult(rows,(notes+if(p in setOf("z3","zaycev"))listOf("Нажмите на песню для проверки прямого аудио") else if(PublicMusicCatalog.supports(p))listOf("$name: поиск по загруженному каталогу") else emptyList()).joinToString(" · "),p,page.next)
   }catch(e:Exception){if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e;val message=describe(e);if(e !is Z3Catalog.LayoutChanged)cooldown[cooldownKey]=(System.currentTimeMillis()+maxOf(if(e is CatalogHttp&&e.code==429)15*60_000L else 60_000L,(e as? CatalogHttp)?.retryAfterMs?:0L)) to message;notes.add("$name: $message")}
  }
  if(previous!=null&&previous.rows.isNotEmpty())return@synchronized CatalogResult(previous.rows,"Сохранённый каталог · "+notes.joinToString(" · "),previous.provider,previous.next)
  if(successfulEmpty)return@synchronized CatalogResult(emptyList(),notes.joinToString(" · "))
  throw IOException(notes.joinToString(" · ").ifBlank{"Источники недоступны"})
 }
 private fun keyword(q:String,mode:String)=if(q.isNotBlank()&&mode in setOf("uk","ru"))q.trim()+" "+(if(mode=="uk")"Ukrainian" else "Russian") else q.trim().ifBlank{when(mode){"rock"->"rock";"jazz"->"jazz";"electronic"->"electronic";"classic","classical"->"classical";"pop"->"pop";"new"->"music";"uk"->"Ukrainian music";"ru"->"Russian music";"international"->"international music";else->"music"}}
 private fun z3(q:String,mode:String,cursor:String?):Page{
  val page=Z3Catalog.load(q,mode,cursor)
  return Page(page.entries.map{e->Track(e.id,e.title,e.artist,e.stream,"Z3.FM",artwork=e.artwork,license=Rules.archiveLicense(e.licenseUrl).orEmpty(),sourcePage=e.page,licenseUrl=e.licenseUrl,durationLabel=e.duration)},page.next)
 }
 private fun audius(q:String,mode:String,cursor:String?,apiKey:String):Page{
  val base="https://api.audius.co/v1/tracks/"
  val path=if(q.isNotBlank())"search?query="+enc(keyword(q,mode))+"&limit=30" else if(mode=="new")"latest?limit=30" else if(mode=="all")"trending?limit=30" else "search?query="+enc(keyword(q,mode))+"&limit=30"
  val offset=Paging.offset(cursor);val obj=JSONObject(get(base+path+"&app_name=MusicDay&offset="+offset,apiKey));return Page(parseAudius(obj),Paging.nextOffset(offset,obj.optJSONArray("data")?.length()?:0,30))
 }
 internal fun parseAudius(obj:JSONObject):List<Track>{
  val arr=obj.optJSONArray("data")?:throw IOException("Не найден список data")
  return (0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val id=o.str("id").takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,100}"))}?:return@mapNotNull null
   // Only publicly streamable tracks. A provider rejection is final; no bypass of restrictions.
   if(!o.optBoolean("is_streamable",false)||o.optBoolean("is_unlisted",false)||o.optBoolean("is_delete",false)||o.optBoolean("is_scheduled_release",false)||o.optBoolean("is_stream_gated",false)||(!o.isNull("stream_conditions"))||(!o.isNull("access_authorities")&&o.optJSONArray("access_authorities")?.length()!=0)||(!o.isNull("allowed_api_keys")&&o.optJSONArray("allowed_api_keys")?.length()!=0))return@mapNotNull null
   val title=o.str("title").takeIf{it.isNotBlank()}?:return@mapNotNull null
   val art=o.optJSONObject("artwork");val user=o.optJSONObject("user")
   val permalink=o.str("permalink");val page=if(permalink.startsWith("/")&&!permalink.startsWith("//"))"https://audius.co$permalink" else "https://audius.co/"
   val download=if(AudiusDownload.permitted(o))AudiusDownload.url(id).orEmpty() else ""
   Track("audius:$id",title,user?.str("name").orEmpty(),"https://api.audius.co/v1/tracks/$id/stream?app_name=MusicDay","Audius",art?.str("480x480").orEmpty(),sourcePage=page,downloadUrl=download,playbackBasis=if(download.isNotBlank())"audius-public-download-v1" else "",album=o.str("album_name"))
  }.distinctBy{it.id}
 }
 internal fun refreshAudiusDownload(c:Context,t:Track):Track{
  require(AudiusDownload.canSave(t)){"Audius: скачивание не разрешено"}
  val id=t.id.removePrefix("audius:")
  val key=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("audius_key","").orEmpty().trim()
  val response=JSONObject(get("https://api.audius.co/v1/tracks/$id?app_name=Sonora",key))
  val row=response.optJSONObject("data")?:throw IOException("Audius: нет метаданных композиции")
  if(row.optString("id")!=id||!AudiusDownload.permitted(row))throw IOException("Audius: скачивание не разрешено автором")
  return t
 }
 /** Targeted catalogue discovery for an explicit download check. No download
  * permission is inferred from a search filter: the individual record still
  * has to pass Rules.canSave, and Audius is rechecked before the transfer. */
 internal fun downloadableCandidates(c:Context,provider:String,query:String,page:Int):List<Track>{
  require(page in 1..3)
  return when(provider){
   "audius"->{
    val key=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("audius_key","").orEmpty().trim()
    val url="https://api.audius.co/v1/tracks/search?query="+enc(query.take(120))+"&only_downloadable=true&limit=30&offset="+((page-1)*30)+"&app_name=Sonora"
    parseAudius(JSONObject(get(url,key))).filter{Rules.canSave(it)}
   }
   "openverse"->{
    val url="https://api.openverse.org/v1/audio/?category=music&filetype=mp3,ogg,flac,wav,m4a&page_size=20&page=$page&q="+enc(query.take(120))
    parseOpenverse(JSONObject(get(url))).filter{Rules.canSave(it)}
   }
   else->emptyList()
  }
 }
 private fun openverse(q:String,mode:String,cursor:String?):Page{
  val page=Paging.page(cursor);val url="https://api.openverse.org/v1/audio/?category=music&page_size=20&page=$page&q="+enc(keyword(q,mode))
  val obj=JSONObject(get(url))
  return Page(parseOpenverse(obj),Paging.nextPage(page,obj.optInt("page_count",page)))
 }
 internal fun parseOpenverse(obj:JSONObject):List<Track>{
  val arr=obj.optJSONArray("results")?:throw IOException("Не найден список results")
  return (0 until arr.length()).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   val uri=o.str("url");val lic=o.str("license").lowercase(Locale.ROOT)
   if(!Rules.https(uri)||!Rules.licensed(lic))return@mapNotNull null
   val id=o.str("id");if(id.isBlank())return@mapNotNull null
   val page=o.str("foreign_landing_url").takeIf{Rules.https(it)}
    ?:o.str("detail_url").takeIf{Rules.https(it)&&it.toHttpUrlOrNull()?.host=="api.openverse.org"}.orEmpty()
   val licenseUrl=o.str("license_url")
   Track("ov:$id",o.str("title").ifBlank{"Без названия"},o.str("creator"),uri,"Openverse",o.str("thumbnail"),lic,page,licenseUrl)
  }.distinctBy{it.id}
 }
 private fun commons(q:String,mode:String,cursor:String?):Page{
  val query="filetype:audio "+keyword(q,mode)
  val url="https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=25&gsrsearch="+enc(query)+"&prop=imageinfo%7Cpageimages&iiprop=url%7Cmime%7Cextmetadata%7Cthumbmime&iiurlwidth=250&piprop=thumbnail%7Cname&pilicense=free&pithumbsize=250&pilimit=25&format=json&formatversion=2"
  val continuation=cursor?.let{JSONObject(it)};val args=continuation?.let{data->data.keys().asSequence().filter{it in setOf("continue","gsroffset","iicontinue","picontinue")}.joinToString(""){k->"&"+k+"="+enc(data.getString(k))}}.orEmpty();val obj=JSONObject(get(url+args));if(obj.has("error"))throw IOException("Ошибка API Wikimedia")
  return Page(parseCommons(obj),obj.optJSONObject("continue")?.toString())
 }
 /** Only thumbnails supplied by Commons for the exact file/page; never
  * substitute a search result, a license badge, or an audio-format icon. */
 internal fun commonsArtwork(page:JSONObject,info:JSONObject):String{
  val generic=Regex("(?i)(?:^|[^a-z0-9])(fileicon|audioicon|ogg|sound-icon|audio-icon|speaker|loudspeaker|placeholder|noimage|commons-logo|wikimedia-logo|cc-by|cc-zero|cc-sa|public-domain|pd-icon)(?:[^a-z0-9]|$)")
  fun bitmap(raw:String,label:String=""):String{
   if(raw.isBlank()||raw.length>4096||generic.containsMatchIn(label))return ""
   val u=raw.toHttpUrlOrNull()?:return ""
   if(!u.isHttps||u.host!="upload.wikimedia.org"||u.port!=443||u.username.isNotEmpty()||u.password.isNotEmpty()||u.fragment!=null||u.query!=null)return ""
   if(!u.encodedPath.startsWith("/wikipedia/commons/"))return ""
   val name=u.pathSegments.lastOrNull().orEmpty()
   if(generic.containsMatchIn(name)||name.substringAfterLast('.',"").lowercase(Locale.ROOT) !in setOf("jpg","jpeg","png","webp","gif","avif"))return ""
   return u.toString()
  }
  val image=page.optJSONObject("thumbnail")
  val pageImage=page.str("pageimage")
  if(image!=null&&pageImage.isNotBlank()&&image.optInt("width")>0&&image.optInt("height")>0){
   val art=bitmap(image.str("source"),pageImage)
   if(art.isNotBlank())return art
  }
  val mime=info.str("thumbmime").lowercase(Locale.ROOT)
  return if(mime in setOf("image/jpeg","image/png","image/webp","image/gif","image/avif")&&info.optInt("thumbwidth")>0&&info.optInt("thumbheight")>0)bitmap(info.str("thumburl")) else ""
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
   Track("commons:$id",title,artist,uri,"Wikimedia Commons",artwork=commonsArtwork(page,info),license=license,sourcePage=link,licenseUrl=field("LicenseUrl"))
  }.distinctBy{it.id}
 }
 private fun jamendo(key:String,q:String,mode:String,cursor:String?):Page{
  val language=if(mode in setOf("uk","ru"))"&lang="+mode else "";val search=(if(q.isNotBlank())"&search="+enc(q) else if(mode in setOf("uk","ru","international"))"&order=popularity_week" else if(mode!="all"&&mode!="new")"&tags="+enc(keyword(q,mode)) else if(mode=="new")"&order=releasedate_desc" else "&order=popularity_week")+language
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
   Track("jamendo:$id",o.str("name"),o.str("artist_name"),uri,"Jamendo",o.str("image"),Rules.commonsLicense("",lic).orEmpty(),page,lic,downloadUrl=download,album=o.str("album_name"))
  }.distinctBy{it.id}
  return Page(rows,Paging.nextOffset(offset,arr.length(),30))
 }
 private fun archive(q:String,mode:String,cursor:String?):Page{
  val page=Paging.page(cursor);val size=5
  val term=keyword(q,mode).replace(Regex("[^\\p{L}\\p{N} ._-]")," ").trim().take(100).ifBlank{"music"}
  val query="mediatype:audio AND licenseurl:* AND (title:\"$term\" OR subject:\"$term\" OR creator:\"$term\")"
  val sort=if(mode=="new")"addeddate desc" else "downloads desc"
  val url="https://archive.org/advancedsearch.php?q="+encLong(query)+"&fl%5B%5D=identifier&rows=$size&page=$page&sort%5B%5D="+encLong(sort)+"&output=json"
  val response=JSONObject(get(url,retryArchiveSearch=true)).optJSONObject("response")?:throw IOException("Internet Archive: нет response")
  val docs=response.optJSONArray("docs")?:JSONArray()
  val rows=mutableListOf<Track>();var failed=0
  for(i in 0 until docs.length()){
   val id=docs.optJSONObject(i)?.str("identifier")?.takeIf{it.matches(Regex("[A-Za-z0-9._-]{1,150}"))&&it!="."&&it!=".."}?:continue
   try{
    val item=JSONObject(get("https://archive.org/metadata/"+id))
    val meta=item.optJSONObject("metadata")?:continue
    if(meta.str("mediatype")!="audio"||meta.str("access-restricted-item")=="true"||meta.str("is_dark")=="true"||item.optBoolean("is_dark",false))continue
    val licenseUrl=meta.str("licenseurl")
    val license=Rules.archiveLicense(licenseUrl)?:continue
    val files=item.optJSONArray("files")?:continue
    // Prefer original audio; do not list every encoded derivative of the same recording.
    val candidates=(0 until files.length()).mapNotNull{files.optJSONObject(it)}.filter{file->
     val name=file.str("name")
     !file.optBoolean("private",false)&&file.str("private")!="true"&&name.isNotBlank()&&name.length<500&&name.split('/').none{it==".."||it=="."}&&Rules.archiveAudioName(name)
    }
    val originals=candidates.filter{it.str("source")=="original"}
    val chosen=(originals.ifEmpty{candidates}).distinctBy{it.str("name").substringBeforeLast('.').lowercase(Locale.ROOT)}.take(5)
    for(file in chosen){
     val name=file.str("name");val encoded=name.split('/').joinToString("/"){encLong(it).replace("+","%20")}
     val uri="https://archive.org/download/$id/$encoded"
     val title=file.str("title").ifBlank{if(chosen.size==1)meta.str("title") else name.substringBeforeLast('.')}.ifBlank{name}
     val artist=file.str("artist").ifBlank{meta.str("creator")}.take(200)
     rows.add(Track("archive:$id:$name",title,artist,uri,"Internet Archive","https://archive.org/services/img/$id",license,"https://archive.org/details/$id",licenseUrl,album=file.str("album").ifBlank{meta.str("album")}))
    }
   }catch(e:CatalogHttp){if(e.code==429||e.code==403)throw e;failed++}
   catch(e:Exception){failed++}
  }
  if(docs.length()>0&&failed==docs.length())throw IOException("Internet Archive: метаданные недоступны")
  val next=Paging.nextPage(page,((response.optLong("numFound",0)+size-1)/size).coerceAtMost(100L).toInt())
  return Page(rows.distinctBy{it.id},next)
 }
 private fun encLong(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun radio(q:String,mode:String,cursor:String?):Page{
  val offset=Paging.offset(cursor);val args=RadioBrowse.arguments(q,mode,offset)
  var error:Exception?=null
  for(host in RadioBrowse.apiHosts()){
   try{
    val arr=JSONArray(get("https://$host/json/stations/search?$args"))
    val rows=(0 until arr.length()).mapNotNull{i->val o=arr.optJSONObject(i)?:return@mapNotNull null;val uri=o.str("url_resolved").ifBlank{o.str("url")};if(!Rules.https(uri))return@mapNotNull null
     val id=o.str("stationuuid");val name=o.str("name").trim();if(id.isBlank()||name.isBlank())return@mapNotNull null
     val country=RadioBrowse.country(o.str("countrycode")).takeIf{it.isNotBlank()}?.let(RadioBrowse::countryName)?:o.str("country")
     Track("radio:$id",name,country,uri,"Радио",o.str("favicon"),sourcePage=o.str("homepage"))
    }.distinctBy{it.id}
    return Page(rows,Paging.nextOffset(offset,arr.length(),40))
   }catch(e:Exception){error=e;if(Thread.currentThread().isInterrupted||e is InterruptedException||e is CatalogHttp&&(e.code !in setOf(408,500,502,503,504)||(e.retryAfterMs?:0L)>1000L))throw e}
  };throw error?:IOException("Радио недоступно")
 }
}
