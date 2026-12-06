package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Native public provider transport. No captured URLs, no access workarounds. */
internal object PublicProviderMedia {
 private val ukrtone=setOf("ukrtone.com","www.ukrtone.com","dlapi.ukrtone.com")
 private fun secure(url:HttpUrl)=url.isHttps&&url.port==443&&url.username.isEmpty()&&url.password.isEmpty()&&url.fragment==null
 internal fun redirectAllowed(start:HttpUrl,next:HttpUrl):Boolean {
  if(!secure(start)||!secure(next))return false
  return when {
   ZaycevPublicAudio.media(start.toString())!=null -> ZaycevPublicAudio.media(next.toString())!=null
   UkrToneCatalog.playRoute(start.toString())!=null -> next.host in ukrtone&&UkrToneCatalog.playRoute(next.toString())!=null
   else -> false
  }
 }
 internal fun audioType(value:String):Boolean{
  val types=value.split(',').map{it.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)}
  return types.isNotEmpty()&&types.all{it in setOf("audio/mpeg","audio/mp3","audio/x-mp3","application/octet-stream")}
 }
 private fun build(ranged:Boolean):OkHttpClient=OkHttpClient.Builder()
  .connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
  .followRedirects(false).followSslRedirects(false)
  .addInterceptor{chain->
   val original=chain.request()
   if(!redirectAllowed(original.url,original.url))throw IOException("Недопустимый аудиоадрес")
   var current=original.newBuilder().apply{
    if(ranged&&original.header("Range")==null)header("Range","bytes=0-")
    header("Accept-Encoding","identity")
   }.build()
   val visited=mutableSetOf(current.url)
   var result:Response?=null
   for(step in 0 until 5){
    val r=try{chain.proceed(current)}catch(e:IOException){
     // Never log path, query, temporary URL, credentials or response body.
     android.util.Log.w("SonoraProvider","network host="+current.url.host+" type="+e.javaClass.simpleName)
     throw e
    }
    android.util.Log.d("SonoraProvider","media host="+current.url.host+" status="+r.code)
    if(r.code in setOf(301,302,303,307,308)){
     val next=r.use{it.header("Location")?.let(current.url::resolve)}
     if(next==null||!redirectAllowed(original.url,next)||!visited.add(next)){
      android.util.Log.w("SonoraProvider","redirect refused host="+(next?.host?:"missing"))
      throw IOException("Недопустимое перенаправление аудио")
     }
     current=current.newBuilder().url(next).build()
    }else{
     if(r.isSuccessful&&!audioType(r.headers.values("Content-Type").joinToString(","))){
      r.close();throw IOException("Источник вернул не аудио")
     }
     result=r;break
    }
   }
   result?:throw IOException("Слишком много перенаправлений аудио")
  }.build()
 val client=build(true)
 val downloadClient=build(false)
}
