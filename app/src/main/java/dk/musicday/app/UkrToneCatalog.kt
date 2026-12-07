package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Experimental adapter for public UKRtone pages. No private Easy Apps API. */
internal object UkrToneCatalog {
 private const val BASIS="ukrtone-public"
 private val hosts=setOf("ukrtone.com","www.ukrtone.com")
 private val mediaHosts=hosts+setOf("dlapi.ukrtone.com")
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
  .callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun safe(s:String):HttpUrl?=s.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in hosts&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null}
 fun trackPage(s:String):HttpUrl?=safe(s)?.takeIf{it.querySize==0&&it.encodedPath.matches(Regex("/[0-9]+-[^/]+/?"))}
 // Browser trace confirmed that the public UKRtone player receives MP3
 // from dlapi.ukrtone.com. Keep the page host policy separate from media.
 // Only accept literal URLs offered by the exact recording's public controls.
 private fun audio(s:String):HttpUrl?=s.toHttpUrlOrNull()?.takeIf{
  it.isHttps&&it.host in mediaHosts&&it.port==443&&
   it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null&&it.querySize==0&&
   Rules.archiveAudioName(it.encodedPath)&&s.length<=4096
 }
 private fun download(s:String):HttpUrl?=audio(s)?:safe(s)?.takeIf{it.encodedPath=="/index.php"&&it.querySize==2&&it.queryParameterNames==setOf("do","id")&&it.queryParameter("do")=="download"&&it.queryParameter("id")?.matches(Regex("[0-9]{1,12}"))==true}
 internal fun playRoute(s:String):HttpUrl?=download(s)
 fun playable(t:Track)=t.source=="UKRtone"&&t.playbackBasis==BASIS&&trackPage(t.sourcePage)!=null&&playRoute(t.uri)!=null
 fun downloadable(t:Track)=t.source=="UKRtone"&&t.playbackBasis==BASIS&&trackPage(t.sourcePage)!=null&&download(t.downloadUrl)!=null
 private val time=Regex("(?<![0-9])[0-9]{1,3}:[0-5][0-9](?![0-9])")
 private fun clean(s:String)=s.trim().replace(Regex("\\s+")," ").take(300)
 private fun pair(text:String):Pair<String,String>?{
  val p=clean(text).split(Regex("\\s*[-–—]\\s+|\\s+[-–—]\\s*"),limit=2)
  return p.takeIf{it.size==2&&it.all{v->v.isNotBlank()}}?.let{it[0] to it[1]}
 }
 /** Keep artwork within the exact song card. Attribute names and lazy
  * images vary; a missing alt label does not make a card image unrelated. */
 private val genericArt=Regex("(^|[/_.-])(logo|default|placeholder|noimage|no-image|no-cover|nocover|favicon|banner|avatar|sprite|loading|blank|pixel|spacer|icon)([/_.-]|$)",RegexOption.IGNORE_CASE)
 private val coverClass=Regex("(^|[\\s_-])(cover|artwork|poster|thumb|thumbnail|track-image|track-img|track-photo|song-image|song-img|song-photo|music-cover|album-cover)([\\s_-]|$)",RegexOption.IGNORE_CASE)
 private fun coverUrl(raw:String,base:String):String?{
  val value=raw.trim()
  if(value.isEmpty()||value.length>4096)return null
  val url=base.toHttpUrlOrNull()?.resolve(value)?:return null
  // Image-only host policy; never relax the audio/download allowlist.
  val https=if(!url.isHttps&&url.scheme=="http"&&url.port==80&&url.host in hosts)url.newBuilder().scheme("https").port(443).build() else url
  return safe(https.toString())?.takeIf{
   it.encodedPath.substringAfterLast('.',"").lowercase(java.util.Locale.ROOT) in setOf("jpg","jpeg","png","webp","avif","gif")&&!genericArt.containsMatchIn(it.encodedPath)
  }?.toString()
 }
 private fun trackArtwork(scope:Element,artist:String,title:String,allowUnlabelled:Boolean=true):String{
  val expected=SearchFusion.normalize(artist+" "+title)
  fun exact(label:String)=label.isNotBlank()&&SearchFusion.normalize(label)==expected
  fun explicitlyOther(label:String)=pair(label)?.let{SearchFusion.normalize(it.first+" "+it.second)!=expected}==true
  fun imageUrls(img:Element):List<String>{
   val attrs=listOf("data-src","data-original","data-lazy-src","data-lazy","data-image","data-cover","src")
   val raw=attrs.map{img.attr(it)}+
    listOf("data-srcset","srcset").flatMap{attr->img.attr(attr).split(',').map{it.trim().substringBefore(' ')}}
   return raw.mapNotNull{coverUrl(it,img.baseUri())}.distinct()
  }
  val images=scope.select("img")
  images.firstNotNullOfOrNull{img->
   val label=img.attr("alt").ifBlank{img.attr("title")}
   if(exact(label))imageUrls(img).firstOrNull() else null
  }?.let{return it}
  if(!allowUnlabelled)return ""
  val structural=images.filter{img->
   !explicitlyOther(img.attr("alt").ifBlank{img.attr("title")})&&
    generateSequence(img){it.parent()}.takeWhile{it!==scope}.take(4).any{coverClass.containsMatchIn(it.className())}
  }.mapNotNull{imageUrls(it).firstOrNull()}.distinct()
  if(structural.size==1)return structural.single()
  val backgrounds=scope.select("[data-cover],[data-image],[data-background],[style*=background-image]").filter{e->coverClass.containsMatchIn(e.className())}.mapNotNull{e->
   val raw=listOf(e.attr("data-cover"),e.attr("data-image"),e.attr("data-background"),
    Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""",RegexOption.IGNORE_CASE).find(e.attr("style"))?.groupValues?.get(1).orEmpty())
   raw.firstNotNullOfOrNull{coverUrl(it,e.baseUri())}
  }.distinct()
  if(backgrounds.size==1)return backgrounds.single()
  // Only a single real image in the isolated exact-song card can be inferred.
  // Multiple images are ambiguous, so leave artwork blank rather than guess.
  val unique=images.filter{!explicitlyOther(it.attr("alt").ifBlank{it.attr("title")})}.mapNotNull{imageUrls(it).firstOrNull()}.distinct()
  return unique.singleOrNull().orEmpty()
 }
 private fun pageArtwork(doc:org.jsoup.nodes.Document,scope:Element,t:Track):String{
  val exact=trackArtwork(scope,t.artist,t.title,false)
  if(exact.isNotBlank())return exact
  val expected=SearchFusion.normalize(t.artist+" "+t.title)
  val pageTitle=doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
  val matches=SearchFusion.normalize(pageTitle)==expected||pair(pageTitle)?.let{SearchFusion.normalize(it.first+" "+it.second)==expected}==true
  if(matches){
   val cover=doc.select("meta[property=og:image:secure_url],meta[property=og:image],meta[name=twitter:image]")
    .firstNotNullOfOrNull{coverUrl(it.attr("content"),doc.baseUri())}
   if(cover!=null)return cover
  }
  return t.artwork.ifBlank{trackArtwork(scope,t.artist,t.title)}
 }
 private fun catalogUrl(mode:String,page:Int):String{
  val section=if(mode=="new")"novynky-muzyky" else "ukrainska-muzyka"
  return "https://ukrtone.com/$section/"+if(page==1)"" else "page/$page/"
 }
 internal fun parse(html:String,url:String,query:String,mode:String,page:Int):PublicCatalogPage{
  val doc=Jsoup.parse(html,url)
  val rows=doc.select("a[href]").asSequence().mapNotNull{a->
   val link=trackPage(a.absUrl("href"))?:return@mapNotNull null
   val row=generateSequence(a as Element?){it.parent()}.take(6).firstOrNull{e->
    e.text().length<=1000&&time.containsMatchIn(e.text())&&e.select("a[href]").mapNotNull{trackPage(it.absUrl("href"))?.encodedPath}.distinct().size<=1
   }?:return@mapNotNull null
   val title=clean(row.selectFirst("[itemprop=name],.track-title,.song-title,.track-name,.song-name,[class*=track-title],[class*=song-name]")?.text().orEmpty())
   val artist=clean(row.selectFirst("[itemprop=byArtist],.track-artist,.song-artist,.artist-name,[class*=artist],[class*=singer]")?.text().orEmpty())
   val explicit=if(artist.isNotBlank()&&title.isNotBlank()&&artist!=title)artist to title else null
   val labels=a.children().map{clean(it.text())}.filter{it.isNotBlank()&&!time.matches(it)}.distinct()
   val names=explicit?:pair(a.text())?:row.select("img[alt]").asSequence().mapNotNull{pair(it.attr("alt"))}.firstOrNull()
    ?:labels.takeIf{it.size==2&&it[0]!=it[1]}?.let{it[0] to it[1]}?:return@mapNotNull null
   val art=generateSequence(row){it.parent()}.take(4).takeWhile{scope->
    scope.tagName() !in setOf("html","body")&&scope.select("a[href]").mapNotNull{trackPage(it.absUrl("href"))?.encodedPath?.trimEnd('/')}.distinct().all{it==link.encodedPath.trimEnd('/')}
   }.map{trackArtwork(it,names.first,names.second)}.firstOrNull{it.isNotBlank()}.orEmpty()
   Track("ukrtone:"+link.encodedPath,names.second,names.first,"","UKRtone",artwork=art,sourcePage=link.toString(),durationLabel=time.find(row.text())?.value.orEmpty())
  }.distinctBy{it.id}.take(100).toList()
  if(rows.isEmpty())throw IOException("UKRtone: не распознаны карточки каталога")
  val terms=query.trim().split(Regex("\\s+")).filter{it.isNotBlank()}
  val nextUrl=catalogUrl(mode,page+1)
  val next=if(page<100&&doc.select("a[href],link[rel=next][href]").any{safe(it.absUrl("href"))?.toString()==nextUrl})(page+1).toString() else null
  return PublicCatalogPage(rows.filter{t->terms.all{(t.artist+" "+t.title).contains(it,true)}},next)
 }
 private fun <T> html(url:HttpUrl,parse:(String,String)->T):T{
  val req=Request.Builder().url(url).header("Accept","text/html").header("User-Agent","MusicDay/0.3.4 (Android)").build()
  return CatalogRedirect.execute(client,req,hosts).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ UKRtone")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Ожидался HTML")
   val input=b.source();if(input.request(2_000_001L))throw IOException("Слишком большая страница")
   parse(input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8),r.request.url.toString())
  }
 }
 fun load(query:String,mode:String,cursor:String?):PublicCatalogPage{
  val page=Paging.page(cursor);return html(safe(catalogUrl(mode,page))!!){markup,url->parse(markup,url,query,mode,page)}
 }
 private fun exactPage(t:Track,markup:String,url:String):Pair<org.jsoup.nodes.Document,Element>?{
  val expected=trackPage(t.sourcePage)?:return null
  val actual=trackPage(url)?:return null
  if(expected.encodedPath.trimEnd('/')!=actual.encodedPath.trimEnd('/'))return null
  val doc=Jsoup.parse(markup,url)
  val heading=doc.select("h1").singleOrNull()?:return null
  val expectedHeading=SearchFusion.normalize(t.artist+" "+t.title)
  val names=pair(heading.text())
  val headingMatches=names?.let{SearchFusion.exact(t,t.copy(artist=it.first,title=it.second))}==true||
   SearchFusion.normalize(heading.text())==expectedHeading
  if(!headingMatches)return null
  // Restrict all candidates to the verified track section, excluding
  // recommendation rows and their players. A separate public download
  // control is not a streaming URL.
  val scopes=generateSequence(heading.parent()){it.parent()}.take(7)
   .filter{it.tagName() !in setOf("html","body")&&it.select("h1").singleOrNull()===heading}
   .takeWhile{scope->scope.select("a[href]").none{a->trackPage(a.absUrl("href"))?.encodedPath?.trimEnd('/')?.let{it!=expected.encodedPath.trimEnd('/')}==true}}
   .toList()
  val scope=scopes.lastOrNull()?:return null
  return doc to scope
 }
 internal fun artworkFromPage(t:Track,markup:String,url:String):String{
  val (doc,scope)=exactPage(t,markup,url)?:return ""
  return pageArtwork(doc,scope,t)
 }
 /** Public HTML only: do not open an audio stream, inspect a download grant or start playback. */
 fun resolveArtwork(t:Track):String{
  if(t.source!="UKRtone"||t.local)return ""
  val url=trackPage(t.sourcePage)?:return ""
  return html(url){markup,actual->artworkFromPage(t,markup,actual)}
 }
 internal fun resolvePage(t:Track,markup:String,url:String):Track?{
  val (doc,scope)=exactPage(t,markup,url)?:return null
  fun visible(e:Element)=generateSequence(e){it.parent()}.none{
   it.hasAttr("hidden")||it.hasAttr("disabled")||it.attr("aria-hidden").equals("true",true)||
    it.attr("style").replace(Regex("\\s+"),"").contains("display:none",true)
  }
  val labels=setOf("слухати","слухати онлайн","відтворити","слушать","слушать онлайн","play","listen","listen online")
  fun preview(e:Element)=e.hasAttr("data-preview")||sequenceOf(e.id(),e.className(),e.attr("title"),e.attr("aria-label")).any{
   it.contains("preview",true)||it.contains("превью",true)||it.contains("уривок",true)
  }
  // Accept a normal public audio player or the literal media address on
  // an explicit Play control. Do not execute arbitrary scripts, infer
  // private URLs, or turn the separate download action into a stream.
  val standard=scope.select("audio[controls]").filter{visible(it)&&!preview(it)}.flatMap{e->
   (listOf(e.absUrl("src"))+e.select("source[src]").map{it.absUrl("src")}).mapNotNull{audio(it)}
  }
  val custom=scope.select("button,a,[role=button]").filter{e->
   visible(e)&&!preview(e)&&!e.hasAttr("download")&&sequenceOf(e.text(),e.attr("aria-label"),e.attr("title")).any{clean(it).lowercase(java.util.Locale.ROOT) in labels}
  }.flatMap{e->listOf("href","data-src","data-url","data-audio","data-mp3","data-file").mapNotNull{audio(e.absUrl(it))}}
  // Actual UKRtone HAR: the exact song's custom player carries
  // data-audio-src and a separate visible toggle. Its public route may
  // be identical to the download link, but the toggle grants playback.
  val observed=scope.select(".track-player-box[data-audio-src]").filter{box->
   visible(box)&&!preview(box)&&box.select("button.track-player-toggle").any{visible(it)&&!preview(it)}
  }.mapNotNull{playRoute(it.absUrl("data-audio-src"))}
  val stream=(standard+custom+observed).distinct().singleOrNull()
  val downloadable=scope.select("a[href]").filter{a->visible(a)&&(a.hasAttr("download")||sequenceOf(a.text(),a.attr("aria-label"),a.attr("title")).any{clean(it).lowercase() in setOf("скачати","завантажити","скачать","download")})}
   .mapNotNull{download(it.absUrl("href"))}.distinct().singleOrNull()
  if(stream==null&&downloadable==null)return null
  val art=pageArtwork(doc,scope,t)
  return t.copy(uri=stream?.toString().orEmpty(),downloadUrl=downloadable?.toString().orEmpty(),artwork=art,playbackBasis=BASIS,license="",licenseUrl="")
 }
 fun resolve(t:Track):Track?{
  val url=trackPage(t.sourcePage)?:return null
  return html(url){markup,actual->resolvePage(t,markup,actual)}
 }
 /** Resolve the exact public player route at playback time. Redirects
  * are limited to the hosts observed in the public browser trace. */
 /** Accept a complete 206 range (observed in the browser) or a full 200.
  * A truncated range can never be registered as an offline song. */
 internal fun completeLength(code:Int,range:String?,length:Long):Long?{
  if(code==200)return if(range==null&&length>0)length else null
  if(code!=206)return null
  val m=Regex("bytes 0-([0-9]+)/([0-9]+)",RegexOption.IGNORE_CASE).matchEntire(range.orEmpty().trim())?:return null
  val end=m.groupValues[1].toLongOrNull()?:return null
  val total=m.groupValues[2].toLongOrNull()?:return null
  return total.takeIf{it>0&&end==it-1&&length==it}
 }
 internal fun attachmentMp3(type:String,disposition:String?,bytes:ByteArray):Boolean{
  val types=type.split(',').map{it.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)}
  return Z3PublishedAudio.attachment(disposition)&&types.isNotEmpty()&&
   types.all{it in setOf("audio/mpeg","audio/mp3","audio/x-mp3","application/octet-stream")}&&
   Z3PublishedAudio.mp3Header("audio/mpeg",bytes)
 }
 /** User explicitly requests the current song. Refresh its public page;
  * accept the public download control or a file the audio host itself
  * explicitly offers as an attachment. Never reuse a URL from a trace. */
 fun copyDownload(t:Track,out:java.io.OutputStream,onResolved:(Track)->Unit={},checkNetwork:()->Unit):Long{
  checkNetwork()
  val row=resolve(t)?:throw IOException("UKRtone: не найдена ссылка композиции")
  onResolved(row)
  val target=download(row.downloadUrl)?:throw IOException("UKRtone: нет доступного файла")
  val transfer=client.newBuilder().callTimeout(120,TimeUnit.SECONDS).build()
  val req=Request.Builder().url(target).header("Range","bytes=0-")
   .header("Accept","audio/mpeg,application/octet-stream").header("User-Agent","Sonora (Android)").header("Referer","https://ukrtone.com/").build()
  return CatalogRedirect.execute(transfer,req,mediaHosts).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   if(download(r.request.url.toString())==null)throw IOException("UKRtone: неожиданный адрес файла")
   val b=r.body?:throw IOException("UKRtone: пустой ответ")
   val length=completeLength(r.code,r.header("Content-Range"),b.contentLength())
    ?:throw IOException("UKRtone: сервер вернул неполный файл")
   if(length !in 1..64L*1024*1024)throw IOException("UKRtone: недопустимый размер файла")
   val input=b.byteStream()
   val head=ByteArray(64);var n=0
   while(n<head.size){val k=input.read(head,n,head.size-n);if(k<=0)break;n+=k}
   if(!attachmentMp3(r.headers.values("Content-Type").joinToString(","),r.header("Content-Disposition"),head.copyOf(n)))
    throw IOException("UKRtone: сервер не предоставил MP3 как вложение")
   out.write(head,0,n);var total=n.toLong();val buffer=ByteArray(32*1024);var nextCheck=0L
   while(true){
    val now=System.nanoTime();if(now>=nextCheck){checkNetwork();nextCheck=now+TimeUnit.SECONDS.toNanos(1)}
    val count=input.read(buffer);if(count<0)break;if(count==0)continue
    total+=count;if(total>length)throw IOException("UKRtone: неверный размер файла")
    out.write(buffer,0,count)
   }
   if(total!=length)throw IOException("UKRtone: файл загружен не полностью")
   total
  }
 }
 /** User-triggered reachability check only. No configuration contents or credentials read or recorded. */
 fun checkEasyApps():String=try{
  val req=Request.Builder().url("https://labs.easyapps.kz/apps/z3/config.json").head().build()
  client.newCall(req).execute().use{r->"Easy Apps: HTTPS "+r.code+" · доступность API воспроизведения не подтверждена"}
 }catch(e:Exception){"Easy Apps: "+Catalog.describe(e)}
}
