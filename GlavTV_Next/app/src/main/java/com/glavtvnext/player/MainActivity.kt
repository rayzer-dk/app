package com.glavtvnext.player

import android.os.Bundle
import android.app.UiModeManager
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val night = darkColorScheme(primary = Color(0xFFFF9A40), onPrimary=Color(0xFF261306), primaryContainer=Color(0xFF4A2913), onPrimaryContainer=Color(0xFFFFD6B2), background = Color(0xFF111114), surface = Color(0xFF111114), onSurface = Color(0xFFF4F1EF), surfaceVariant = Color(0xFF252327), onSurfaceVariant=Color(0xFFC9C2BF))
private val day = lightColorScheme(primary = Color(0xFFA84B00), primaryContainer=Color(0xFFFFE0C6), onPrimaryContainer=Color(0xFF442000), background = Color(0xFFFAF8F6), surface = Color(0xFFFAF8F6), surfaceVariant=Color(0xFFEDE8E4))
@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var activePlayer: ExoPlayer? = null
    private var stoppedForBackground = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent { App(store) { activePlayer = it; if (it == null) stoppedForBackground = false } }
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val p = activePlayer ?: return super.onKeyDown(keyCode, event)
        val key = keyCode
        if (key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) when (key) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (p.playWhenReady) p.pause() else p.play()
                KeyEvent.KEYCODE_MEDIA_PLAY -> p.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> p.pause()
                KeyEvent.KEYCODE_MEDIA_REWIND -> if (p.isCurrentMediaItemSeekable) p.seekTo((p.currentPosition-(Store(this).get("seekSeconds","10").toLongOrNull()?:10)*1000L).coerceAtLeast(0L))
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (p.isCurrentMediaItemSeekable) p.seekTo((p.currentPosition+(Store(this).get("seekSeconds","10").toLongOrNull()?:10)*1000L).coerceAtMost(p.duration.takeIf{it>0}?:Long.MAX_VALUE))
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
    override fun onStart() {
        super.onStart()
        if (stoppedForBackground) {
            stoppedForBackground = false
            activePlayer?.prepare() // Return paused; no background decoding or surprise playback.
        }
    }
    override fun onStop() {
        activePlayer?.let {
            stoppedForBackground = it.playbackState != Player.STATE_IDLE && it.playbackState != Player.STATE_ENDED
            it.pause()
            if (stoppedForBackground) it.stop()
        }
        super.onStop()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun App(store: Store, playerChanged: (ExoPlayer?) -> Unit) {
    var page by remember { mutableStateOf("Каталог") }
    var legacyOpen by remember { mutableStateOf(false) }
    var epgOpen by remember { mutableStateOf(false) }
    var receiverOpen by remember { mutableStateOf(false) }
    var tvClubOpen by remember { mutableStateOf(false) }
    var globalSearchOpen by remember { mutableStateOf(false) }
    var playlistsOpen by remember { mutableStateOf(false) }
    var favoriteGroup by remember { mutableStateOf<String?>(null) }
    var metadataSource by remember { mutableStateOf<SourceDescriptor?>(null) }
    var lookupSource by remember { mutableStateOf<SourceDescriptor?>(null) }
    val legacySession=remember { LegacySession(store.get("legacyServer")) }
    var theme by remember { mutableStateOf(store.get("theme", "Системная")) }
    var quality by remember { mutableStateOf(store.get("quality", "Авто")) }
    var originalQuality by remember { mutableStateOf(store.get("originalQuality", "720p")) }
    var originalPlayback by remember { mutableStateOf(false) }
    var feeds by remember { mutableStateOf(store.feeds()) }
    var videos by remember { mutableStateOf(store.cache()) }
    var favorites by remember { mutableStateOf(store.ids("favorites")) }
    var history by remember { mutableStateOf(store.ids("history")) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Все") }
    var openedCatalog by remember { mutableStateOf<String?>(null) }
    var sourceQuery by rememberSaveable { mutableStateOf("") }
    var sourceSearchVisible by rememberSaveable { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var catalogFilter by rememberSaveable { mutableStateOf("Оригинальные") }
    // These states live above the conditional screens, so opening a catalogue or player cannot dispose them.
    val sourceListState=rememberLazyListState()
    val sourceGridStates=remember { mutableMapOf<String,LazyGridState>() }
    val videoGridStates=remember { mutableMapOf<List<Any?>,LazyGridState>() }
    val videoLimits=remember { mutableStateMapOf<List<Any?>,Int>() }
    var mediaFilter by remember { mutableStateOf<MediaKind?>(null) }
    var playing by remember { mutableStateOf<Video?>(null) }
    var officialPlaying by remember { mutableStateOf<Video?>(null) }
    var nativeOrigin by remember { mutableStateOf<Video?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var completedFeeds by remember { mutableIntStateOf(0) }
    val nextPages=remember { mutableStateMapOf<String,Int>() }
    val exhaustedPages=remember { mutableStateMapOf<String,Boolean>() }
    var pagingGroup by remember { mutableStateOf<String?>(null) }
    var pagingError by remember { mutableStateOf("") }
    var autoRefresh by remember { mutableStateOf(store.get("autoRefresh", "true") == "true") }
    var notice by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var maintenanceFeed by remember { mutableStateOf<Feed?>(null) }
    var showRestricted by remember { mutableStateOf(store.get("showRestricted", "false") == "true") }
    var confirmRestricted by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf<SourceDescriptor?>(null) }
    var sourceStatus by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    var showSamples by remember { mutableStateOf(store.get("showSamples", "false") == "true") }
    val displayVideos = remember(videos, showSamples, showRestricted) { visibleVideos(mergeFeedRows(videos + if (showSamples) sampleVideos() else emptyList()), showRestricted) }
    val groups = remember(feeds,displayVideos,showRestricted) { catalogGroups(feeds,displayVideos,visibleSources(showRestricted),showRestricted) }
    val originalCatalogIds = remember { (originalSources + additionalSources).map { it.id }.toSet() }
    val activeGroup = groups.firstOrNull { it.id==openedCatalog }
    fun openOriginalSource(id:String) {
        legacySession.requestedSource=id
        legacyOpen=true
    }
    val scopedVideos = remember(displayVideos,openedCatalog) { searchCatalog(displayVideos,openedCatalog,"") }
    val categories = remember(scopedVideos) { listOf("Все") + scopedVideos.map { it.category }.distinct().sorted() }
    fun openCatalog(id:String?) { mediaFilter=null;openedCatalog=id;query="";category="Все";showSearch=false;pagingError="" }
    val unfilteredShown = remember(displayVideos, query, page, favorites, history, category, openedCatalog, favoriteGroup) {
        when(page) {
            "Избранное" -> searchCatalog(displayVideos.filter{it.id in favorites},favoriteGroup,query)
            "История" -> searchCatalog(displayVideos.filter{it.id in history},null,query)
            else -> searchCatalog(displayVideos,openedCatalog,query,category)
        }
    }
    val shown=remember(unfilteredShown,mediaFilter){unfilteredShown.filter{mediaFilter==null || it.mediaKind()==mediaFilter}}
    LaunchedEffect(page,openedCatalog){mediaFilter=null}
    LaunchedEffect(categories) { if (category !in categories) category = "Все" }
    LaunchedEffect(showRestricted) { if(!showRestricted && catalogFilter=="18+") catalogFilter="Доступные" }
    LaunchedEffect(groups,openedCatalog) { if(openedCatalog!=null && groups.none{it.id==openedCatalog}) openCatalog(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun refresh(next: List<Feed> = feeds, group:String?=null) {
        if(busy||refreshing||pagingGroup!=null)return
        val targets=next.filter{(group==null||catalogKey(it)==group)&&(!it.isRestricted()||showRestricted)}
        if(group==null){
            val allowed=next.mapTo(hashSetOf()){it.id}
            videos=videos.filter{it.feedId.isBlank()||it.feedId in allowed}
        }
        refreshing=true;completedFeeds=0;notice=""
        sourceStatus=sourceStatus+targets.associate{it.id to "Загрузка…"}
        scope.launch {
            var failures=0
            val snapshotDates=mutableMapOf<String,String>()
            try {
                for(feed in targets){
                    if(videos.none{it.feedId==feed.id}){
                        val snapshot=loadCatalogSnapshot(feed,context)
                        if(snapshot!=null){
                            videos=replaceFeedRows(videos,feed,snapshot.rows)
                            snapshotDates[feed.id]=snapshot.captured
                            sourceStatus=sourceStatus+(feed.id to ("Резервный каталог · "+snapshot.captured+" · "+snapshot.rows.size+"; обновляется"))
                        }
                    }
                }
                val limit=Semaphore(3)
                coroutineScope{
                    for(feed in targets)launch{
                        limit.withPermit{
                            try{
                                val entries=loadFeed(feed,context)
                                require(entries.isNotEmpty()){"Пустой каталог"}
                                videos=replaceFeedRows(videos,feed,entries)
                                nextPages[feed.id]=2;exhaustedPages.remove(feed.id);store.set("nextPage_"+feed.id,"2")
                                sourceStatus=sourceStatus+(feed.id to if(feed.type==YOUTUBE_ATOM)
                                    "Загружено: "+entries.size+" · просмотр в YouTube"
                                    else "Загружено: "+entries.size+" · воспроизведение отдельно")
                            }catch(e:CancellationException){throw e}
                            catch(e:Exception){
                                failures++
                                val cached=videos.count{it.feedId==feed.id}
                                val saved=snapshotDates[feed.id]?.let{"Резерв от "+it+": "+cached}?:if(cached>0)"Сохранено из кеша: "+cached else "Нет сохранённых записей"
                                sourceStatus=sourceStatus+(feed.id to (catalogError(e)+" · "+saved))
                            }finally{completedFeeds++}
                        }
                    }
                }
                val snapshot=videos.toList()
                withContext(Dispatchers.IO){store.cache(snapshot)}
                store.set("initialCatalogLoaded","true");store.set("catalogSchema","0.4.5")
                if(!busy)notice="Каталог: "+videos.size+" записей; ошибок источников: "+failures
            }catch(e:CancellationException){throw e}
            catch(e:Exception){if(!busy)notice="Не удалось сохранить обновление: "+catalogError(e)}
            finally{refreshing=false}
        }
    }
    fun loadNext(group:String){
        if(refreshing||pagingGroup!=null||busy)return
        val candidates=feeds.filter{catalogKey(it)==group && supportsCataloguePaging(it) && exhaustedPages[it.id]!=true && (!it.isRestricted()||showRestricted)}
        if(candidates.isEmpty())return
        pagingGroup=group;pagingError=""
        scope.launch{
            try{
                for(feed in candidates){
                    val next=nextPages[feed.id]?:store.get("nextPage_"+feed.id,"2").toIntOrNull()?.coerceIn(2,1001)?:2
                    if(next>catalogueLastPage(feed)){exhaustedPages[feed.id]=true;continue}
                    try{
                        val entries=loadCataloguePage(feed,next)
                        val before=videos.count{it.feedId==feed.id}
                        val updated=appendCataloguePage(videos,feed,entries)
                        if(updated.count{it.feedId==feed.id}==before && feed!=radioPotokFeed)exhaustedPages[feed.id]=true
                        else{
                            videos=updated;nextPages[feed.id]=next+1
                            val saved=videos.toList()
                            withContext(Dispatchers.IO){store.cache(saved)}
                            store.set("nextPage_"+feed.id,(next+1).toString())
                            if(next>=catalogueLastPage(feed))exhaustedPages[feed.id]=true
                        }
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){if(openedCatalog==group)pagingError=catalogError(e)}
                }
            }finally{pagingGroup=null}
        }
    }
    var importSource by remember { mutableStateOf<SourceDescriptor?>(null) }
    val importCatalog = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target=importSource
        importSource=null
        if (uri != null && !busy && !refreshing && pagingGroup==null) {
            busy = true
            scope.launch {
                try {
                    val feed = sourceDocumentFeed(target,uri.toString())
                    val next=mergeImportedDocumentFeeds(feeds,feed)
                    val imported = loadFeed(feed, context)
                    require(imported.isNotEmpty()) { "Каталог пуст или формат не поддерживается" }
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val merged = replaceFeedRows(videos,feed,imported)
                    withContext(Dispatchers.IO) { store.cache(merged); store.feeds(next) }
                    feeds = next; videos = merged; metadataSource=null; page = "Каталог"; openCatalog(catalogKey(feed))
                    notice = "Импортировано: ${imported.size}"
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { notice = "Не удалось импортировать каталог: ${e.javaClass.simpleName}" }
                finally { busy = false }
            }
        }
    }
    LaunchedEffect(Unit){
        if(legacySession.root.isBlank()){
            val local=discoverLocalCompatibility()
            if(local!=null && legacySession.root.isBlank()){
                legacySession.clear(LOCAL_COMPATIBILITY_ROOT);legacySession.current=local
                if(page=="Каталог"&&openedCatalog==null&&playing==null)legacyOpen=true
            }
        }
    }
    LaunchedEffect(Unit) { if ((autoRefresh || videos.isEmpty() || store.get("catalogSchema","")!="0.4.5") && feeds.isNotEmpty()) refresh() }
    fun toggle(id: String) { favorites = if (id in favorites) favorites-id else favorites+id; store.ids("favorites", favorites) }
    fun playOfficialPage(video:Video){
        if(!officialPagePlayback(video)){notice="Официальный плеер недоступен";return}
        history=history+video.id;store.ids("history",history);notice="";officialPlaying=video
    }
    fun play(video: Video) {
        if (video.isRestricted() && !showRestricted) return
        if(busy)return
        nativeOrigin=null
        if(video.mime==RADIOPOTOK_PAGE){
            if(busy || !radioPotokStationUrl(video.url))return
            busy=true;notice="Загрузка радиостанции…"
            scope.launch{
                try{
                    val resolved=resolveRadioPotok(video)
                    if(resolved!=null){history=history+video.id;store.ids("history",history);notice="";nativeOrigin=video.takeIf(::officialPagePlayback);playing=resolved}
                    else playOfficialPage(video)
                }catch(e:CancellationException){throw e}
                catch(_:Exception){playOfficialPage(video)}
                finally{busy=false}
            }
            return
        }
        if(video.mime==MOSFILM_PAGE || video.mime==PEREDELKA_PAGE){
            if(busy)return
            busy=true;notice="Загрузка фильма…"
            scope.launch{
                try{
                    val resolved=if(video.mime==PEREDELKA_PAGE)resolvePeredelka(video) else resolveMosfilm(video)
                    if(resolved!=null && resolved.mime==RUTUBE_PAGE){playOfficialPage(resolved)}
                    else if(resolved!=null){history=history+video.id;store.ids("history",history);notice="";nativeOrigin=video.takeIf(::officialPagePlayback);playing=resolved}
                    else playOfficialPage(video)
                }catch(e:CancellationException){throw e}
                catch(_:Exception){playOfficialPage(video)}
                finally{busy=false}
            }
            return
        }
        if(video.mime==FIRST_CHANNEL_PAGE || video.mime==NTV_PAGE){
            if(busy)return
            busy=true;notice="Загрузка видеопотока…"
            scope.launch {
                try{
                    val resolved=if(video.mime==NTV_PAGE)resolveNtv(video) else resolveFirstChannel(video)
                    history=history+video.id;store.ids("history",history);notice="";nativeOrigin=video.takeIf(::officialPagePlayback);playing=resolved
                }catch(e:CancellationException){throw e}
                catch(_:Exception){playOfficialPage(video)}
                finally{busy=false}
            }
            return
        }
        if(video.mime==RUTUBE_PAGE){playOfficialPage(video);return}
        if(video.mime==YOUTUBE_PAGE){
            if(!youtubeWatchUrl(video.url)){notice="Некорректная ссылка YouTube";return}
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(video.url)))
                history=history+video.id;store.ids("history",history)
            } catch (_:android.content.ActivityNotFoundException) { notice="Нет приложения для просмотра YouTube" }
            return
        }
        history=history+video.id;store.ids("history",history);playing=video
    }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tv = (context.getSystemService(android.content.Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val navFocus = remember { List(5) { FocusRequester() } }
    val pages = listOf("Каталог", "Избранное", "История", "Источники", "Настройки")
    val pageIcons = listOf(R.drawable.n_catalog,R.drawable.n_favorite,R.drawable.n_history,R.drawable.n_sources,R.drawable.p_settings)
    MaterialTheme(colorScheme = if (theme == "Тёмная" || theme == "Системная" && isSystemInDarkTheme()) night else day) {
        Surface(Modifier.fillMaxSize()) {
            val current = playing
            if(officialPlaying!=null){
                OfficialSitePlayer(requireNotNull(officialPlaying)){officialPlaying=null}
            } else if (current != null) {
                BackHandler { playing = null;nativeOrigin=null;originalPlayback=false }
                if(current.mediaKind()==MediaKind.IMAGE)PhotoViewer(current){playing=null;originalPlayback=false}
                else Playback(current, if(originalPlayback) originalQuality else quality, store, {
                    if(originalPlayback){originalQuality=it;store.set("originalQuality",it)}
                    else {quality=it;store.set("quality",it)}
                }, { playing = null;nativeOrigin=null;originalPlayback=false }, playerChanged, onOfficialFallback=nativeOrigin?.let{original->{playing=null;nativeOrigin=null;originalPlayback=false;playOfficialPage(original)}})
            } else if(playlistsOpen){
                PersonalPlaylistScreen(store, displayVideos, {playlistsOpen=false}, {play(it)})
            } else if(globalSearchOpen){
                GlobalMetadataScreen(displayVideos, {globalSearchOpen=false}, {play(it)})
            } else if(tvClubOpen){
                TvClubPersonalScreen(store,{tvClubOpen=false},{play(it)})
            } else if(receiverOpen){
                Enigma2Screen(store, {receiverOpen=false}, {play(it)})
            } else if(lookupSource != null){
                NativeLookupScreen(requireNotNull(lookupSource),{play(it)}){lookupSource=null}
            } else if(metadataSource != null){
                ProviderMetadataScreen(requireNotNull(metadataSource),onImportMedia={importSource=metadataSource;importCatalog.launch(arrayOf("*/*"))}){metadataSource=null}
            } else if(epgOpen){
                EpgScreen(store){epgOpen=false}
            } else if(legacyOpen){
                LegacyBrowser(legacySession,showRestricted,{store.set("legacyServer",it)},{legacyOpen=false;originalPlayback=false},{video->originalPlayback=true;play(video)})
            } else {
                BackHandler(enabled=page=="Каталог" && openedCatalog!=null) { openCatalog(null) }
                BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
                    val wide = tv || maxWidth >= 700.dp || (landscape && maxWidth >= 600.dp)
                    val menuWidth = if(tv) 72.dp else 68.dp
                    val contentWidth=(maxWidth - (if(wide) menuWidth else 0.dp) - 24.dp).value.toInt()
                    val columnCount = catalogColumnCount(contentWidth, landscape, tv)
                    val sourceColumns=sourceGridColumns(contentWidth,tv)
                    val nav: @Composable () -> Unit = {
                        if (wide) Column(Modifier.width(menuWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            pages.forEachIndexed { index,p ->
                                var focused by remember { mutableStateOf(false) }
                                val mod=Modifier.size(52.dp).then(if(tv) Modifier.focusRequester(navFocus[index]).focusProperties {
                                    up=if(index>0)navFocus[index-1] else FocusRequester.Cancel
                                    down=if(index<navFocus.lastIndex)navFocus[index+1] else FocusRequester.Cancel
                                } else Modifier).onFocusChanged{focused=it.isFocused}.border(if(focused)2.dp else 0.dp,if(focused)MaterialTheme.colorScheme.primary else Color.Transparent,RoundedCornerShape(14.dp))
                                IconButton(onClick={page=p;openCatalog(null)},modifier=mod){
                                    Surface(shape=RoundedCornerShape(14.dp),color=if(page==p)MaterialTheme.colorScheme.primaryContainer else Color.Transparent){
                                        Icon(painterResource(pageIcons[index]),contentDescription=p,modifier=Modifier.padding(12.dp).size(24.dp),tint=if(page==p)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else Surface(tonalElevation=0.dp,shadowElevation=0.dp) {
                            Column {
                                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                                Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=3.dp),horizontalArrangement=Arrangement.SpaceEvenly){
                                    pages.forEachIndexed{index,p ->
                                        val selected=page==p
                                        Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                                            IconButton(onClick={page=p;openCatalog(null)},modifier=Modifier.size(48.dp)){
                                                Surface(shape=RoundedCornerShape(14.dp),color=if(selected)MaterialTheme.colorScheme.primaryContainer else Color.Transparent){
                                                    Icon(painterResource(pageIcons[index]),contentDescription=p,modifier=Modifier.padding(10.dp).size(24.dp),tint=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val body: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier.padding(horizontal=12.dp,vertical=4.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                if(page=="Каталог" && activeGroup!=null) IconButton(onClick={openCatalog(null)}) { Icon(painterResource(R.drawable.p_back),contentDescription="Все каталоги") }
                                Text(if(page=="Каталог")activeGroup?.title?:page else page,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                                if(page in listOf("Каталог","Избранное","История")) IconButton(onClick={if(page=="Каталог" && activeGroup==null){sourceSearchVisible=!sourceSearchVisible;if(!sourceSearchVisible)sourceQuery=""}else{showSearch=!showSearch;if(!showSearch)query=""}}){Icon(painterResource(R.drawable.n_search),contentDescription="Поиск")}
                                if(page=="Каталог" || page=="Источники") IconButton(onClick={refresh(group=if(page=="Каталог")openedCatalog else null)},enabled=!busy && !refreshing && pagingGroup==null && feeds.isNotEmpty()) {Icon(painterResource(R.drawable.n_refresh),contentDescription="Обновить")}
                            }
                            if(busy||refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if(notice.isNotEmpty() && !notice.startsWith("Каталог:")) Text(notice,style=MaterialTheme.typography.bodySmall)
                            when(page) {
                                "Источники" -> {
                                    val sources = remember(showRestricted) { visibleSources(showRestricted) }
                                    val linked = remember(feeds) { feeds.groupBy { it.sourceId } }
                                    LazyColumn(Modifier.weight(1f),state=sourceListState,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                        item {
                                            Text("Сервисы: ${sources.size} из ${originalServiceCount+additionalSources.size+externalSources.size}",style=MaterialTheme.typography.titleLarge)
                                            OutlinedButton(onClick={epgOpen=true},modifier=Modifier.fillMaxWidth()){Text("Телепрограмма EPG")}
                                            OutlinedButton(onClick={legacyOpen=true},modifier=Modifier.fillMaxWidth()){Text("Оригинальное ядро GlavTV")}
                                            Text("Официальные видеоленты подключаются автоматически. Остальным сервисам нужны рабочие интерфейсы. Подключённые каталоги обновляются при запуске.",style=MaterialTheme.typography.bodySmall)
                                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                                Button(onClick={selectedSource=null;adding=true},enabled=!busy&&!refreshing&&pagingGroup==null,modifier=Modifier.weight(1f)){Text("Добавить")}
                                                OutlinedButton(onClick={importSource=null;importCatalog.launch(arrayOf("*/*"))},enabled=!busy&&!refreshing&&pagingGroup==null,modifier=Modifier.weight(1f)){Text("Импорт файла")}
                                            }
                                            Row(verticalAlignment=Alignment.CenterVertically){
                                                Text("Тестовые видео",Modifier.weight(1f))
                                                Switch(checked=showSamples,onCheckedChange={showSamples=it;store.set("showSamples",it.toString())})
                                            }
                                        }
                                        items(feeds.filter { showRestricted || !it.isRestricted() },key={"feed:"+it.id}) { feed ->
                                            Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                                SourceMark(feed.name,feed.logo,sourceId=feed.sourceId);Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)){Text(feed.name,style=MaterialTheme.typography.titleMedium);Text(sourceStatus[feed.id] ?: "Подключён; ожидает обновления",style=MaterialTheme.typography.bodySmall)}
                                                if(canMaintainFeed(feed)) TextButton(onClick={maintenanceFeed=feed},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Настроить")}
                                                TextButton(onClick={val next=feeds-feed;feeds=next;store.feeds(next);refresh(next)},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Удалить")}
                                            }}
                                        }
                                        items(sources,key={"source:"+it.id}) { source ->
                                            val connections=linked[source.id].orEmpty()
                                            Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                                SourceMark(source.title,connections.firstOrNull()?.logo.orEmpty(),sourceId=source.id);Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)){
                                                    Text(source.title,style=MaterialTheme.typography.titleMedium)
                                                    Text(if(connections.isEmpty()) source.status else "Настроено каталогов: ${connections.size}",style=MaterialTheme.typography.bodySmall)
                                                }
                                                if(!source.ageRestricted && source in (originalSources+additionalSources) && validLegacyServer(legacySession.root)) TextButton(onClick={legacySession.requestedSource=source.id;legacyOpen=true},enabled=!busy&&!refreshing){Text("Оригинал")}
                                                val builtin=builtinFeeds.firstOrNull{it.sourceId==source.id}
                                                if(builtin!=null && connections.isEmpty()) TextButton(onClick={val next=(feeds+builtinFeeds.filter{it.sourceId==source.id}).distinctBy{it.id};feeds=next;store.feeds(next);refresh(next)},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Подключить")} else if(canAttachCatalog(source) && builtin==null) TextButton(onClick={selectedSource=source;adding=true},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Подключить")}
                                                if(source.id=="playlists") TextButton(onClick={playlistsOpen=true},enabled=!busy){Text("Открыть")}
                                                if(source.id=="fav") TextButton(onClick={page="Избранное";favoriteGroup=null;openCatalog(null)},enabled=!busy){Text("Открыть")}
                                                if(source.id=="globalsearch") TextButton(onClick={globalSearchOpen=true},enabled=!busy&&!refreshing){Text("Поиск")}
                                                if(source.id=="tvclub") TextButton(onClick={tvClubOpen=true},enabled=!busy&&!refreshing){Text("Личный M3U")}
                                                if(source.id=="enigma2") TextButton(onClick={receiverOpen=true},enabled=!busy&&!refreshing){Text("Настроить")}
                                                if(source.id=="akado" && connections.isEmpty()) TextButton(onClick={val next=feeds+akadoFeed;feeds=next;store.feeds(next);refresh(next)},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Подключить")}
                                                if(source.id in lookupSources) TextButton(onClick={lookupSource=source},enabled=!busy&&!refreshing){Text("Поиск")}
                                                if(canAttachCatalog(source) && builtin==null && source.id !in metadataSources) TextButton(onClick={importSource=source;importCatalog.launch(arrayOf("*/*"))},enabled=!busy&&!refreshing&&pagingGroup==null){Text("Импорт файла")}
                                                if(source.id in metadataSources) TextButton(onClick={metadataSource=source},enabled=!busy&&!refreshing){Text(if(source.id in onlineMetadataSources || source.id in bundledDirectorySources)"Каталог" else "Метаданные")}
                                                val channel=officialChannels.firstOrNull{it.sourceId==source.id}
                                                if(channel!=null && source.id!="youtube") IconButton(onClick={try{context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.youtube.com/channel/"+channel.channelId)))}catch(_:android.content.ActivityNotFoundException){notice="Нет приложения для просмотра YouTube"}}){Icon(painterResource(R.drawable.p_play),contentDescription="Официальный канал "+channel.title)}
                                            }}
                                        }
                                    }
                                }
                                "Настройки" -> Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                    Text("Качество видео",style=MaterialTheme.typography.titleLarge)
                                    Options(listOf("Авто","480p","720p","1080p","2160p"),quality){quality=it;store.set("quality",it)}
                                    Text("Если дорожки выбранного разрешения нет, используется лучшее доступное качество не выше выбранного; если ниже нет — минимальное доступное; в плеере отображается фактическое разрешение.")
                                    Text("Обновление каталогов",style=MaterialTheme.typography.titleLarge)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                        Text("Обновлять при запуске", Modifier.weight(1f))
                                        Switch(checked=autoRefresh,onCheckedChange={ autoRefresh=it; store.set("autoRefresh",it.toString()) })
                                    }
                                    Text("Каталоги обновляются по HTTPS. При ошибке остаётся предыдущий кеш.")
                                    Text("Ограничения каталога",style=MaterialTheme.typography.titleLarge)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Показывать каталоги 18+ (6 источников)")
                                            Text(if(showRestricted) "Показаны 6 описаний. Подключение каталогов не выполнено." else "Скрыты по умолчанию. Настройка меняет видимость, а не доступ к сервисам.",style=MaterialTheme.typography.bodySmall)
                                        }
                                        Switch(checked=showRestricted,onCheckedChange={if(it) confirmRestricted=true else {showRestricted=false;store.set("showRestricted","false");category="Все";openCatalog(null)}})
                                    }
                                    Text("Оформление",style=MaterialTheme.typography.titleLarge)
                                    Options(listOf("Системная","Тёмная","Светлая"),theme){theme=it;store.set("theme",it)}
                                    OutlinedButton(onClick={history=emptySet();store.ids("history",history)}){Text("Очистить историю")}
                                    HorizontalDivider()
                                    Text("Встроенный PHP",style=MaterialTheme.typography.titleLarge)
                                    NativePhp86Diagnostics()
                                    NativeOriginalCoreDiagnostics()
                                    Text("Версия 1.0.8 • встроенный PHP")
                                }
                                else -> {
                                    if(page=="Каталог" && activeGroup==null){
                                        OutlinedButton(onClick={legacyOpen=true},modifier=Modifier.fillMaxWidth()){Text(if(validLegacyServer(legacySession.root)) "Оригинальные каталоги GlavTV" else "Подключить оригинальное ядро GlavTV")}
                                        if(sourceSearchVisible || sourceQuery.isNotBlank()) OutlinedTextField(sourceQuery,{sourceQuery=it},modifier=Modifier.fillMaxWidth(),label={Text("Поиск каталога")},singleLine=true,trailingIcon={if(sourceQuery.isNotEmpty())IconButton(onClick={sourceQuery=""}){Icon(painterResource(R.drawable.p_close),contentDescription="Очистить поиск")}})
                                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                            (listOf("Оригинальные","Доступные","Настроенные","ТВ","Видео","Все")+if(showRestricted)listOf("18+") else emptyList()).forEach{kind ->
                                                FilterChip(selected=catalogFilter==kind,onClick={catalogFilter=kind},label={Text(kind)})
                                            }
                                        }
                                        val matching=groups.filter{it.title.contains(sourceQuery.trim(),true) && when(catalogFilter){
                                            "Оригинальные" -> it.id.startsWith("source:") && it.id.removePrefix("source:") in originalCatalogIds
                                            "Доступные" -> it.count>0 || it.id.removePrefix("source:") in (externalVideoSources+setOf("rutube")) || it.id.removePrefix("source:") in bundledDirectorySources
                                            "Настроенные" -> it.connected
                                            "ТВ" -> it.count>0 && it.television && !it.ageRestricted
                                            "Видео" -> (it.count>0 || it.id.removePrefix("source:") in (externalVideoSources+setOf("rutube"))) && !it.television && !it.ageRestricted
                                            "18+" -> it.count>0 && it.ageRestricted
                                            else -> true
                                        }}
                                        val stableMatching=if(catalogFilter=="Оригинальные")matching.sortedBy{it.title.lowercase(java.util.Locale.ROOT)} else matching
                                        val directoryKey=catalogFilter+"\u0000"+sourceQuery.trim().lowercase(java.util.Locale.ROOT)
                                        val directoryState=sourceGridStates.getOrPut(directoryKey){LazyGridState()}
                                        if(sourceGridStates.size>80)sourceGridStates.keys.firstOrNull{it!=directoryKey}?.let{sourceGridStates.remove(it)}
                                        if(stableMatching.isEmpty())Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                            Text(if(refreshing)"Загрузка каталогов…" else "Нет загруженных записей")
                                            if(refreshing)Text("Проверено источников: $completedFeeds",style=MaterialTheme.typography.bodySmall)
                                            else if(catalogFilter=="Доступные"){
                                                Text("Проверьте состояние источников. Не подключённые модули не содержат видео.",style=MaterialTheme.typography.bodySmall)
                                                OutlinedButton(onClick={page="Источники"}){Text("Состояние каталогов")}
                                                OutlinedButton(onClick={refresh()},enabled=!busy){Text("Повторить загрузку")}
                                            }
                                        }
                                        else LazyVerticalGrid(columns=GridCells.Fixed(sourceColumns),state=directoryState,modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                            items(stableMatching,key={it.id}) { group -> CatalogTile(group){
                                                val id=group.id.removePrefix("source:")
                                                when {
                                                    id in externalVideoSources || id=="rutube" -> lookupSource=visibleSources(showRestricted).first{it.id==id}
                                                    id=="tvclub" && !group.connected -> tvClubOpen=true
                                                    id in onlineMetadataSources && !group.connected -> metadataSource=visibleSources(showRestricted).first{it.id==id}
                                                    !group.connected && !group.ageRestricted && id in originalCatalogIds &&
                                                        validLegacyServer(legacySession.root) -> openOriginalSource(id)
                                                    id in metadataSources && !group.connected -> metadataSource=visibleSources(showRestricted).first{it.id==id}
                                                    else -> openCatalog(group.id)
                                                }
                                            } }
                                        }
                                    }else{
                                        if(showSearch || query.isNotBlank()) OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),label={Text(if(page=="Каталог")"Поиск видео в каталоге" else "Поиск по названию")},singleLine=true,trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""}){Icon(painterResource(R.drawable.p_close),contentDescription="Очистить поиск")}})
                                        if(page=="Избранное"){
                                            OutlinedButton(onClick={playlistsOpen=true},modifier=Modifier.fillMaxWidth()){Text("Мои плейлисты")}
                                            val keys=remember(displayVideos,favorites){favoriteGroups(displayVideos,favorites)}
                                            LaunchedEffect(keys){if(favoriteGroup!=null && favoriteGroup !in keys)favoriteGroup=null}
                                            if(keys.isNotEmpty())Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                                FilterChip(selected=favoriteGroup==null,onClick={favoriteGroup=null},label={Text("Все")})
                                                keys.forEach{key->FilterChip(selected=favoriteGroup==key,onClick={favoriteGroup=key},label={Text(groups.firstOrNull{it.id==key}?.title ?: "Локальный каталог")})}
                                            }
                                        }
                                        if(page=="Каталог" && categories.size>1) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){ categories.forEach{c-> FilterChip(selected=c==category,onClick={category=c},label={Text(c)})} }
                                        val kinds=remember(unfilteredShown){unfilteredShown.map{it.mediaKind()}.distinct()}
                                        if(kinds.size>1 || mediaFilter!=null)Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                            FilterChip(selected=mediaFilter==null,onClick={mediaFilter=null},label={Text("Все медиа")})
                                            MediaKind.entries.filter{it in kinds || it==mediaFilter}.forEach{k->FilterChip(selected=mediaFilter==k,onClick={mediaFilter=k},label={Text(k.label)})}
                                        }
                                        if(shown.isEmpty()) Column(Modifier.fillMaxWidth().padding(top=24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                                            Text(when{query.isNotBlank()->"Ничего не найдено";(busy||refreshing&&activeGroup?.connected==true)->"Загрузка каталога";activeGroup?.connected==false->"Каталог пока не подключён";else->"Нет доступных видео"},style=MaterialTheme.typography.titleLarge)
                                            if(page=="Каталог" && activeGroup!=null && !busy){
                                                feeds.filter{catalogKey(it)==activeGroup.id}.forEach{f->Text(f.name+": "+(sourceStatus[f.id]?:"Ожидает загрузки"),style=MaterialTheme.typography.bodySmall)}
                                                if(activeGroup.status.isNotBlank())Text(activeGroup.status,style=MaterialTheme.typography.bodySmall)
                                                if(activeGroup.connected)OutlinedButton(onClick={refresh(group=activeGroup.id)},enabled=!refreshing){Text("Обновить этот каталог")}
                                                else {
                                                    val sourceId=activeGroup.id.removePrefix("source:")
                                                    if(sourceId in originalCatalogIds && !activeGroup.ageRestricted) OutlinedButton(onClick={openOriginalSource(sourceId)}){Text("Открыть оригинальный каталог")}
                                                    OutlinedButton(onClick={page="Источники";openCatalog(null)}){Text("Источники")}
                                                }
                                            }
                                        }else{
                                            val group=openedCatalog
                                            val positionKey=listOf(page,group,query,category,favoriteGroup,mediaFilter)
                                            val gridState=videoGridStates.getOrPut(positionKey){LazyGridState()}
                                            val visibleLimit=videoLimits[positionKey]?:30
                                            if(videoGridStates.size>100)videoGridStates.keys.firstOrNull{it!=positionKey}?.let{old->videoGridStates.remove(old);videoLimits.remove(old)}
                                            val canFetch=page=="Каталог" && group!=null && query.isBlank() && category=="Все" && mediaFilter==null &&
                                                feeds.any{catalogKey(it)==group && supportsCataloguePaging(it) && exhaustedPages[it.id]!=true && (!it.isRestricted()||showRestricted)}
                                            val visible=shown.take(visibleLimit)
                                            val nearEnd=remember(gridState,visible.size){
                                                derivedStateOf{val last=gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                                                    last>=0 && last>=visible.size-6}
                                            }
                                            LaunchedEffect(nearEnd.value,visible.size,shown.size,canFetch,refreshing,busy,pagingGroup,pagingError){
                                                if(nearEnd.value){
                                                    if(visible.size<shown.size)videoLimits[positionKey]=visibleLimit+30
                                                    else if(canFetch && !refreshing && !busy && pagingGroup==null && pagingError.isBlank() && group!=null)loadNext(group)
                                                }
                                            }
                                            val channelMode=page=="Каталог" && activeGroup?.television==true
                                            val columns=if(channelMode){if(wide)(contentWidth/260).coerceIn(1,3) else 1}else columnCount
                                            LazyVerticalGrid(columns=GridCells.Fixed(columns),state=gridState,modifier=Modifier.weight(1f),
                                                verticalArrangement=Arrangement.spacedBy(if(channelMode)4.dp else 8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                                items(visible,key={it.id}){v->
                                                    if(channelMode)ChannelRow(v,v.id in favorites,{play(v)},{toggle(v.id)})
                                                    else VideoCard(v,v.id in favorites,{play(v)},{toggle(v.id)})
                                                }
                                                if(pagingGroup==group && pagingGroup!=null)item(span={GridItemSpan(maxLineSpan)}){
                                                    Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                                                        CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)
                                                        Spacer(Modifier.width(8.dp));Text("Загрузка следующих видео…",style=MaterialTheme.typography.bodySmall)
                                                    }
                                                }else if(canFetch && pagingError.isNotBlank())item(span={GridItemSpan(maxLineSpan)}){
                                                    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                                        Text(pagingError,style=MaterialTheme.typography.bodySmall)
                                                        TextButton(onClick={group?.let{loadNext(it)}},enabled=!refreshing&&!busy){Text("Повторить загрузку")}
                                                    }
                                                }else if(!canFetch && visible.size==shown.size)item(span={GridItemSpan(maxLineSpan)}){
                                                    Text("Доступных записей: "+shown.size,Modifier.fillMaxWidth().padding(10.dp),style=MaterialTheme.typography.bodySmall,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if(wide) Row(Modifier.fillMaxSize()){nav();body(Modifier.weight(1f).fillMaxHeight()); if(tv) LaunchedEffect(Unit){navFocus[pages.indexOf(page).coerceIn(0,navFocus.lastIndex)].requestFocus()}} else Column(Modifier.fillMaxSize()){body(Modifier.weight(1f).fillMaxWidth());nav()}
                }
            }
            if(confirmRestricted) AlertDialog(onDismissRequest={confirmRestricted=false},title={Text("Показать разделы 18+?")},text={Text("Только для совершеннолетних. Настройка не снимает ограничений поставщика и не подтверждает возраст.")},confirmButton={TextButton(onClick={showRestricted=true;store.set("showRestricted","true");confirmRestricted=false;page="Каталог";openCatalog(null);catalogFilter="18+"}){Text("Мне есть 18")}},dismissButton={TextButton(onClick={confirmRestricted=false}){Text("Отмена")}})
            maintenanceFeed?.let { feed ->
                FeedMaintenanceDialog(feed, onDismiss={maintenanceFeed=null}, onSave={ name ->
                    val next=renameFeed(feeds,feed.id,name)
                    feeds=next;store.feeds(next);maintenanceFeed=null
                })
            }
            if(adding && !refreshing) AddFeed(source=selectedSource,onDismiss={adding=false;selectedSource=null},onAdd={f-> if(feeds.none{it.url==f.url}){val next=feeds+f;feeds=next;store.feeds(next);refresh(next)};adding=false;selectedSource=null;page="Каталог";openCatalog(catalogKey(f))})
        }
    }
}
@Composable private fun CatalogTile(group:CatalogGroup,onOpen:()->Unit){
    var focused by remember(group.id){mutableStateOf(false)}
    val fontScale=LocalDensity.current.fontScale
    val titleHeight=sourceTitleHeight(fontScale).dp
    val statusHeight=sourceStatusHeight(fontScale).dp
    val shape=RoundedCornerShape(14.dp)
    Card(onClick=onOpen,modifier=Modifier.fillMaxWidth().onFocusChanged{focused=it.isFocused}.border(2.dp,if(focused)MaterialTheme.colorScheme.primary else Color.Transparent,shape),shape=shape,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
        Column(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
            SourceMark(group.title,group.logo,56,group.id.removePrefix("source:"))
            Box(Modifier.fillMaxWidth().height(titleHeight),contentAlignment=Alignment.Center){
                Text(group.title,style=MaterialTheme.typography.labelLarge,maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            }
            Box(Modifier.fillMaxWidth().height(statusHeight),contentAlignment=Alignment.Center){
                Text(sourceTileStatus(group),style=MaterialTheme.typography.labelSmall,
                    color=if(group.count>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
@Composable private fun ChannelRow(v:Video,favorite:Boolean,play:()->Unit,toggle:()->Unit){
    var focused by remember{mutableStateOf(false)}
    Card(onClick=play,modifier=Modifier.fillMaxWidth().onFocusChanged{focused=it.isFocused}.border(if(focused)2.dp else 0.dp,if(focused)MaterialTheme.colorScheme.primary else Color.Transparent,RoundedCornerShape(8.dp)),shape=RoundedCornerShape(8.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(44.dp),contentAlignment=Alignment.Center){
                MediaArtwork(videoArtwork(v),v.title,Modifier.fillMaxSize(),true)
            }
            Text(v.title,Modifier.weight(1f).padding(horizontal=8.dp),style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
            IconButton(onClick=toggle){Icon(painterResource(R.drawable.n_favorite),contentDescription=if(favorite)"Удалить из избранного" else "Добавить в избранное",tint=if(favorite)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)}
        }
    }
}
@Composable private fun Options(options: List<String>, current: String, onSelect: (String)->Unit) { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){options.forEach{o-> FilterChip(selected=o==current,onClick={onSelect(o)},label={Text(o)})}} }
@Composable private fun VideoCard(v: Video, favorite: Boolean, play:()->Unit, toggle:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    val imageUrl=remember(v){videoArtwork(v)}
    var alternate by remember(imageUrl){mutableStateOf(false)}
    val fallback=remember(v){youtubeArtwork(v.url,"mqdefault")}
    val image=if(alternate)fallback else imageUrl
    Card(onClick=play, colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant), modifier=Modifier.onFocusChanged{focused=it.isFocused}.border(if(focused)2.dp else 0.dp,if(focused)MaterialTheme.colorScheme.primary else Color.Transparent,RoundedCornerShape(12.dp)), shape=RoundedCornerShape(12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f/9f),contentAlignment=Alignment.Center){
            Icon(painterResource(if(v.mediaKind()==MediaKind.AUDIO)R.drawable.p_audio else R.drawable.n_catalog),contentDescription=null,modifier=Modifier.size(30.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            if(image.isNotBlank()) AsyncImage(model=image,contentDescription=v.title,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop,onError={if(!alternate && fallback.isNotBlank() && fallback!=image)alternate=true})
            Surface(Modifier.align(Alignment.TopEnd).padding(5.dp),shape=RoundedCornerShape(20.dp),color=Color.Black.copy(alpha=.65f)){
                IconButton(onClick=toggle,modifier=Modifier.size(40.dp)){Icon(painterResource(R.drawable.n_favorite),contentDescription=if(favorite)"Удалить из избранного" else "Добавить в избранное",tint=if(favorite)Color(0xFFFF9A40) else Color.White,modifier=Modifier.size(21.dp))}
            }
            if(v.mediaKind() in setOf(MediaKind.AUDIO,MediaKind.IMAGE))Surface(Modifier.align(Alignment.BottomStart).padding(5.dp),shape=RoundedCornerShape(5.dp),color=Color.Black.copy(alpha=.65f)){Text(v.mediaKind().label,Modifier.padding(horizontal=5.dp,vertical=2.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)}
            if(v.mime in setOf(YOUTUBE_PAGE,MOSFILM_PAGE,PEREDELKA_PAGE)) Surface(Modifier.align(Alignment.BottomStart).padding(5.dp),shape=RoundedCornerShape(5.dp),color=Color.Black.copy(alpha=.65f)){
                Icon(painterResource(R.drawable.p_play),contentDescription=if(v.mime==YOUTUBE_PAGE)"Просмотр в YouTube" else "Официальная страница фильма",tint=Color.White,modifier=Modifier.padding(4.dp).size(16.dp))
            }
        }
        Text(v.title,modifier=Modifier.fillMaxWidth().height(48.dp).padding(horizontal=8.dp,vertical=5.dp),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}
@Composable private fun SourceMark(name: String, logo: String, size: Int = 44, sourceId:String="") {
    val local=when(sourceId){"tivix"->R.drawable.source_tivix;"hdrezka"->R.drawable.source_hdrezka;"peredelka"->R.drawable.source_peredelka;"kinogo"->R.drawable.source_kinogo;"svoyaigra"->R.drawable.source_svoyaigra;"mosfilm"->R.drawable.source_mosfilm;"radiopotok"->R.drawable.source_radiopotok;"youtube"->R.drawable.source_youtube;"vkt"->R.drawable.source_vkt;"epg"->R.drawable.source_epg;"akado"->R.drawable.source_akado;"rutube"->R.drawable.source_rutube;"enigma2"->R.drawable.source_enigma2;else->null}
    val visual=sourceVisual(sourceId)
    val symbol=when(visual){
        SourceVisual.TV->R.drawable.p_quality
        SourceVisual.AUDIO->R.drawable.p_audio
        SourceVisual.SEARCH->R.drawable.n_search
        SourceVisual.FAVORITES->R.drawable.n_favorite
        SourceVisual.PROGRAMME->R.drawable.n_history
        SourceVisual.PLAYLIST->R.drawable.n_sources
        SourceVisual.RESTRICTED->R.drawable.p_settings
        SourceVisual.VIDEO->R.drawable.n_catalog
    }
    val ctx=LocalContext.current
    val bundled=remember(sourceId){sourceId.matches(Regex("[a-z0-9_]+")) && runCatching{ctx.assets.open("source-logos/$sourceId.png").use{true}}.getOrDefault(false)}
    val imageModel:Any?=when{
        httpsUrl(logo)->logo
        bundled->"file:///android_asset/source-logos/$sourceId.png"
        local!=null->local
        else->null
    }
    val fallbackColor=MaterialTheme.colorScheme.onSecondaryContainer
    var imageFailed by remember(imageModel){mutableStateOf(false)}
    Surface(modifier=Modifier.size(size.dp),shape=RoundedCornerShape(10.dp),color=if(imageModel==null || imageFailed)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            if(imageModel!=null && !imageFailed){
                AsyncImage(model=imageModel,contentDescription="Логотип "+name,modifier=Modifier.fillMaxSize().padding(3.dp),contentScale=ContentScale.Fit,
                    onError={imageFailed=true})
            }else{
                Icon(painterResource(symbol),contentDescription="Значок "+name,modifier=Modifier.size((size*0.52f).dp),tint=fallbackColor)
            }
        }
    }
}
@Composable private fun AddFeed(source:SourceDescriptor?,onDismiss:()->Unit,onAdd:(Feed)->Unit) {
    var name by remember(source){mutableStateOf(source?.title.orEmpty())};var url by remember{mutableStateOf("")};var type by remember{mutableStateOf("M3U")};var restricted by remember{mutableStateOf(false)};var logo by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Новый источник")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Options(listOf("M3U","JSON","GlavTV XML","Видео"),type){type=it};OutlinedTextField(name,{name=it},label={Text("Название")},singleLine=true);OutlinedTextField(url,{url=it},label={Text(if(type=="Видео")"HTTPS / RTSP: видео, аудио, фото" else "HTTPS-адрес")},singleLine=true,isError=url.isNotEmpty()&&!(if(type=="Видео")playableUrl(url.trim()) else httpsUrl(url.trim())));OutlinedTextField(logo,{logo=it},label={Text("Логотип (HTTPS, необязательно)")},singleLine=true,isError=logo.isNotBlank()&&!httpsUrl(logo.trim()));Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=restricted,onCheckedChange={restricted=it});Text("Пометить источник как 18+")}}},confirmButton={Button(onClick={onAdd(Feed(name.trim(),url.trim(),type,source?.id.orEmpty(),restricted,logo.trim()))},enabled=name.isNotBlank()&&(logo.isBlank()||httpsUrl(logo.trim()))&&(if(type=="Видео")playableUrl(url.trim()) else httpsUrl(url.trim()))){Text("Добавить")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}



@Composable
private fun NativePhp86Diagnostics(){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var checking by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Не проверялся")}
    Text(status,style=MaterialTheme.typography.bodyMedium)
    if(checking) LinearProgressIndicator(Modifier.fillMaxWidth())
    OutlinedButton(enabled=!checking,onClick={
        checking=true
        status="Проверка отдельного процесса PHP…"
        scope.launch{
            try{status=describeNativePhp86(probeNativePhp86(context,3))}
            finally{checking=false}
        }
    }){Text("Проверить движок PHP")}
}


@Composable
private fun NativeOriginalCoreDiagnostics(){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var checking by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Проверка локального комплекта…")}
    LaunchedEffect(Unit){ status=when(originalPackState(context)){
        OriginalPackState.MISSING->"Исходные модули не установлены."
        OriginalPackState.INVALID->"Комплект повреждён; его можно восстановить повторным импортом ZIP."
        OriginalPackState.VERIFIED->"Комплект прошёл контроль целостности; онлайн-каталоги не подтверждены."
    } }
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){
            checking=true
            scope.launch{
                try{
                    val report=importOriginalProviderPack(context,uri)
                    val count=importOriginalCommonCore(context,uri)
                    val output=probeNativePhp86(context,5)
                    status=if(output==null)"Импортировано ${report.implementations} модулей и $count общих классов. PHP ещё не выполнил исходное ядро."
                    else{
                        val page=parseLegacyPage(output,LOCAL_COMPATIBILITY_ROOT)
                        check(page.title=="Compatibility test" && page.totalPages==3 && page.nodes.single().quality=="1080p" && page.nodes.single().translation=="Original")
                        "Импортировано ${report.implementations} модулей. "+inspectImportedPhpCompatibility(context)
                    }
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status="Проверка ядра: "+(e.message?:"ошибка")}
                finally{checking=false}
            }
        }
    }
    Text(status,style=MaterialTheme.typography.bodyMedium)
    OutlinedButton(enabled=!checking,onClick={import.launch(arrayOf("application/zip","application/octet-stream"))}){
        Text("Импортировать 56 оригинальных модулей ZIP")
    }
    OutlinedButton(enabled=!checking,onClick={
        checking=true
        scope.launch{
            try{status=inspectImportedPhpCompatibility(context)}
            catch(e:CancellationException){throw e}
            catch(e:Exception){status="Проверка: "+(e.message?:"ошибка")}
            finally{checking=false}
        }
    }){Text("Проверить синтаксис модулей и диспетчер")}
    if(checking)LinearProgressIndicator(Modifier.fillMaxWidth())
}
