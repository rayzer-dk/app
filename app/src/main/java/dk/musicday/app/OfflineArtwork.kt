package dk.musicday.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Bounded optional artwork work. An image failure never rejects a valid download. */
internal object OfflineArtwork {
 private const val MAX=2_000_000L
 private fun publicAddress(a:InetAddress):Boolean{
  val b=a.address
  if(a.isAnyLocalAddress||a.isLoopbackAddress||a.isLinkLocalAddress||a.isSiteLocalAddress||a.isMulticastAddress)return false
  if(b.size==4){
   val x=b[0].toInt() and 255;val y=b[1].toInt() and 255
   return x!=0&&x<224&&!(x==100&&y in 64..127)&&!(x==169&&y==254)&&!(x==198&&y in 18..19)
  }
  return b.size==16&&(b[0].toInt() and 0xe0)==0x20
 }
 private val client by lazy{
  OkHttpClient.Builder().connectTimeout(3,TimeUnit.SECONDS).readTimeout(3,TimeUnit.SECONDS)
   .callTimeout(5,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
   .dns(object:Dns{
    override fun lookup(hostname:String):List<InetAddress>{
     val addresses=Dns.SYSTEM.lookup(hostname)
     if(addresses.isEmpty()||addresses.any{!publicAddress(it)})throw UnknownHostException("Non-public artwork host")
     return addresses
    }
   }).build()
 }
 internal data class Metadata(val mime:String="",val album:String="",val title:String="",val artist:String="",val picture:ByteArray?=null)
 fun read(c:Context,uri:Uri):Metadata{
  val retriever=MediaMetadataRetriever()
  return try{
   retriever.setDataSource(c,uri)
   fun get(key:Int)=retriever.extractMetadata(key).orEmpty().take(500)
   Metadata(get(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),get(MediaMetadataRetriever.METADATA_KEY_ALBUM),
    get(MediaMetadataRetriever.METADATA_KEY_TITLE),get(MediaMetadataRetriever.METADATA_KEY_ARTIST),
    retriever.embeddedPicture?.takeIf{it.size<=MAX})
  }catch(_:Exception){Metadata()}finally{runCatching{retriever.release()}}
 }
 fun jpeg(raw:ByteArray):ByteArray?{
  if(raw.isEmpty()||raw.size>MAX)return null
  return runCatching{
   val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
   BitmapFactory.decodeByteArray(raw,0,raw.size,bounds)
   val w=bounds.outWidth;val h=bounds.outHeight
   require(w>0&&h>0&&w.toLong()*h<=100_000_000L)
   var sample=1
   while(maxOf(w,h)/sample>1000)sample*=2
   val bitmap=BitmapFactory.decodeByteArray(raw,0,raw.size,BitmapFactory.Options().apply{inSampleSize=sample})?:return null
   try{
    val scale=minOf(1.0,500.0/maxOf(bitmap.width,bitmap.height))
    val resized=if(scale<1.0)Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt().coerceAtLeast(1),(bitmap.height*scale).toInt().coerceAtLeast(1),true)else bitmap
    try{
     val out=ByteArrayOutputStream()
     check(resized.compress(Bitmap.CompressFormat.JPEG,82,out))
     out.toByteArray().takeIf{it.size in 1..512*1024}
    }finally{if(resized!==bitmap)resized.recycle()}
   }finally{bitmap.recycle()}
  }.getOrNull()
 }
 fun remote(raw:String):ByteArray?=runCatching{
  val url=raw.takeIf{it.length<=4096}?.toHttpUrlOrNull()?.takeIf{
   it.isHttps&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null&&it.host.contains('.')
  }?:return null
  val request=Request.Builder().url(url).header("Accept","image/jpeg,image/png,image/webp").build()
  client.newCall(request).execute().use{response->
   if(!response.isSuccessful)return null
   val body=response.body?:return null
   if(body.contentType()?.type!="image"||body.contentLength()>MAX)return null
   val input=body.source()
   if(input.request(MAX+1))return null
   jpeg(input.readByteArray())
  }
 }.getOrNull()
 fun localUri(c:Context,cover:ByteArray):String?=runCatching{
  val hash=MessageDigest.getInstance("SHA-256").digest(cover).joinToString(""){"%02x".format(it)}
  val dir=File(c.filesDir,"covers");check(dir.isDirectory||dir.mkdirs())
  val file=File(dir,hash+".jpg")
  if(!file.isFile||file.length()!=cover.size.toLong()){
   val tmp=File.createTempFile("cover-",".tmp",dir)
   try{tmp.writeBytes(cover);check(tmp.renameTo(file)||file.isFile)}finally{tmp.delete()}
  }
  FileProvider.getUriForFile(c,c.packageName+".provider.audio",file).toString()
 }.getOrNull()
 fun isLocal(raw:String)=raw.startsWith("content://dk.musicday.app.provider.audio/covers/")
 // Called on the library worker, never from row binding or the playback thread.
 private val attempted=object:LinkedHashMap<String,Unit>(128,0.75f,true){
  override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Unit>?)=size>1024
 }
 fun restoreEmbedded(c:Context,rows:List<Track>,dao:LibraryDao):List<Track>{
  var budget=12
  return rows.map{row->
   if(Thread.currentThread().isInterrupted||budget<=0||!row.local||isLocal(row.artwork))return@map row
   val key=row.id+"|"+row.uri
   val unseen=synchronized(attempted){if(attempted.containsKey(key))false else{attempted[key]=Unit;true}}
   if(!unseen)return@map row
   budget--
   val meta=read(c,Uri.parse(row.uri))
   val cover=meta.picture?.let(::jpeg)?.let{localUri(c,it)}?:return@map row
   dao.updateArtwork(row.id,row.artwork,cover)
   row.copy(artwork=cover)
  }
 }
}
