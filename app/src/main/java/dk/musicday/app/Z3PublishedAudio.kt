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
 internal fun atRedirect(from:HttpUrl,location:String?,id:String):HttpUrl? {
  val next=location?.let(from::resolve)?.takeIf(::safe)?:return null
  return next.takeIf{
   if(it.host in pageHosts)route(it.toString())!=null&&routeId(it)==id
   else it.host==cdnHost&&it.encodedPath.endsWith(".mp3",true)&&it.toString().length<=2048
  }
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
