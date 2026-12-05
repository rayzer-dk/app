package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Resolve openly licensed media or an explicit public direct listening link on the selected track page. */
internal object PublicTrackStream {
 private val z3Hosts=setOf("z3.fm","www.z3.fm","m.z3.fm")
 private val zaycevHosts=setOf("zaycev.net","www.zaycev.net","ru.zaycev.net")
 private val client=OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).readTimeout(7,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun hosts(t:Track)=when(t.source){"Z3.FM"->z3Hosts;"Зайцев.NET"->zaycevHosts;else->emptySet()}
 private fun valid(raw:String,allowed:Set<String>):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in allowed&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()}
 internal fun page(t:Track,raw:String=t.sourcePage):HttpUrl?{
  val u=valid(raw,hosts(t))?:return null
  return u.takeIf{it.querySize==0&&it.fragment==null&&when(t.source){"Z3.FM"->it.encodedPath.matches(Regex("/song/[0-9]+/?")); "Зайцев.NET"->it.encodedPath.matches(Regex("/pages/[0-9]+/[0-9]+\\.shtml"));else->false}}
 }
 fun supports(t:Track)=page(t)!=null
 private const val PUBLIC_LISTEN="public-listen-link"
 // The provider-owned media host is accepted only from a visible, exact-track
 // public listening control. This is not an API or a download authorization.
 private fun publicAudio(t:Track,raw:String):HttpUrl? {
  val allowed=if(t.source=="Зайцев.NET")hosts(t)+setOf("cdndl.zaycev.net") else hosts(t)
  return valid(raw,allowed)?.takeIf{it.querySize==0&&it.fragment==null&&Rules.archiveAudioName(it.encodedPath)}
 }
 fun isPublicListenTrack(t:Track)=t.playbackBasis==PUBLIC_LISTEN&&supports(t)&&publicAudio(t,t.uri)!=null
 private val listenLabels=setOf("слушать","слушать онлайн","слухати","слухати онлайн","listen","listen online","play")
 private fun publicListenLinks(t:Track,scope:Element):List<HttpUrl> =
  scope.select("a[href]:not([download])").asSequence()
   .filter{a->generateSequence(a as Element?){it.parent()}.none{it.hasAttr("hidden")||it.attr("aria-hidden").equals("true",true)||it.attr("style").replace(" ","").contains("display:none",true)}}
   .filter{a->sequenceOf(a.text(),a.attr("aria-label"),a.attr("title")).any{it.trim().lowercase(java.util.Locale.ROOT) in listenLabels}}
   .mapNotNull{publicAudio(t,it.absUrl("href"))}.distinct().toList()
 // A visible standard HTML player is also an explicit public listening
 // control. Do not treat hidden/preload-only audio, previews, multiple
 // distinct media alternatives or download links as a full recording.
 private fun publicControls(t:Track,scope:Element):List<HttpUrl> =
  scope.select("audio[controls]").asSequence()
   .filter{a->generateSequence(a as Element?){it.parent()}.none{it.hasAttr("hidden")||it.hasAttr("disabled")||it.attr("aria-hidden").equals("true",true)||it.attr("style").replace(Regex("\\s+"),"").contains("display:none",true)}}
   .filter{a->!sequenceOf(a.attr("class"),a.attr("id"),a.attr("aria-label"),a.attr("title"),a.attr("data-preview")).any{it.contains("preview",true)||it.contains("превью",true)}&&!a.hasAttr("data-preview")}
   .flatMap{a->sequenceOf(a.absUrl("src"))+a.select("source[src]").asSequence().map{it.absUrl("src")}}
   .mapNotNull{publicAudio(t,it)}.distinct().toList()
 private fun publicTrack(t:Track,audio:HttpUrl)=t.copy(uri=audio.toString(),license="",licenseUrl="",downloadUrl="",playbackBasis=PUBLIC_LISTEN)
 private fun publicHeadingLink(t:Track,doc:org.jsoup.nodes.Document):HttpUrl?{
  if(t.source=="Зайцев.NET"){
   // The public track page identifies the recording as "Artist - Title",
   // followed by the performer heading. Restrict playback to that section.
   val heading=doc.select("h1").singleOrNull()?:return null
   val expected=SearchFusion.normalize(t.artist+" - "+t.title)
   if(expected.isBlank()||SearchFusion.normalize(heading.text())!=expected)return null
   return generateSequence(heading.parent()){it.parent()}.take(6)
    .filter{section->section.tagName() !in setOf("body","html")&&section.select("h1").singleOrNull()===heading}
    .mapNotNull{section->
     val other=section.select("a[href]").any{a->page(t,a.absUrl("href"))?.encodedPath?.let{it!=page(t)?.encodedPath}==true}
     val artistConfirmed=section.select("h2").any{h->SearchFusion.normalize(h.text().substringAfter(":", ""))==SearchFusion.normalize(t.artist)&&h.text().substringBefore(":").trim().equals("Исполнитель",true)}
     if(other||!artistConfirmed)null else (publicListenLinks(t,section)+publicControls(t,section)).distinct().singleOrNull()
    }.firstOrNull()
  }
  if(t.source!="Z3.FM")return null
  val artist=doc.select("h1").singleOrNull()?:return null
  val titles=doc.select("h2").filter{SearchFusion.exact(t,t.copy(title=it.text(),artist=artist.text()))}
  val title=titles.singleOrNull()?:return null
  // Only accept one explicit direct listening link inside the common track section.
  // Never treat links from a recommendation or another song as the selected track.
  return generateSequence(title.parent()){it.parent()}.take(5)
   .filter{it.tagName() !in setOf("body","html")&&it.select("h1").singleOrNull()===artist&&it.select("h2").singleOrNull()===title}
   .mapNotNull{section->
    if(section.select("a[href]").any{a->page(t,a.absUrl("href"))?.encodedPath?.trimEnd('/')?.let{it!=page(t)?.encodedPath?.trimEnd('/')}==true})null
    else (publicListenLinks(t,section)+publicControls(t,section)).distinct().singleOrNull()
   }.firstOrNull()
 }
 private fun value(e:Element?,attr:String="content"):String=e?.attr(attr)?.takeIf{it.isNotBlank()}?:e?.text().orEmpty()
 internal data class Inspection(val track:Track?,val reason:String,val recordings:Int=0,val audioElements:Int=0,val audioSources:Int=0,val z3Play:HttpUrl?=null){
  fun summary()=reason+" [recordings="+recordings+", audio="+audioElements+", sources="+audioSources+"]"
 }
 internal fun inspect(t:Track,html:String,url:String):Inspection{
  val actual=page(t,url)?:return Inspection(null,"UNEXPECTED_TRACK_PAGE")
  val expected=page(t)?:return Inspection(null,"INVALID_TRACK_PAGE")
  if(actual.encodedPath.trimEnd('/')!=expected.encodedPath.trimEnd('/'))return Inspection(null,"TRACK_PAGE_MISMATCH")
  val doc=Jsoup.parse(html,actual.toString())
  val scopes=doc.select("[itemscope][itemtype$=/MusicRecording], [itemscope][itemtype$=#MusicRecording]")
  val audioElements=doc.select("audio").size
  val audioSources=doc.select("audio[src], audio source[src]").size
  fun outcome(track:Track?,reason:String)=Inspection(track,reason,scopes.size,audioElements,audioSources)
  var matched=false;var licensed=false
  var publicCandidate:HttpUrl?=null
  var publicConflict=false
  for(scope in scopes){
   if(scope.select("[itemscope][itemtype$=/MusicRecording], [itemscope][itemtype$=#MusicRecording]").any{it!==scope})continue
   val title=value(scope.selectFirst("[itemprop=name]"))
   val artistNode=scope.selectFirst("[itemprop=byArtist], [itemprop=artist]")
   val artist=value(artistNode?.selectFirst("[itemprop=name]")).ifBlank{value(artistNode)}
   if(!SearchFusion.exact(t,t.copy(title=title,artist=artist)))continue
   matched=true
   val links=(publicListenLinks(t,scope)+publicControls(t,scope)).distinct()
   if(links.size>1)publicConflict=true
   if(links.size==1){
    if(publicCandidate!=null&&publicCandidate!=links[0])publicConflict=true
    publicCandidate=links[0]
   }
   val license=scope.select("a[rel~=license][href], [itemprop=license][href]").asSequence()
    .map{it.absUrl("href")}.firstOrNull{it.startsWith("https://creativecommons.org/")&&Rules.archiveLicense(it)!=null}?:continue
   licensed=true
   val audio=scope.select("audio[src], audio source[src]").asSequence()
    .mapNotNull{valid(it.absUrl("src"),hosts(t))}.firstOrNull{it.fragment==null&&Rules.archiveAudioName(it.toString())}?:continue
   return outcome(t.copy(uri=audio.toString(),license=Rules.archiveLicense(license).orEmpty(),licenseUrl=license,downloadUrl="",playbackBasis=""),"AVAILABLE")
  }
  if(!publicConflict){
   val direct=publicCandidate?:if(!matched)publicHeadingLink(t,doc) else null
   if(direct!=null)return outcome(publicTrack(t,direct),"PUBLIC_LISTEN_LINK")
  }
  if(!publicConflict) Z3PublishedAudio.published(t,doc)?.let{
   return outcome(null,"PUBLIC_Z3_PLAY_HANDLER").copy(z3Play=it)
  }
  return outcome(null,when{audioSources==0->"NO_HTML_AUDIO_SOURCE";scopes.isEmpty()->"NO_TRACK_METADATA_SCOPE";!matched->"TRACK_METADATA_MISMATCH";!licensed->"NO_CONFIRMED_NATIVE_PERMISSION";else->"NO_SUPPORTED_SAME_PROVIDER_AUDIO"})
 }
 internal fun parse(t:Track,html:String,url:String):Track?=inspect(t,html,url).track
 fun resolve(t:Track):Track?=resolveInspection(t).track
 internal fun resolveInspection(t:Track):Inspection=resolvePublicPages(t,::resolvePage)

 // Z3 exposes both a mobile and desktop song page. When one page has no
 // supported player or its published route fails TLS, inspect the other public
 // page for that exact recording. A rejected TLS connection is never reused;
 // a successful HTTPS/audio probe is still required for any alternate route.
 internal fun resolvePublicPages(t:Track,load:(Track,HttpUrl)->Inspection):Inspection {
  val start=page(t)?:return Inspection(null,"INVALID_TRACK_PAGE")
  if(t.source!="Z3.FM")return load(t,start)
  val alternate=start.newBuilder().host(if(start.host=="m.z3.fm")"z3.fm" else "m.z3.fm").build()
  var failure:Z3PublishedAudio.SecureConnectionFailure?=null
  val first=try{load(t,start)}catch(e:Z3PublishedAudio.SecureConnectionFailure){failure=e;null}
  if(first?.track!=null)return first
  if(first!=null&&first.reason !in setOf("NO_HTML_AUDIO_SOURCE","NO_TRACK_METADATA_SCOPE","NO_SUPPORTED_SAME_PROVIDER_AUDIO","NO_CONFIRMED_NATIVE_PERMISSION"))return first
  val next=try{load(t,alternate)}catch(e:Z3PublishedAudio.SecureConnectionFailure){throw (failure?:e)}
  if(next.track!=null)return next
  if(failure!=null)throw failure
  return first?:next
 }

 private fun resolvePage(t:Track,start:HttpUrl):Inspection{
  val request=Request.Builder().url(start).header("Accept","text/html").header("User-Agent","MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)").build()
  val pageResponse=try{CatalogRedirect.execute(client,request,hosts(t))}catch(e:javax.net.ssl.SSLException){
   if(t.source=="Z3.FM")throw Z3PublishedAudio.SecureConnectionFailure("track-page",start.host,e)
   throw e
  }
  val inspected=pageResponse.use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ источника")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Ожидалась страница песни")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Слишком большая страница")
   inspect(t,input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8),r.request.url.toString())
  }
  val handler=inspected.z3Play?:return inspected
  return inspected.copy(track=Z3PublishedAudio.checkedTrack(t,handler),reason="PUBLIC_Z3_MP3_VERIFIED",z3Play=null)
 }
}
