package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class PublicCatalogPage(val tracks:List<Track>,val next:String?)
internal object PublicMusicCatalog {
 data class Source(val key:String,val name:String,val host:String,val latest:String,val popular:String,val trackPath:Regex,val imageHosts:Set<String>)
 private val sources=listOf(
  Source("pisniua","PisniUA","pisniua.com","/novi-pisni","/populyarni",Regex("/vykonavtsi/[^/]+/[^/]+/[^/]+/?"),setOf("pisniua.com")),
  Source("muzportal","Музпортал","muzportal.net","/ru/novinki/","/ru/novinki/",Regex("/ru/[0-9]+-[^/]+\\.html"),setOf("muzportal.net")),
  Source("zaycev","Зайцев.NET","zaycev.net","/new/index.html","/popular/index.html",Regex("/pages/[0-9]+/[0-9]+\\.shtml"),setOf("zaycev.net","cdnimg.zaycev.net"))
 ).associateBy{it.key}
 fun supports(key:String)=key in sources
 // A catalog entry can be saved only if the page explicitly publishes
 // the exact audio under a recognized license. Listening alone is not a grant.
 fun canSaveLicensed(t:Track):Boolean{
  val source=sources.values.firstOrNull{it.name==t.source&&it.key in setOf("pisniua","muzportal")}?:return false
  val page=track(source,t.sourcePage)?:return false
  if(page.fragment!=null||t.id!=source.key+":"+page.encodedPath)return false
  val license=Rules.archiveLicense(t.licenseUrl)?:return false
  if(license!=t.license||!Rules.licensed(license))return false
  val media=safe(t.uri,pageHosts(source))?:return false
  return media.fragment==null&&media.querySize==0&&Rules.archiveAudioName(media.encodedPath)
 }

 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun safe(url:String,hosts:Set<String>):HttpUrl?=url.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in hosts&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()}
 private fun pageHosts(s:Source)=setOf(s.host,"www."+s.host)+(if(s.key=="zaycev")setOf("ru.zaycev.net") else emptySet())
 private fun track(s:Source,url:String)=safe(url,pageHosts(s))?.takeIf{it.encodedPath.matches(s.trackPath)&&it.querySize==0}
 private fun base(s:Source,mode:String)="https://"+s.host+if(mode=="all")s.popular else s.latest
 private fun pageUrl(s:Source,mode:String,n:Int):String{
  val b=base(s,mode)
  return if(n==1)b else if(s.key=="muzportal")b+"page/"+n+"/" else b+"?page="+n
 }
 private fun clean(value:String)=value.trim().replace(Regex("\\s+")," ").take(300)
 private val duration=Regex("(?<![0-9])([0-9]{1,3}:[0-5][0-9])(?![0-9])")
 private fun artistFrom(s:Source,row:Element,title:Element,titleText:String):String{
  if(s.key=="pisniua"&&titleText.contains(" — "))return clean(titleText.substringAfterLast(" — "))
  val explicit=row.selectFirst("[itemprop=byArtist], [itemprop=artist], .song-artist, .track-artist, .artist-name")?.text().orEmpty()
  if(explicit.isNotBlank())return clean(explicit)
  val artistLink=row.select("a[href]").firstOrNull{a->a!==title&&a.text().isNotBlank()&&track(s,a.absUrl("href"))==null&&safe(a.absUrl("href"),pageHosts(s))!=null}
  if(artistLink!=null)return clean(artistLink.text())
  // Muzportal may present artist as plain text in the same card.
  val remainder=row.text().removePrefix(titleText).trim()
  return clean(remainder.substringBefore(duration.find(remainder)?.value?:remainder).trim())
 }
 internal fun parse(key:String,mode:String,page:Int,html:String,query:String,actualUrl:String?=null):PublicCatalogPage{
  val s=sources.getValue(key);val url=actualUrl?:pageUrl(s,mode,page)
  val doc=Jsoup.parse(html,url)
  val rows=doc.select("a[href]").asSequence().mapNotNull{a->
   val link=track(s,a.absUrl("href"))?:return@mapNotNull null
   val raw=clean(a.text());if(raw.isBlank())return@mapNotNull null
   val row=generateSequence(a.parent()){it.parent()}.take(6).firstOrNull{e->
    e.text().length<=1000&&duration.containsMatchIn(e.text())&&e.select("a[href]").mapNotNull{track(s,it.absUrl("href"))?.encodedPath}.distinct().size==1
   }?:return@mapNotNull null
   val title=if(key=="pisniua")clean(raw.substringBeforeLast(" — ")) else raw
   val artist=artistFrom(s,row,a,raw)
   if(title.isBlank()||artist.isBlank()||artist==title)return@mapNotNull null
   val time=duration.find(row.text())?.value.orEmpty()
   val art=row.select("img").asSequence().flatMap{img->sequenceOf("data-src","data-lazy-src","data-original","src").map{img.absUrl(it)}}.mapNotNull{safe(it,s.imageHosts+("www."+s.host))}.firstOrNull{!it.encodedPath.contains("placeholder",true)&&!it.encodedPath.contains("logo",true)}?.toString().orEmpty()
   // Only track-scoped license and public standard audio, never private streaming APIs.
   val license=row.select("a[rel~=license][href]").map{it.absUrl("href")}.firstOrNull{it.startsWith("https://creativecommons.org/")&&Rules.archiveLicense(it)!=null}.orEmpty()
   val media=if(license.isNotBlank())safe(row.selectFirst("audio[src], audio source[src]")?.absUrl("src").orEmpty(),setOf(s.host,"www."+s.host))?.takeIf{Rules.supportedAudio("",it.toString())}?.toString().orEmpty() else ""
   Track("${s.key}:${link.encodedPath}",title,artist,media,s.name,art,Rules.archiveLicense(license).orEmpty(),link.toString(),license.takeIf{media.isNotBlank()}.orEmpty(),durationLabel=time)
  }.distinctBy{it.id}.take(200).toList()
  if(rows.isEmpty())throw IOException("${s.name}: каталог отсутствует или разметка изменилась")
  val terms=query.trim().split(Regex("\\s+")).filter{it.isNotBlank()}
  val filtered=rows.filter{t->terms.all{(t.artist+" "+t.title).contains(it,true)}}
  val next=if(page<100&&doc.select("a[href],link[rel=next][href]").any{safe(it.absUrl("href"),pageHosts(s))?.toString()==pageUrl(s,mode,page+1)}) (page+1).toString() else null
  return PublicCatalogPage(filtered,next)
 }
 private const val MUZ_BASIS="muzportal-public-listen"
 private fun muzPage(t:Track):HttpUrl?=if(t.source!="Музпортал")null else
  track(sources.getValue("muzportal"),t.sourcePage)?.takeIf{it.fragment==null&&t.id=="muzportal:"+it.encodedPath}
 private fun muzMedia(raw:String,page:HttpUrl)=safe(raw,setOf(page.host))?.takeIf{
  it.querySize==0&&it.fragment==null&&it.encodedPath.startsWith("/uploads/music/")&&it.encodedPath.endsWith(".mp3",true)
 }
 fun isMuzportalPlayable(t:Track):Boolean=t.playbackBasis==MUZ_BASIS&&muzPage(t)?.let{muzMedia(t.uri,it)!=null}==true
 private fun visibleWidget(node:Element)=generateSequence(node){it.parent()}.none{
  it.hasAttr("hidden")||it.attr("aria-hidden").equals("true",true)||it.attr("style").replace(" ","").contains("display:none",true)
 }
 internal fun parseMuzportalStream(t:Track,html:String,actual:HttpUrl):Track?{
  val page=muzPage(t)?:return null
  if(actual!=page)return null
  val id=page.encodedPath.substringAfterLast('/').substringBefore('-')
  val hero=Jsoup.parse(html,page.toString()).select(".mzk-track-hero[data-id]").singleOrNull()?:return null
  if(hero.attr("data-id")!=id||!visibleWidget(hero))return null
  if(!SearchFusion.exact(t,t.copy(title=hero.attr("data-base-title"),artist=hero.attr("data-base-artist"))))return null
  val play=hero.select("button.mzk-track-play.play-btn[data-id]").singleOrNull()?:return null
  if(play.attr("data-id")!=id||play.hasAttr("disabled")||!visibleWidget(play))return null
  val locale=java.util.Locale.ROOT
  val title=clean(t.title).lowercase(locale)
  val supportedLabels=setOf("слушать","слухати","play","listen","слушать трек онлайн","слухати трек онлайн",
   "слушать $title","слухати $title","play $title","listen $title")
  if(sequenceOf(play.attr("aria-label"),play.attr("title"),play.text()).none{clean(it).lowercase(locale) in supportedLabels})return null
  val url=muzMedia(hero.absUrl("data-audio-320"),page)?:return null
  return t.copy(uri=url.toString(),license="",licenseUrl="",downloadUrl="",playbackBasis=MUZ_BASIS)
 }
 fun resolveMuzportal(t:Track):Track?{
  val page=muzPage(t)?:return null
  val req=Request.Builder().url(page).header("Accept","text/html").header("User-Agent","MusicDay (Android)").build()
  return CatalogRedirect.execute(client,req,setOf(page.host)).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ Музпортала")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Ожидалась страница песни")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Слишком большая страница песни")
   parseMuzportalStream(t,input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8),r.request.url)
  }
 }
 fun load(key:String,query:String,mode:String,cursor:String?):PublicCatalogPage{
  val s=sources.getValue(key);val page=Paging.page(cursor);val url=pageUrl(s,mode,page)
  val req=Request.Builder().url(url).header("User-Agent","MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)").header("Accept","text/html").build()
  return CatalogRedirect.execute(client,req,pageHosts(s)).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Ожидался HTML")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Слишком большой ответ")
   val html=input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8)
   parse(key,mode,page,html,query,r.request.url.toString())
  }
 }
}
