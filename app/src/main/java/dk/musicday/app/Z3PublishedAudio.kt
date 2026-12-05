package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The exact public Play control can publish a same-track handler instead of an MP3 URL. */
internal object Z3PublishedAudio {
 /** Exposes only a fixed phase, known hostname and exception classes, never a request URL. */
 class SecureConnectionFailure(val phase:String,val host:String,cause:javax.net.ssl.SSLException):
  IOException("Сбой защищённого соединения Z3.FM",cause) {
  fun diagnostic():String {
   val chain=generateSequence<Throwable>(cause){it.cause}.take(6).toList()
   val cert=chain.filterIsInstance<java.security.cert.CertPathValidatorException>().firstOrNull()
   return "$phase $host: "+chain.joinToString("/") { it.javaClass.simpleName }+
    (cert?.reason?.let{" ("+it.toString()+")"} ?: "")
  }
 }
 /** Fixed categories and known hostnames only: no signed URLs or body contents in logs. */
 class AudioFailure(val phase:String,val host:String,val category:String,cause:Throwable?=null):
  IOException("Z3.FM: "+phase+" "+host+" · "+category,cause)
 private const val BASIS="z3-public-player-v1"
 private val pageHosts=setOf("z3.fm","m.z3.fm","www.z3.fm")
 private const val cdnHost="dll.z3.fm"
 private val client=OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).readTimeout(7,TimeUnit.SECONDS)
  .callTimeout(9,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private val cdnProbe by lazy{Z3Tls.client.newBuilder().callTimeout(12,TimeUnit.SECONDS).build()}
 private val pagePath=Regex("/song/([0-9]{1,14})/?")
 private val routePath=Regex("/download/([0-9]{1,14})/?")
 private fun safe(url:HttpUrl)=url.isHttps&&url.port==443&&url.username.isEmpty()&&url.password.isEmpty()&&url.fragment==null
 fun route(raw:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{
  safe(it)&&it.host in pageHosts&&routePath.matches(it.encodedPath)&&
   (it.querySize==0||(it.querySize==1&&it.queryParameter("play")=="on"))
 }
 private fun songId(t:Track)=PublicTrackStream.page(t)?.takeIf{t.source=="Z3.FM"}?.let{pagePath.matchEntire(it.encodedPath)?.groupValues?.get(1)}
 private fun routeId(u:HttpUrl)=routePath.matchEntire(u.encodedPath)?.groupValues?.get(1)
 private fun visible(e:Element)=generateSequence(e){it.parent()}.none{
  it.hasAttr("hidden")||it.hasAttr("disabled")||it.attr("aria-hidden").equals("true",true)||
   it.attr("style").replace(Regex("\\s+"),"").contains("display:none",true)
 }
 internal fun published(t:Track,doc:Document):HttpUrl? {
  val id=songId(t)?:return null
  val mobile=doc.select("a.song-control-play[data-id][data-artist][data-title][data-url]").filter{e->
   e.attr("data-id")==id&&visible(e)&&SearchFusion.exact(t,t.copy(artist=e.attr("data-artist"),title=e.attr("data-title")))
  }
  val artist=doc.select("h1").singleOrNull()
  val title=doc.select("h2").singleOrNull{h->artist!=null&&SearchFusion.exact(t,t.copy(artist=artist.text(),title=h.text()))}
  val desktop=if(title==null)emptyList() else doc.select("#SongView.song-play[itemprop=audio][data-sid][data-url]")
   .filter{visible(it)&&it.attr("data-sid")==id}
  val widgets=(mobile+desktop)
  return widgets.singleOrNull()?.let{route(it.absUrl("data-url"))}?.takeIf{routeId(it)==id}
   ?.newBuilder()?.setQueryParameter("play","on")?.build()
 }
 /** A separate, visible download control for this exact recording.
  * A play URL (including play=on) alone never enables downloads. */
 internal fun publishedDownload(t:Track,doc:Document):HttpUrl? {
  val id=songId(t)?:return null
  val artist=doc.select("h1").singleOrNull()
  val title=doc.select("h2").singleOrNull{artist!=null&&SearchFusion.exact(t,t.copy(artist=artist.text(),title=it.text()))}
  // The desktop and mobile layouts place the controls in different wrappers.
  // Limit candidates to a verified same-recording section, never the whole page.
  val scopes=mutableListOf<Element>()
  if(artist!=null&&title!=null)scopes.addAll(generateSequence(title.parent()){it.parent()}.take(7)
   .filter{e->e.tagName() !in setOf("body","html")&&e.select("h1").singleOrNull()===artist&&e.select("h2").singleOrNull()===title})
  val matchingPlay=doc.select("a.song-control-play[data-id][data-artist][data-title][data-url]").filter{e->
   e.attr("data-id")==id&&visible(e)&&SearchFusion.exact(t,t.copy(artist=e.attr("data-artist"),title=e.attr("data-title")))&&
   route(e.absUrl("data-url"))?.let{routeId(it)==id}==true}
  if(matchingPlay.size==1)scopes.addAll(generateSequence(matchingPlay[0].parent()){it.parent()}.take(5)
   .filter{e->e.tagName() !in setOf("body","html")&&e.select(".song-control-play[data-id]").all{it.attr("data-id")==id}})
  val controlSelector="a,button,span,div,i"
  val publicPlay=published(t,doc)
  for(scope in scopes.distinct()){
   val controls=scope.select(controlSelector).filter{downloadControl(it)&&visible(it)}
   val candidates=controls.flatMap{e->
    val ids=listOf("data-id","data-sid","data-song-id").map{e.attr(it)}.filter{it.isNotBlank()}
    if(ids.any{it!=id})emptyList() else {
     val routes=listOf("href","data-url","data-href","data-link","data-download").mapNotNull{attr->
      route(e.absUrl(attr))?.takeIf{it.querySize==0&&routeId(it)==id}
     }.distinct()
     // A visibly labeled, separate control may carry only the recording ID.
     // Use the verified public handler in download mode only when the control
     // itself explicitly identifies this recording and contains no other target.
     val targetAttributes=listOf("href","data-url","data-href","data-link","data-download").map{e.attr(it)}
     val onlySelected=scope.select("a[href]").none{a->
      val linked=a.absUrl("href").toHttpUrlOrNull()
      linked!=null&&linked.host in pageHosts&&pagePath.matches(linked.encodedPath)&&pagePath.matchEntire(linked.encodedPath)?.groupValues?.get(1)!=id
     }&&scope.select(".song-control-play[data-id],#SongView[data-sid]").all{p->
      p.attr("data-id").ifBlank{p.attr("data-sid")}==id
     }
     // JADX: Z3 10.4 U3.c uses the provider's separate mobile download
     // route for the selected ID. Require a visible download control and
     // exact public player before using that route; no private cookies.
     val button=ids.isNotEmpty()||(onlySelected&&controls.size==1)
     if(routes.isEmpty()&&button&&targetAttributes.all{it.isBlank()||it=="#"||it.equals("javascript:void(0)",true)||it.equals("javascript:void(0);",true)}&&publicPlay!=null)
      listOf(publicPlay.newBuilder().host("m.z3.fm").query(null).build()) else routes
    }
   }.distinct()
   if(candidates.size>1)return null
   if(candidates.size==1)return candidates[0]
  }
  return null
 }
 /** The supplied Z3 10.4 client has a separate user-initiated download
  * action (U3.c) using the mobile //download/{id} path. On mobile pages
  * without a download control we may request that dedicated public action,
  * but only for a verified recording and only accept a server-offered file
  * attachment. No APK credentials, synthetic cookies or play-stream caching. */
 internal fun originalDownload(t:Track,doc:Document):HttpUrl? {
  val id=songId(t)?:return null
  if(published(t,doc)==null)return null
  if(doc.select("a,button,span,div,i").any{downloadControl(it)})return null
  return "https://m.z3.fm//download/$id".toHttpUrlOrNull()
 }
 private val originalFilePath=Regex("//download/([0-9]{1,14})")
 private fun downloadRoute(raw:String):HttpUrl?=route(raw)?.takeIf{it.querySize==0}
  ?:raw.toHttpUrlOrNull()?.takeIf{safe(it)&&it.host=="m.z3.fm"&&it.querySize==0&&originalFilePath.matches(it.encodedPath)}
 private fun downloadId(u:HttpUrl)=routeId(u)?:originalFilePath.matchEntire(u.encodedPath)?.groupValues?.get(1)
 internal fun downloadRedirect(from:HttpUrl,location:String?,id:String):HttpUrl? {
  val next=location?.let(from::resolve)?.takeIf(::safe)?:return null
  if(next.host in pageHosts)return downloadRoute(next.toString())?.takeIf{downloadId(it)==id}
  return atRedirect(from,location,id)?.takeIf{it.host==cdnHost}
 }
 internal fun attachment(disposition:String?):Boolean=disposition.orEmpty().substringBefore(';').trim().equals("attachment",true)
 private fun downloadControl(e:Element):Boolean {
  val labels=setOf("скачать","скачать mp3","завантажити","скачати","download","download mp3")
  return e.hasAttr("download")||sequenceOf(e.ownText(),e.attr("aria-label"),e.attr("title")).any{
   it.trim().lowercase(java.util.Locale.ROOT) in labels
  }||((e.tagName() in setOf("button","a")||e.attr("role")=="button")&&e.text().trim().lowercase(java.util.Locale.ROOT) in labels)
 }
 /** Safe diagnostics for public control structure, without URLs, cookies or tokens. */
 internal fun downloadShape(doc:Document):String =
  doc.select("a,button,span,div,i").filter{downloadControl(it)&&visible(it)}.take(5).joinToString(";"){e->
   val attrs=listOf("href","data-url","data-href","data-link","data-download","data-id","data-sid","data-song-id","onclick","download")
    .filter{e.hasAttr(it)}
   e.tagName()+":"+attrs.joinToString(",")
  }.ifBlank{"NO_VISIBLE_DOWNLOAD_CONTROL"}

 /** Retrieve only the explicit same-track public file, not the playback cache.
  * Redirect validation and the CDN trust chain are shared with playback. */
 fun copyPublishedFile(handler:HttpUrl,out:java.io.OutputStream,siteClient:OkHttpClient=client,checkNetwork:()->Unit):Long {
  val start=downloadRoute(handler.toString())?:throw IOException("Нет ссылки скачивания Z3.FM")
  val id=downloadId(start)?:throw IOException("Неизвестный трек Z3.FM")
  val requireAttachment=originalFilePath.matches(start.encodedPath)
  val limit=64L*1024*1024
  var current=start
  val visited=mutableSetOf(current)
  repeat(4){
   checkNetwork()
   val request=Request.Builder().url(current).header("Accept","audio/mpeg,application/octet-stream").header("User-Agent","MusicDay (Android)").build()
   val transport=if(current.host==cdnHost)Z3Tls.client else siteClient
   transport.newBuilder().callTimeout(120,TimeUnit.SECONDS).build().newCall(request).execute().use{r->
    if(r.code in setOf(301,302,303,307,308)){
     val next=downloadRedirect(current,r.header("Location"),id)
      ?:throw IOException("Неподдерживаемый адрес скачивания Z3.FM")
     if(!visited.add(next))throw IOException("Циклическое перенаправление Z3.FM")
     current=next
    }else{
     if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
     if(r.code!=200||r.header("Content-Range")!=null)throw IOException("Источник вернул неполный файл")
     if(requireAttachment&&!attachment(r.header("Content-Disposition")))throw IOException("Сервер не предоставил файл как вложение для скачивания")
     val b=r.body?:throw IOException("Пустой файл")
     val expected=b.contentLength()
     if(expected==0L||expected>limit)throw IOException("Недопустимый размер файла")
     b.byteStream().use{input->
      val head=ByteArray(64);var n=0
      while(n<head.size){val k=input.read(head,n,head.size-n);if(k<=0)break;n+=k}
      if(!downloadMp3Header(r.header("Content-Type").orEmpty(),r.header("Content-Disposition"),head.copyOf(n)))
       throw IOException(downloadFailure(r.header("Content-Type").orEmpty(),r.header("Content-Disposition"),head.copyOf(n)))
      out.write(head,0,n);var total=n.toLong();val buffer=ByteArray(32*1024)
      var nextCheck=0L
      while(true){val now=System.nanoTime();if(now>=nextCheck){checkNetwork();nextCheck=now+TimeUnit.SECONDS.toNanos(1)};val count=input.read(buffer);if(count<0)break;if(count==0)continue
       total+=count;if(total>limit)throw IOException("Файл слишком большой");out.write(buffer,0,count)
      }
      if(expected>=0&&total!=expected)throw IOException("Файл загружен не полностью")
      return total
     }
    }
   }
  }
  throw IOException("Слишком много перенаправлений Z3.FM")
 }
 internal fun atRedirect(from:HttpUrl,location:String?,id:String):HttpUrl? {
  val next=location?.let(from::resolve)?.takeIf(::safe)?:return null
  return next.takeIf{
   if(it.host in pageHosts)route(it.toString())!=null&&routeId(it)==id
   else it.host==cdnHost&&it.encodedPath.endsWith(".mp3",true)&&it.toString().length<=2048
  }
 }
 /** Some file servers use a generic download MIME instead of audio/mpeg.
  * Only permit this for an explicit attachment; the MP3 bytes must still
  * pass the existing signature check and Android's audio metadata validation.
  * Never accept HTML, JSON, an inline page, or a partial response. */
 internal fun downloadMp3Header(contentType:String,disposition:String?,bytes:ByteArray):Boolean {
  val type=contentType.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  if(mp3Header(type,bytes))return true
  val legacy=type in setOf("","application/force-download","application/download","application/x-download","application/octetstream","binary/octet-stream","audio/x-mpeg","audio/mpeg3","audio/x-mpeg-3","audio/mpg")
  return attachment(disposition)&&legacy&&mp3Header("audio/mpeg",bytes)
 }
 internal fun downloadFailure(contentType:String,disposition:String?,bytes:ByteArray):String {
  val type=contentType.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  val kind=when {
   type.isEmpty()->"MISSING_MIME"
   type=="text/html"||type=="application/xhtml+xml"->"HTML"
   type=="application/json"||type.endsWith("+json")->"JSON"
   type.startsWith("audio/")->"AUDIO_MIME"
   type.startsWith("application/")||type=="binary/octet-stream"->"BINARY_MIME"
   else->"OTHER_MIME"
  }
  val signature=when {
   bytes.isEmpty()->"EMPTY"
   mp3Header("audio/mpeg",bytes)->"MP3"
   bytes.take(32).toByteArray().toString(Charsets.US_ASCII).trimStart().startsWith("<")->"MARKUP"
   else->"OTHER"
  }
  return "Источник вернул не MP3 ("+kind+", "+signature+", attachment="+attachment(disposition)+")"
 }
 internal fun mp3Header(contentType:String,bytes:ByteArray):Boolean {
  val type=contentType.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  if(type !in setOf("audio/mpeg","audio/mp3","audio/x-mp3","application/octet-stream")||bytes.size<4)return false
  if(bytes[0]==73.toByte()&&bytes[1]==68.toByte()&&bytes[2]==51.toByte())return bytes.size>=10
  val word=((bytes[0].toInt() and 255) shl 24) or ((bytes[1].toInt() and 255) shl 16) or ((bytes[2].toInt() and 255) shl 8) or (bytes[3].toInt() and 255)
  return (word ushr 21)==0x7ff&&(word ushr 19 and 3)!=1&&(word ushr 17 and 3)==1&&
   (word ushr 12 and 15) in 1..14&&(word ushr 10 and 3)!=3
 }
 fun playable(t:Track)=t.playbackBasis==BASIS&&songId(t)?.let{id->route(t.uri)?.let{routeId(it)==id}}==true
 fun checkedTrack(t:Track,handler:HttpUrl):Track {
  require(songId(t)!=null&&songId(t)==routeId(handler))
  resolve(handler)
  // Persist the published Play handler only. Never persist CDN query values.
  return t.copy(uri=handler.toString(),downloadUrl="",license="",licenseUrl="",playbackBasis=BASIS)
 }

 private data class Recent(val route:HttpUrl,val final:HttpUrl,val until:Long)
 @Volatile private var recent:Recent?=null
 fun resolve(handler:HttpUrl):HttpUrl {
  val start=route(handler.toString())?:throw IOException("Неверная ссылка воспроизведения Z3.FM")
  val id=routeId(start)?:throw IOException("Неизвестный трек Z3.FM")
  val now=System.nanoTime()
  recent?.takeIf{it.route==start&&now-it.until<0}?.let{return it.final}
  var current=start
  val visited=mutableSetOf(current)
  repeat(4){
   val request=Request.Builder().url(current).header("Range","bytes=0-63")
    .header("Accept","audio/mpeg,*/*").header("User-Agent","MusicDay (Android)").build()
   val response=try{(if(current.host==cdnHost)cdnProbe else client).newCall(request).execute()}catch(e:javax.net.ssl.SSLException){
    throw SecureConnectionFailure("audio",current.host,e)
   }catch(e:IOException){
    throw AudioFailure("connect",current.host,e.javaClass.simpleName,e)
   }
   response.use{response->
    if(response.code in setOf(301,302,303,307,308)){
     val next=atRedirect(current,response.header("Location"),id)
      ?:throw AudioFailure("redirect",current.host,"UNSUPPORTED_TARGET")
     if(!visited.add(next))throw AudioFailure("redirect",current.host,"REDIRECT_LOOP")
     current=next
    }else{
     if(!response.isSuccessful)throw CatalogHttp(response.code,AudiusNetwork.retryAfter(response.header("Retry-After")))
     val body=response.body?:throw AudioFailure("response",current.host,"EMPTY_BODY")
     val stream=body.byteStream()
     val bytes=ByteArray(64);var size=0
     try{
      while(size<bytes.size){val n=stream.read(bytes,size,bytes.size-size);if(n<=0)break;size+=n}
     }catch(e:IOException){throw AudioFailure("read",current.host,e.javaClass.simpleName,e)}
     if(!mp3Header(response.header("Content-Type").orEmpty(),bytes.copyOf(size))){
      val type=response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
      val category=when{
       size==0->"EMPTY_AUDIO"
       type=="text/html"->"HTML_INSTEAD_OF_AUDIO"
       type=="application/json"||type.endsWith("+json")->"JSON_INSTEAD_OF_AUDIO"
       type.startsWith("audio/")->"UNRECOGNIZED_AUDIO_SIGNATURE"
       type=="application/octet-stream"->"UNRECOGNIZED_BINARY_SIGNATURE"
       else->"UNSUPPORTED_CONTENT_TYPE"
      }
      throw AudioFailure("response",current.host,category)
     }
     recent=Recent(start,current,System.nanoTime()+TimeUnit.SECONDS.toNanos(20))
     return current
    }
   }
  }
  throw AudioFailure("redirect",current.host,"REDIRECT_LIMIT")
 }
}
