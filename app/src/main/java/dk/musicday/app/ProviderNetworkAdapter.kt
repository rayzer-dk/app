package dk.musicday.app

import android.content.Context
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Independent adapter for a documented provider-authorized JSON endpoint.
 *
 * The basic record fields title, singer, url, duration and image correspond to
 * the observed zk serialized model. Our versioned contract and permission
 * fields are MusicDay's own, not a claim about zk's private API.
 *
 * No default endpoint is invented. No third-party keys, session cookies or
 * proprietary authorization mechanism are copied. Disabled until configured.
 */
internal object ProviderNetworkAdapter {
 private const val BASIS="provider-api-v1"
 private const val MAX=256L*1024
 private val client=OkHttpClient.Builder()
  .connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
  .callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()

 fun endpoint(raw:String,site:String):HttpUrl?=
  WebPlaybackRoute.trusted(raw,site)?.takeIf{it.querySize==0&&it.fragment==null&&it.encodedPath!="/"}
 enum class Operation { PLAYBACK, DOWNLOAD }
 fun key(site:String,operation:Operation)=when(operation){
  Operation.PLAYBACK->"provider_api_"+site
  Operation.DOWNLOAD->"provider_download_api_"+site
 }
 fun configuredEndpoint(c:Context,site:String,operation:Operation=Operation.PLAYBACK):String?=
  c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString(key(site,operation),null)
   ?.trim()?.takeIf{it.isNotBlank()}
 private fun effectiveEndpoint(c:Context,site:String,operation:Operation):String?=
  configuredEndpoint(c,site,operation)?:if(operation==Operation.DOWNLOAD)configuredEndpoint(c,site)else null
 fun hasDownloadCheck(c:Context,t:Track):Boolean {
  val site=WebPlaybackRoute.key(t.source)?:return false
  if(site=="ukrtone")return UkrToneCatalog.trackPage(t.sourcePage)!=null
  return PublicTrackStream.page(t)!=null&&effectiveEndpoint(c,site,Operation.DOWNLOAD)?.let{endpoint(it,site)!=null}==true
 }

 private fun media(t:Track,raw:String,download:Boolean=false):HttpUrl? {
  val site=WebPlaybackRoute.key(t.source)?:return null
  return WebPlaybackRoute.trusted(raw,site)?.takeIf{
   it.querySize==0&&it.fragment==null&&
    (if(download)Rules.archiveAudioName(it.encodedPath) else Rules.supportedAudio("",it.encodedPath))
  }
 }

 fun isPlayable(t:Track):Boolean=t.playbackBasis==BASIS&&PublicTrackStream.supports(t)&&media(t,t.uri)!=null
 fun canDownload(t:Track):Boolean=t.playbackBasis==BASIS&&PublicTrackStream.supports(t)&&media(t,t.downloadUrl,true)!=null
 private fun JSONObject.text(key:String)=optString(key,"").takeUnless{it=="null"}.orEmpty().trim()

 internal fun decode(t:Track,body:String):Track? {
  if(!PublicTrackStream.supports(t))return null
  val obj=JSONObject(body)
  if(obj.optInt("version",0)!=1||obj.text("source")!=t.source)return null
  val expected=PublicTrackStream.page(t)?:return null
  val actual=PublicTrackStream.page(t,obj.text("sourcePage"))?:return null
  if(expected.encodedPath.trimEnd('/')!=actual.encodedPath.trimEnd('/'))return null
  val title=obj.text("title");val singer=obj.text("singer")
  if(title.isBlank()||singer.isBlank()||!SearchFusion.exact(t,t.copy(title=title,artist=singer)))return null
  val stream=if(obj.opt("playbackAllowed")==true)media(t,obj.text("url"))?.toString().orEmpty() else ""
  val download=if(obj.opt("downloadAllowed")==true)media(t,obj.text("downloadUrl"),true)?.toString().orEmpty() else ""
  if(stream.isEmpty()&&download.isEmpty())return null
  // Only keep the original catalog metadata. Do not import arbitrary image URLs.
  return t.copy(uri=stream,downloadUrl=download,license="",licenseUrl="",playbackBasis=BASIS)
 }

 internal fun requestUrl(t:Track,configured:HttpUrl,language:String):HttpUrl {
  val site=WebPlaybackRoute.key(t.source)?:throw IOException("Неизвестный источник")
  val page=PublicTrackStream.page(t)?:throw IOException("Нет точной страницы композиции")
  require(endpoint(configured.toString(),site)!=null){"Некорректный адрес API"}
  return configured.newBuilder()
   .addQueryParameter("sourcePage",page.toString())
   .addQueryParameter("language",MusicLanguage.normalize(language))
   .build()
 }

 internal fun onlyOperation(row:Track?,operation:Operation):Track?=when(operation){
  Operation.PLAYBACK->row?.takeIf{Rules.playable(it)}?.copy(downloadUrl="")
  Operation.DOWNLOAD->row?.copy(uri="")?.takeIf{Rules.canSave(it)}
 }
 // A missing private API is not a reason to ignore a public same-track player.
 // The public inspector verifies the selected recording and explicit listening
 // link or license; it never manufactures a media URL or copies authorization.
 internal fun publicPlayback(t:Track,inspect:(Track)->PublicTrackStream.Inspection=PublicTrackStream::resolveInspection):PublicTrackStream.Inspection {
  val result=inspect(t)
  val playable=onlyOperation(result.track,Operation.PLAYBACK)
  val reason=if(t.source=="Зайцев.NET"&&playable==null&&result.reason in setOf("NO_HTML_AUDIO_SOURCE","NO_TRACK_METADATA_SCOPE","NO_CONFIRMED_NATIVE_PERMISSION","NO_SUPPORTED_SAME_PROVIDER_AUDIO"))"PROVIDER_ACCESS_REQUIRED" else result.reason
  return result.copy(track=playable,reason=reason)
 }
 fun resolveDownload(c:Context,t:Track,language:String)=inspect(c,t,language,Operation.DOWNLOAD)
 fun resolveInspection(c:Context,t:Track,language:String):PublicTrackStream.Inspection {
  val selected=if(t.source=="Z3.FM"&&PublicTrackStream.page(t)==null){
   val page=Z3Catalog.findExactPage(t)?:return PublicTrackStream.Inspection(null,"INVALID_TRACK_PAGE")
   t.copy(sourcePage=page)
  }else t
  return inspect(c,selected,language,Operation.PLAYBACK)
 }

 private fun inspect(c:Context,t:Track,language:String,operation:Operation):PublicTrackStream.Inspection {
  val site=WebPlaybackRoute.key(t.source)?:return PublicTrackStream.Inspection(null,"UNSUPPORTED_SOURCE")
  if(site=="ukrtone")return PublicTrackStream.Inspection(onlyOperation(UkrToneCatalog.resolve(t),operation),"UKRTONE_PUBLIC_PAGE")
  val raw=effectiveEndpoint(c,site,operation)
  if(raw==null){
   if(operation==Operation.DOWNLOAD)return PublicTrackStream.Inspection(null,"PROVIDER_ACCESS_REQUIRED")
   return publicPlayback(t)
  }
  val configured=endpoint(raw,site)?:throw IOException("Не подтверждён адрес сетевого адаптера")
  val request=Request.Builder().url(requestUrl(t,configured,language))
   .header("Accept","application/json")
   .header("User-Agent","MusicDay/0.5.8 (Android; independent provider adapter)").build()
  return client.newCall(request).execute().use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ API")
   val type=b.contentType()?:throw IOException("API не указал формат JSON")
   if(type.subtype!="json"&&!type.subtype.endsWith("+json"))throw IOException("API вернул не JSON")
   val input=b.source()
   if(input.request(MAX+1))throw IOException("Слишком большой ответ API")
   val row=onlyOperation(decode(t,input.readString(type.charset(Charsets.UTF_8)?:Charsets.UTF_8)),operation)
   PublicTrackStream.Inspection(row,if(row==null) { if(operation==Operation.DOWNLOAD)"PROVIDER_FILE_NOT_GRANTED" else "PROVIDER_STREAM_NOT_GRANTED" } else "PROVIDER_API_AVAILABLE")
  }
 }
}
