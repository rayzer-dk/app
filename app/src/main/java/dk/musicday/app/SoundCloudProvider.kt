package dk.musicday.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object SoundCloudProvider {
 const val LOGO="https://developers.soundcloud.com/assets/logo_white-e5225cd1b2400b0a6afb7e9db54db9c118307bc0c7e35a55cd93da98769fd57f.png"
 @Volatile private var nextRequestAt=0L
 private const val HOST="api.soundcloud.com"
 private const val ALIAS="musicday.soundcloud.oauth"
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun prefs(c:Context)=c.getSharedPreferences("soundcloud_auth",Context.MODE_PRIVATE)
 private fun key():SecretKey{
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey(ALIAS,null) as? SecretKey)?.let{return it}
  return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
   init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
  }.generateKey()
 }
 @Synchronized fun saveToken(c:Context,raw:String){
  val token=raw.trim();nextRequestAt=0L
  if(token.isEmpty()){prefs(c).edit().clear().apply();return}
  require(token.length<=4096&&token.none{it.isWhitespace()||it.isISOControl()}){"Некорректный OAuth токен"}
  val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,key())}
  val encrypted=cipher.doFinal(token.toByteArray(Charsets.UTF_8))
  prefs(c).edit().putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).putString("value",Base64.encodeToString(encrypted,Base64.NO_WRAP)).apply()
 }
 @Synchronized fun token(c:Context):String?=runCatching{
  val p=prefs(c);val iv=p.getString("iv",null)?:return@runCatching null;val v=p.getString("value",null)?:return@runCatching null
  val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))}
  String(cipher.doFinal(Base64.decode(v,Base64.NO_WRAP)),Charsets.UTF_8)
 }.getOrNull()
 fun enabled(c:Context)=prefs(c).contains("value")
 fun apiUrl(raw:String,path:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host==HOST&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.encodedPath==path}
 private fun json(c:Context,url:HttpUrl):JSONObject{
  if(android.os.SystemClock.elapsedRealtime()<nextRequestAt)throw IOException("SoundCloud: пауза после ошибки API")
  val auth=token(c)?:throw IOException("SoundCloud: требуется OAuth токен зарегистрированного приложения")
  if(url.host!=HOST||!url.isHttps)throw IOException("Недопустимый адрес API SoundCloud")
  val req=Request.Builder().url(url).header("Authorization","OAuth "+auth).header("Accept","application/json").header("User-Agent","MusicDay/0.2.5").build()
  return client.newCall(req).execute().use{r->
   if(!r.isSuccessful){val retry=AudiusNetwork.retryAfter(r.header("Retry-After"));if(r.code in setOf(401,403,429,502,503,504))nextRequestAt=android.os.SystemClock.elapsedRealtime()+maxOf(retry?:0L,if(r.code==429)60_000L else 15_000L);throw CatalogHttp(r.code,retry)}
   val b=r.body?:throw IOException("Пустой ответ SoundCloud")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Слишком большой ответ SoundCloud")
   JSONObject(input.readUtf8())
  }
 }
 private fun JSONObject.str(k:String)=optString(k,"").takeUnless{it=="null"}.orEmpty()
 fun trackKey(raw:String):String?=raw.takeIf{it.matches(Regex("soundcloud:tracks:[0-9]{1,20}"))||it.matches(Regex("[0-9]{1,20}"))}
 fun search(c:Context,q:String,cursor:String?):CatalogResult{
  val start="https://api.soundcloud.com/tracks".toHttpUrlOrNull()!!.newBuilder().addQueryParameter("q",q.take(120)).addQueryParameter("access","playable").addQueryParameter("limit","30").addQueryParameter("linked_partitioning","true").build()
  val url=if(cursor==null)start else apiUrl(cursor,"/tracks")?:throw IOException("Некорректная страница SoundCloud")
  val obj=json(c,url);val arr=obj.optJSONArray("collection")?:throw IOException("SoundCloud: нет collection")
  val rows=(0 until arr.length()).mapNotNull{i->
   val t=arr.optJSONObject(i)?:return@mapNotNull null
   if(t.str("access")!="playable"||t.str("sharing")!="public")return@mapNotNull null
   val id=trackKey(t.str("urn").ifBlank{t.str("id")})?:return@mapNotNull null
   val title=t.str("title").takeIf{it.isNotBlank()}?:return@mapNotNull null
   val uploader=t.optJSONObject("user")?.str("username")?.takeIf{it.isNotBlank()}?:return@mapNotNull null
   val page=t.str("permalink_url").toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host=="soundcloud.com"}?.toString()?:return@mapNotNull null
   val api="https://api.soundcloud.com/".toHttpUrlOrNull()!!.newBuilder().addPathSegment("tracks").addPathSegment(id).addPathSegment("streams").build().toString()
   Track("sc:"+id,title,uploader,api,"SoundCloud",t.str("artwork_url"),sourcePage=page,durationLabel=Rules.duration(t.optLong("duration",0)))
  }.distinctBy{it.id}
  val next=apiUrl(obj.str("next_href"),"/tracks")?.takeIf{it!=url}?.toString()
  return CatalogResult(rows,"","soundcloud",next)
 }
 fun isStreamEndpoint(raw:String):Boolean{
  val u=raw.toHttpUrlOrNull()?:return false
  return u.isHttps&&u.host==HOST&&u.port==443&&u.username.isEmpty()&&u.password.isEmpty()&&u.querySize==0&&u.pathSegments.size==3&&u.pathSegments[0]=="tracks"&&trackKey(u.pathSegments[1])!=null&&u.pathSegments[2]=="streams"
 }
 fun chooseStream(obj:JSONObject):String?=listOf("hls_aac_160_url","hls_aac_96_url").asSequence().map{obj.str(it)}.mapNotNull{it.toHttpUrlOrNull()}.firstOrNull{u->
  u.isHttps&&u.port==443&&u.username.isEmpty()&&u.password.isEmpty()&&(u.host=="playback.media-streaming.soundcloud.cloud"||u.host.endsWith(".sndcdn.com"))&&u.encodedPath.endsWith(".m3u8")
 }?.toString()
 fun resolve(c:Context,raw:String):String{
  if(!isStreamEndpoint(raw))throw IOException("Недопустимый адрес потока SoundCloud")
  return chooseStream(json(c,raw.toHttpUrlOrNull()!!))?:throw IOException("SoundCloud: полный AAC/HLS поток недоступен")
 }
}
