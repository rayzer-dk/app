package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Native player transport for explicit public provider playback routes.
 * No preflight consumes a temporary URL. Validate each HTTPS redirect and
 * retain the player's range request. HTTP access denials are not retried. */
internal object PublicProviderMedia {
 private val zaycev=setOf("dl.zaycev.net","zaycev.cdn.zerocdn.com","zaycev.midgard.zerocdn.com")
 private val ukrtone=setOf("ukrtone.com","www.ukrtone.com","dlapi.ukrtone.com")
 internal fun hosts(url:HttpUrl):Set<String> = when {
  ZaycevPublicAudio.media(url.toString())!=null -> zaycev
  UkrToneCatalog.playRoute(url.toString())!=null -> ukrtone
  else -> emptySet()
 }
 private fun allowed(url:HttpUrl,hosts:Set<String>):Boolean =
  url.isHttps&&url.port==443&&url.host in hosts&&url.username.isEmpty()&&url.password.isEmpty()&&url.fragment==null
 internal fun audioType(value:String):Boolean{
  val types=value.split(',').map{it.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)}
  return types.isNotEmpty()&&types.all{it in setOf("audio/mpeg","audio/mp3","audio/x-mp3","application/octet-stream")}
 }
 val client:OkHttpClient=OkHttpClient.Builder()
  .connectTimeout(8,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
  .followRedirects(false).followSslRedirects(false)
  .addInterceptor{chain->
   val original=chain.request()
   val hosts=hosts(original.url)
   if(!allowed(original.url,hosts))throw IOException("Недопустимый аудиоадрес")
   var current=original.newBuilder().apply{
    if(original.header("Range")==null)header("Range","bytes=0-")
   }.build()
   val visited=mutableSetOf(current.url)
   var result:Response?=null
   for(step in 0 until 5){
    val r=chain.proceed(current)
    if(r.code in setOf(301,302,303,307,308)){
     val next=r.use{CatalogRedirect.target(current.url,it.header("Location"),hosts)}
     if(next==null||!allowed(next,hosts)||!visited.add(next))throw IOException("Недопустимое перенаправление аудио")
     current=current.newBuilder().url(next).build()
    }else{
     // Preserve 401/403/429 and other server statuses for Media3.
     if(r.isSuccessful&&!audioType(r.headers.values("Content-Type").joinToString(","))){
      r.close();throw IOException("Источник вернул не аудио")
     }
     result=r;break
    }
   }
   result?:throw IOException("Слишком много перенаправлений аудио")
  }.build()
}
