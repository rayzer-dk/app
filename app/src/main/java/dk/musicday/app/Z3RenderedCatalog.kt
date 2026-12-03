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
 const clean=s=>(s||'').trim().replace(/\s+/g,' ');
 const trusted=u=>{try{const p=new URL(u,location.href);return p.protocol==='https:'&&['z3.fm','m.z3.fm','www.z3.fm'].includes(p.hostname)&&!p.username&&!p.password&&!p.port?p:null}catch(e){return null}};
 const links=(r,path)=>Array.from(r.querySelectorAll('a[href]')).filter(e=>{const p=trusted(e.href);return visible(e)&&p&&path.test(p.pathname)});
 const out=[],seen=new Set();
 const emit=(r,title,artist,img)=>{
  title=clean(title).slice(0,300);artist=clean(artist).slice(0,300);
  if(!title||!artist||title===artist||!visible(r))return false;
  const text=clean(r.innerText);if(text.length>1000||!text.includes(title)||!text.includes(artist))return false;
  const times=text.match(/\b\d{1,3}:[0-5]\d\b/g)||[];
  if(times.length!==1)return false;
  const songs=links(r,/^\/song\/\d+\/?$/),paths=[...new Set(songs.map(e=>e.pathname.replace(/\/$/,'')))];
  if(paths.length>1)return false;
  const key=artist.toLowerCase()+'\n'+title.toLowerCase();
  if(seen.has(key))return true;
  seen.add(key);
  const target=songs.find(e=>clean(e.innerText)===title)||songs[0];
  const art=img?(img.currentSrc||img.src):'';
  out.push({title,artist,duration:times[0],page:target?target.href:'',art});
  return true;
 };
 // Mobile lists may use divs or buttons instead of li/article. Start from the
 // actual public artwork alt labels, then locate the smallest matching row.
 for(const img of Array.from(document.querySelectorAll('img[alt]')).slice(0,1000)){
  if(out.length>=200)break;
  if(!visible(img)||!img.alt.includes(' — '))continue;
  const split=img.alt.indexOf(' — '),artist=img.alt.slice(0,split),title=img.alt.slice(split+3);
  let r=img.parentElement;
  for(let n=0;r&&n<7;n++,r=r.parentElement){if(emit(r,title,artist,img))break;}
 }
 // Desktop song/artist links are stable public navigation, regardless of CSS.
 for(const song of links(document,/^\/song\/\d+\/?$/).slice(0,1000)){
  if(out.length>=200)break;
  const title=clean(song.innerText);if(!title||['слушать','скачать','подробнее'].includes(title.toLowerCase()))continue;
  let r=song.parentElement;
  for(let n=0;r&&n<6;n++,r=r.parentElement){
   const artists=links(r,/^\/artist\/\d+\/?$/).map(e=>clean(e.innerText)).filter(Boolean);
   const names=[...new Set(artists)];if(names.length!==1)continue;
   if(emit(r,title,names[0],r.querySelector('img[alt]')))break;
  }
 }
 for(const r of document.querySelectorAll('.song,.song-xl,[itemtype$="/MusicRecording"]')){
  if(out.length>=200)break;
  const t=r.querySelector('.song-name,.track-title,[itemprop="name"]'),a=r.querySelector('.song-artist,.track-artist,[itemprop="byArtist"]');
  if(visible(t)&&visible(a))emit(r,t.innerText,a.innerText,r.querySelector('img[alt]'));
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
 fun save(c:Context,raw:String,mode:String="all"):Int{
  val rows=decode(raw)
  if(rows.isEmpty())return 0
  val normalized=JSONArray()
  rows.forEach{t->normalized.put(JSONObject().put("title",t.title).put("artist",t.artist).put("duration",t.durationLabel).put("page",t.sourcePage).put("art",t.artwork))}
  c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("rows",normalized.toString()).putString("mode",mode).putLong("saved",System.currentTimeMillis()).apply()
  return rows.size
 }
 fun read(c:Context,q:String,mode:String="all"):CatalogResult?=runCatching{
  val p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);val age=System.currentTimeMillis()-p.getLong("saved",0)
  if(age !in 0..TTL||p.getString("mode","all")!=mode)return null
  val terms=SearchFusion.normalize(q).split(" ").filter{it.isNotBlank()}
  val rows=decode(p.getString("rows","[]").orEmpty()).filter{t->val text=SearchFusion.normalize(t.artist+" "+t.title);terms.all{text.contains(it)}}
  if(rows.isEmpty())null else CatalogResult(rows,"Сохранённый каталог Z3.FM · обновление через страницу источника","z3",null)
 }.getOrNull()
}
