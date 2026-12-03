package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Resolve explicitly licensed public HTML audio on the selected track page. */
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
 private fun value(e:Element?,attr:String="content"):String=e?.attr(attr)?.takeIf{it.isNotBlank()}?:e?.text().orEmpty()
 internal fun parse(t:Track,html:String,url:String):Track?{
  val actual=page(t,url)?:return null
  val expected=page(t)?:return null
  if(actual.encodedPath.trimEnd('/')!=expected.encodedPath.trimEnd('/'))return null
  val doc=Jsoup.parse(html,actual.toString())
  val scopes=doc.select("[itemscope][itemtype$=/MusicRecording], [itemscope][itemtype$=#MusicRecording]")
  for(scope in scopes){
   if(scope.select("[itemscope][itemtype$=/MusicRecording], [itemscope][itemtype$=#MusicRecording]").any{it!==scope})continue
   val title=value(scope.selectFirst("[itemprop=name]"))
   val artistNode=scope.selectFirst("[itemprop=byArtist], [itemprop=artist]")
   val artist=value(artistNode?.selectFirst("[itemprop=name]")).ifBlank{value(artistNode)}
   if(!SearchFusion.exact(t,t.copy(title=title,artist=artist)))continue
   val license=scope.select("a[rel~=license][href], [itemprop=license][href]").asSequence()
    .map{it.absUrl("href")}.firstOrNull{it.startsWith("https://creativecommons.org/")&&Rules.archiveLicense(it)!=null}?:continue
   val audio=scope.select("audio[src], audio source[src]").asSequence()
    .mapNotNull{valid(it.absUrl("src"),hosts(t))}.firstOrNull{it.fragment==null&&Rules.archiveAudioName(it.toString())}?:continue
   return t.copy(uri=audio.toString(),license=Rules.archiveLicense(license).orEmpty(),licenseUrl=license,downloadUrl="")
  }
  return null
 }
 fun resolve(t:Track):Track?{
  val start=page(t)?:return null
  val request=Request.Builder().url(start).header("Accept","text/html").header("User-Agent","MusicDay/0.2.9 (Android; https://github.com/rayzer-dk/app)").build()
  return CatalogRedirect.execute(client,request,hosts(t)).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ источника")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Ожидалась страница песни")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Слишком большая страница")
   parse(t,input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8),r.request.url.toString())
  }
 }
}
