package dk.musicday.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** User-initiated import of visible song metadata from the actual displayed Z3 page.
 * No cookies, scripts, media URLs, private APIs or player internals are exported. */
internal object Z3RenderedCatalog {
 private const val PREFS="z3_visible_catalog"
 private const val TTL=24*60*60*1000L
 const val SCRIPT="""(function(){
 const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).visibility==='visible';
 const clean=s=>(s||'').trim().replace(/\s+/g,' ').slice(0,300);
 const out=[],seen=new Set();
 const rows=document.querySelectorAll('.song,.song-xl,li,article,[itemtype$="/MusicRecording"]');
 for(const r of rows){
 if(out.length>=200)break;
 if(!visible(r)||r.innerText.length>1200)continue;
 const tx=clean(r.innerText),time=tx.match(/(?:^|\s)(\d{1,3}:[0-5]\d)(?:\s|$)/);
 const t=r.querySelector('.song-name,.track-title,[itemprop="name"]'),a=r.querySelector('.song-artist,.track-artist,[itemprop="byArtist"]');
 let title=visible(t)?clean(t.innerText):'',artist=visible(a)?clean(a.innerText):'';
 const img=Array.from(r.querySelectorAll('img[alt]')).find(e=>visible(e)&&e.alt.includes(' — '));
 if((!title||!artist)&&img){
 const parts=img.alt.split(' — ');if(parts.length===2){artist=clean(parts[0]);title=clean(parts[1]);}
 }
 if(!title||!artist||title===artist||!tx.includes(title)||!tx.includes(artist)||!time)continue;
 const links=Array.from(r.querySelectorAll('a[href]')).filter(e=>visible(e)&&/^\/song\/\d+\/?$/.test(e.pathname));
 const paths=[...new Set(links.map(e=>e.pathname.replace(/\/$/,'')))];
 if(paths.length>1)continue;
 const key=artist.toLowerCase()+'\n'+title.toLowerCase();if(seen.has(key))continue;seen.add(key);
 out.push({title,artist,duration:time[1],page:links.length?links[0].href:'',art:img?(img.currentSrc||img.src):''});
 }
 return JSON.stringify(out);
 })()"""
 private fun clean(raw:String)=raw.trim().replace(Regex("\\s+")," ").take(300)
 internal fun track(titleRaw:String,artistRaw:String,durationRaw:String,pageRaw:String,artRaw:String):Track?{
  val title=clean(titleRaw);val artist=clean(artistRaw)
  if(title.isBlank()||artist.isBlank()||title==artist)return null
  val page=WebPlaybackRoute.trusted(pageRaw,"z3")?.takeIf{it.encodedPath.matches(Regex("/song/[0-9]+/?"))&&it.querySize==0&&it.fragment==null}?.toString()?:Z3Catalog.initial("$artist $title".take(120),"all")
  val artwork=WebPlaybackRoute.trusted(artRaw,"z3")?.takeIf{it.encodedPath.substringAfterLast('.',"").lowercase(java.util.Locale.ROOT) in setOf("jpg","jpeg","png","webp")}?.toString().orEmpty()
  val duration=durationRaw.takeIf{it.matches(Regex("[0-9]{1,3}:[0-5][0-9]"))}?:return null
  return Track(Z3Catalog.id(title,artist),title,artist,"","Z3.FM",artwork,sourcePage=page,durationLabel=duration)
 }
 fun decode(raw:String):List<Track>{
  require(raw.length<=300_000){"Слишком большой каталог"}
  val arr=JSONArray(raw)
  return (0 until minOf(arr.length(),200)).mapNotNull{i->
   val o=arr.optJSONObject(i)?:return@mapNotNull null
   track(o.optString("title"),o.optString("artist"),o.optString("duration"),o.optString("page"),o.optString("art"))
  }.distinctBy{it.id}
 }
 fun save(c:Context,raw:String):Int{
  val rows=decode(raw)
  if(rows.isEmpty())return 0
  val normalized=JSONArray()
  rows.forEach{t->normalized.put(JSONObject().put("title",t.title).put("artist",t.artist).put("duration",t.durationLabel).put("page",t.sourcePage).put("art",t.artwork))}
  c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("rows",normalized.toString()).putLong("saved",System.currentTimeMillis()).apply()
  return rows.size
 }
 fun read(c:Context,q:String):CatalogResult?=runCatching{
  val p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);val age=System.currentTimeMillis()-p.getLong("saved",0)
  if(age !in 0..TTL)return null
  val rows=decode(p.getString("rows","[]").orEmpty()).filter{t->q.isBlank()||SearchFusion.normalize(t.artist+" "+t.title).contains(SearchFusion.normalize(q))}
  if(rows.isEmpty())null else CatalogResult(rows,"Сохранённый каталог Z3.FM · обновление через страницу источника","z3",null)
 }.getOrNull()
}
