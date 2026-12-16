package dk.musicday.app

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Optional release artwork metadata only. Never resolves or downloads audio. */
internal object Z3ReleaseArtwork {
 private val uuid=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
 private val client=OkHttpClient.Builder().connectTimeout(4,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS)
  .callTimeout(7,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private const val AGENT="Sonora/1.1.2 (https://github.com/rayzer-dk/app)"
 private var nextRequest=0L
 private var pausedUntil=0L
 fun validUrl(raw:String):Boolean{
  val url=raw.toHttpUrlOrNull()?:return false
  return url.isHttps&&url.host=="coverartarchive.org"&&url.port==443&&url.username.isEmpty()&&url.password.isEmpty()&&
   url.querySize==0&&url.fragment==null&&Regex("/release/"+uuid.pattern+"/front-250").matches(url.encodedPath)
 }
 private fun norm(s:String)=SearchFusion.normalize(s)
 private fun escaped(s:String)=s.replace("\\","\\\\").replace("\"","\\\"")
 private fun seconds(label:String):Long?{
  val p=label.split(':');if(p.size!=2)return null
  return (p[0].toLongOrNull()?:return null)*60+(p[1].toLongOrNull()?:return null)
 }
 internal fun matchingReleases(t:Track,json:String):List<String>{
  val rows=JSONObject(json).optJSONArray("recordings")?:return emptyList()
  val matches=linkedMapOf<String,MutableSet<String>>()
  for(i in 0 until minOf(rows.length(),25)){
   val recording=rows.optJSONObject(i)?:continue
   if(norm(recording.optString("title"))!=norm(t.title))continue
   val credits=recording.optJSONArray("artist-credit")?:continue
   val artist=buildString{for(j in 0 until credits.length()){
    val a=credits.optJSONObject(j)?:continue
    append(a.optString("name",a.optJSONObject("artist")?.optString("name").orEmpty()))
    append(a.optString("joinphrase"))
   }}
   if(norm(artist)!=norm(t.artist))continue
   val duration=seconds(t.durationLabel);val length=recording.optLong("length",0L)
   if(duration!=null&&length>0L&&kotlin.math.abs(length-duration*1000L)>4000L)continue
   val id=recording.optString("id");if(!uuid.matches(id))continue
   val releases=recording.optJSONArray("releases")?:continue
   val ids=matches.getOrPut(id){linkedSetOf()}
   for(j in 0 until releases.length()){
    val release=releases.optJSONObject(j)?:continue
    if(release.optString("status")!="Official")continue
    if(norm(release.optString("title"))!=norm(t.title))continue
    val releaseId=release.optString("id");if(uuid.matches(releaseId))ids.add(releaseId)
   }
  }
  if(matches.size!=1)return emptyList()
  return matches.values.single().take(3)
 }
 @Synchronized fun resolve(t:Track):String{
  if(t.source!="Z3.FM"||t.artist.isBlank()||t.title.isBlank()||Thread.currentThread().isInterrupted)return ""
  val now=System.nanoTime()
  if(now<pausedUntil)return ""
  val delay=nextRequest-now
  if(delay>0)Thread.sleep(TimeUnit.NANOSECONDS.toMillis(delay)+1)
  nextRequest=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(1100)
  val query="recording:\""+escaped(t.title.take(150))+"\" AND artist:\""+escaped(t.artist.take(150))+"\""
  val url="https://musicbrainz.org/ws/2/recording".toHttpUrlOrNull()!!.newBuilder()
   .addQueryParameter("query",query).addQueryParameter("fmt","json").addQueryParameter("limit","15").build()
  val json=client.newCall(Request.Builder().url(url).header("User-Agent",AGENT).header("Accept","application/json").build()).execute().use{r->
   if(r.code==429||r.code==503){pausedUntil=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);return ""}
   if(!r.isSuccessful)return ""
   val body=r.body?:return ""
   val input=body.source();if(input.request(1_000_001L))return ""
   input.readUtf8()
  }
  for(id in matchingReleases(t,json)){
   val cover="https://coverartarchive.org/release/$id/front-250"
   val available=client.newCall(Request.Builder().url(cover).header("User-Agent",AGENT).head().build()).execute().use{r->
    if(r.code==429||r.code==503){pausedUntil=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);return ""}
    if(r.isSuccessful)r.header("Content-Type").orEmpty().startsWith("image/")
    else if(r.code in setOf(301,302,303,307,308)){
     val redirect=r.header("Location")?.let{r.request.url.resolve(it)}
     redirect!=null&&redirect.isHttps&&redirect.port==443&&redirect.username.isEmpty()&&redirect.password.isEmpty()&&
      (redirect.host=="archive.org"||redirect.host.endsWith(".archive.org"))
    } else false
   }
   if(available)return cover
  }
  return ""
 }
}
