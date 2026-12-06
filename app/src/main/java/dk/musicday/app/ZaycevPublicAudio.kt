package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Public web player flow observed in the supplied HAR. No credentials,
 * captured token values, private app identifiers, or subscription claims.
 * Each operation requests fresh metadata for the exact public recording. */
internal object ZaycevPublicAudio {
 private const val BASIS="zaycev-public-web-v1"
 private const val ROOT="https://zaycev.net"
 private val mediaHosts=setOf("dl.zaycev.net","zaycev.cdn.zerocdn.com","zaycev.midgard.zerocdn.com")
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS)
  .callTimeout(15,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 internal fun recording(raw:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{
  it.isHttps&&it.host in setOf("zaycev.net","www.zaycev.net","ru.zaycev.net")&&it.port==443&&
   it.username.isEmpty()&&it.password.isEmpty()&&it.querySize==0&&it.fragment==null&&
   it.encodedPath.matches(Regex("/pages/[0-9]{1,14}/[0-9]{1,14}\\.shtml"))
 }
 private fun page(t:Track)=recording(t.sourcePage)?.takeIf{t.source=="Зайцев.NET"&&t.id=="zaycev:"+it.encodedPath}
 internal fun id(p:HttpUrl)=p.encodedPath.substringAfterLast('/').substringBefore('.')
 fun playable(t:Track)=t.playbackBasis==BASIS&&page(t)?.toString()==t.uri
 fun canCheck(t:Track)=!t.local&&page(t)!=null
 internal fun media(raw:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{
  it.isHttps&&it.port==443&&it.host in mediaHosts&&it.username.isEmpty()&&it.password.isEmpty()&&
   it.fragment==null&&raw.length<=4096
 }
 internal fun operationKey(body:String,trackId:String,download:Boolean):String? {
  val tracks=JSONObject(body).optJSONArray("tracks")?:return null
  if(tracks.length()!=1)return null
  val obj=tracks.optJSONObject(0)?:return null
  if(obj.optString("id")!=trackId)return null
  // Empty fields are a refusal; never substitute streaming for download.
  if(obj.opt(if(download)"download" else "streaming") !is String)return null
  val key=obj.optString(if(download)"download" else "streaming")
  return key.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,128}"))}
 }
 private fun baseRequest(url:HttpUrl,p:HttpUrl)=Request.Builder().url(url)
  .header("User-Agent","Sonora (Android)").header("Referer",p.toString())
 private fun responseText(req:Request,json:Boolean):String=client.newCall(req).execute().use{r->
  if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
  val b=r.body?:throw IOException("Зайцев.NET: пустой ответ")
  val type=b.contentType()?:throw IOException("Зайцев.NET: неизвестный формат")
  if(json&&type.subtype!="json"&&!type.subtype.endsWith("+json"))throw IOException("Зайцев.NET: ожидался JSON")
  if(!json&&type.subtype!="plain")throw IOException("Зайцев.NET: ожидалась ссылка")
  val src=b.source();if(src.request(65537L))throw IOException("Зайцев.NET: слишком большой ответ")
  src.readString(type.charset(Charsets.UTF_8)?:Charsets.UTF_8)
 }
 private fun freshUrl(p:HttpUrl,download:Boolean):HttpUrl?{
  val trackId=id(p)
  val payload=JSONObject().put("trackIds",JSONArray().put(trackId)).put("subscription",false)
  val meta=baseRequest((ROOT+"/api/external/track/filezmeta").toHttpUrlOrNull()!!,p)
   .header("Accept","application/json").header("Origin",ROOT)
   .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
  val key=operationKey(responseText(meta,true),trackId,download)?:return null
  val endpoint=(ROOT+"/api/external/track/").toHttpUrlOrNull()!!.newBuilder()
   .addPathSegment(if(download)"download" else "play").addPathSegment(key).build()
  val reply=responseText(baseRequest(endpoint,p).header("Accept",if(download)"text/plain" else "application/json").build(),!download)
  val raw=if(download)reply.trim() else JSONObject(reply).optString("url")
  val target=media(raw)?:throw IOException("Зайцев.NET: неожиданный аудиосервер")
  if(!download&&target.host!="dl.zaycev.net")throw IOException("Зайцев.NET: неожиданный маршрут воспроизведения")
  return target
 }
 /** Store only the public recording page, never a transient media URL. */
 fun prepare(t:Track):Track?{
  val p=page(t)?:return null
  // Verify a fresh provider-issued play grant before marking the track playable.
  freshUrl(p,false)?:return null
  return t.copy(uri=p.toString(),downloadUrl="",license="",licenseUrl="",playbackBasis=BASIS)
 }
 fun resolvePlayback(raw:String):HttpUrl{
  val p=recording(raw)?:throw IOException("Зайцев.NET: неверная композиция")
  val target=freshUrl(p,false)?:throw IOException("Зайцев.NET: воспроизведение не разрешено")
  val req=Request.Builder().url(target).header("Range","bytes=0-63")
   .header("Accept","audio/mpeg,application/octet-stream").header("User-Agent","Sonora (Android)").build()
  return CatalogRedirect.execute(client,req,mediaHosts).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Зайцев.NET: пустой аудиопоток")
   val head=ByteArray(64);var n=0;val input=b.byteStream()
   while(n<head.size){val k=input.read(head,n,head.size-n);if(k<=0)break;n+=k}
   if(!Z3PublishedAudio.mp3Header(r.header("Content-Type").orEmpty(),head.copyOf(n)))throw IOException("Зайцев.NET: нет подтверждённого MP3")
   media(r.request.url.toString())?:throw IOException("Зайцев.NET: неожиданный аудиосервер")
  }
 }
 fun copyDownload(t:Track,out:java.io.OutputStream,checkNetwork:()->Unit):Long{
  val p=page(t)?:throw IOException("Зайцев.NET: неверная композиция")
  checkNetwork()
  val target=freshUrl(p,true)?:throw IOException("Зайцев.NET: скачивание не разрешено")
  val request=Request.Builder().url(target).header("Accept","audio/mpeg,application/octet-stream")
   .header("User-Agent","Sonora (Android)").build()
  return CatalogRedirect.execute(client.newBuilder().callTimeout(120,TimeUnit.SECONDS).build(),request,mediaHosts).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   if(r.code!=200||r.header("Content-Range")!=null)throw IOException("Зайцев.NET: неполный файл")
   val b=r.body?:throw IOException("Зайцев.NET: пустой файл")
   val length=b.contentLength();val limit=64L*1024*1024
   if(length==0L||length>limit)throw IOException("Зайцев.NET: недопустимый размер файла")
   val head=ByteArray(64);var n=0;val input=b.byteStream()
   while(n<head.size){val k=input.read(head,n,head.size-n);if(k<=0)break;n+=k}
   if(!Z3PublishedAudio.downloadMp3Header(r.header("Content-Type").orEmpty(),r.header("Content-Disposition"),head.copyOf(n)))
    throw IOException("Зайцев.NET: сервер не предоставил MP3")
   out.write(head,0,n);var total=n.toLong();val buffer=ByteArray(32*1024);var nextCheck=0L
   while(true){
    val now=System.nanoTime();if(now>=nextCheck){checkNetwork();nextCheck=now+TimeUnit.SECONDS.toNanos(1)}
    val count=input.read(buffer);if(count<0)break;if(count==0)continue
    total+=count;if(total>limit)throw IOException("Зайцев.NET: слишком большой файл")
    out.write(buffer,0,count)
   }
   if(length>=0&&total!=length)throw IOException("Зайцев.NET: файл загружен не полностью")
   total
  }
 }
}
