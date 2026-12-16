package dk.musicday.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class Z3Entry(val id:String,val title:String,val artist:String,val duration:String,val page:String,val stream:String="",val licenseUrl:String="",val artwork:String="")
internal data class Z3Page(val entries:List<Z3Entry>,val next:String?)

internal object Z3Catalog {
 private const val BASE="https://z3.fm/"
 internal class LayoutChanged(message:String):IOException(message)
 private val songPath=Regex("/song/[0-9]+/?")
 private val artistPath=Regex("/artist/[0-9]+/?")
 private val timePattern=Regex("(?<![0-9])[0-9]{1,3}:[0-5][0-9](?![0-9])")
 private fun trackLink(a:Element)=site(a.absUrl("href"))?.takeIf{it.encodedPath.matches(songPath)&&it.querySize==0}
 private fun artistLink(a:Element)=site(a.absUrl("href"))?.takeIf{it.encodedPath.matches(artistPath)}
 private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private fun site(raw:String):HttpUrl?=raw.toHttpUrlOrNull()?.takeIf{it.isHttps&&it.host in setOf("z3.fm","m.z3.fm","www.z3.fm")&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()}
 private fun listUrl(raw:String):HttpUrl?=site(raw)?.takeIf{it.encodedPath in setOf("/","/new","/new/","/mp3/search","/mp3/search/")&&it.queryParameterNames.all{key->key in setOf("keywords","page","sort")}&&(it.queryParameter("page")?.let{value->value.toIntOrNull()?:0}?:1) in 1..100}
 private val failedImages=object:LinkedHashMap<String,Long>(64,0.75f,true){
  override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Long>?)=size>512
 }
 internal fun rejectArtwork(raw:String){
  val url=knownArtwork(raw)?:return
  synchronized(failedImages){failedImages[url]=System.nanoTime()+TimeUnit.MINUTES.toNanos(2)}
 }
 internal fun artworkUrl(raw:String):String? {
  val url=raw.trim().let{if(it.startsWith("//"))"https:$it" else it}.toHttpUrlOrNull()?:return null
  val u=if(!url.isHttps&&url.scheme=="http"&&url.port==80)url.newBuilder().scheme("https").port(443).build() else url
  if(!u.isHttps||u.port!=443||u.username.isNotEmpty()||u.password.isNotEmpty()||u.fragment!=null||
    !(u.host=="z3.fm"||u.host.endsWith(".z3.fm")))return null
  val path=u.encodedPath.lowercase(java.util.Locale.ROOT)
  if(Regex("(?:^|[/_.-])(?:grey|gray|placeholder|no[-_]?image|no[-_]?cover|default|blank|spacer|loading|logo|avatar)(?:[/_.-]|$)").containsMatchIn(path))return null
  val image=path.substringAfterLast('.', "") in setOf("jpg","jpeg","png","webp","avif","gif")||
   Regex("(?:^|/)(?:images?|covers?|artwork|thumbs?|thumbnails?|img|photos?)(?:/|$)").containsMatchIn(path)&&!path.endsWith("/")
  val value=u.toString()
  val blocked=synchronized(failedImages){val until=failedImages[value]?:0L;if(until!=0L&&System.nanoTime()-until>=0L){failedImages.remove(value);false}else until!=0L}
  return value.takeIf{image&&!blocked}
 }
 private fun resolveArtworkUrl(element:Element,raw:String):String? {
  if(raw.isBlank()||raw.startsWith("data:",true)||raw.startsWith("javascript:",true))return null
  return artworkUrl(element.baseUri().toHttpUrlOrNull()?.resolve(raw.trim())?.toString().orEmpty())
 }
 private fun imageCandidates(img:Element):Sequence<String> = sequence {
  for(attr in listOf("data-src","data-lazy-src","data-original","data-image","data-cover","data-url","data-lazy","data-original-src","data-srcset","srcset","src")){
   val value=img.attr(attr)
   if(attr.endsWith("srcset"))for(part in value.split(','))yield(part.trim().substringBefore(' '))
   else yield(value)
  }
  for(match in Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""",RegexOption.IGNORE_CASE).findAll(img.attr("style")))yield(match.groupValues[1])
 }.mapNotNull{resolveArtworkUrl(img,it)}
 private fun artwork(row:Element):String {
  val nodes=row.select("img, picture source, [data-cover], [data-image], [style*=background]").toList()
  val ordered=nodes.sortedByDescending{e->val labels=(e.className()+" "+e.parent()?.className().orEmpty()).lowercase(java.util.Locale.ROOT); if(labels.contains("song-img")||labels.contains("cover")||labels.contains("artwork")||labels.contains("tracks-img"))1 else 0}
  return ordered.asSequence().flatMap{imageCandidates(it)}.firstOrNull().orEmpty()
 }
 private fun songIdentity(page:String):String?=site(page)?.takeIf{it.querySize==0&&songPath.matches(it.encodedPath)}?.encodedPath?.trimEnd('/')
 internal fun knownArtwork(raw:String):String?{
  val url=artworkUrl(raw)?:raw.takeIf{Z3ReleaseArtwork.validUrl(it)||OfflineArtwork.isLocal(it)}?:return null
  return synchronized(failedImages){
   val until=failedImages[url]?:0L
   if(until!=0L&&System.nanoTime()-until<0L)null else{if(until!=0L)failedImages.remove(url);url}
  }
 }
 internal fun sameArtworkTrack(current:Track,old:Track):Boolean{
  if(current.source!="Z3.FM"||old.source!=current.source||knownArtwork(old.artwork)==null)return false
  val a=songIdentity(current.sourcePage);val b=songIdentity(old.sourcePage)
  if(a!=null&&b!=null)return a==b
  return SearchFusion.exact(current,old)&&current.durationLabel.isNotBlank()&&current.durationLabel==old.durationLabel
 }
 private val artworkCache=object:LinkedHashMap<String,Track>(256,0.75f,true){
  override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Track>?)=size>2048
 }
 private fun coverKey(t:Track)=songIdentity(t.sourcePage)?.let{"page:"+it}?:("track:"+t.id+":"+t.durationLabel)
 internal fun artworkSnapshot():List<Track> = synchronized(artworkCache){artworkCache.values.filter{knownArtwork(it.artwork)!=null}.toList()}
 internal fun reuseArtwork(rows:List<Track>):List<Track> = synchronized(artworkCache){
  // Index all available covers before resolving missing ones, independent of row order.
  for(row in rows){
   if(row.source!="Z3.FM")continue
   val art=knownArtwork(row.artwork)?:continue
   artworkCache[coverKey(row)]=row.copy(artwork=art)
  }
  rows.map{row->
   if(row.source!="Z3.FM")row else{
    val clean=row.copy(artwork=knownArtwork(row.artwork).orEmpty())
    if(clean.artwork.isNotBlank())clean else{
     val direct=artworkCache[coverKey(clean)]?.takeIf{sameArtworkTrack(clean,it)}
     val matching=if(direct==null)artworkCache.values.filter{sameArtworkTrack(clean,it)} else emptyList()
     val unambiguous=matching.takeIf{matches->matches.mapNotNull{songIdentity(it.sourcePage)}.distinct().size<=1&&matches.map{it.artwork}.distinct().size==1}?.firstOrNull()
     val old=direct?:unambiguous
     if(old!=null)clean.copy(artwork=old.artwork)else clean
    }
   }
  }
 }
 private fun normalize(raw:String):String=raw.trim().replace(Regex("\\s+")," ")
 internal fun cleanTitle(raw:String,artist:String):String{
  val title=normalize(raw);val name=normalize(artist)
  if(name.isBlank()||title.length<=name.length)return title
  val suffix=" "+name
  return if(title.endsWith(suffix,true))title.dropLast(suffix.length).trimEnd(' ','–','—','-').ifBlank{title} else title
 }
 internal fun id(title:String,artist:String):String="z3:"+MessageDigest.getInstance("SHA-256").digest((normalize(artist).lowercase(java.util.Locale.ROOT)+"\u001f"+normalize(title).lowercase(java.util.Locale.ROOT)).toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
 internal fun initial(query:String,mode:String):String{
  val q=query.trim().take(120).ifBlank{when(mode){"uk"->"Українська музика";"ru"->"Русская музыка";"international"->"international music";"classic","classical"->"classical";"all","new"->"";else->mode}}
  val base=BASE.toHttpUrlOrNull()!!.newBuilder()
  return when{q.isNotBlank()->base.addPathSegments("mp3/search").addQueryParameter("keywords",q).build().toString();mode=="new"->base.addPathSegment("new").build().toString();else->base.addQueryParameter("sort","views").build().toString()}
 }
 internal fun next(doc:Document,current:HttpUrl):String?{
  val page=current.queryParameter("page")?.toIntOrNull()?:1
  if(page>=100)return null
  val linked=doc.select("a[href], link[rel=next][href]").asSequence()
   .mapNotNull{a->listUrl(a.absUrl("href"))}
   .firstOrNull{u->u.encodedPath.trimEnd('/')==current.encodedPath.trimEnd('/')&&u.queryParameter("keywords")==current.queryParameter("keywords")&&u.queryParameter("sort")==current.queryParameter("sort")&&u.queryParameter("page")?.toIntOrNull()==page+1}?.toString()
  if(linked!=null)return linked
  if(current.host=="m.z3.fm"&&doc.select("a[href]").count{trackLink(it)!=null}>=50&&doc.select("a,button,span,div").any{it.ownText().trim().equals("Еще",true)||it.ownText().trim().equals("Ещё",true)})return current.newBuilder().setQueryParameter("page",(page+1).toString()).build().toString()
  return null
 }
 private fun label(a:Element):String{
  val skip=setOf("скачать","слушать","подробнее","play","download")
  return sequenceOf(a.text(),a.attr("title"),a.attr("aria-label"),a.attr("data-title"),a.attr("data-name"),a.selectFirst("img[alt]")?.attr("alt").orEmpty())
   .map{normalize(it).take(300)}.firstOrNull{it.isNotBlank()&&it.lowercase(java.util.Locale.ROOT) !in skip} .orEmpty()
 }
 private fun mobileRows(doc:Document):List<Z3Entry>{
  return doc.select("li.tracks-item").asSequence().take(200).mapNotNull{row->
   val description=row.selectFirst(".tracks-description")?:return@mapNotNull null
   val songs=description.select("a[href]").filter{trackLink(it)!=null}
   val artists=description.select("a[href]").filter{artistLink(it)!=null}
   val page=songs.mapNotNull{trackLink(it)}.distinct().singleOrNull()?:return@mapNotNull null
   if(artists.mapNotNull{artistLink(it)}.distinct().size!=1)return@mapNotNull null
   fun field(links:List<Element>,selector:String):String=links.asSequence().map{label(it)}.firstOrNull{it.isNotBlank()}
    ?:row.select(selector).asSequence().map{label(it)}.firstOrNull{it.isNotBlank()}.orEmpty()
   val title=field(songs,".tracks-name,.tracks-title,.track-name,.track-title,[itemprop=name],[class*=track-name],[class*=track-title]")
   val artist=field(artists,".tracks-artist,.tracks-author,.tracks-performer,.track-artist,[itemprop=byArtist],[class*=artist],[class*=performer],[class*=author]")
   if(title.isBlank()||artist.isBlank()||title==artist)return@mapNotNull null
   val duration=timePattern.find(row.text())?.value.orEmpty()
   val art=artwork(row)
   Z3Entry(id(title,artist),title,artist,duration,page.toString(),artwork=art)
  }.distinctBy{it.id}.toList()
 }
 private fun fallbackRows(doc:Document):List<Z3Entry>{
  return doc.select("a[href]").asSequence().take(5000).mapNotNull{a->
   val page=trackLink(a)?:return@mapNotNull null
   val row=generateSequence(a.parent()){it.parent()}.take(10).firstOrNull{e->
    if(e.text().length>1800)return@firstOrNull false
    val links=e.select("a[href]")
    val trackIds=links.mapNotNull{trackLink(it)?.encodedPath?.trimEnd('/')}.distinct()
    trackIds.size==1&&links.any{artistLink(it)!=null}
   }?:return@mapNotNull null
   val artistLinks=row.select("a[href]").filter{artistLink(it)!=null}
   if(artistLinks.mapNotNull{artistLink(it)?.encodedPath?.trimEnd('/')}.distinct().size!=1)return@mapNotNull null
   var artist=artistLinks.asSequence().map{label(it)}.firstOrNull{it.isNotBlank()}.orEmpty()
   var title=row.select("a[href]").filter{trackLink(it)?.encodedPath?.trimEnd('/')==page.encodedPath.trimEnd('/')}.asSequence().map{label(it)}.firstOrNull{it.isNotBlank()}.orEmpty()
   // Some mobile SEO links are empty. Their own track card carries the
   // public labels on named descendants or an artwork description.
   if(artist.isBlank())artist=row.select("[itemprop=byArtist], [itemprop=artist], [class*=artist], [class*=performer], [class*=singer]").asSequence().map{label(it)}.firstOrNull{it.isNotBlank()}.orEmpty()
   if(title.isBlank())title=row.select("[itemprop=name], [class*=song-name], [class*=track-name], [class*=track-title], [class*=song-title]").asSequence().map{label(it)}.firstOrNull{it.isNotBlank()&&it!=artist}.orEmpty()
   if(title.isBlank()||artist.isBlank()){
    val pair=row.select("img").asSequence().flatMap{sequenceOf(it.attr("alt"),it.attr("title"),it.attr("data-alt"))}
     .mapNotNull{raw->normalize(raw).split(Regex("\\s+[—–-]\\s+"),limit=2).takeIf{it.size==2&&it.all{part->part.isNotBlank()}}}
     .firstOrNull{parts->(artist.isBlank()||parts[0].equals(artist,true))&&(title.isBlank()||parts[1].equals(title,true))}
    if(pair!=null){if(artist.isBlank())artist=pair[0];if(title.isBlank())title=pair[1]}
   }
   if(title.isBlank()||artist.isBlank()){
    val time=timePattern.find(row.text())?.value.orEmpty()
    val candidates=row.select("a,span,b,strong,div").asSequence().filter{it.childrenSize()==0}.map{normalize(it.text())}.filter{it.isNotBlank()&&it!=time&&it.length<=300&&it.lowercase(java.util.Locale.ROOT) !in setOf("слушать","скачать","подробнее")}.distinct().toList()
    // Never infer an artist/title from an arbitrary adjacent row.
    // Use a single unresolved text field only when its counterpart is known.
    if(title.isBlank()&&artist.isNotBlank())title=candidates.filterNot{it.equals(artist,true)}.singleOrNull().orEmpty()
    if(artist.isBlank()&&title.isNotBlank())artist=candidates.filterNot{it.equals(title,true)}.singleOrNull().orEmpty()
   }
   if(artist.isBlank()||title.isBlank()||artist==title)return@mapNotNull null
   val duration=timePattern.find(row.text())?.value.orEmpty()
   val art=artwork(row)
   Z3Entry(id(title,artist),title,artist,duration,page.toString(),artwork=art)
  }.distinctBy{it.id}.take(200).toList()
 }
 internal fun parse(html:String,url:String):Z3Page {
  val current=listUrl(url)?:throw IOException("Недопустимый адрес каталога")
  val doc=Jsoup.parse(html,current.toString())
  val primary=doc.select(".song, .song-xl").mapNotNull{row->
   val title=normalize(row.selectFirst(".song-name")?.text().orEmpty()).take(300)
   val artist=normalize(row.selectFirst(".song-artist")?.text().orEmpty()).take(300)
   if(title.isBlank()||artist.isBlank())return@mapNotNull null
   val duration=row.selectFirst(".song-time")?.text().orEmpty().trim().takeIf{it.matches(Regex("[0-9]{1,3}:[0-5][0-9]"))}.orEmpty()
   val linked=row.select(".song-name a[href], a.song-name[href], a[href]").asSequence()
    .mapNotNull{site(it.absUrl("href"))}.filter{songPath.matches(it.encodedPath)&&it.querySize==0&&it.fragment==null}
    .distinctBy{it.encodedPath.trimEnd('/')}.toList()
   // The original Z3 catalog uses the numeric data-play ID on each song row.
   // Preserve it as recording identity when no public song link is present.
   // The resulting song page must still confirm the same title/artist before audio resolution.
   val playId=row.attr("data-play").takeIf{it.matches(Regex("[0-9]{1,14}"))&&
    row.hasClass("song")&&row.hasClass("song-xl")&&generateSequence(row){it.parent()}.none{
     it.hasAttr("hidden")||it.hasAttr("disabled")||it.attr("aria-hidden").equals("true",true)||
      it.attr("style").replace(Regex("\\s+"),"").contains("display:none",true)
    }}
   val page=when{
    linked.size>1->current.toString()
    linked.size==1&&playId!=null&&linked[0].encodedPath.trimEnd('/')!="/song/$playId"->current.toString()
    linked.size==1->linked[0].toString()
    playId!=null->current.newBuilder().encodedPath("/song/$playId").query(null).fragment(null).build().toString()
    else->current.toString()
   }
   // Only explicit open-license declarations associated with this row and a standard public audio element.
   // Do not inspect player scripts, tokens, private endpoints, download buttons or challenge pages.
   val license=row.select("a[rel~=license][href]").map{it.absUrl("href")}.firstOrNull{u->u.startsWith("https://creativecommons.org/")&&Rules.archiveLicense(u)!=null}.orEmpty()
   val media=if(license.isNotBlank())row.selectFirst("audio[src], audio source[src]")?.absUrl("src").orEmpty() else ""
   val stream=site(media)?.takeIf{Rules.supportedAudio("",it.toString())}?.toString().orEmpty()
   val art=artwork(row)
   Z3Entry(id(title,artist),title,artist,duration,page,stream,license.takeIf{stream.isNotBlank()}.orEmpty(),art)
  }.take(200)
  val mobile=doc.select("img[alt]").asSequence().take(1000).mapNotNull{img->
   val parts=img.attr("alt").split(" — ",limit=2);if(parts.size!=2)return@mapNotNull null
   val artist=normalize(parts[0]).take(300);val title=normalize(parts[1]).take(300)
   if(artist.isBlank()||title.isBlank()||artist==title)return@mapNotNull null
   val row=generateSequence(img.parent()){it.parent()}.take(7).firstOrNull{e->
    val txt=e.text()
    val times=timePattern.findAll(txt).take(2).count()
    txt.length<=1000&&txt.contains(artist,true)&&txt.contains(title,true)&&times==1&&
     e.select("a[href]").mapNotNull{trackLink(it)?.encodedPath?.trimEnd('/')}.distinct().size<=1
   }?:return@mapNotNull null
   val duration=timePattern.find(row.text())?.value.orEmpty()
   val page=row.select("a[href]").mapNotNull{trackLink(it)}.firstOrNull()?.toString()?:initial("$artist $title".take(120),"all")
   val art=imageCandidates(img).firstOrNull().orEmpty()
   Z3Entry(id(title,artist),title,artist,duration,page,artwork=art)
  }.take(200).toList()
  val candidates=(primary+mobileRows(doc)+fallbackRows(doc)+mobile).map{it.copy(title=cleanTitle(it.title,it.artist))}
  // Keep the exact song page when a duplicate was first seen on a list page.
  val rows=candidates.groupBy{id(it.title,it.artist)}.values.map{group->
   val exact=group.filter{e->site(e.page)?.let{it.querySize==0&&it.fragment==null&&songPath.matches(it.encodedPath)}==true}
   val paths=exact.map{site(it.page)!!.encodedPath.trimEnd('/')}.distinct()
   val selected=if(paths.size==1)exact.firstOrNull{it.stream.isNotBlank()}?:exact.first()
   else if(paths.size>1)group.first().copy(page=current.toString(),stream="",licenseUrl="")
   else group.first()
   val cover=if(paths.size==1)exact.firstOrNull{it.artwork.isNotBlank()}?.artwork
     ?:group.firstOrNull{it.artwork.isNotBlank()&&it.duration.isNotBlank()&&it.duration==selected.duration}?.artwork
    else if(paths.isEmpty())group.firstOrNull{it.artwork.isNotBlank()&&it.duration.isNotBlank()&&it.duration==selected.duration}?.artwork else null
   selected.copy(artwork=selected.artwork.ifBlank{cover.orEmpty()})
  }.take(200)
  if(rows.isEmpty()&&!doc.text().contains("не найдено",true)&&!doc.text().contains("нет результатов",true)&&!doc.text().contains("ничего не найдено",true))throw LayoutChanged("Каталог не распознан: сайт изменил разметку или не предоставил список песен")
  return Z3Page(rows,next(doc,current))
 }
 // A catalog-only row can be upgraded on demand through public search,
 // but only when one exact artist/title and one distinct recording path match.
 internal fun exactPage(t:Track,entries:List<Z3Entry>):String? {
  val matches=entries.filter{SearchFusion.exact(t,t.copy(title=it.title,artist=it.artist))}
   .mapNotNull{site(it.page)?.takeIf{u->u.querySize==0&&u.fragment==null&&songPath.matches(u.encodedPath)}}
  return matches.groupBy{it.encodedPath.trimEnd('/')}.values.singleOrNull()?.firstOrNull()?.toString()
 }
 fun findExactPage(t:Track):String? {
  if(t.source!="Z3.FM"||t.artist.isBlank()||t.title.isBlank())return null
  return exactPage(t,load((t.artist+" "+t.title).take(120),"all",null).entries)
 }
 fun load(query:String,mode:String,cursor:String?):Z3Page{
  val start=listUrl(initial(query,mode))!!
  val url=if(cursor==null)start else listUrl(cursor)?.takeIf{it.encodedPath.trimEnd('/')==start.encodedPath.trimEnd('/')&&it.queryParameter("keywords")==start.queryParameter("keywords")&&it.queryParameter("sort")==start.queryParameter("sort")}?:throw IOException("Некорректная следующая страница Z3.FM")
  return try{fetch(url)}catch(e:LayoutChanged){
   // A second public representation is only tried after a successful HTML response with changed markup.
   // Explicit HTTP denials, rate limits and connection failures are not bypassed.
   val alternate=url.newBuilder().host(if(url.host=="m.z3.fm")"z3.fm" else "m.z3.fm").build()
   try{fetch(alternate)}catch(second:LayoutChanged){throw LayoutChanged(e.message.orEmpty()+" | "+second.message.orEmpty())}
  }
 }
 // Resolve only the requested recording from public search metadata.
 internal fun coverFor(t:Track,entries:List<Z3Entry>):String{
  val candidates=entries.filter{e->id(cleanTitle(e.title,e.artist),e.artist)==id(cleanTitle(t.title,t.artist),t.artist)}
  val identity=songIdentity(t.sourcePage)
  val exact=if(identity!=null)candidates.filter{songIdentity(it.page)==identity} else emptyList()
  val matches=if(exact.isNotEmpty())exact else candidates.filter{
   (identity==null||songIdentity(it.page)==null)&&t.durationLabel.isNotBlank()&&it.duration==t.durationLabel
  }
  if(matches.mapNotNull{songIdentity(it.page)}.distinct().size>1)return ""
  return matches.mapNotNull{artworkUrl(it.artwork)}.distinct().singleOrNull().orEmpty()
 }
 @Volatile private var detailPauseUntil=0L
 private fun rememberCover(t:Track,cover:String):String{
  if(cover.isNotBlank())reuseArtwork(listOf(t.copy(artwork=cover)))
  return cover
 }
 fun resolveArtwork(t:Track):String{
  if(t.source!="Z3.FM"||t.artist.isBlank()||t.title.isBlank())return ""
  val cached=reuseArtwork(listOf(t)).single().artwork
  if(cached.isNotBlank())return cached
  if(System.nanoTime()>=detailPauseUntil){
   try{
    val identity=songIdentity(t.sourcePage)
    if(identity!=null){
     val cover=fetchDocument(site(t.sourcePage)!!).let{(html,url)->detailArtwork(t,html,url)}
     if(cover.isNotBlank())return rememberCover(t,cover)
    }else{
     val entries=load((t.artist+" "+t.title).take(120),"all",null).entries
     val cover=coverFor(t,entries)
     if(cover.isNotBlank())return rememberCover(t,cover)
     val page=exactPage(t,entries)
     if(page!=null){
      val detail=fetchDocument(site(page)!!).let{(html,url)->detailArtwork(t.copy(sourcePage=page),html,url)}
      if(detail.isNotBlank())return rememberCover(t,detail)
     }
    }
   }catch(e:Exception){
    if(e is InterruptedException||Thread.currentThread().isInterrupted)throw e
    // Do not retry Z3 on every row after a source denial or rate limit.
    detailPauseUntil=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(
      maxOf(if((e as? CatalogHttp)?.code in setOf(403,429))60_000L else 10_000L,(e as? CatalogHttp)?.retryAfterMs?:0L))
   }
  }
  // Release metadata from an independent public archive, never another audio source.
  return rememberCover(t,Z3ReleaseArtwork.resolve(t))
 }
 internal fun detailArtwork(t:Track,html:String,url:String):String{
  val identity=songIdentity(t.sourcePage)?:return ""
  if(songIdentity(url)!=identity)return ""
  val doc=Jsoup.parse(html,url)
  val artist=doc.select("h1").singleOrNull()?:return ""
  val title=doc.select("h2").singleOrNull{h->SearchFusion.exact(t,t.copy(artist=artist.text(),title=h.text()))}?:return ""
  for(scope in generateSequence(title.parent()){it.parent()}.take(7)){
   if(scope.tagName() in setOf("body","html")||scope.select("h1").singleOrNull()!==artist||scope.select("h2").singleOrNull()!==title)continue
   if(scope.select("a[href]").any{a->trackLink(a)?.encodedPath?.trimEnd('/')?.let{it!=identity}==true})continue
   val art=artwork(scope)
   if(art.isNotBlank())return art
  }
  val meta=doc.select("meta[property=og:image], meta[property=og:image:secure_url], meta[name=twitter:image]").mapNotNull{resolveArtworkUrl(it,it.attr("content"))}.distinct()
  return meta.singleOrNull().orEmpty()
 }
 private fun fetch(url:HttpUrl):Z3Page=fetchDocument(url).let{(html,actual)->parse(html,actual)}
 private fun fetchDocument(url:HttpUrl):Pair<String,String>{
  val req=Request.Builder().url(url).header("User-Agent","MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)").header("Accept","text/html").build()
  return CatalogRedirect.execute(client,req,setOf("z3.fm","m.z3.fm","www.z3.fm")).use{r->
   if(!r.isSuccessful)throw CatalogHttp(r.code,AudiusNetwork.retryAfter(r.header("Retry-After")))
   val b=r.body?:throw IOException("Пустой ответ Z3.FM")
   if(b.contentType()?.subtype?.contains("html")!=true)throw IOException("Z3.FM: ожидался HTML")
   val input=b.source()
   if(input.request(2_000_001L))throw IOException("Z3.FM: слишком большой ответ")
   val html=input.readString(b.contentType()?.charset(Charsets.UTF_8)?:Charsets.UTF_8)
   html to r.request.url.toString()
  }
 }
}
