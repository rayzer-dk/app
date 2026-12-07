package dk.musicday.app

import java.text.Collator
import java.util.Locale
import java.net.URLEncoder

internal object RadioBrowse {
 private val russian=Locale.forLanguageTag("ru")
 private const val DOMAIN="all.api.radio-browser.info"
 private val known=listOf("de1.api.radio-browser.info","nl1.api.radio-browser.info")
 private var discovered=emptyList<String>()
 private var discoveredAt=0L
 internal fun validApiHost(raw:String):Boolean=raw.matches(Regex("[a-z][a-z0-9-]{0,30}[.]api[.]radio-browser[.]info"))&&raw!="all.api.radio-browser.info"
 @Synchronized fun apiHosts():List<String>{
  val now=System.currentTimeMillis()
  if(now-discoveredAt>15*60_000L){
   val addresses=runCatching{java.net.InetAddress.getAllByName(DOMAIN).toList().take(6)}.getOrDefault(emptyList())
   discovered=addresses.mapNotNull{address->runCatching{address.canonicalHostName.lowercase(Locale.ROOT)}.getOrNull()?.takeIf(::validApiHost)}.distinct().take(4)
   discoveredAt=now
  }
  return (discovered+known).distinct().take(5)
 }
 private val codes by lazy{Locale.getISOCountries().toSet()}
 private val popular=listOf("DK","UA","RU","DE","PL","GB","US")
 private val names by lazy{
  val collator=Collator.getInstance(russian)
  val sorted=codes.sortedWith{left,right->collator.compare(countryName(left),countryName(right))}
  listOf("")+popular+sorted.filterNot{it in popular}
 }
 fun country(value:String?)=value.orEmpty().uppercase(Locale.ROOT).takeIf{it in codes}.orEmpty()
 fun countryName(code:String):String=code.takeIf{it.isNotBlank()}?.let{
  Locale.Builder().setRegion(it).build().getDisplayCountry(russian).ifBlank{it}
 }?:"Все страны"
 fun countries(query:String):List<String>{
  val term=query.trim()
  if(term.isBlank())return names
  return names.filter{code->
   code.equals(term,ignoreCase=true)||countryName(code).contains(term,true)||
    (code.isNotBlank()&&Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH).contains(term,true))
  }
 }
 fun mode(tag:String,country:String,byName:Boolean)="radio|${this.country(country)}|${tag.takeIf{it in genres}.orEmpty()}|${if(byName)"name" else "popular"}"
 private val genres=setOf("pop","rock","jazz","electronic","classical")
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 fun arguments(q:String,mode:String,offset:Int):String{
  val parts=mode.split('|')
  val current=parts.size==4&&parts[0]=="radio"
  val region=country(if(current)parts[1] else mode.removePrefix("country:").takeIf{mode.startsWith("country:")})
  val tag=(if(current)parts[2] else mode).takeIf{it in genres}
  val byName=current&&parts[3]=="name"
  return buildString{
   append("hidebroken=true&limit=40&offset=").append(offset.coerceAtLeast(0))
   append(if(byName)"&order=name&reverse=false" else "&order=clickcount&reverse=true")
   if(q.isNotBlank())append("&name=").append(enc(q.trim().take(120)))
   if(region.isNotBlank())append("&countrycode=").append(region)
   if(tag!=null)append("&tag=").append(enc(tag))
  }
 }
}
