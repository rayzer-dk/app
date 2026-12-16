package dk.musicday.app

import android.content.*
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.TextUtils
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.session.SessionCommand
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.DiffUtil
import coil.load
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors
import okhttp3.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity:AppCompatActivity(){
 private val ui=Handler(Looper.getMainLooper())
 private val io=Executors.newSingleThreadExecutor()
 private val network=Executors.newFixedThreadPool(2)
 private val folderWorker=Executors.newSingleThreadExecutor()
 private val coverWorker=Executors.newSingleThreadExecutor()
 private var coverBusy=false
 private var coverPauseUntil=0L
 private val coverAttempts=object:LinkedHashMap<String,Long>(128,0.75f,true){
  override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Long>?)=size>512
 }
 private val coverTick=Runnable{loadVisibleCover()}
 private var folderWork:java.util.concurrent.Future<*>?=null
 @Volatile private var folderGeneration=0
 private val prefs by lazy{getSharedPreferences("ui",MODE_PRIVATE)}
 private val dao by lazy{Library.of(this).dao()}
 private var controller:MediaController?=null
 private var controllerFuture:ListenableFuture<MediaController>?=null
 private var tab="music"
 private var category="all"
 private val radioCountry get()=RadioBrowse.country(prefs.getString("radio_country",""))
 private val radioByName get()=prefs.getBoolean("radio_sort_name",false)
 private fun catalogMode()=if(tab=="radio")RadioBrowse.mode(category,radioCountry,radioByName) else category
 private val musicLanguage get()=MusicLanguage.forProvider(provider,prefs.getString("content_language","all"))
 private var provider=ZkSourceSelection.PRIMARY
 private var catalogNotice=""
 private var playbackDiagnostic=""
 private var collection="favorites"
 private var query=""
 private var artistFilter:String?=null
 private var artistSeedRows=emptyList<Track>()
 private data class MusicSnapshot(val provider:String,val category:String,val query:String,val artist:String?,val language:String,
  val rows:List<Track>,val next:String?,val actualProvider:String,val visited:Set<String>,val emptyPages:Int,
  val anchor:CatalogScrollAnchor,val notice:String)
 private var musicSnapshot:MusicSnapshot?=null
 private var restoreMusic:MusicSnapshot?=null
 private fun rememberMusic(){
  if(tab!="music"||!::recycler.isInitialized)return
  if(displayed.isEmpty()){musicSnapshot=null;return}
  val lm=recycler.layoutManager as? LinearLayoutManager?:return
  val first=lm.findFirstVisibleItemPosition().coerceAtLeast(0)
  val last=lm.findLastVisibleItemPosition().coerceAtLeast(first)
  val offset=lm.findViewByPosition(first)?.top?.minus(recycler.paddingTop)?:0
  val anchor=CatalogScrollAnchor(displayed.getOrNull(first)?.id,first,last,offset)
  musicSnapshot=MusicSnapshot(provider,category,query,artistFilter,musicLanguage,displayed.toList(),nextCursor,pageProvider,visitedPages.toSet(),emptyPages,anchor,catalogNotice)
 }
 private fun switchTab(key:String){
  if(tab==key)return
  rememberMusic()
  tab=key
  resetSearch();category="all"
  if(key=="music")musicSnapshot?.let{saved->
   provider=saved.provider;category=saved.category;query=saved.query;artistFilter=saved.artist
   artistSeedRows=if(saved.artist!=null)saved.rows else emptyList()
   prefs.edit().putString("content_language",saved.language).apply()
   restoreMusic=saved
  }
  render()
 }
 @Volatile private var generation=0
 private var catalogWork:java.util.concurrent.Future<*>?=null
 private var visible=false
 private var dark=false
 private var bg=0;private var surface=0;private var fg=0;private var muted=0;private var accent=0
 private lateinit var screen:LinearLayout
 private lateinit var tools:LinearLayout
 private lateinit var titleView:TextView
 private lateinit var resetSearchButton:View
 private var radioSearchButton:MaterialButton?=null
 private lateinit var status:TextView
 private lateinit var recycler:RecyclerView
 private lateinit var miniTitle:TextView
 private lateinit var miniArtist:TextView
 private lateinit var miniArt:ImageView
 private lateinit var miniPlay:MaterialButton
 private lateinit var miniBar:LinearLayout
 private lateinit var miniFavorite:MaterialButton
 private lateinit var miniDownload:MaterialButton
 private var miniActionId:String?=null
 private var miniTrack:Track?=null
 private var miniActionGeneration=0
 private var adapter:Rows?=null
 private var displayed=emptyList<Track>()
 private var nextCursor:String?=null
 private var pageProvider=""
 private var pageBusy=false
 private val visitedPages=mutableSetOf<String>()
 private var pageFailed=false
 private var emptyPages=0
 private lateinit var miniSeek:SeekBar
 private var miniDragging=false
 private var miniGesture:androidx.media3.common.MediaItem?=null
 private lateinit var miniElapsed:TextView
 private lateinit var miniTotal:TextView
 private var sheet:BottomSheetDialog?=null
 private var playerTitle:TextView?=null
 private var playerArtist:TextView?=null
 private var playerArt:ImageView?=null
 private var playerPlay:MaterialButton?=null
 private var playerFavorite:MaterialButton?=null
 private var playerFavoriteId:String?=null
 private var playerFavoriteTrack:Track?=null
 private var playerDownload:MaterialButton?=null
 private var playerDownloadId:String?=null
 private var playerDownloadTrack:Track?=null
 private var seek:SeekBar?=null
 private var timeLabel:TextView?=null
 private var drag=false
 private var artKey=""
 private var lastCommonsEmbedded:String?=null
 private var playerSource:LinearLayout?=null
 private var playerSourceId=""
 private var alternativeRequest=0
 private var pendingExternal:Pair<List<Uri>,Int>?=null
 private fun acceptExternal(i:Intent?){
  val incoming=ExternalAudio.incoming(i)
  if(incoming.isNotEmpty())pendingExternal=incoming to (i?.flags?:0)
 }
 private fun openExternal(){
  val p=controller?:return
  val (uris,flags)=pendingExternal?:return
  pendingExternal=null
  val request=++alternativeRequest
  io.execute{
   val rows=uris.mapNotNull{uri->runCatching{
    val name=ExternalAudio.name(this,uri)
    require(Downloads.verifyAudio(this,uri)||LocalAudioFormats.recognized(this,uri,name)){"Аудиофайл не распознан"}
    val stable=ExternalAudio.retain(this,uri,flags)
    val row=localTrack(stable,name);dao.remember(row);row
   }.onFailure{android.util.Log.w("SonoraExternal","Audio import failed: "+it.javaClass.simpleName)}.getOrNull()}.distinctBy{it.id}
   ui.post{
    if(isDestroyed||!visible||controller!==p||request!=alternativeRequest)return@post
    if(rows.isEmpty()){toast("Не удалось открыть аудиофайл");return@post}
    p.shuffleModeEnabled=false;p.repeatMode=Player.REPEAT_MODE_OFF;p.setMediaItems(rows.map{it.media()},0,0L);p.prepare();p.play()
    if(rows.size<uris.size)toast("Открыто: "+rows.size+" из "+uris.size)
   }
  }
 }
 private var lastAlternativeId=""

 private val playerListener=object:Player.Listener{
  override fun onEvents(player:Player,events:Player.Events){if(visible)updatePlayer()}
  override fun onPlayerError(error:PlaybackException){
   // PlaybackService owns retries and queue navigation. Keep technical
   // diagnostics for the explicit source details screen, never a popup.
   val http=generateSequence<Throwable>(error){it.cause}.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
   val providerError=generateSequence<Throwable>(error){it.cause}.filterIsInstance<CatalogHttp>().firstOrNull()
   playbackDiagnostic=(http?.responseCode?:providerError?.code)?.let{"Код ответа: "+it}?:error.errorCodeName
   if(visible)updatePlayer()

  }
 }
 private val progress=object:Runnable{override fun run(){if(!visible)return;updatePosition();if(controller?.isPlaying==true)ui.postDelayed(this,1000)}}
 private val folderPicker=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()){tree->
  if(tree!=null){
   val allowed=runCatching{contentResolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);LocalFolderCatalog.canRead(this,tree)}.getOrDefault(false)
   if(allowed)refreshFolder(tree,open=true)else toast("Android не дал постоянный доступ к папке")
  }
 }
 private val importFiles=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
  if(uris.isEmpty())return@registerForActivityResult
  uris.forEach{runCatching{contentResolver.takePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
  showStatus("Добавление файлов…")
  io.execute{val count=uris.count{uri->runCatching{val t=localTrack(uri);dao.remember(t);true}.getOrDefault(false)};ui.post{if(!isDestroyed){rememberMusic();tab="library";collection="local";resetSearch();render();toast("Добавлено: $count из ${uris.size}. Нераспознаваемые файлы пропущены.")}}}
 }
 private val downloadEvents=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){if(i.action==android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE)syncDownloads()}}
 private fun syncDownloads(){
  io.execute{val n=runCatching{Downloads.sync(this)}.getOrDefault(0);val state=getSharedPreferences("downloads",MODE_PRIVATE);val error=state.getString("last_error",null);state.edit().remove("last_error").apply();ui.post{if(visible){if(error!=null)toast(error);if(n>0){toast("Загружено: $n");if(tab=="library")load()}}}}
 }
 private val z3DownloadWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
 private fun requestDownload(t:Track){
  if(!t.local&&(t.source=="UKRtone"||(ZaycevPublicAudio.canCheck(t)&&ProviderNetworkAdapter.configuredEndpoint(this,"zaycev",ProviderNetworkAdapter.Operation.DOWNLOAD)==null&&ProviderNetworkAdapter.configuredEndpoint(this,"zaycev")==null))){
   val context=applicationContext
   val wifi=prefs.getBoolean("wifi_download",false)
   toast("Проверка ссылки и скачивание…")
   z3DownloadWorker.execute{
    val result=runCatching{UkrToneDownload.save(context,t,wifi)}
    ui.post{if(!isDestroyed){
     toast(if(result.isSuccess)"Композиция сохранена" else "Ошибка скачивания: "+Catalog.describe(result.exceptionOrNull()!!))
     if(result.isSuccess&&tab=="library")load()
    }}
   }
   return
  }
  if(Rules.canSave(t)){download(t);return}
  if(t.source=="Z3.FM"&&!t.local&&ProviderNetworkAdapter.configuredEndpoint(this,"z3",ProviderNetworkAdapter.Operation.DOWNLOAD)==null&&ProviderNetworkAdapter.configuredEndpoint(this,"z3")==null){
   val context=applicationContext
   val wifi=prefs.getBoolean("wifi_download",false)
   toast("Проверка ссылки и скачивание…")
   z3DownloadWorker.execute{
    val result=runCatching{Z3Download.save(context,t,wifi)}
    ui.post{if(!isDestroyed){
     toast(if(result.isSuccess)"Композиция сохранена" else "Ошибка скачивания: "+Catalog.describe(result.exceptionOrNull()!!))
     if(result.isSuccess&&tab=="library")load()
    }}
   }
   return
  }
  if(!ProviderNetworkAdapter.hasDownloadCheck(this,t)){
   toast(if(t.source=="Зайцев.NET")"Для скачивания нужен доступ от Зайцев.NET" else "Источник не предоставляет скачивание")
   return
  }
  val language=musicLanguage
  network.execute{
   val result=runCatching{ProviderNetworkAdapter.resolveDownload(applicationContext,t,language)}
   ui.post{
    if(isDestroyed||!visible)return@post
    val error=result.exceptionOrNull()
    val row=result.getOrNull()?.track?.takeIf{it.source==t.source&&SearchFusion.exact(t,it)&&Rules.canSave(it)}
    if(row!=null)download(row)else toast(when{
     error is CatalogHttp&&error.code in setOf(401,403)->"Сервер не разрешил скачивание"
     error!=null->"Не удалось проверить скачивание: "+Catalog.describe(error)
     else->"Источник не предоставил файл для скачивания"
    })
   }
  }
 }
 private fun download(t:Track){
  io.execute{val result=runCatching{Downloads.enqueue(this,if(t.source=="Audius")Catalog.refreshAudiusDownload(this,t) else t,prefs.getBoolean("wifi_download",false))};ui.post{if(!isDestroyed)toast(if(result.isSuccess)"Загрузка добавлена в шторку" else "Ошибка загрузки: ${result.exceptionOrNull()?.message}")}}
 }
 override fun onCreate(state:Bundle?){super.onCreate(state);tab=state?.getString("tab")?: "music";collection=state?.getString("collection")?:"favorites";category=state?.getString("category")?:"all";if(category in setOf("ru","uk")){if(!prefs.contains("content_language"))prefs.edit().putString("content_language",category).apply();category="all"};query=state?.getString("query").orEmpty();artistFilter=state?.getString("artistFilter");val migrated=prefs.getBoolean("zk_primary_v1",false);provider=ZkSourceSelection.initial(prefs.getString("provider",null),migrated);if(!migrated)prefs.edit().putString("provider",provider).putBoolean("zk_primary_v1",true).apply();readMediaSearch(intent);if(state==null)acceptExternal(intent);if(pendingExternal!=null){tab="library";collection="local";query="";artistFilter=null};render()}
 override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);if(readMediaSearch(intent))render();acceptExternal(intent);openExternal()}
 private fun readMediaSearch(i:Intent?):Boolean{
  if(i?.action!="android.media.action.MEDIA_PLAY_FROM_SEARCH")return false
  artistFilter=null;query=i.getStringExtra(android.app.SearchManager.QUERY).orEmpty().trim().take(100);tab="music";category="all";return true
 }
 override fun onSaveInstanceState(out:Bundle){out.putString("tab",tab);out.putString("collection",collection);out.putString("category",category);out.putString("query",query);out.putString("artistFilter",artistFilter);super.onSaveInstanceState(out)}
 override fun onStart(){super.onStart();visible=true;scheduleVisibleCovers();ContextCompat.registerReceiver(this,downloadEvents,IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE),ContextCompat.RECEIVER_EXPORTED);syncDownloads();val f=MediaController.Builder(this,SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync();controllerFuture=f
  f.addListener({if(controllerFuture===f&&visible)runCatching{controller=f.get();controller?.addListener(playerListener);updatePlayer();controller?.let{p->if(pendingExternal!=null)openExternal() else if(p.mediaItemCount==0&&prefs.getBoolean("resume_playback",true))p.sendCustomCommand(SessionCommand("dk.musicday.RESTORE_QUEUE",Bundle.EMPTY),Bundle.EMPTY)}}.onFailure{toast("Плеер недоступен")}},ContextCompat.getMainExecutor(this))
 }
 override fun onStop(){visible=false;ui.removeCallbacks(coverTick);unregisterReceiver(downloadEvents);ui.removeCallbacks(progress);controller?.removeListener(playerListener);controller=null;controllerFuture?.let{MediaController.releaseFuture(it)};controllerFuture=null;super.onStop()}
 override fun onDestroy(){coverWorker.shutdownNow();ui.removeCallbacks(coverTick);z3DownloadWorker.shutdown();generation++;folderGeneration++;folderWork?.cancel(true);folderWorker.shutdownNow();catalogWork?.cancel(true);ui.removeCallbacksAndMessages(null);sheet?.dismiss();io.shutdown();network.shutdownNow();super.onDestroy()}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun c(s:String)=Color.parseColor(s)
 private fun palette(){dark=prefs.getBoolean("dark",resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK==android.content.res.Configuration.UI_MODE_NIGHT_YES);bg=c(if(dark)"#101B24" else "#EDF3F5");surface=c(if(dark)"#1D303C" else "#FFFFFF");fg=c(if(dark)"#E8F4F7" else "#152D38");muted=c(if(dark)"#A4BDC5" else "#526F7B");accent=c(if(dark)"#79DFBF" else "#0B8175")}
 private fun theme()=ContextThemeWrapper(this,if(dark)R.style.MusicDark else R.style.MusicLight)
 private fun vertical()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
 private fun horizontal()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
 private fun glass(r:Int=20,opaque:Boolean=false)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(c(if(dark)if(opaque)"#2A424F" else "#DD2A424F" else if(opaque)"#FFFFFF" else "#EFFFFFFF"),c(if(dark)if(opaque)"#152733" else "#E0152733" else if(opaque)"#E5F0F0" else "#E0E5F0F0"))).apply{cornerRadius=dp(r).toFloat();setStroke(dp(1).coerceAtLeast(1),if(dark)0x335C8991 else 0xDFFFFFFF.toInt())}
 private fun label(s:String,size:Int=14,color:Int=fg,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);includeFontPadding=false;if(bold)setTypeface(null,Typeface.BOLD)}
 private fun wide(p:LinearLayout,v:View,space:Int=4){p.addView(v,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(space)})}
 private fun weight(p:LinearLayout,v:View){p.addView(v,LinearLayout.LayoutParams(0,-2,1f))}
 private fun icon(v:MaterialButton,id:Int,tint:Int=accent,size:Int=20){v.icon=androidx.appcompat.content.res.AppCompatResources.getDrawable(this,id)?.mutate();v.iconTint=ColorStateList.valueOf(tint);v.iconSize=dp(size);v.iconGravity=MaterialButton.ICON_GRAVITY_TEXT_START;v.iconPadding=0}
 private fun button(text:String,id:Int=0,action:()->Unit)=MaterialButton(theme()).apply{
  this.text=text;isAllCaps=false;textSize=13f;setTextColor(accent);minimumWidth=0;minWidth=0;minHeight=0;minimumHeight=0;setInsetTop(0);setInsetBottom(0);setPadding(dp(6),0,dp(6),0);cornerRadius=dp(18);strokeWidth=0;elevation=0f;backgroundTintList=ColorStateList.valueOf(Color.TRANSPARENT);rippleColor=ColorStateList.valueOf(if(dark)0x2879DFBF else 0x180B8175);if(id!=0)icon(this,id);setOnClickListener{action()}
 }
 private fun iconButton(id:Int,description:String,action:()->Unit)=button("",id,action).apply{contentDescription=description;tooltipText=description}
 private fun addIcon(p:LinearLayout,id:Int,desc:String,action:()->Unit):MaterialButton=iconButton(id,desc,action).also{p.addView(it,LinearLayout.LayoutParams(dp(44),dp(44)))}
 private fun art(size:Int):ImageView=ImageView(this).apply{layoutParams=LinearLayout.LayoutParams(dp(size),dp(size));scaleType=ImageView.ScaleType.CENTER_CROP;background=glass(14,true);clipToOutline=true;setImageResource(R.drawable.ic_musicday)}
 private fun setArt(v:ImageView,url:String,embedded:ByteArray?=null,onError:(()->Unit)?=null){
  val data:Any=embedded?.takeIf{it.size in 1..2_000_000}?:url.takeIf{Rules.https(it)||OfflineArtwork.isLocal(it)}?:R.drawable.ic_musicday
  v.load(data){crossfade(false);placeholder(R.drawable.ic_musicday);error(R.drawable.ic_musicday);if(onError!=null)listener(onError={_,_->onError.invoke()})}
 }
 private fun toast(t:String){Toast.makeText(this,t,Toast.LENGTH_SHORT).show()}
 private fun open(url:String){if(!Rules.https(url))return;runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{toast("Браузер недоступен")}}
 private fun render(){
  palette();screen=vertical().apply{background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(c(if(dark)"#173440" else "#DCECEB"),bg,c(if(dark)"#101821" else "#F5F7F9")))}
  val header=horizontal().apply{background=glass(19);setPadding(dp(3),dp(2),dp(3),dp(2));contentDescription="Разделы Sonora"}
  fun headerAction(v:MaterialButton){header.addView(v,LinearLayout.LayoutParams(0,dp(44),1f))}
  for((key,name,id) in listOf(Triple("music","Музыка",R.drawable.lucide_music),Triple("radio","Радио",R.drawable.lucide_radio),Triple("library","Медиатека",R.drawable.lucide_list_music))){
   val v=iconButton(id,name){switchTab(key)}
   v.isSelected=tab==key;v.cornerRadius=dp(15)
   val iconSize=if(key=="library")23 else 19
   if(tab==key){v.backgroundTintList=ColorStateList.valueOf(accent);icon(v,id,if(dark)bg else Color.WHITE,iconSize)}else icon(v,id,muted,iconSize)
   headerAction(v)
  }
  header.addView(View(this).apply{setBackgroundColor(if(dark)c("#445D68")else c("#C4D8D8"))},LinearLayout.LayoutParams(dp(1).coerceAtLeast(1),dp(22)))
  headerAction(iconButton(R.drawable.lucide_search,"Поиск"){searchDialog()})
  when(tab){
   "music"->headerAction(iconButton(R.drawable.lucide_heart,"Открыть избранное"){showFavorites()})
   "radio"->headerAction(iconButton(R.drawable.lucide_list,"Жанры и сортировка радио"){genres()})
   "library"->headerAction(iconButton(R.drawable.lucide_plus,"Добавить файлы"){importFiles.launch(arrayOf("audio/*","application/ogg","application/x-flac","application/x-midi","video/3gpp","video/3gpp2"))})
  }
  headerAction(iconButton(R.drawable.lucide_more,"Другие действия"){compactActions()})
  wide(screen,header,2)
  tools=horizontal().apply{setPadding(dp(9),0,dp(4),0)}
  titleView=label("",13,fg,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;minimumHeight=dp(26);gravity=Gravity.CENTER_VERTICAL};weight(tools,titleView)
  resetSearchButton=addIcon(tools,R.drawable.lucide_close,"Сбросить поиск"){resetSearch();load()}.apply{visibility=View.GONE}
  wide(screen,tools,0)
  if(tab=="library"){
   val actions=horizontal()
   libraryChip(actions,"Избранное",if(collection=="favorites")R.drawable.heart_filled else R.drawable.lucide_heart,collection=="favorites"){showFavorites()}
   libraryChip(actions,"Моя музыка",0,collection=="local"){openCollection("local")}
   libraryChip(actions,"Папка",0,collection=="folder"){showLocalFolder()}
   libraryChip(actions,"Плейлисты",0,collection.startsWith("list:")){libraryMenu()}
   wide(screen,actions,0)
  }
  radioSearchButton=null
  if(tab=="radio"){
   val radioActions=horizontal().apply{setPadding(dp(6),0,dp(6),0)}
   weight(radioActions,button(RadioBrowse.countryName(radioCountry),R.drawable.lucide_radio){radioCountries()}.apply{
    textSize=12f;maxLines=1;ellipsize=TextUtils.TruncateAt.END;contentDescription="Страна радио";minimumHeight=dp(38)
   })
   radioSearchButton=button("Найти станцию",R.drawable.lucide_search){searchDialog()}.apply{
    textSize=12f;maxLines=1;ellipsize=TextUtils.TruncateAt.END;contentDescription="Поиск радиостанций";minimumHeight=dp(38)
   }.also{weight(radioActions,it)}
   wide(screen,radioActions,3)
  }
  if(tab=="music"){
   val languageRow=horizontal().apply{setPadding(dp(4),0,dp(4),0)}
   val sourceIcon=iconButton(R.drawable.lucide_library,"Источники музыки"){sources()}
   icon(sourceIcon,R.drawable.lucide_library,accent,18)
   languageRow.addView(sourceIcon,LinearLayout.LayoutParams(dp(39),dp(35)).apply{marginEnd=dp(3)})
   for((key,name) in MusicLanguage.optionsFor(provider)){
    val active=musicLanguage==key
    val item=button(name){selectMusicLanguage(key)}.apply{
     textSize=12f;maxLines=1;minimumHeight=0;insetTop=0;insetBottom=0;isSelected=active
     setTextColor(if(active)accent else muted)
     if(active)setTypeface(null,Typeface.BOLD)
    }
    val cell=android.widget.FrameLayout(this)
    cell.addView(item,android.widget.FrameLayout.LayoutParams(-1,-1))
    if(active)cell.addView(View(this).apply{
     importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
     background=GradientDrawable().apply{setColor(accent);cornerRadius=dp(1).toFloat()}
    },android.widget.FrameLayout.LayoutParams(dp(23),dp(2),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(2)})
    languageRow.addView(cell,LinearLayout.LayoutParams(0,dp(35),1f))
   }
   wide(screen,languageRow,2)
  }
  status=label("",12,muted).apply{setPadding(dp(14),dp(2),dp(14),dp(6));visibility=View.GONE};wide(screen,status,0)
  recycler=RecyclerView(this).apply{layoutManager=LinearLayoutManager(this@MainActivity);itemAnimator=null;setPadding(dp(8),0,dp(8),dp(4));clipToPadding=false}
  adapter=Rows();recycler.adapter=adapter;screen.addView(recycler,LinearLayout.LayoutParams(-1,0,1f))
  recycler.addOnScrollListener(object:RecyclerView.OnScrollListener(){
   override fun onScrolled(rv:RecyclerView,dx:Int,dy:Int){if(dy>0)maybeLoadMore(rv);scheduleVisibleCovers()}
  })
  val dock=vertical().apply{background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(c(if(dark)"#24495A" else "#FFFFFF"),c(if(dark)"#142E3E" else "#DCEEEB"))).apply{cornerRadius=dp(20).toFloat();setStroke(dp(1).coerceAtLeast(1),c(if(dark)"#52998F" else "#80BDB1"))};elevation=dp(8).toFloat();setPadding(dp(8),dp(5),dp(6),dp(5))}
  miniDragging=false;miniGesture=null
  val timeline=horizontal().apply{setPadding(dp(3),0,dp(3),0)}
  miniElapsed=label("—",10,muted).apply{gravity=Gravity.END;maxLines=1}
  miniTotal=label("—",10,muted).apply{maxLines=1}
  timeline.addView(miniElapsed,LinearLayout.LayoutParams(dp(34),-2))
  miniSeek=SeekBar(theme()).apply{
   max=1000;isEnabled=false;contentDescription="Перемотка в мини-плеере";layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(9),0,dp(9),0)
   progressTintList=ColorStateList.valueOf(accent)
   progressBackgroundTintList=ColorStateList.valueOf(if(dark)c("#3E6270")else c("#C0DCD5"))
   thumbTintList=ColorStateList.valueOf(accent)
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onStartTrackingTouch(bar:SeekBar){miniDragging=true;miniGesture=controller?.currentMediaItem}
    override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){
     if(!fromUser)return
     val p=controller?:return
     if(!canMiniSeek(p))return
     val point=p.duration*value/1000
     if(miniDragging){if(p.currentMediaItem==miniGesture)miniElapsed.text=Rules.duration(point)}
     else p.seekTo(point)
    }
    override fun onStopTrackingTouch(bar:SeekBar){
     val item=miniGesture;miniDragging=false;miniGesture=null
     val p=controller
     if(item!=null&&p!=null&&p.currentMediaItem==item&&canMiniSeek(p))p.seekTo(p.duration*bar.progress/1000)
     updatePosition()
    }
   })
  }
  timeline.addView(miniSeek,LinearLayout.LayoutParams(0,dp(36),1f))
  timeline.addView(miniTotal,LinearLayout.LayoutParams(dp(34),-2))
  dock.addView(timeline,LinearLayout.LayoutParams(-1,-2))
  miniBar=horizontal()
  miniArt=art(40);miniBar.addView(miniArt);val name=vertical().apply{setPadding(dp(6),0,dp(4),0)}
  miniTitle=label("Нет воспроизведения",13,fg,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
  miniArtist=label("Выберите композицию",11,muted).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
  wide(name,miniTitle,3);wide(name,miniArtist,0);weight(miniBar,name)
  name.setOnClickListener{playerSheet()};miniArt.setOnClickListener{playerSheet()}
  fun dockIcon(drawable:Int,description:String,action:()->Unit):MaterialButton=iconButton(drawable,description,action).also{
   miniBar.addView(it,LinearLayout.LayoutParams(dp(if(resources.configuration.screenWidthDp<355)39 else 43),dp(44)))
  }
  miniFavorite=dockIcon(R.drawable.lucide_heart,"Мини-плеер: в избранное"){
   val t=miniTrack
   if(t!=null&&controller?.currentMediaItem?.mediaId==t.id){miniFavorite.isEnabled=false;favorite(t)}
  }
  miniDownload=dockIcon(R.drawable.lucide_download,"Мини-плеер: скачивание недоступно"){
   val t=miniTrack
   if(t!=null&&controller?.currentMediaItem?.mediaId==t.id)requestDownload(t)
  }
  miniActionId=null;miniTrack=null;miniActionGeneration++
  miniFavorite.isEnabled=false;miniDownload.isEnabled=false
  dockIcon(R.drawable.lucide_skipback,"Предыдущая композиция"){controller?.seekToPreviousMediaItem()}
  miniPlay=dockIcon(R.drawable.lucide_play,"Воспроизвести или приостановить"){toggle()}.apply{backgroundTintList=ColorStateList.valueOf(accent);cornerRadius=dp(20)}
  dockIcon(R.drawable.lucide_skipnext,"Следующая композиция"){controller?.seekToNextMediaItem()}
  wide(dock,miniBar,0);wide(screen,dock,0);setContentView(screen)
  screen.setOnApplyWindowInsetsListener{v,i->if(android.os.Build.VERSION.SDK_INT>=30){val a=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());v.setPadding(a.left+dp(6),a.top+dp(4),a.right+dp(6),a.bottom+dp(4))}else{v.setPadding(i.systemWindowInsetLeft+dp(6),i.systemWindowInsetTop+dp(4),i.systemWindowInsetRight+dp(6),i.systemWindowInsetBottom+dp(4))};i}
  screen.requestApplyInsets()
  if(android.os.Build.VERSION.SDK_INT>=30){val mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;window.insetsController?.setSystemBarsAppearance(if(dark)0 else mask,mask)}
  artKey="";updatePlayer();load()
 }
 private fun resetSearch(){query="";artistFilter=null;artistSeedRows=emptyList()}
 private fun load(force:Boolean=false){
  val token=++generation;ui.removeCallbacks(coverTick);catalogWork?.cancel(true);val t=tab;val q=query;val cat=catalogMode();val col=collection;val selectedProvider=provider;val language=musicLanguage;val artist=artistFilter
  val seed=if(t=="music"&&artist!=null)artistSeedRows.filter{ArtistQuery.provider(it.source)==selectedProvider&&ArtistQuery.matches(artist,it.artist)} else emptyList()
  pageBusy=true;nextCursor=null;pageProvider=if(seed.isNotEmpty())selectedProvider else "";pageFailed=false;emptyPages=0;visitedPages.clear();displayed=seed;adapter?.submitList(seed)
  titleView.text=when(t){"music"->q;"radio"->q;else->when(col){"local"->"Моя музыка";"favorites"->"Избранное";"history"->"История";"folder"->prefs.getString("library_folder_name","Папка")?:"Папка";"downloads"->"Загрузки";else->col.removePrefix("list:")}}
  radioSearchButton?.text=q.ifBlank{"Найти станцию"}
  val filtered=q.isNotBlank()||artist!=null
  resetSearchButton.visibility=if(filtered)View.VISIBLE else View.GONE
  tools.visibility=if(filtered||t=="library"&&(col=="folder"||col=="history"||col=="downloads"||col.startsWith("list:")))View.VISIBLE else View.GONE
  val snapshot=restoreMusic.also{restoreMusic=null}?.takeIf{!force&&t=="music"&&it.provider==selectedProvider&&it.category==cat&&it.query==q&&it.artist==artist&&it.language==language}
  if(snapshot!=null){
   displayed=snapshot.rows;nextCursor=snapshot.next;pageProvider=snapshot.actualProvider
   visitedPages.addAll(snapshot.visited);emptyPages=snapshot.emptyPages;catalogNotice=snapshot.notice;pageBusy=false
   showStatus("")
   val list=recycler
   adapter?.submitList(displayed){
    if(token==generation&&list===recycler){
     val target=snapshot.anchor.restore(displayed.map{it.id},controller?.currentMediaItem?.mediaId)
     (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(target.index,target.offset)
     list.post{if(token==generation&&list===recycler)scheduleVisibleCovers()}
    }
   }
   // Refresh library flags without rebuilding the catalog or changing its position.
   val restoredRows=displayed
   io.execute{
    val refreshed=runCatching{catalogRows(restoredRows,artist)}.getOrNull()
    ui.post{if(!isDestroyed&&generation==token&&displayed===restoredRows&&refreshed!=null){displayed=refreshed;adapter?.submitList(displayed)}}
   }
   return
  }
  showStatus("Загрузка…")
  val pool=if(t=="library")io else network
  catalogWork=pool.submit{
   if(token!=generation||Thread.currentThread().isInterrupted)return@submit
   var notice="";var next:String?=null;var actualProvider="";var retained=seed
   val res=runCatching{
    if(t=="library"){val list=when(col){"local"->dao.local();"folder"->{val tree=savedFolder();if(tree!=null&&LocalFolderCatalog.canRead(applicationContext,tree))dao.folder(tree.toString())else emptyList()};"favorites"->dao.favorites();"history"->dao.history();"downloads"->dao.local().filter{it.id.startsWith("download:")};else->dao.items(col.removePrefix("list:"))};OfflineArtwork.restoreEmbedded(applicationContext,list.filter{q.isBlank()||it.title.contains(q,true)||it.artist.contains(q,true)},dao)}
    else {
     val known=if(t=="music"&&artist!=null)dao.knownArtistRows(artist,selectedProvider) else emptyList()
     retained=Paging.append(seed,known){it.id}
     val result=Catalog.search(applicationContext,t,q,cat,selectedProvider,force,language=language,artist=artist)
     notice=result.notice;next=result.next;actualProvider=result.provider
     val matching=if(artist==null)result.rows else result.rows.filter{ArtistQuery.matches(artist,it.artist)}
     catalogRows(Paging.append(Paging.append(seed,matching){it.id},known){it.id},artist)
    }
   }
   ui.post{
    if(isDestroyed||token!=generation)return@post
    pageBusy=false
    res.onSuccess{rows->
     displayed=rows;nextCursor=next;pageProvider=actualProvider;catalogNotice=notice
     showStatus(if(notice.contains("сохранённый каталог"))notice else if(rows.isEmpty()&&next==null)emptyMessage(t,col,q) else "",if(notice.contains("сохранённый каталог"))({load(true)})else null)
     showRows(token)
    }.onFailure{error->
     catalogNotice=Catalog.describe(error);displayed=retained;adapter?.submitList(retained)
     if(t=="music"&&selectedProvider=="jamendo"&&prefs.getString("jamendo_client",null).isNullOrBlank())
      showStatus("Подключить Jamendo: нужен Client ID"){sourceKeys()}
     else if(t=="music"&&selectedProvider=="archive")
      showStatus("Internet Archive не ответил. Повторить"){load(true)}
     else showStatus("Не удалось загрузить список. Повторить"){load(true)}
    }
   }
  }
 }
 private fun catalogRows(rows:List<Track>,artist:String?):List<Track>{
  if(Thread.currentThread().isInterrupted)throw InterruptedException()
  val matches=rows.filter{row->artist==null||ArtistQuery.matches(artist,row.artist)}
  val saved=dao.lookupTracks(matches.flatMap{listOf(it.id,LibraryLinks.offlineId(it.id))})
  return matches.map{row->
   val merged=row.withLibraryState(saved[row.id])
   val offline=saved[LibraryLinks.offlineId(row.id)]
   merged.copy(favorite=merged.favorite||offline?.favorite==true,artwork=merged.artwork.ifBlank{offline?.artwork?.takeIf{OfflineArtwork.isLocal(it)}.orEmpty()})
  }
 }
 private fun emptyMessage(section:String,col:String,q:String):String=when{
  q.isNotBlank()->"Ничего не найдено"
  section=="library"&&col=="favorites"->"Пока пусто. Нажмите сердечко рядом с треком."
  section=="library"&&col=="folder"->"В папке нет доступных аудиофайлов"
  section=="library"&&col.startsWith("list:")->"В плейлисте пока нет треков"
  else->"Список пуст"
 }
 private fun showStatus(message:String,retry:(()->Unit)?=null){
  status.text=message
  status.visibility=if(message.isBlank())View.GONE else View.VISIBLE
  status.setOnClickListener(if(retry==null)null else View.OnClickListener{retry()})
  status.isClickable=retry!=null
 }
 private fun showRows(token:Int,skipEmpty:Boolean=false){
  val list=recycler
  adapter?.submitList(displayed){
   list.post{
    if(!isDestroyed&&token==generation&&list===recycler){
     if(skipEmpty)loadMore() else maybeLoadMore(list,fillViewportOnly=true)
      scheduleVisibleCovers()
    }
   }
  }
 }
 // Fetch only artwork for rows on screen and a small look-ahead.
 // A single independent worker never competes with the audio loader or queues
 // dozens of detail-page requests. Recompute the viewport after every result.
 private fun scheduleVisibleCovers(delay:Long=180L){
  ui.removeCallbacks(coverTick)
  if(!visible||isDestroyed||coverBusy||tab!="music"||pageProvider !in setOf("ukrtone","z3"))return
  val remaining=(coverPauseUntil-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
  ui.postDelayed(coverTick,maxOf(delay,remaining))
 }
 private fun loadVisibleCover(){
  if(!visible||isDestroyed||coverBusy||tab!="music"||pageProvider !in setOf("ukrtone","z3"))return
  val lm=recycler.layoutManager as? LinearLayoutManager?:return
  val first=lm.findFirstVisibleItemPosition()
  val last=lm.findLastVisibleItemPosition()
  if(first<0||last<first)return
  val now=android.os.SystemClock.elapsedRealtime()
  if(now<coverPauseUntil){scheduleVisibleCovers();return}
  val candidates=displayed.asSequence().drop(first).take((last-first+1+5).coerceAtMost(24)).filter{
   !it.local&&it.artwork.isBlank()&&((pageProvider=="ukrtone"&&it.source=="UKRtone"&&UkrToneCatalog.trackPage(it.sourcePage)!=null)||(pageProvider=="z3"&&it.source=="Z3.FM"&&it.artist.isNotBlank()&&it.title.isNotBlank()))
  }.toList()
  val t=candidates.firstOrNull{now>=(coverAttempts[it.id]?:0L)}
  if(t==null){
   candidates.mapNotNull{coverAttempts[it.id]}.minOrNull()?.let{retry->scheduleVisibleCovers((retry-now).coerceAtLeast(300L))}
   return
  }
  coverBusy=true
  coverAttempts[t.id]=now+300_000L
  val token=generation
  coverWorker.execute{
   val result=runCatching{
    val existing=dao.track(t.id)?.takeIf{if(t.source=="Z3.FM")Z3Catalog.sameArtworkTrack(t,it) else it.source==t.source&&it.sourcePage==t.sourcePage}?.artwork.orEmpty()
    if(existing.isNotBlank())existing else (if(t.source=="Z3.FM")Z3Catalog.resolveArtwork(t) else UkrToneCatalog.resolveArtwork(t)).also{art->
     if(art.isNotBlank()){
      dao.rememberArtwork(t,art)
      if(t.source=="Z3.FM")Z3ArtworkIndex.apply(applicationContext,listOf(t.copy(artwork=art)))
     }
    }
   }
   ui.post{
    coverBusy=false
    if(isDestroyed)return@post
    val error=result.exceptionOrNull()
    if(error!=null){
     val status=(error as? CatalogHttp)?.code
     val wait=maxOf(if(status==403||status==429)60_000L else 10_000L,(error as? CatalogHttp)?.retryAfterMs?:0L)
     val retry=android.os.SystemClock.elapsedRealtime()+wait
     if(t.source!="Z3.FM"||status==429)coverPauseUntil=retry
     coverAttempts[t.id]=retry+5_000L
    }
    val art=result.getOrNull().orEmpty()
    if(error==null&&art.isBlank())coverAttempts[t.id]=android.os.SystemClock.elapsedRealtime()+600_000L
    if(art.isNotBlank())coverAttempts.remove(t.id)
    if(token==generation&&visible&&art.isNotBlank()){
     val index=displayed.indexOfFirst{it.id==t.id&&it.sourcePage==t.sourcePage&&it.artwork.isBlank()}
     if(index>=0){
      // Only artwork changes. DiffUtil rebinds the affected row, not the list.
      displayed=displayed.toMutableList().apply{this[index]=this[index].copy(artwork=art)}
      adapter?.submitList(displayed)
     }
    }
    scheduleVisibleCovers(if(t.source=="Z3.FM")900L else 300L)
   }
  }
 }
 private fun recoverZ3Cover(t:Track,token:Int){
  ui.post{
   if(isDestroyed||token!=generation||tab!="music"||pageProvider!="z3")return@post
   val index=displayed.indexOfFirst{it.id==t.id&&it.sourcePage==t.sourcePage&&it.artwork==t.artwork}
   if(index<0)return@post
   Z3Catalog.rejectArtwork(t.artwork)
   displayed=displayed.toMutableList().apply{this[index]=this[index].copy(artwork="")}
   coverAttempts.remove(t.id)
   adapter?.submitList(displayed)
   scheduleVisibleCovers()
  }
 }
 private fun maybeLoadMore(list:RecyclerView,fillViewportOnly:Boolean=false){
  if(!visible||list!==recycler)return
  val last=(list.layoutManager as? LinearLayoutManager)?.findLastVisibleItemPosition()?:return
  if(AutoPage.nearEnd(list.adapter?.itemCount?:0,last,list.canScrollVertically(1),fillViewportOnly,list.canScrollVertically(-1)))loadMore()
 }
 private fun loadMore(){
  val cursor=nextCursor?:return
  if(!visible||pageBusy||pageFailed||tab=="library"||displayed.size>=Paging.MAX_ROWS||pageProvider.isBlank()||cursor in visitedPages)return
  val token=generation;val t=tab;val q=query;val cat=catalogMode();val actual=pageProvider;val language=musicLanguage;val artist=artistFilter
  pageBusy=true
  catalogWork=network.submit{
   if(token!=generation||Thread.currentThread().isInterrupted)return@submit
   val result=runCatching{
    val response=Catalog.search(applicationContext,t,q,cat,actual,false,cursor,language,artist)
    response.copy(rows=catalogRows(response.rows,artist))
   }
   ui.post{
    if(isDestroyed||token!=generation)return@post
    pageBusy=false
    result.onSuccess{page->
     visitedPages.add(cursor)
     val previous=displayed;displayed=Paging.append(previous,page.rows){it.id}
     val added=displayed.size-previous.size
     emptyPages=if(added==0)emptyPages+1 else 0
     nextCursor=AutoPage.next(page.next,visitedPages,emptyPages,if(artist!=null)8 else 3)
     catalogNotice=page.notice
     showStatus(if(page.notice.contains("сохранённый каталог"))page.notice else if(displayed.isEmpty()&&nextCursor==null)emptyMessage(t,collection,q) else "",if(page.notice.contains("сохранённый каталог"))({load(true)})else null)
     showRows(token,skipEmpty=added==0&&nextCursor!=null)
    }.onFailure{
     pageFailed=true;catalogNotice=Catalog.describe(it)
     showStatus("Не удалось продолжить список. Повторить"){pageFailed=false;showStatus("");loadMore()}
    }
   }
  }
 }
 private fun dialog(name:String,scrollable:Boolean=true,headerAction:((LinearLayout,BottomSheetDialog)->Unit)?=null,closeAction:(()->Unit)?=null):Pair<BottomSheetDialog,LinearLayout>{
  sheet?.dismiss();val d=BottomSheetDialog(theme());sheet=d
  val content=vertical().apply{setPadding(dp(14),dp(10),dp(14),dp(14));background=glass(24,true)}
  if(scrollable){val scroll=ScrollView(this);scroll.addView(content);d.setContentView(scroll)}else d.setContentView(content)
  val row=horizontal();weight(row,label(name,19,fg,true));headerAction?.invoke(row,d);addIcon(row,R.drawable.lucide_close,"Закрыть"){d.dismiss();closeAction?.invoke()};wide(content,row,6);d.show();d.behavior.state=com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
  d.setOnDismissListener{if(sheet===d){sheet=null;playerTitle=null;playerArtist=null;playerArt=null;playerSource=null;playerSourceId="";playerPlay=null;playerFavorite=null;playerFavoriteId=null;playerFavoriteTrack=null;playerDownload=null;playerDownloadId=null;playerDownloadTrack=null;seek=null;timeLabel=null}}
  return d to content
 }
 private fun field(parent:LinearLayout,hint:String,value:String=""):TextInputEditText{val box=TextInputLayout(theme()).apply{this.hint=hint;boxBackgroundMode=TextInputLayout.BOX_BACKGROUND_OUTLINE;boxStrokeColor=accent;defaultHintTextColor=ColorStateList.valueOf(muted)};val input=TextInputEditText(theme()).apply{setText(value);setSingleLine(true);setTextColor(fg)};box.addView(input);wide(parent,box,8);return input}
 private fun choice(parent:LinearLayout,text:String,id:Int=0,action:()->Unit){wide(parent,button(text,id,action).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;setPadding(dp(8),0,dp(8),0);minimumHeight=dp(44);iconPadding=dp(8)},2)}
 private fun compactActions(){
  val(d,c)=dialog("Другие действия")
  if(tab=="music"){
   choice(c,"Жанры и подборки",R.drawable.lucide_list){d.dismiss();genres()}
  }
  if(tab!="library")choice(c,"Обновить список",R.drawable.lucide_refresh){d.dismiss();load(true)}
  if(tab=="library"){
   choice(c,"Слушать список",R.drawable.lucide_play){d.dismiss();playLibrary(false)}
   choice(c,"Перемешать список",R.drawable.lucide_shuffle){d.dismiss();playLibrary(true)}
   if(collection=="folder")choice(c,"Обновить папку",R.drawable.lucide_refresh){
    d.dismiss();savedFolder()?.let{refreshFolder(it,open=false)}?:chooseFolder()
   }
  }
  choice(c,"Эквалайзер",R.drawable.lucide_equalizer){d.dismiss();equalizerDialog{compactActions()}}
  choice(c,"Настройки",R.drawable.lucide_gear){d.dismiss();settings()}
 }
 private fun searchDialog(){val radio=tab=="radio";val(d,c)=dialog(if(radio)"Поиск радиостанций" else "Поиск");val input=field(c,if(radio)"Название станции" else "Название, исполнитель, альбом",query)
  val historyKey=if(radio)"radio_search_history" else "search_history"
  val recent=runCatching{org.json.JSONArray(prefs.getString(historyKey,"[]"))}.getOrDefault(org.json.JSONArray())
  val history=(0 until recent.length()).map{recent.optString(it)}.filter{it.isNotBlank()}
  fun submit(value:String){artistFilter=null;query=value.trim().take(120);if(query.isNotBlank()){val arr=org.json.JSONArray();(listOf(query)+history).distinct().take(20).forEach{arr.put(it)};prefs.edit().putString(historyKey,arr.toString()).apply()};d.dismiss();load()}
  val hints=vertical();wide(c,hints,2)
  fun refreshHints(){hints.removeAllViews();SearchSuggestions.match(input.text?.toString().orEmpty(),history,displayed).forEach{value->choice(hints,value,R.drawable.lucide_search){submit(value)}}}
  input.addTextChangedListener(object:android.text.TextWatcher{
   override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
   override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refreshHints()}
   override fun afterTextChanged(s:android.text.Editable?){}
  });refreshHints()
  choice(c,"Найти",R.drawable.lucide_search){submit(input.text?.toString().orEmpty())}
  choice(c,"Сбросить",R.drawable.lucide_close){submit("")}
 }
 private fun sourceKeys(){val(d,c)=dialog("Ключи API")
  wide(c,label("Введите собственные публичные API-идентификаторы. Ключ Audius используется для каталога и потока; он повышает лимиты, но не гарантирует доступность сервера. Секреты и пароли не нужны.",12,muted),8)
  val audius=field(c,"Audius API key",prefs.getString("audius_key","").orEmpty())
  val jamendo=field(c,"Jamendo Client ID",prefs.getString("jamendo_client","").orEmpty())
  choice(c,"Регистрация Audius",R.drawable.lucide_external){open("https://api.audius.co/plans")}
  choice(c,"Регистрация Jamendo",R.drawable.lucide_external){open("https://developer.jamendo.com/")}
  choice(c,"SoundCloud · OAuth зарегистрированного приложения",R.drawable.lucide_settings){d.dismiss();soundCloudKeys()}
  choice(c,"Сохранить",R.drawable.lucide_check){prefs.edit().putString("audius_key",audius.text?.toString()?.trim().orEmpty()).putString("jamendo_client",jamendo.text?.toString()?.trim().orEmpty()).apply();d.dismiss();load(true)}
 }
 private fun soundCloudKeys(){val(d,c)=dialog("SoundCloud · API")
  wide(c,label("Для разработчика: токен официального зарегистрированного приложения. Хранится зашифрованным на устройстве. После истечения срока нужен новый токен. Секрет приложения сюда не вводите.",12,muted),6)
  val token=field(c,"OAuth access token");token.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
  choice(c,"Регистрация API",R.drawable.lucide_external){open("https://developers.soundcloud.com/docs/api/register-app")}
  choice(c,"Сохранить токен",R.drawable.lucide_check){val value=token.text?.toString().orEmpty();if(value.isBlank()){toast("Введите токен");return@choice};io.execute{val result=runCatching{SoundCloudProvider.saveToken(applicationContext,value)};ui.post{if(!isDestroyed){result.onSuccess{d.dismiss();toast("Токен сохранён")}.onFailure{toast("Не удалось сохранить токен")}}}}}
  if(SoundCloudProvider.enabled(this))choice(c,"Удалить токен",R.drawable.lucide_close){controller?.pause();io.execute{SoundCloudProvider.saveToken(applicationContext,"");ui.post{if(!isDestroyed){if(provider=="soundcloud"){provider="auto";prefs.edit().putString("provider",provider).apply()};d.dismiss();load(true)}}}}
 }
 private fun sources(){val(d,c)=dialog("Источники музыки")
  fun select(key:String){
   provider=key;resetSearch();category="all";tab="music"
   prefs.edit().putString("provider",key).apply();d.dismiss();render()
  }
  wide(c,label("Музыкальные источники",12,muted,true),4)
  choice(c,"ЗК / Easy Apps",if(provider=="easyapps")R.drawable.lucide_check else R.drawable.lucide_music){select("easyapps")}
  for((key,name) in listOf("z3" to "Z3.FM","zaycev" to "Зайцев.NET","ukrtone" to "UKRtone")){
   choice(c,name,if(key==provider)R.drawable.lucide_check else R.drawable.lucide_music){select(key)}
  }
  wide(c,label("Другие источники",12,muted,true),4)
  for((key,name) in listOf("auto" to "Общий поиск","audius" to "Audius","openverse" to "Openverse","commons" to "Wikimedia Commons","jamendo" to "Jamendo","archive" to "Internet Archive"))choice(c,name,if(key==provider)R.drawable.lucide_check else R.drawable.lucide_music){select(key)}
  choice(c,if(SoundCloudProvider.enabled(this))"SoundCloud" else "Подключить SoundCloud",R.drawable.lucide_music){if(SoundCloudProvider.enabled(this))select("soundcloud")else{d.dismiss();soundCloudKeys()}}
  wide(c,label("Каталоги",12,muted,true),4)
  for((key,name) in listOf("pisniua" to "PisniUA","muzportal" to "Музпортал"))choice(c,name,if(key==provider)R.drawable.lucide_check else R.drawable.lucide_search){select(key)}
 }
 private fun genres(){val(d,c)=dialog("Жанры и подборки");val modes=if(tab=="radio")listOf("all" to "Популярные станции","pop" to "Поп","rock" to "Рок","jazz" to "Джаз","electronic" to "Электронная","classical" to "Классика")else if(provider=="easyapps")listOf("all" to "Популярное","new" to "Новинки")else listOf("all" to "Популярное","new" to "Новинки","international" to "Зарубежная музыка","rock" to "Рок","jazz" to "Джаз","electronic" to "Электронная","classic" to "Классика")
  for((key,name) in modes)choice(c,name,if(key==category)R.drawable.lucide_check else R.drawable.lucide_music){category=key;if(tab!="radio")resetSearch();d.dismiss();load()}
  if(tab=="radio"){
   wide(c,label("Сортировка",12,muted,true),4)
   for((byName,name) in listOf(false to "По популярности",true to "По названию"))
    choice(c,name,if(byName==radioByName)R.drawable.lucide_check else R.drawable.lucide_list){
     prefs.edit().putBoolean("radio_sort_name",byName).apply();d.dismiss();load()
    }
  }
 }
 private fun radioCountries(){
  val(d,c)=dialog("Страны",scrollable=false)
  val input=field(c,"Найти страну")
  val list=android.widget.ListView(this).apply{dividerHeight=0;setBackgroundColor(surface)}
  c.addView(list,LinearLayout.LayoutParams(-1,dp(minOf(330,(resources.configuration.screenHeightDp-180).coerceAtLeast(140)))))
  fun update(q:String){
   val codes=RadioBrowse.countries(q)
   list.adapter=object:android.widget.BaseAdapter(){
    override fun getCount()=codes.size
    override fun getItem(position:Int)=codes[position]
    override fun getItemId(position:Int)=position.toLong()
    override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup):View{
     val code=getItem(position)
     return (convertView as? TextView?:label("",14,fg).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),0,dp(8),0);minHeight=dp(44)})
      .apply{text=(if(code==radioCountry)"✓  " else "")+RadioBrowse.countryName(code)}
    }
   }
   list.setOnItemClickListener{_,_,index,_->
    prefs.edit().putString("radio_country",codes[index]).apply()
    d.dismiss();render()
   }
  }
  input.addTextChangedListener(object:android.text.TextWatcher{
   override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
   override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){update(s?.toString().orEmpty())}
   override fun afterTextChanged(s:android.text.Editable?){}
  })
  update("")
 }
 private fun libraryChip(row:LinearLayout,name:String,id:Int,active:Boolean,action:()->Unit){
  val item=button(name,id,action).apply{textSize=11f;maxLines=1;minimumHeight=dp(42)}
  if(id!=0)icon(item,id,if(active)accent else muted,14)
  if(active){item.backgroundTintList=ColorStateList.valueOf(if(dark)0x3361D39C else 0x19087F4F);item.isSelected=true}
  weight(row,item)
 }
 private fun openCollection(key:String){rememberMusic();tab="library";collection=key;resetSearch();category="all";render()}
 private fun showFavorites(){openCollection("favorites")}
 private fun savedFolder():Uri?=prefs.getString("library_folder_uri",null)?.let(Uri::parse)
 private fun chooseFolder(){
  runCatching{folderPicker.launch(savedFolder()?.takeIf{LocalFolderCatalog.canRead(this,it)})}
   .onFailure{toast("Не удалось открыть выбор папки")}
 }
 private fun showLocalFolder(){
  val tree=savedFolder()
  if(tree==null||!LocalFolderCatalog.canRead(this,tree)){chooseFolder();return}
  openCollection("folder")
 }
 private fun refreshFolder(tree:Uri,open:Boolean){
  if(!LocalFolderCatalog.canRead(this,tree)){toast("Выберите папку заново");chooseFolder();return}
  val token=++folderGeneration
  val screenGeneration=generation
  folderWork?.cancel(true)
  showStatus("Читаем папку…")
  folderWork=folderWorker.submit{
   val result=runCatching{
    val scan=LocalFolderCatalog.scan(applicationContext,tree)
    if(token!=folderGeneration||Thread.currentThread().isInterrupted)throw InterruptedException()
    dao.replaceFolder(tree.toString(),scan.tracks,scan.complete)
    scan
   }
   ui.post{
    if(isDestroyed||token!=folderGeneration)return@post
    result.onSuccess{scan->
     prefs.edit().putString("library_folder_uri",tree.toString()).putString("library_folder_name",scan.label).apply()
     if(generation==screenGeneration||tab=="library"&&collection=="folder"){
      if(open||collection!="folder")openCollection("folder")else load()
      if(!scan.complete)toast("Папка слишком большая. Показана часть файлов.")
     }
    }.onFailure{error->
     if(generation==screenGeneration)showStatus(if(error is SecurityException)"Выберите папку заново" else "Не удалось прочитать папку. Повторить"){if(error is SecurityException)chooseFolder()else refreshFolder(tree,open)}
    }
   }
  }
 }
 private fun playLibrary(shuffle:Boolean?,selected:Track?=null){
  val p=controller?:return
  val rows=if(selected==null||displayed.any{it.id==selected.id})displayed.toList()else listOf(selected)
  val start=rows.indexOfFirst{it.id==selected?.id}.coerceAtLeast(0)
  val request=++alternativeRequest
  io.execute{
   val result=runCatching{
    dao.rememberAll(rows)
    val copies=dao.lookupTracks(rows.map{LibraryLinks.offlineId(it.id)})
    val eligible=rows.mapIndexedNotNull{i,t->
     val copy=copies[LibraryLinks.offlineId(t.id)]
     if(Rules.playable(t)||t.local&&readableOffline(this,t)||copy!=null&&readableOffline(this,copy))i to t.media()else null
    }
    val index=if(shuffle==true&&eligible.isNotEmpty())eligible.indices.random()else eligible.indexOfFirst{it.first>=start}
    eligible.map{it.second} to index
   }
   ui.post{
    if(!visible||controller!==p||request!=alternativeRequest)return@post
    result.onSuccess{(items,index)->
     if(items.isEmpty()||index<0){p.pause();p.stop();return@onSuccess}
     if(shuffle!=null)p.shuffleModeEnabled=shuffle
     p.setMediaItems(items,index,0L);p.prepare();p.play()
    }.onFailure{playbackDiagnostic="Не удалось открыть сохранённую очередь"}
   }
  }
 }
 private fun libraryMenu(){val(d,c)=dialog("Медиатека")
  choice(c,"Выбрать другую папку",R.drawable.lucide_library){d.dismiss();chooseFolder()}
  choice(c,"История",R.drawable.lucide_clock){d.dismiss();openCollection("history")}
  choice(c,"Скачанная музыка",R.drawable.lucide_download){d.dismiss();openCollection("downloads")}
  choice(c,"Активные загрузки",R.drawable.lucide_download){d.dismiss();activeDownloads()}
  choice(c,"Настройки загрузок",R.drawable.lucide_settings){d.dismiss();downloadPreferences()}
  choice(c,"Системные загрузки",R.drawable.lucide_download){runCatching{startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))}.onFailure{toast("Список загрузок недоступен")}}
  choice(c,"Создать плейлист",R.drawable.lucide_plus){d.dismiss();newPlaylist()}
  io.execute{val lists=dao.playlists();ui.post{if(d.isShowing)lists.forEach{p->choice(c,p.name,R.drawable.lucide_list){d.dismiss();openCollection("list:"+p.name)}}}}
 }
 private fun activeDownloads(){
  val(d,c)=dialog("Активные загрузки")
  val rows=vertical();wide(c,rows,4)
  wide(rows,label("Загрузка списка…",13,muted),4)
  var last:List<Downloads.Active>?=null
  val refresh=object:Runnable{
   override fun run(){
    if(!visible||isDestroyed||!d.isShowing)return
    io.execute{
     val result=runCatching{Downloads.active(applicationContext)}
     ui.post{
      if(!visible||isDestroyed||!d.isShowing)return@post
      result.onSuccess{items->
       if(items!=last){
        last=items;rows.removeAllViews()
        if(items.isEmpty())wide(rows,label("Нет активных загрузок",14,muted),4)
        for(item in items){
         val line=horizontal();weight(line,label(item.title.ifBlank{"Аудиофайл"},14,fg,true))
         addIcon(line,R.drawable.lucide_close,"Отменить загрузку"){
          io.execute{
           val canceled=runCatching{Downloads.cancel(applicationContext,item.id)}.getOrDefault(false)
           ui.post{if(d.isShowing)toast(if(canceled)"Загрузка отменена" else "Загрузка уже завершилась или недоступна")}
          }
         }
         wide(rows,line,4)
         val state=when(item.status){android.app.DownloadManager.STATUS_RUNNING->"Скачивание";android.app.DownloadManager.STATUS_PAUSED->"Ожидание сети";else->"В очереди"}
         val percent=item.percent
         wide(rows,label(state+(percent?.let{" · "+it+"%"}?:""),12,muted),2)
         val bar=ProgressBar(this@MainActivity,null,android.R.attr.progressBarStyleHorizontal).apply{
          max=100;isIndeterminate=percent==null;if(percent!=null)progress=percent
         }
         wide(rows,bar,8)
        }
       }
      }.onFailure{last=null;rows.removeAllViews();wide(rows,label("Не удалось получить состояние загрузок",13,muted),4)}
      // Only poll while the download sheet is visible; no global periodic requests.
      ui.postDelayed(this,1500)
     }
    }
   }
  }
  refresh.run()
 }
 private fun newPlaylist(track:Track?=null){
  val(d,c)=dialog("Новый плейлист");val input=field(c,"Название")
  choice(c,"Сохранить",R.drawable.lucide_check){
   val name=input.text?.toString()?.trim().orEmpty().take(80)
   if(name.isBlank()){input.error="Введите название";return@choice}
   savePlaylist(d,name,track)
  }
 }
 private fun savePlaylist(d:BottomSheetDialog,name:String,track:Track?){
  io.execute{val result=runCatching{if(track==null)dao.playlist(Playlist(name))else dao.add(name,track)}
   ui.post{if(!isDestroyed&&d.isShowing)result.onSuccess{
    d.dismiss();toast(if(track==null)"Плейлист сохранён" else "Добавлено в $name")
    if(tab=="library"&&collection=="list:"+name)load()
   }.onFailure{toast("Не удалось сохранить плейлист")}}
  }
 }
 private fun pickPlaylist(t:Track){
  val(d,c)=dialog("Добавить в плейлист")
  choice(c,"Новый плейлист",R.drawable.lucide_plus){d.dismiss();newPlaylist(t)}
  io.execute{val result=runCatching{dao.playlists()}
   ui.post{if(d.isShowing)result.onSuccess{lists->
    lists.forEach{p->choice(c,p.name,R.drawable.lucide_list){savePlaylist(d,p.name,t)}}
   }.onFailure{wide(c,label("Не удалось открыть список плейлистов",13,muted),4)}}
  }
 }
 private fun addPlayingToPlaylist(){
  val id=controller?.currentMediaItem?.mediaId?:run{toast("Сначала запустите трек");return}
  io.execute{val t=runCatching{dao.track(id)}.getOrNull();ui.post{
   if(!isDestroyed&&visible&&controller?.currentMediaItem?.mediaId==id){
    if(t!=null)pickPlaylist(t)else toast("Не удалось открыть трек")
   }
  }}
 }
 private fun localTrack(uri:Uri,originalName:String?=null):Track{
  require(Downloads.verifyAudio(this,uri)||LocalAudioFormats.recognized(this,uri,originalName?:ExternalAudio.name(this,uri))){"Файл не содержит распознаваемое аудио"}
  var name=uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank{"Аудиофайл"}
  contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())name=it.getString(0)?:name}
  if(originalName!=null)name=LocalFolderCatalog.displayTitle(originalName)
  val metadata=OfflineArtwork.read(this,uri)
  var artist="";val mr=MediaMetadataRetriever()
  try{mr.setDataSource(this,uri);name=mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf{it.isNotBlank()}?:name;artist=mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()}catch(_:Exception){}finally{runCatching{mr.release()}}
  return Track("local:"+uri.toString(),name,artist,uri.toString(),"Локальный файл",artwork=metadata.picture?.let(OfflineArtwork::jpeg)?.let{OfflineArtwork.localUri(this,it)}.orEmpty(),local=true,album=metadata.album)
 }
 private fun offerAlternative(p:Player){
  val id=p.currentMediaItem?.mediaId?:return
  if(id==lastAlternativeId||id.startsWith("local:")||id.startsWith("download:")||id.startsWith("radio:"))return
  lastAlternativeId=id;val token=++alternativeRequest
  network.execute{
   val options=runCatching{val t=dao.track(id)?:return@runCatching emptyList<Track>();if(WebPlaybackRoute.key(t.source)!=null||t.source=="Easy Apps")return@runCatching emptyList<Track>();Catalog.alternatives(applicationContext,t)}.getOrDefault(emptyList())
   ui.post{
    if(!visible||isDestroyed||token!=alternativeRequest||controller?.currentMediaItem?.mediaId!=id||controller?.isPlaying==true)return@post
    if(options.isNotEmpty()){
     val(d,c)=dialog("Доступная альтернативная запись")
     wide(c,label("Тот же исполнитель и название. Выберите источник для воспроизведения.",12,muted),4)
     for(t in options.take(6))choice(c,t.source+" · "+t.title,R.drawable.lucide_play){d.dismiss();play(t)}
    }
   }
  }
 }
 private fun findInPlayableSources(t:Track){
  if(WebPlaybackRoute.key(t.source)!=null||t.source=="Музпортал"){checkSelectedSource(t);return}
  val(d,c)=dialog(t.title)
  wide(c,label(t.artist,14,muted),4)
  wide(c,label(SourcePlaybackStatus.message(t.source,"CATALOG_ONLY"),13,muted),6)
  choice(c,"Найти эту песню в другом источнике",R.drawable.lucide_search){d.dismiss();searchExactAlternative(t)}
 }
 private fun searchExactAlternative(t:Track){
  val token=++alternativeRequest
  val(d,c)=dialog(t.title)
  wide(c,label(t.artist,14,muted),4)
  val resultBox=vertical();wide(c,resultBox,4)
  wide(resultBox,label("Ищем точное совпадение в доступных аудио-API…",13,muted),6)
  network.execute{
   val result=runCatching{Catalog.alternatives(applicationContext,t,explicit=true)}
   ui.post{
    if(isDestroyed||!visible||token!=alternativeRequest||!d.isShowing)return@post
    resultBox.removeAllViews()
    result.onSuccess{rows->
     if(rows.isEmpty())wide(resultBox,label("Точное совпадение не найдено. Другая композиция не будет подставлена.",13,muted),6)
     else rows.take(8).forEach{row->choice(resultBox,row.source+" · "+row.title,R.drawable.lucide_play){d.dismiss();play(row)}}
    }.onFailure{wide(resultBox,label(Catalog.describe(it),13,muted),6)}
    choice(resultBox,"Повторить поиск",R.drawable.lucide_refresh){d.dismiss();searchExactAlternative(t)}
   }
  }
 }
 private fun checkSelectedSource(t:Track){
  val token=++alternativeRequest
  val(d,c)=dialog(t.title)
  wide(c,label(t.artist+" · "+t.source,14,muted),4)
  val resultBox=vertical();wide(c,resultBox,4)
  wide(resultBox,label("Проверяем воспроизведение только в "+t.source+"…",13,muted),6)
  network.execute{
   val language=musicLanguage
   val direct=runCatching{
    if(t.source=="Музпортал")PublicTrackStream.Inspection(PublicMusicCatalog.resolveMuzportal(t),"CATALOG_ONLY")
    else ProviderNetworkAdapter.resolveInspection(applicationContext,t,language)
   }
   ui.post{
    if(isDestroyed||!visible||token!=alternativeRequest||!d.isShowing)return@post
    val inspection=direct.getOrNull()
    val resolved=inspection?.track
    if(resolved!=null&&Rules.playable(resolved)&&resolved.source==t.source&&SearchFusion.exact(t,resolved)){d.dismiss();displayed=displayed.map{if(it.id==resolved.id)resolved.copy(favorite=it.favorite)else it};adapter?.submitList(displayed);playResolved(resolved);return@post}
    resultBox.removeAllViews()
    playbackDiagnostic=direct.exceptionOrNull()?.let{Catalog.describe(it)}?:inspection?.summary().orEmpty()
    val error=direct.exceptionOrNull()
    val info=if(error is Z3PublishedAudio.SecureConnectionFailure)
     "Z3.FM не установил защищённое соединение для этой песни. Шифрование не отключается."
    else SourcePlaybackStatus.message(t.source,inspection?.reason,(error as? CatalogHttp)?.code,networkError=error!=null)
    wide(resultBox,label(info,13,muted),6)
    if(ProviderNetworkAdapter.hasDownloadCheck(this,t))choice(resultBox,"Проверить скачивание",R.drawable.lucide_download){d.dismiss();requestDownload(t)}
    choice(resultBox,"Найти эту песню в другом источнике",R.drawable.lucide_search){d.dismiss();searchExactAlternative(t)}
    choice(resultBox,"Повторить проверку "+t.source,R.drawable.lucide_refresh){d.dismiss();checkSelectedSource(t)}
   }
  }
 }
 private fun play(t:Track){if(tab=="library"){playLibrary(null,t);return};if(t.source=="Easy Apps"&&!Rules.playable(t)){val(d,c)=dialog(t.title);wide(c,label("Сервер не предоставил поддерживаемый аудиопоток",13,muted),6);choice(c,"Найти эту песню в другом источнике",R.drawable.lucide_search){d.dismiss();searchExactAlternative(t)};choice(c,"Обновить каталог",R.drawable.lucide_refresh){d.dismiss();load(true)};return};if(!Rules.playable(t)){findInPlayableSources(t);return};playResolved(t)}
 private fun playResolved(t:Track,shuffle:Boolean?=null){
  alternativeRequest++
  if(t.id!=controller?.currentMediaItem?.mediaId)lastAlternativeId=""
  if(!Rules.playable(t)){toast("Аудиопоток недоступен");return}
  val p=controller?:run{toast("Подключение плеера");return}
  val inCatalog=displayed.any{it.id==t.id}
  val scope=nextCursor?.takeIf{tab=="music"&&inCatalog&&pageProvider.isNotBlank()}?.let{
   CatalogQueueScope(pageProvider,query,catalogMode(),musicLanguage,artistFilter,it)
  }
  val list=if(inCatalog)displayed.map{if(it.id==t.id)t else it}.filter{Rules.playable(it)||(scope!=null&&LazyCatalogPlayback.eligible(it))}else listOf(t)
  val index=list.indexOfFirst{it.id==t.id}.coerceAtLeast(0)
  val playRequest=alternativeRequest
  io.execute{
   val result=runCatching{dao.rememberAll(list);list.map{it.media()}}
   ui.post{
    if(!visible||controller!==p||playRequest!=alternativeRequest)return@post
    result.onSuccess{items->
     if(scope!=null){
      val args=scope.bundle().apply{
       putStringArrayList("ids",ArrayList(list.map{it.id}));putString("selected",t.id)
       if(shuffle!=null)putBoolean("shuffle",shuffle)
      }
      val command=p.sendCustomCommand(SessionCommand(CatalogQueueScope.COMMAND,Bundle.EMPTY),args)
      command.addListener({
       if(!isDestroyed&&visible&&controller===p&&playRequest==alternativeRequest){
        if(runCatching{command.get().resultCode}.getOrNull()!=0)toast("Не удалось открыть очередь")
       }
      },ContextCompat.getMainExecutor(this))
     }else{
      if(shuffle!=null)p.shuffleModeEnabled=shuffle
      p.setMediaItems(items,index,0);p.prepare();p.play()
     }
    }.onFailure{toast("Не удалось открыть очередь")}
   }
  }
 }
 private fun toggle(){alternativeRequest++;val p=controller?:return;if(p.playWhenReady)p.pause() else{if(p.mediaItemCount>0&&p.playbackState==Player.STATE_IDLE)p.prepare();p.play()}}
 private fun favoriteIcon(button:MaterialButton,selected:Boolean){
  icon(button,if(selected)R.drawable.heart_filled else R.drawable.lucide_heart,if(selected)c(if(dark)"#58DC88" else "#187745") else muted)
  button.contentDescription=if(selected)"Убрать из избранного" else "В избранное"
  button.tooltipText=button.contentDescription
 }
 private fun favorite(t:Track){io.execute{val result=runCatching{dao.toggle(t)};ui.post{if(!isDestroyed){result.onSuccess{on->toast(if(on)"Добавлено в избранное" else "Удалено из избранного");if(LibraryLinks.sameSong(playerFavoriteId,t.id)){playerFavoriteId=null;updateFavoriteButton()};if(LibraryLinks.sameSong(miniActionId,t.id))updateMiniActions(force=true);if(tab=="library")load()else{displayed=displayed.map{if(LibraryLinks.sameSong(it.id,t.id))it.copy(favorite=on)else it};adapter?.submitList(displayed)}}.onFailure{playerFavoriteId=null;updateFavoriteButton();updateMiniActions(force=true);toast("Не удалось сохранить избранное")}}}}}
 private fun trackMenu(t:Track){val(d,c)=dialog(t.title)
  if(t.artist.isNotBlank())wide(c,artistLink(t.artist){openArtist(t)},8) else wide(c,label(t.source,13,muted),8)
  if(Rules.playable(t)){
   val title=if(controller?.currentMediaItem!=null)"Играть следующей" else "Добавить в очередь"
   choice(c,title,R.drawable.lucide_list){d.dismiss();playNext(t)}
  }
  choice(c,if(t.favorite)"Убрать из избранного" else "В избранное",R.drawable.lucide_heart){d.dismiss();favorite(t)}
  val page=WebPlaybackRoute.trackPage(t)
  val downloadable=Rules.canSave(t)
  val canCheckDownload=ProviderNetworkAdapter.hasDownloadCheck(this,t)
  if(downloadable||canCheckDownload)choice(c,if(downloadable)"Скачать" else "Проверить скачивание",R.drawable.lucide_download){d.dismiss();requestDownload(t)}
  else if(!t.local&&t.source!="Радио")choice(c,"Скачивание недоступно",R.drawable.lucide_download){toast(if(t.source=="Зайцев.NET")"Сервер не предоставил файл для скачивания" else "Источник не предоставил разрешённый файл для скачивания")}
  choice(c,"Добавить в плейлист",R.drawable.lucide_list){d.dismiss();pickPlaylist(t)}
  if(tab=="library"&&collection.startsWith("list:")){
   val name=collection.removePrefix("list:")
   choice(c,"Убрать из плейлиста",R.drawable.lucide_close){
    io.execute{val outcome=runCatching{dao.remove(name,t.id)};ui.post{
     if(isDestroyed||!d.isShowing)return@post
     outcome.onSuccess{d.dismiss();if(tab=="library"&&collection=="list:"+name)load()}.onFailure{toast("Не удалось убрать трек из плейлиста")}
    }}
   }
  }
  if(t.source=="Easy Apps"&&!Rules.playable(t)){wide(c,label("У трека нет доступного потока. Обновите каталог.",12,muted),4);return}
  if(!Rules.playable(t)){choice(c,"Проверить доступное аудио",R.drawable.lucide_search){d.dismiss();findInPlayableSources(t)};return}
  if(page==null&&Rules.https(t.sourcePage)&&t.source!="Easy Apps")choice(c,"Страница источника",R.drawable.lucide_external){open(t.sourcePage)}
  if(t.license.isNotBlank()){wide(c,label("Лицензия: ${t.license.uppercase()} · ${t.artist}",12,muted),4);if(Rules.https(t.licenseUrl))choice(c,"Условия лицензии",R.drawable.lucide_external){open(t.licenseUrl)}}
 }
 private fun playerSheet(){
  val(d,c)=dialog("Плеер",headerAction={row,current->
   addIcon(row,R.drawable.lucide_more,"Ещё в плеере"){current.dismiss();playerActions()}
  })
  val available=(resources.displayMetrics.widthPixels-dp(36)).coerceAtLeast(dp(96))
  val heightLimit=(resources.displayMetrics.heightPixels*0.45f).toInt().coerceAtLeast(dp(96))
  val coverSize=minOf(available,heightLimit,dp(420))
  val art=art(200).apply{scaleType=ImageView.ScaleType.CENTER_CROP}
  c.addView(art,LinearLayout.LayoutParams(coverSize,coverSize).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)})
  playerArt=art
  var downX=0f;var downY=0f;art.setOnTouchListener{v,event->when(event.actionMasked){MotionEvent.ACTION_DOWN->{downX=event.x;downY=event.y;true};MotionEvent.ACTION_UP->{val dx=event.x-downX;val dy=event.y-downY;if(kotlin.math.abs(dx)>dp(48)&&kotlin.math.abs(dx)>kotlin.math.abs(dy)){if(dx<0)controller?.seekToNextMediaItem()else controller?.seekToPreviousMediaItem()}else v.performClick();true};else->true}};art.contentDescription="Обложка. Смахните влево или вправо для переключения трека"
  playerTitle=label("",22,fg,true);wide(c,playerTitle!!,5);playerArtist=artistLink(""){openPlayingArtist()};wide(c,playerArtist!!,8);playerSource=horizontal();wide(c,playerSource!!,4);playerSourceId=""
  seek=SeekBar(theme()).apply{max=1000;progressTintList=ColorStateList.valueOf(accent);thumbTintList=ColorStateList.valueOf(accent);setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onStartTrackingTouch(bar:SeekBar?){drag=true};override fun onProgressChanged(bar:SeekBar?,value:Int,user:Boolean){if(user){val duration=controller?.duration?:0L;if(duration>0)timeLabel?.text=Rules.duration(duration*value/1000)}};override fun onStopTrackingTouch(bar:SeekBar?){val p=controller;if(p!=null&&p.duration>0&&p.isCurrentMediaItemSeekable)p.seekTo(p.duration*(bar?.progress?:0)/1000);drag=false}})};wide(c,seek!!,4);timeLabel=label("",12,muted);wide(c,timeLabel!!,4)
  val controls=horizontal().apply{gravity=Gravity.CENTER};playerFavorite=addIcon(controls,R.drawable.lucide_heart,"В избранное"){val t=playerFavoriteTrack;if(t!=null&&controller?.currentMediaItem?.mediaId==t.id){playerFavorite?.isEnabled=false;favorite(t)}};playerFavorite?.isEnabled=false;addIcon(controls,R.drawable.lucide_shuffle,"Случайный порядок"){controller?.let{it.shuffleModeEnabled=!it.shuffleModeEnabled;toast(if(it.shuffleModeEnabled)"Случайный порядок включён" else "Случайный порядок выключен")}};addIcon(controls,R.drawable.lucide_skipback,"Предыдущая"){controller?.seekToPreviousMediaItem()}
  playerPlay=iconButton(R.drawable.lucide_play,"Воспроизвести или приостановить"){toggle()}.apply{backgroundTintList=ColorStateList.valueOf(accent);iconTint=ColorStateList.valueOf(if(dark)bg else Color.WHITE);cornerRadius=dp(28);iconSize=dp(26)};controls.addView(playerPlay,LinearLayout.LayoutParams(dp(58),dp(58)))
  addIcon(controls,R.drawable.lucide_skipnext,"Следующая"){controller?.seekToNextMediaItem()};addIcon(controls,R.drawable.lucide_repeat,"Повтор"){controller?.let{it.repeatMode=(it.repeatMode+1)%3;toast(when(it.repeatMode){Player.REPEAT_MODE_ONE->"Повтор композиции";Player.REPEAT_MODE_ALL->"Повтор очереди";else->"Повтор выключен"})}};playerDownload=addIcon(controls,R.drawable.lucide_download,"Скачать текущую композицию"){val t=playerDownloadTrack;if(t!=null&&controller?.currentMediaItem?.mediaId==t.id)requestDownload(t)};playerDownload?.isEnabled=false;for(i in 0 until controls.childCount){val child=controls.getChildAt(i);if(child!==playerPlay)child.layoutParams=LinearLayout.LayoutParams(0,dp(44),1f)};wide(c,controls,8)
  val actions=horizontal()
  weight(actions,button("В плейлист",R.drawable.lucide_list){addPlayingToPlaylist()}.apply{minimumHeight=dp(44)})

  wide(c,actions,0);artKey="";updatePlayer()
 }
 private fun playerActions(){
  val(d,c)=dialog("Ещё",closeAction={playerSheet()})
  choice(c,"Очередь",R.drawable.lucide_list){d.dismiss();queue()}
  choice(c,"Таймер сна",R.drawable.lucide_clock){d.dismiss();sleep()}
 }
 private fun playNext(t:Track){
  val p=controller?:run{toast("Подключение плеера");return}
  if(!Rules.playable(t)||!p.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)){toast("Трек нельзя добавить в очередь");return}
  io.execute{val saved=runCatching{dao.remember(t)}
   ui.post{if(!isDestroyed&&visible&&controller===p)saved.onSuccess{
    val ids=(0 until p.mediaItemCount).map{p.getMediaItemAt(it).mediaId}
    val plan=PlayNextPlan.target(ids,p.currentMediaItemIndex,t.id)
    if(plan==null){toast("Этот трек уже играет");return@onSuccess}
    when{
     plan.moveFrom==null->p.addMediaItem(plan.position,t.media())
     plan.moveFrom!=plan.position->p.moveMediaItem(plan.moveFrom,plan.position)
    }
    // An explicitly chosen next track takes priority over shuffle and repeat-one.
    if(p.shuffleModeEnabled)p.shuffleModeEnabled=false
    if(p.repeatMode==Player.REPEAT_MODE_ONE)p.repeatMode=Player.REPEAT_MODE_OFF
    if(ids.isEmpty())p.prepare()
    toast(if(ids.isEmpty())"Добавлено в очередь" else "Будет играть следующим")
   }.onFailure{toast("Не удалось добавить трек в очередь")}}
  }
 }
 private data class QueueEntry(val index:Int,val mediaId:String,val caption:String,val current:Boolean)
 private class QueueHolder(val action:MaterialButton):RecyclerView.ViewHolder(action)
 private fun queue(){
  val(d,c)=dialog("Очередь воспроизведения",scrollable=false)
  val p=controller
  if(p==null||p.mediaItemCount==0){wide(c,label("Очередь пока пуста",14,muted),8);return}
  val current=p.currentMediaItemIndex.coerceIn(0,p.mediaItemCount-1)
  val next=p.nextMediaItemIndex.takeIf{p.repeatMode!=Player.REPEAT_MODE_ONE&&it in 0 until p.mediaItemCount&&it!=current}
  val indices=(listOfNotNull(current,next)+(current+1 until p.mediaItemCount)).distinct()
  val entries=indices.map{i->
   val item=p.getMediaItemAt(i)
   val name=item.mediaMetadata.title?.toString().orEmpty().ifBlank{"Композиция"}
   val singer=item.mediaMetadata.artist?.toString().orEmpty()
   val prefix=when(i){current->if(p.repeatMode==Player.REPEAT_MODE_ONE)"Сейчас · повтор · " else "Сейчас · ";next->"Следующая · ";else->""}
   QueueEntry(i,item.mediaId,prefix+name+if(singer.isBlank())"" else " · "+singer,i==current)
  }
  val list=RecyclerView(this).apply{
   layoutManager=LinearLayoutManager(this@MainActivity)
   itemAnimator=null
   adapter=object:RecyclerView.Adapter<QueueHolder>(){
    override fun getItemCount()=entries.size
    override fun onCreateViewHolder(parent:ViewGroup,type:Int):QueueHolder=
     QueueHolder(button("",action={}).apply{
      gravity=Gravity.START or Gravity.CENTER_VERTICAL;maxLines=2
      layoutParams=RecyclerView.LayoutParams(-1,dp(53))
     })
    override fun onBindViewHolder(holder:QueueHolder,i:Int){
     val row=entries[i];val action=holder.action
     action.text=row.caption;icon(action,if(row.current)R.drawable.lucide_play else R.drawable.lucide_music)
     action.setOnClickListener{
      if(controller!==p){toast("Очередь изменилась");d.dismiss();return@setOnClickListener}
      val target=row.index.takeIf{it in 0 until p.mediaItemCount&&p.getMediaItemAt(it).mediaId==row.mediaId}
       ?: (0 until p.mediaItemCount).firstOrNull{p.getMediaItemAt(it).mediaId==row.mediaId}
      if(target==null)toast("Трека уже нет в очереди")else{p.seekTo(target,0);p.play()}
      d.dismiss()
     }
    }
   }
  }
  c.addView(list,LinearLayout.LayoutParams(-1,dp((53*entries.size).coerceAtMost(430))))
 }
 private fun artistLink(name:String,action:()->Unit)=label(name,14,accent).apply{
  paintFlags=paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
  contentDescription=if(name.isBlank())"Песни исполнителя" else "Песни исполнителя: "+name
  setPadding(0,dp(5),0,dp(5))
  setOnClickListener{action()}
 }
 private fun openPlayingArtist(){
  val id=controller?.currentMediaItem?.mediaId?:return
  io.execute{val row=runCatching{dao.track(id)}.getOrNull();ui.post{
   if(!isDestroyed&&visible&&controller?.currentMediaItem?.mediaId==id){
    if(row?.artist.isNullOrBlank())toast("Исполнитель не указан")else openArtist(row!!)
   }
  }}
 }
 private fun openArtist(track:Track){
  val name=ArtistQuery.display(track.artist)
  if(name.isBlank()){toast("Исполнитель не указан");return}
  sheet?.dismiss()
  provider=ArtistQuery.provider(track.source)?:provider
  artistSeedRows=(listOf(track)+displayed).filter{ArtistQuery.provider(it.source)==provider&&ArtistQuery.matches(name,it.artist)}.distinctBy{it.id}
  prefs.edit().putString("content_language","all").apply()
  tab="music";category="all";query=name;artistFilter=name
  render()
 }
 private fun sleep(){val(d,c)=dialog("Таймер сна");for(minutes in listOf(0,15,30,45,60,90,120))choice(c,if(minutes==0)"Выключить" else "$minutes мин",R.drawable.lucide_clock){controller?.sendCustomCommand(SessionCommand("dk.musicday.SLEEP",Bundle.EMPTY),Bundle().apply{putInt("minutes",minutes)});d.dismiss();toast(if(minutes==0)"Таймер выключен" else "Остановка через $minutes мин")}}
 private fun equalizerDialog(back:()->Unit={settings()}){
  val(d,c)=dialog("Эквалайзер",closeAction=back)
  val message=label("Проверяем полосы эквалайзера…",13,muted)
  wide(c,message,6)
  val controls=vertical();wide(c,controls,0)
  fun request(action:String, configure:Bundle.()->Unit={}, onFailure:()->Unit={}, then:(Bundle)->Unit){
   val p=controller
   if(p==null||p.currentMediaItem==null){message.text="Сначала включите музыку";message.visibility=View.VISIBLE;onFailure();return}
   val args=Bundle().apply{putString("action",action);configure()}
   val f=p.sendCustomCommand(SessionCommand("dk.musicday.EQUALIZER",Bundle.EMPTY),args)
   f.addListener({
    if(isDestroyed||!d.isShowing)return@addListener
    val result=runCatching{f.get()}.getOrNull()
    if(result?.resultCode==0){message.visibility=View.GONE;then(result.extras)}
    else{message.text="На этом аудиовыходе эквалайзер недоступен";message.visibility=View.VISIBLE;onFailure()}
   },ContextCompat.getMainExecutor(this))
  }
  fun nameFor(preset:Int)=EqualizerPresets.names.getOrNull(preset)?: "Своя настройка"
  fun draw(data:Bundle){
   val freqs=data.getIntArray("freqs")?:return
   val levels=data.getIntArray("levels")?:return
   val low=data.getInt("min");val high=data.getInt("max")
   if(freqs.isEmpty()||freqs.size!=levels.size||high<=low)return
   controls.removeAllViews()
   val enabled=data.getBoolean("enabled")
   val selected=data.getInt("preset")
   val power=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
    text="Эквалайзер";setTextColor(fg);isChecked=enabled
    setPadding(dp(8),dp(2),dp(8),dp(2));minimumHeight=dp(44)
    contentDescription="Включить или выключить эквалайзер"
   }
   wide(controls,power,6)
   val preset=button(nameFor(selected),R.drawable.lucide_chevron_down){}.apply{
    minimumHeight=dp(44);backgroundTintList=null;background=glass(14,true)
    contentDescription="Выбрать пресет эквалайзера"
   }
   wide(controls,preset,6)
   val presets=vertical().apply{visibility=View.GONE}
   val options=(1 until EqualizerPresets.names.size).toList().chunked(2)
   for(pair in options){
    val line=horizontal()
    for(index in pair){
     val item=button(EqualizerPresets.names[index],if(index==selected)R.drawable.lucide_check else 0){
      request("preset",{putInt("preset",index)}){draw(it)}
     }.apply{
      minimumHeight=dp(42);backgroundTintList=null;background=glass(12,true)
      setTextColor(if(index==selected)accent else fg);isSelected=index==selected
     }
     line.addView(item,LinearLayout.LayoutParams(0,dp(44),1f).apply{setMargins(dp(3),dp(2),dp(3),dp(2))})
    }

    wide(presets,line,2)
   }
   wide(controls,presets,6)
   preset.setOnClickListener{presets.visibility=if(presets.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
   power.setOnCheckedChangeListener{_,value->
    power.isEnabled=false
    request("enabled",{putBoolean("enabled",value)},onFailure={draw(data)}){draw(it)}
   }
   for(i in freqs.indices){
    val frequency=EqualizerPresets.frequencyLabel(freqs[i])
    val line=horizontal();weight(line,label(frequency,13,fg,true))
    val value=label(EqualizerPresets.gainLabel(levels[i]),13,muted);line.addView(value)
    wide(controls,line,0)
    val bar=SeekBar(theme()).apply{
     max=high-low;progress=levels[i].coerceIn(low,high)-low;isEnabled=enabled
     progressTintList=ColorStateList.valueOf(accent);thumbTintList=ColorStateList.valueOf(accent)
     contentDescription="Частота "+frequency
    }
    bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
     private var dragging=false
     private fun commit(level:Int){request("band",{putInt("band",i);putInt("level",level)}){response->preset.text=nameFor(response.getInt("preset"))}}
     override fun onStartTrackingTouch(view:SeekBar?){dragging=true}
     override fun onProgressChanged(view:SeekBar?,progress:Int,fromUser:Boolean){
      value.text=EqualizerPresets.gainLabel(progress+low)
      if(fromUser&&!dragging)commit(progress+low)
     }
     override fun onStopTrackingTouch(view:SeekBar?){dragging=false;view?.let{commit(it.progress+low)}}
    })
    wide(controls,bar,5)
   }
  }
  request("state"){draw(it)}
 }
 private fun selectMusicLanguage(value:String){
  val selected=MusicLanguage.forProvider(provider,value)
  val hasSearch=query.isNotBlank()||artistFilter!=null
  if(selected==musicLanguage&&!hasSearch)return
  resetSearch()
  prefs.edit().putString("content_language",selected).apply()
  if(category in setOf("ru","uk"))category="all"
  if(tab=="music")render()
 }
 private fun musicLanguageDialog(){val(d,c)=dialog("Язык музыки");wide(c,label("Подборка по названиям песен. Язык интерфейса не меняется. Если язык неизвестен, песня доступна в режиме «Вся музыка».",12,muted),6)
  for((key,name) in MusicLanguage.optionsFor(provider))choice(c,name,if(key==musicLanguage)R.drawable.lucide_check else R.drawable.lucide_music){d.dismiss();selectMusicLanguage(key);if(tab!="music")settings()}
 }
 private fun sourceTools(){
  val(d,c)=dialog("Дополнительно",closeAction={settings()})
  choice(c,"Подключение источников",R.drawable.lucide_settings){d.dismiss();sourceKeys()}
  choice(c,"Диагностика",R.drawable.lucide_settings){d.dismiss();providerAdapterSettings()}
 }
 private fun providerAdapterSettings(){
  val(d,c)=dialog("Диагностика источников")
  if(catalogNotice.isNotBlank())wide(c,label(catalogNotice,12,muted),8)
  if(playbackDiagnostic.isNotBlank())wide(c,label(playbackDiagnostic,12,muted),8)
  choice(c,"Проверить доступность Easy Apps",R.drawable.lucide_refresh){
   val status=label("Проверка HTTPS…",12,muted);wide(c,status,6)
   network.execute{val result=UkrToneCatalog.checkEasyApps();ui.post{if(!isDestroyed&&d.isShowing)status.text=result}}
  }
  wide(c,label("Интеграция через API: каталог, воспроизведение и скачивание. Введите адреса, предоставленные сервисом для Sonora. Без них используется публичный каталог сайта.",13,muted),8)
  wide(c,label("Указывайте только выданные сервисом HTTPS-адреса. Прослушивание и скачивание проверяются раздельно. Не вставляйте токены в адреса.",12,muted),6)
  val sites=listOf("z3" to "Z3.FM","zaycev" to "Зайцев.NET")
  val catalogs=sites.map{(site,name)->site to field(c,"$name · каталог",ProviderNetworkAdapter.configuredCatalog(this,site).orEmpty())}
  val fields=sites.flatMap{(site,name)->
   ProviderNetworkAdapter.Operation.entries.map{op->
    val action=if(op==ProviderNetworkAdapter.Operation.PLAYBACK)"прослушивание" else "скачивание"
    Triple(site,op,field(c,"$name · $action",ProviderNetworkAdapter.configuredEndpoint(this,site,op).orEmpty()))
   }
  }
  choice(c,"Сохранить",R.drawable.lucide_check){
   val values=fields.map{(site,op,input)->Triple(site,op,input.text.toString().trim())}
   val catalogValues=catalogs.map{(site,input)->site to input.text.toString().trim()}
   if(values.any{(site,_,url)->url.isNotBlank()&&ProviderNetworkAdapter.endpoint(url,site)==null}||catalogValues.any{(site,url)->url.isNotBlank()&&ProviderNetworkAdapter.endpoint(url,site)==null}){toast("Нужен HTTPS-адрес соответствующего сервиса без ключей и параметров");return@choice}
   val editor=prefs.edit();values.forEach{(site,op,url)->editor.putString(ProviderNetworkAdapter.key(site,op),url)}
   catalogValues.forEach{(site,url)->editor.putString(ProviderNetworkAdapter.catalogKey(site),url)};editor.apply()
   d.dismiss();settings()
  }
 }
 private fun downloadPreferences(){
  val(_,c)=dialog("Настройки загрузок")
  fun policy(title:String,key:String){
   val toggle=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
    text=title;setTextColor(fg);setPadding(dp(7),dp(6),dp(7),dp(6))
    isChecked=prefs.getBoolean(key,false)
    setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean(key,checked).apply()}
   }
   wide(c,toggle,4)
  }
  policy("Скачивать только через Wi-Fi","wifi_download")
  wide(c,label("Загрузка через мобильную сеть и в роуминге разрешена. Учитывайте тариф своего оператора.",12,muted),4)
 }
 private fun sourceWebsites(){
  val(d,c)=dialog("Сайты музыкальных источников",closeAction={settings()})
  wide(c,label("Sonora — независимый плеер. Музыка и каталоги предоставляются внешними сервисами. Ссылки открываются в браузере.",12,muted),8)
  for((group,sites) in SourceWebsites.groups){
   wide(c,label(group,12,muted,true),4)
   for(site in sites){
    choice(c,site.name+" · "+android.net.Uri.parse(site.url).host,R.drawable.lucide_external){open(site.url)}
    if(site.note.isNotBlank())wide(c,label(site.note,11,muted),5)
   }
  }
 }
 private fun settings(){
  val(d,c)=dialog("Настройки")
  wide(c,label(AppVersion.installedLabel(this),13,muted).apply{setOnClickListener{d.dismiss();sourceTools()};contentDescription="Версия и дополнительные настройки"},5)
  choice(c,"Язык музыки: "+MusicLanguage.label(musicLanguage),R.drawable.lucide_music){d.dismiss();musicLanguageDialog()}
  choice(c,if(dark)"Светлая тема" else "Тёмная тема",if(dark)R.drawable.lucide_sun else R.drawable.lucide_moon){prefs.edit().putBoolean("dark",!dark).apply();d.dismiss();render()}
  choice(c,"Добавить файлы",R.drawable.lucide_plus){d.dismiss();importFiles.launch(arrayOf("audio/*","application/ogg","application/x-flac","application/x-midi","video/3gpp","video/3gpp2"))}
  choice(c,"Выбрать папку на телефоне",R.drawable.lucide_library){d.dismiss();chooseFolder()}
  val replayGain=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
   text="Выравнивать громкость музыки"
   setTextColor(fg);setPadding(dp(8),dp(6),dp(8),dp(6))
   isChecked=prefs.getBoolean("replay_gain",false)
   setOnCheckedChangeListener{_,value->prefs.edit().putBoolean("replay_gain",value).apply()}
  }
  wide(c,replayGain,4)
  val commonsBoost=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
   text="Усиление тихих записей Wikimedia";setTextColor(fg);setPadding(dp(8),dp(6),dp(8),dp(6))
   isChecked=prefs.getBoolean("commons_quiet_boost",true)
   setOnCheckedChangeListener{_,value->prefs.edit().putBoolean("commons_quiet_boost",value).apply()}
  }
  wide(c,commonsBoost,4)
  wide(c,label("Однократная коррекция тихой записи с ограничением пиков. Другие источники не меняются.",12,muted),4)
  wide(c,label("Коррекция между песнями без постоянного изменения громкости. Для новых треков без метаданных выполняется однократная оценка.",12,muted),4)
  val resume=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
   text="Продолжать с последнего места"
   setTextColor(fg);setPadding(dp(8),dp(6),dp(8),dp(6))
   isChecked=prefs.getBoolean("resume_playback",true)
   setOnCheckedChangeListener{_,value->prefs.edit().putBoolean("resume_playback",value).apply()}
  }
  wide(c,resume,4)
  for((key,title) in listOf("track_fade_in" to "Плавное начало песни","track_fade_out" to "Плавное затухание песни")){
   val fade=com.google.android.material.materialswitch.MaterialSwitch(theme()).apply{
    text=title;setTextColor(fg);setPadding(dp(8),dp(6),dp(8),dp(6))
    isChecked=prefs.getBoolean(key,prefs.getBoolean("track_fade",false))
    setOnCheckedChangeListener{_,value->prefs.edit().putBoolean(key,value).apply()}
   }
   wide(c,fade,4)
  }
  choice(c,"Источники музыки",R.drawable.lucide_library){d.dismiss();sources()}
  choice(c,"Сайты музыкальных источников",R.drawable.lucide_external){d.dismiss();sourceWebsites()}
  choice(c,"Эквалайзер",R.drawable.lucide_equalizer){d.dismiss();equalizerDialog()}
 }
 // Embedded cover data is already decoded by Media3; never download an
 // additional audio stream just to inspect tags.
 private fun rememberCommonsEmbedded(id:String?,bytes:ByteArray?){
  if(id==null||!(id.startsWith("commons:")||id.startsWith("z3:"))||bytes==null||id==lastCommonsEmbedded)return
  lastCommonsEmbedded=id
  io.execute{
   val track=dao.track(id)?.takeIf{!it.local&&(it.source=="Wikimedia Commons"&&it.artwork.isBlank()||it.source=="Z3.FM"&&Z3Catalog.knownArtwork(it.artwork)==null)}?:return@execute
   val cover=OfflineArtwork.jpeg(bytes)?.let{OfflineArtwork.localUri(applicationContext,it)}?:return@execute
   dao.rememberArtwork(track,cover)
   if(track.source=="Z3.FM")Z3ArtworkIndex.apply(applicationContext,listOf(track.copy(artwork=cover)))
   ui.post{
    if(isDestroyed)return@post
    val index=displayed.indexOfFirst{it.id==id&&it.sourcePage==track.sourcePage&&it.artwork.isBlank()}
    if(index>=0){
     displayed=displayed.toMutableList().apply{this[index]=this[index].copy(artwork=cover)}
     adapter?.submitList(displayed)
    }
   }
  }
 }
 private fun updatePlayer(){
  if(!::miniTitle.isInitialized)return;val p=controller;val md=p?.mediaMetadata
  val title=md?.title?.toString()?.takeIf{it.isNotBlank()}?:"Нет воспроизведения";val artist=md?.artist?.toString().orEmpty()
  miniTitle.text=title;miniArtist.text=artist;playerTitle?.text=title;playerArtist?.apply{text=artist;contentDescription="Песни исполнителя: "+artist}
  val a=md?.artworkUri?.toString().orEmpty();val embedded=md?.artworkData?.takeIf{it.size in 1..2_000_000};val artSignature=a+"|"+(embedded?.contentHashCode()?:0)
  rememberCommonsEmbedded(p?.currentMediaItem?.mediaId,embedded)
  if(artSignature!=artKey){artKey=artSignature;setArt(miniArt,a,embedded);playerArt?.let{art->setArt(art,a,embedded);if(android.animation.ValueAnimator.areAnimatorsEnabled()){art.animate().cancel();art.alpha=.82f;art.animate().alpha(1f).setDuration(160).start()}}}else if(a.isBlank()&&embedded==null)playerArt?.setImageResource(R.drawable.ic_musicday)
  val res=if(p?.playWhenReady==true&&p.playbackState!=Player.STATE_ENDED)R.drawable.lucide_pause else R.drawable.lucide_play;icon(miniPlay,res,if(dark)bg else Color.WHITE);playerPlay?.let{icon(it,res,if(dark)bg else Color.WHITE,26)}
  adapter?.showNowPlaying(p?.currentMediaItem?.mediaId,p?.isPlaying==true)
  updateMiniActions();updatePlayerSource();updateFavoriteButton();updateDownloadButton();updatePosition();ui.removeCallbacks(progress);if(visible&&p?.isPlaying==true)ui.postDelayed(progress,1000)
 }
 private fun updateMiniActions(force:Boolean=false){
  if(!::miniFavorite.isInitialized)return
  val id=controller?.currentMediaItem?.mediaId
  if(!force&&id==miniActionId)return
  miniActionId=id;miniTrack=null
  val generation=++miniActionGeneration
  miniFavorite.isEnabled=false;miniDownload.isEnabled=false
  icon(miniFavorite,R.drawable.lucide_heart,muted,18);icon(miniDownload,R.drawable.lucide_download,muted,18)
  miniFavorite.contentDescription="Мини-плеер: в избранное";miniDownload.contentDescription="Мини-плеер: скачивание недоступно"
  if(id==null)return
  io.execute{
   val track=runCatching{dao.track(id)?.let{t->
     val original=LibraryLinks.originalId(t.id)
     val pairId=if(original==t.id)LibraryLinks.offlineId(t.id) else original
     if(!t.favorite&&dao.track(pairId)?.favorite==true)t.copy(favorite=true)else t
    }}.getOrNull()
   ui.post{
    if(isDestroyed||generation!=miniActionGeneration||controller?.currentMediaItem?.mediaId!=id)return@post
    miniTrack=track
    miniFavorite.isEnabled=track!=null
    favoriteIcon(miniFavorite,track?.favorite==true)
    miniFavorite.contentDescription="Мини-плеер: "+miniFavorite.contentDescription.toString().lowercase(java.util.Locale.ROOT)
    miniFavorite.tooltipText=miniFavorite.contentDescription
    val direct=track?.let{Rules.canSave(it)}==true
    val check=track?.let{ProviderNetworkAdapter.hasDownloadCheck(this,it)}==true
    miniDownload.isEnabled=direct||check
    miniDownload.contentDescription=when{direct->"Мини-плеер: скачать";check->"Мини-плеер: проверить скачивание";else->"Мини-плеер: скачивание недоступно"}
    miniDownload.tooltipText=miniDownload.contentDescription
    icon(miniDownload,R.drawable.lucide_download,if(miniDownload.isEnabled)accent else muted,18)
   }
  }
 }
 private fun soundCloudLogo(parent:LinearLayout,page:String){
  val logo=ImageView(this).apply{layoutParams=LinearLayout.LayoutParams(dp(110),dp(24));setBackgroundColor(Color.rgb(18,18,18));scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="SoundCloud · открыть оригинал";load(SoundCloudProvider.LOGO);setOnClickListener{open(page)}}
  parent.addView(logo)
 }
 private fun updatePlayerSource(){
  val row=playerSource?:return;val id=controller?.currentMediaItem?.mediaId.orEmpty()
  if(id==playerSourceId)return
  playerSourceId=id;row.removeAllViews();if(!id.startsWith("sc:"))return
  io.execute{val track=dao.track(id);ui.post{if(!isDestroyed&&playerSource===row&&playerSourceId==id&&track!=null)soundCloudLogo(row,track.sourcePage)}}
 }
 private fun updateFavoriteButton(){
  val button=playerFavorite?:return
  val id=controller?.currentMediaItem?.mediaId
  if(id==playerFavoriteId)return
  playerFavoriteId=id;playerFavoriteTrack=null;button.isEnabled=false;icon(button,R.drawable.lucide_heart,muted)
  if(id==null)return
  io.execute{val track=runCatching{dao.track(id)?.let{t->
     val original=LibraryLinks.originalId(t.id)
     val pairId=if(original==t.id)LibraryLinks.offlineId(t.id) else original
     if(!t.favorite&&dao.track(pairId)?.favorite==true)t.copy(favorite=true)else t
    }}.getOrNull();ui.post{
   if(isDestroyed||playerFavorite!==button||controller?.currentMediaItem?.mediaId!=id)return@post
   playerFavoriteTrack=track;button.isEnabled=track!=null
   favoriteIcon(button,track?.favorite==true)
  }}
 }
 private fun updateDownloadButton(){
  val button=playerDownload?:return
  val id=controller?.currentMediaItem?.mediaId
  if(id==playerDownloadId)return
  playerDownloadId=id;playerDownloadTrack=null;button.isEnabled=false;icon(button,R.drawable.lucide_download,muted)
  if(id==null)return
  val generationButton=button
  io.execute{val track=runCatching{dao.track(id)}.getOrNull();ui.post{
   if(isDestroyed||playerDownload!==generationButton||controller?.currentMediaItem?.mediaId!=id)return@post
   playerDownloadTrack=track
   val allowed=track?.let{Rules.canSave(it)}==true
   val check=track?.let{ProviderNetworkAdapter.hasDownloadCheck(this,it)}==true
   generationButton.isEnabled=allowed||check
   generationButton.contentDescription=when{allowed->"Скачать текущую композицию";check->"Проверить скачивание";else->"Скачивание не предоставлено источником"}
   generationButton.tooltipText=generationButton.contentDescription
   icon(generationButton,R.drawable.lucide_download,if(allowed||check)accent else muted)
  }}
 }
 private fun canMiniSeek(p:MediaController)=p.duration>0&&p.isCurrentMediaItemSeekable&&!p.isCurrentMediaItemLive
 private fun updatePosition(){
  val p=controller
  val duration=p?.duration?:0L
  val pos=p?.currentPosition?.coerceAtLeast(0L)?:0L
  val current=p?.currentMediaItem
  val percent=if(duration>0)(pos.coerceAtMost(duration)*1000/duration).toInt() else 0
  if(::miniSeek.isInitialized){
   val enabled=p!=null&&canMiniSeek(p)
   miniSeek.isEnabled=enabled
   if(!miniDragging||current!=miniGesture){
    miniSeek.progress=percent
    miniElapsed.text=if(duration>0)Rules.duration(pos) else "—"
   }
   miniTotal.text=if(duration>0)Rules.duration(duration) else if(p?.isCurrentMediaItemLive==true)"Эфир" else "—"
  }
  seek?.isEnabled=p!=null&&duration>0&&p.isCurrentMediaItemSeekable
  if(!drag){seek?.progress=percent;timeLabel?.text=if(duration>0)Rules.duration(pos)+" / "+Rules.duration(duration) else if((p?.mediaItemCount?:0)>0)"Прямой эфир / неизвестная длительность" else "—"}
 }
 private inner class Rows:ListAdapter<Track,Rows.Holder>(object:DiffUtil.ItemCallback<Track>(){override fun areItemsTheSame(a:Track,b:Track)=a.id==b.id;override fun areContentsTheSame(a:Track,b:Track)=a==b}){
  inner class Holder(val row:LinearLayout,val img:ImageView,val title:TextView,val artist:TextView,val fav:MaterialButton,val save:MaterialButton,val more:MaterialButton,val attribution:LinearLayout,val bars:NowPlayingBars):RecyclerView.ViewHolder(row){
   val idleBackground=glass(16)
   val activeBackground=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(
    c(if(dark)"#244840" else "#D5F2E6"),c(if(dark)"#1A3435" else "#E4F6F0")
   )).apply{cornerRadius=dp(16).toFloat();setStroke(dp(1).coerceAtLeast(1),if(dark)c("#64C8A6")else c("#297B62"))}
   var artKey:String?=null
   var attributionKey:String?=null
  }
  private var nowId:String?=null
  private var nowPlaying=false
  private val playbackPayload=Any()
  fun showNowPlaying(id:String?,playing:Boolean){
   if(id==nowId&&playing==nowPlaying)return
   val previous=nowId;nowId=id;nowPlaying=playing
   for(key in listOfNotNull(previous,id).distinct()){
    val index=currentList.indexOfFirst{LibraryLinks.sameSong(key,it.id)}
    if(index>=0)notifyItemChanged(index,playbackPayload)
   }
  }
  private fun applyPlaying(h:Holder,t:Track){
   val active=LibraryLinks.sameSong(nowId,t.id)
   h.row.isSelected=active
   h.row.background=if(active)h.activeBackground else h.idleBackground
   h.bars.show(accent,active,nowPlaying)
  }
  override fun onBindViewHolder(h:Holder,position:Int,payloads:MutableList<Any>){
   if(payloads.isNotEmpty()&&payloads.all{it===playbackPayload})applyPlaying(h,getItem(position))
   else super.onBindViewHolder(h,position,payloads)
  }
  override fun onCreateViewHolder(parent:ViewGroup,type:Int):Holder{
   val row=horizontal().apply{background=glass(16);setPadding(dp(6),dp(3),dp(2),dp(3));layoutParams=RecyclerView.LayoutParams(-1,-2).apply{bottomMargin=dp(3)}}
   val img=art(44);row.addView(img);val texts=vertical().apply{setPadding(dp(8),0,0,0)}
   val title=label("",14,fg,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
   val artist=label("",11,muted).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
   val titleRow=horizontal();val bars=NowPlayingBars(this@MainActivity).apply{visibility=View.GONE}
   titleRow.addView(bars,LinearLayout.LayoutParams(dp(14),dp(15)).apply{marginEnd=dp(4)})
   weight(titleRow,title);wide(texts,titleRow,4);wide(texts,artist,0)
   val attribution=horizontal();wide(texts,attribution,0);weight(row,texts)
   val fav=addIcon(row,R.drawable.lucide_heart,"Избранное"){};val save=addIcon(row,R.drawable.lucide_download,"Скачать"){};val more=addIcon(row,R.drawable.lucide_more,"Действия"){};return Holder(row,img,title,artist,fav,save,more,attribution,bars)
  }
  override fun onBindViewHolder(h:Holder,position:Int){val t=getItem(position);val playable=Rules.playable(t);val hasWebsite=WebPlaybackRoute.trackPage(t)!=null
   applyPlaying(h,t)
   val attribution=t.sourcePage.takeIf{t.source=="SoundCloud"}
   if(h.attributionKey!=attribution||h.attribution.childCount==0&&attribution!=null){
    h.attributionKey=attribution;h.attribution.removeAllViews()
    attribution?.let{soundCloudLogo(h.attribution,it)}
   }
   h.attribution.visibility=if(attribution==null)View.GONE else View.VISIBLE
   h.title.text=t.title;h.artist.text=t.artist.ifBlank{t.source}+(if(t.durationLabel.isNotBlank())" · "+t.durationLabel else "")+(if(!playable)if(hasWebsite)" · каталог" else " · поиск записи" else "")+(if(t.license.isNotBlank())" · "+t.license.uppercase() else "");if(h.artKey!=t.artwork){h.artKey=t.artwork;val token=generation;setArt(h.img,t.artwork,onError=if(t.source=="Z3.FM"&&t.artwork.isNotBlank())({recoverZ3Cover(t,token)})else null)};favoriteIcon(h.fav,t.favorite);h.fav.visibility=View.VISIBLE;h.fav.setOnClickListener{favorite(t)};val action=TrackRowAction.forTrack(Rules.canSave(t),ProviderNetworkAdapter.hasDownloadCheck(this@MainActivity,t),!t.local&&t.source!="Радио");h.save.visibility=if(action==TrackRowAction.HIDDEN)View.GONE else View.VISIBLE;h.save.isEnabled=action in setOf(TrackRowAction.DOWNLOAD,TrackRowAction.CHECK_DOWNLOAD);h.save.alpha=if(h.save.isEnabled)1f else 0.5f;icon(h.save,R.drawable.lucide_download,if(h.save.isEnabled)accent else muted);h.save.contentDescription=when(action){TrackRowAction.DOWNLOAD->"Скачать";TrackRowAction.CHECK_DOWNLOAD->"Проверить скачивание";else->"Скачивание недоступно"};h.save.tooltipText=h.save.contentDescription;h.save.setOnClickListener{requestDownload(t)};h.more.setOnClickListener{trackMenu(t)};h.row.setOnClickListener{if(android.animation.ValueAnimator.areAnimatorsEnabled()){h.row.animate().cancel();h.row.alpha=0.85f;h.row.animate().alpha(1f).setDuration(150).start()};play(t)};h.row.setOnLongClickListener{trackMenu(t);true}}
 }
}
