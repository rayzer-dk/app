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
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
  .callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun safe(s:String):HttpUrl?=s.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in hosts&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null}
 fun trackPage(s:String):HttpUrl?=safe(s)?.takeIf{it.querySize==0&&it.encodedPath.matches(Regex("/[0-9]+-[^/]+/?"))}
 private fun audio(s:String):HttpUrl?=safe(s)?.takeIf{it.querySize==0&&Rules.archiveAudioName(it.encodedPath)}
 private fun download(s:String):HttpUrl?=audio(s)?:safe(s)?.takeIf{it.encodedPath=="/index.php"&&it.querySize==2&&it.queryParameterNames==setOf("do","id")&&it.queryParameter("do")=="download"&&it.queryParameter("id")?.matches(Regex("[0-9]{1,12}"))==true}
 fun playable(t:Track)=t.source=="UKRtone"&&t.playbackBasis==BASIS&&trackPage(t.sourcePage)!=null&&audio(t.uri)!=null
 fun downloadable(t:Track)=t.source=="UKRtone"&&t.playbackBasis==BASIS&&trackPage(t.sourcePage)!=null&&download(t.downloadUrl)!=null
 private val time=Regex("(?<![0-9])[0-9]{1,3}:[0-5][0-9](?![0-9])")
 private fun clean(s:String)=s.trim().replace(Regex("\\s+")," ").take(300)
 private fun pair(text:String):Pair<String,String>?{
  val p=clean(text).split(Regex("\\s+[-–—]\\s+"),limit=2)
  return p.takeIf{it.size==2&&it.all{v->v.isNotBlank()}}?.let{it[0] to it[1]}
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
   val art=row.select("img[src],img[data-src]").asSequence().flatMap{sequenceOf(it.absUrl("data-src"),it.absUrl("src"))}.mapNotNull{safe(it)}.firstOrNull{it.encodedPath.substringAfterLast('.',"").lowercase() in setOf("jpg","jpeg","png","webp")}?.toString().orEmpty()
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
 internal fun resolvePage(t:Track,markup:String,url:String):Track?{
  val expected=trackPage(t.sourcePage)?:return null
  val actual=trackPage(url)?:return null
  if(expected.encodedPath.trimEnd('/')!=actual.encodedPath.trimEnd('/'))return null
  val doc=Jsoup.parse(markup,url)
  val heading=doc.select("h1").singleOrNull()?:return null
  val names=pair(heading.text())?:return null
  if(!SearchFusion.exact(t,t.copy(artist=names.first,title=names.second)))return null
  // Only the exact track section; never a recommended track or script-derived address.
  val scopes=generateSequence(heading.parent()){it.parent()}.take(7)
   .filter{it.tagName() !in setOf("html","body")&&it.select("h1").singleOrNull()===heading}
   .takeWhile{scope->scope.select("a[href]").none{a->trackPage(a.absUrl("href"))?.encodedPath?.trimEnd('/')?.let{it!=expected.encodedPath.trimEnd('/')}==true}}
   .toList()
  val scope=scopes.lastOrNull()?:return null
  val stream=scope.select("audio[controls][src], audio[controls] source[src]").mapNotNull{audio(it.absUrl("src"))}.distinct().singleOrNull()
  val downloadable=scope.select("a[href]").filter{a->a.hasAttr("download")||sequenceOf(a.text(),a.attr("aria-label"),a.attr("title")).any{clean(it).lowercase() in setOf("скачати","завантажити","скачать","download")}}
   .mapNotNull{download(it.absUrl("href"))}.distinct().singleOrNull()
  if(stream==null&&downloadable==null)return null
  return t.copy(uri=stream?.toString().orEmpty(),downloadUrl=downloadable?.toString().orEmpty(),playbackBasis=BASIS,license="",licenseUrl="")
 }
 fun resolve(t:Track):Track?{
  val url=trackPage(t.sourcePage)?:return null
  return html(url){markup,actual->resolvePage(t,markup,actual)}
 }
 /** User-triggered reachability check only. No configuration contents or credentials read or recorded. */
 fun checkEasyApps():String=try{
  val req=Request.Builder().url("https://labs.easyapps.kz/apps/z3/config.json").head().build()
  client.newCall(req).execute().use{r->"Easy Apps: HTTPS "+r.code+" · доступность API воспроизведения не подтверждена"}
 }catch(e:Exception){"Easy Apps: "+Catalog.describe(e)}
}
