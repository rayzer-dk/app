package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

internal object CatalogRedirect {
 fun target(from:HttpUrl,location:String?,hosts:Set<String>):HttpUrl?=
  location?.let{from.resolve(it)}?.takeIf{it.isHttps&&it.port==443&&it.host in hosts&&it.username.isEmpty()&&it.password.isEmpty()}
 fun execute(client:OkHttpClient,request:Request,hosts:Set<String>):Response{
  var current=request
  val visited=mutableSetOf(current.url)
  repeat(5){
   val response=client.newCall(current).execute()
   if(response.code !in setOf(301,302,303,307,308))return response
   val next=response.use{target(current.url,it.header("Location"),hosts)}
     ?:throw IOException("Перенаправление за пределы разрешённого источника")
   if(!visited.add(next))throw IOException("Циклическое перенаправление")
   current=current.newBuilder().url(next).build()
  }
  throw IOException("Слишком много перенаправлений")
 }
}
