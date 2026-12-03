package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object WebPlaybackRoute {
 fun key(source:String):String?=when(source){"UKRtone"->"ukrtone";"Z3.FM"->"z3";"Зайцев.NET"->"zaycev";else->null}
 fun domain(site:String):String?=when(site){"ukrtone"->"ukrtone.com";"z3"->"z3.fm";"zaycev"->"zaycev.net";"jamendo"->"jamendo.com";else->null}
 fun trusted(raw:String,site:String):HttpUrl?{
  val domain=domain(site)?:return null
  return raw.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&(it.host==domain||it.host.endsWith("."+domain))}
 }
 fun home(site:String):String?=when(site){"ukrtone"->"https://ukrtone.com/ukrainska-muzyka/";"z3"->"https://m.z3.fm/";"zaycev"->"https://zaycev.net/";"jamendo"->"https://www.jamendo.com/";else->null}
 fun trackPage(t:Track):String?{
  val site=key(t.source)?:return null
  val url=trusted(t.sourcePage,site)
  if(url!=null&&url.querySize==0&&url.fragment==null&&when(site){"ukrtone"->UkrToneCatalog.trackPage(url.toString())!=null;"z3"->url.encodedPath.matches(Regex("/song/[0-9]+/?")); "zaycev"->url.encodedPath.matches(Regex("/pages/[0-9]+/[0-9]+\\.shtml"));else->false})return url.toString()
  // Z3's public search page, not an extracted playback endpoint.
  if(site=="z3"){
   val q=listOf(t.artist,t.title).filter{it.isNotBlank()}.joinToString(" ").take(120)
   return q.takeIf{it.isNotBlank()}?.let{Z3Catalog.initial(it,"all")}
  }
  return null
 }
}
