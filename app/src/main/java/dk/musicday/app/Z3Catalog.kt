package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class Z3Entry(val id:String,val title:String,val artist:String,val duration:String,val page:String,val stream:String="",val licenseUrl:String="",val artwork:String="")
internal data class Z3Page(val entries:List<Z3Entry>,val next:String?)

internal object Z3Catalog {
 private const val BASE="https://z3.fm/"
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun site(raw:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in setOf("z3.fm","m.z3.fm","www.z3.fm")&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()}
 private fun listUrl(raw:String):HttpUrl?=site(raw)?.takeIf{it.encodedPath in setOf("/","/new","/new/","/mp3/search","/mp3/search/")&&it.queryParameterNames.all{key->key in setOf("keywords","page","sort")}&&(it.queryParameter("page")?.let{value->value.toIntOrNull()?:0}?:1) in 1..100}
 private fun normalize(raw:String):String=raw.trim().replace(Regex("\\s+")," ")
 private fun id(title:String,artist:String):String="z3:"+MessageDigest.getInstance("SHA-256").digest((normalize(artist).lowercase(java.util.Locale.ROOT)+"\u001f"+normalize(title).lowercase(java.util.Locale.ROOT)).toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
 internal fun initial(query:String,mode:String):String{
  val q=query.trim().take(120).ifBlank{when(mode){"uk"->"Українська музика";"ru"->"Русская музыка";"international"->"international music";"classic","classical"->"classical";"all","new"->"";else->mode}}
  val base=BASE.toHttpUrlOrNull()!!.newBuilder()
  return when{q.isNotBlank()->base.addPathSegments("mp3/search").addQueryParameter("keywords",q).build().toString();mode=="new"->base.addPathSegment("new").build().toString();else->base.addQueryParameter("sort","views").build().toString()}
 }
 internal fun next(doc:Document,current:HttpUrl):String?{
  val page=current.queryParameter("page")?.toIntOrNull()?:1
  if(page>=100)return null
  return doc.select("a[href], link[rel=next][href]").asSequence()
   .mapNotNull{a->listUrl(a.absUrl("href"))}
   .firstOrNull{u->u.encodedPath.trimEnd('/')==current.encodedPath.trimEnd('/')&&u.queryParameter("keywords")==current.queryParameter("keywords")&&u.queryParameter("sort")==current.queryParameter("sort")&&u.queryParameter("page")?.toIntOrNull()==page+1}?.toString()
 }
 internal fun parse(html:String,url:String):Z3Page {
  val current=listUrl(url)?:throw IOException("Недопустимый адрес каталога")
  val doc=Jsoup.parse(html,current.toString())
  val rows=doc.select(".song, .song-xl").mapNotNull{row->
   val title=normalize(row.selectFirst(".song-name")?.text().orEmpty()).take(300)
   val artist=normalize(row.selectFirst(".song-artist")?.text().orEmpty()).take(300)
   if(title.isBlank()||artist.isBlank())return@mapNotNull null
   val duration=row.selectFirst(".song-time")?.text().orEmpty().trim().takeIf{it.matches(Regex("[0-9]{1,3}:[0-5][0-9]"))}.orEmpty()
   val page=row.select(".song-name a[href], a.song-name[href], a[href]").asSequence().mapNotNull{site(it.absUrl("href"))}.firstOrNull{it.encodedPath.matches(Regex("/song/[0-9]+/?"))&&it.querySize==0}?.toString()?:current.toString()
   // Only explicit open-license declarations associated with this row and a standard public audio element.
   // Do not inspect player scripts, tokens, private endpoints, download buttons or challenge pages.
   val license=row.select("a[rel~=license][href]").map{it.absUrl("href")}.firstOrNull{u->u.startsWith("https://creativecommons.org/")&&Rules.archiveLicense(u)!=null}.orEmpty()
   val media=if(license.isNotBlank())row.selectFirst("audio[src], audio source[src]")?.absUrl("src").orEmpty() else ""
   val stream=site(media)?.takeIf{Rules.supportedAudio("",it.toString())}?.toString().orEmpty()
   val art=site(row.selectFirst("img.song-img[src], .song-img img[src]")?.absUrl("src").orEmpty())?.takeIf{it.encodedPath.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in setOf("jpg","jpeg","png","webp")}?.toString().orEmpty()
   Z3Entry(id(title,artist),title,artist,duration,page,stream,license.takeIf{stream.isNotBlank()}.orEmpty(),art)
  }.distinctBy{it.id}.take(200)
  if(rows.isEmpty()&&doc.select(".song, .song-xl").isNotEmpty())throw IOException("Z3.FM: структура карточек изменилась")
  if(rows.isEmpty()&&!doc.text().contains("не найдено",true)&&!doc.text().contains("нет результатов",true)&&!doc.text().contains("ничего не найдено",true))throw IOException("Z3.FM: каталог отсутствует или изменён")
  return Z3Page(rows,next(doc,current))
 }
 fun load(query:String,mode:String,cursor:String?):Z3Page{
  val start=listUrl(initial(query,mode))!!
  val url=if(cursor==null)start else listUrl(cursor)?.takeIf{it.encodedPath.trimEnd('/')==start.encodedPath.trimEnd('/')&&it.queryParameter("keywords")==start.queryParameter("keywords")&&it.queryParameter("sort")==start.queryParameter("sort")}?:throw IOException("Некорректная следующая страница Z3.FM")
  val req=Request.Builder().url(url).header("User-Agent","MusicDay/0.2.7 (Android; https://github.com/rayzer-dk/app)").header("Accept","text/html").build()
  return CatalogRedirect.execute(client,req,setOf("z3.fm","m.z3.fm","www.z3.fm")).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ Z3.FM")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Z3.FM: ожидался HTML")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Z3.FM: слишком большой ответ")
   parse(input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8),r.request.url.toString())
  }
 }
}
