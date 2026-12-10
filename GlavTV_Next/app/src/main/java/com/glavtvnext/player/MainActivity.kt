package com.glavtvnext.player

import android.os.Bundle
import android.app.UiModeManager
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val night = darkColorScheme(primary = Color(0xFF5EEAD4), background = Color(0xFF10151F), surface = Color(0xFF182331), onSurface = Color(0xFFF0F5F9), surfaceVariant = Color(0xFF263746))
private val day = lightColorScheme(primary = Color(0xFF006B60), background = Color(0xFFF5F8FA), surface = Color.White)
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
                KeyEvent.KEYCODE_MEDIA_REWIND -> if (p.isCurrentMediaItemSeekable) p.seekBack()
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (p.isCurrentMediaItemSeekable) p.seekForward()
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
    var theme by remember { mutableStateOf(store.get("theme", "Системная")) }
    var quality by remember { mutableStateOf(store.get("quality", "Авто")) }
    var feeds by remember { mutableStateOf(store.feeds()) }
    var videos by remember { mutableStateOf(store.cache()) }
    var favorites by remember { mutableStateOf(store.ids("favorites")) }
    var history by remember { mutableStateOf(store.ids("history")) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Все") }
    var playing by remember { mutableStateOf<Video?>(null) }
    var busy by remember { mutableStateOf(false) }
    var autoRefresh by remember { mutableStateOf(store.get("autoRefresh", "true") == "true") }
    var notice by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var showSourceAudit by remember { mutableStateOf(false) }
    var showRestricted by remember { mutableStateOf(store.get("showRestricted", "false") == "true") }
    var confirmRestricted by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf<SourceDescriptor?>(null) }
    var sourceStatus by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    var showSamples by remember { mutableStateOf(store.get("showSamples", "true") == "true") }
    val displayVideos = remember(videos, showSamples, showRestricted) { visibleVideos(mergeVideos(videos + if (showSamples) sampleVideos() else emptyList()), showRestricted) }
    val feedsById = remember(feeds) { feeds.associateBy { it.id } }
    val categories = remember(displayVideos) { listOf("Все") + displayVideos.map { it.category }.distinct().sorted() }
    val shown = remember(displayVideos, query, page, favorites, history, category) {
        displayVideos.filter { v -> (query.isBlank() || v.title.contains(query,true) || v.description.contains(query,true)) && when(page) {"Избранное" -> v.id in favorites; "История" -> v.id in history; else -> category == "Все" || v.category == category} }
    }
    LaunchedEffect(categories) { if (category !in categories) category = "Все" }
    BackHandler(enabled=showSourceAudit) { showSourceAudit = false }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun refresh(next: List<Feed> = feeds) {
        if (busy) return
        busy = true; notice = ""
        scope.launch {
            try {
                val result = mutableListOf<Video>()
                val statuses = mutableMapOf<String,String>()
                var failures = 0
                val cachedByFeed = videos.groupBy { it.feedId }
                for (feed in next) {
                    if (feed.ageRestricted && !showRestricted) {
                        result += cachedByFeed[feed.id].orEmpty()
                        continue
                    }
                    try {
                        val entries = loadFeed(feed, context)
                        result += entries
                        statuses[feed.id] = if(feed.type == "Видео") "Ссылка сохранена; видео не проверено" else "Каталог загружен: ${entries.size}; видео ещё не проверено"
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        failures++
                        result += cachedByFeed[feed.id].orEmpty()
                        statuses[feed.id] = "Ошибка загрузки; сохранён доступный кеш"
                    }
                }
                if (failures > 0) result += cachedByFeed[""].orEmpty()
                val merged = withContext(Dispatchers.Default) { mergeVideos(result) }
                withContext(Dispatchers.IO) { store.cache(merged) }; videos = merged
                sourceStatus = statuses
                notice = "Каталог: ${videos.size} записей; ошибок источников: $failures"

            } catch (e: CancellationException) { throw e } catch (e: Exception) { notice = "Не удалось обновить каталог. Сохранены предыдущие данные. ${e.javaClass.simpleName}" }
            finally { busy = false }
        }
    }
    val importCatalog = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val feed = Feed("Импортированный каталог", uri.toString(), "Файл")
                    val imported = loadFeed(feed, context)
                    require(imported.isNotEmpty()) { "Каталог пуст или формат не поддерживается" }
                    val next = (feeds + feed).distinctBy { it.url }
                    val merged = mergeVideos(videos + imported)
                    withContext(Dispatchers.IO) { store.cache(merged); store.feeds(next) }
                    feeds = next; videos = merged; page = "Каталог"
                    notice = "Импортировано: ${imported.size}"
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { notice = "Не удалось импортировать каталог: ${e.javaClass.simpleName}" }
                finally { busy = false }
            }
        }
    }
    LaunchedEffect(Unit) { if (autoRefresh && feeds.isNotEmpty()) refresh() }
    fun toggle(id: String) { favorites = if (id in favorites) favorites-id else favorites+id; store.ids("favorites", favorites) }
    fun play(video: Video) { if (video.ageRestricted && !showRestricted) return; history = history+video.id; store.ids("history",history); playing = video }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tv = (context.getSystemService(android.content.Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val initialFocus = remember { FocusRequester() }
    val pages = listOf("Каталог", "Избранное", "История", "Источники", "Настройки")
    MaterialTheme(colorScheme = if (theme == "Тёмная" || theme == "Системная" && isSystemInDarkTheme()) night else day) {
        Surface(Modifier.fillMaxSize()) {
            val current = playing
            if (current != null) {
                BackHandler { playing = null }
                Playback(current, quality, store, { quality = it; store.set("quality", it) }, { playing = null }, playerChanged)
            } else {
                BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
                    val wide = tv || maxWidth >= 700.dp || (landscape && maxWidth >= 600.dp)
                    val menuWidth = if(tv) 210.dp else 180.dp
                    val columnCount = catalogColumnCount((maxWidth - (if(wide) menuWidth else 0.dp) - 28.dp).value.toInt(), landscape, tv)
                    val nav: @Composable () -> Unit = {
                        if (wide) Column(Modifier.width(menuWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("GLAVTV / NEXT", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(20.dp))
                            pages.forEachIndexed { index, p ->
                                var focused by remember { mutableStateOf(false) }
                                val m = Modifier.fillMaxWidth().then(if(index==0 && tv) Modifier.focusRequester(initialFocus) else Modifier).onFocusChanged{focused=it.isFocused}.border(if(focused) 3.dp else 0.dp, if(focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(24.dp))
                                Button(onClick={page=p},modifier=m,colors=ButtonDefaults.buttonColors(containerColor=if(page==p) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,contentColor=if(page==p) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)) {Text(p)}
                            }
                        } else Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement=Arrangement.spacedBy(6.dp)) { pages.forEach { p -> FilterChip(selected=page==p,onClick={page=p},label={Text(p)}) } }
                    }
                    val body: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text("GLAVTV NEXT",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelLarge); Text(page,style=MaterialTheme.typography.headlineMedium) }
                                if(page=="Каталог" || page=="Источники") OutlinedButton(onClick={refresh()},enabled=!busy && feeds.isNotEmpty()) {Text("Обновить")}
                            }
                            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if(notice.isNotEmpty()) Text(notice,style=MaterialTheme.typography.bodySmall)
                            when(page) {
                                "Источники" -> {
                                    OutlinedButton(onClick={showSourceAudit=true}) { Text("Статус оригинальных источников (53)") }
                                    Button(onClick={selectedSource=null;adding=true},enabled=!busy) {Text("Добавить источник")}
                                    OutlinedButton(onClick={importCatalog.launch(arrayOf("*/*"))},enabled=!busy) {Text("Импорт M3U / JSON / GlavTV XML")}
                                    Text("Поддерживаются HTTPS-плейлисты M3U, JSON, GlavTV XML и прямые ссылки на видео.")
                                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                        Text("Открытые тестовые потоки HLS / DASH", Modifier.weight(1f))
                                        Switch(checked=showSamples,onCheckedChange={showSamples=it;store.set("showSamples",it.toString())})
                                    }
                                    LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {items(feeds.filter { showRestricted || !it.ageRestricted }) { feed -> Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {SourceMark(feed.name,feed.logo);Spacer(Modifier.width(10.dp));Column(Modifier.weight(1f)){Text(feed.name,style=MaterialTheme.typography.titleMedium);Text(feed.type);Text(sourceStatus[feed.id] ?: "Не проверено",style=MaterialTheme.typography.bodySmall)};TextButton(onClick={val next=feeds-feed;feeds=next;store.feeds(next);refresh(next)},enabled=!busy){Text("Удалить")}} } }}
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
                                            Text("Скрывает помеченные источники и записи; не заменяет родительский контроль.",style=MaterialTheme.typography.bodySmall)
                                        }
                                        Switch(checked=showRestricted,onCheckedChange={if(it) confirmRestricted=true else {showRestricted=false;store.set("showRestricted","false");category="Все"}})
                                    }
                                    Text("Оформление",style=MaterialTheme.typography.titleLarge)
                                    Options(listOf("Системная","Тёмная","Светлая"),theme){theme=it;store.set("theme",it)}
                                    OutlinedButton(onClick={history=emptySet();store.ids("history",history)}){Text("Очистить историю")}
                                    Text("Версия 0.1.8 • Media3 / Compose")
                                }
                                else -> {
                                    OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),label={Text("Поиск по названию")},singleLine=true,trailingIcon={if(query.isNotEmpty())TextButton(onClick={query=""}){Text("Сброс")}})
                                    if(page=="Каталог") Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){ categories.forEach{c-> FilterChip(selected=c==category,onClick={category=c},label={Text(c)})} }
                                    if(shown.isEmpty()) Column(Modifier.fillMaxWidth().padding(top=40.dp),horizontalAlignment=Alignment.CenterHorizontally){Text(if(feeds.isEmpty())"Добавьте свой первый источник" else "Ничего не найдено",style=MaterialTheme.typography.titleLarge);if(feeds.isEmpty())Button(onClick={selectedSource=null;adding=true}){Text("Добавить источник")}}
                                    else LazyVerticalGrid(columns=GridCells.Fixed(columnCount),modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){items(shown,key={it.id}){v-> VideoCard(v,feedsById[v.feedId],v.id in favorites,{play(v)},{toggle(v.id)})}}
                                }
                            }
                        }
                    }
                    if(wide) Row(Modifier.fillMaxSize()){nav();body(Modifier.weight(1f).fillMaxHeight()); if(tv) LaunchedEffect(Unit){initialFocus.requestFocus()}} else Column(Modifier.fillMaxSize()){body(Modifier.weight(1f).fillMaxWidth());nav()}
                }
            }
            if(showSourceAudit) AlertDialog(onDismissRequest={showSourceAudit=false},title={Text("Источники GlavTV — аудит")},text={
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("53 описания получены. Показано: ${visibleSources(showRestricted).size}. Прямые адаптеры не подтверждены. Можно привязать разрешённый каталог M3U/JSON/XML.")
                    LazyColumn(Modifier.heightIn(max=400.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        items(visibleSources(showRestricted),key={it.id}) { source ->
                            Column { Row(verticalAlignment=Alignment.CenterVertically){SourceMark(source.title,feeds.firstOrNull{it.sourceId==source.id}?.logo.orEmpty());Spacer(Modifier.width(10.dp));Column(Modifier.weight(1f)){Text(source.title,style=MaterialTheme.typography.titleMedium);Text(source.status,style=MaterialTheme.typography.bodySmall)}}
                                feeds.filter { it.sourceId == source.id }.forEach { feed -> Text(sourceStatus[feed.id] ?: "Каталог привязан; воспроизведение не проверено",style=MaterialTheme.typography.bodySmall) }
                                if(canAttachCatalog(source)) TextButton(onClick={selectedSource=source;showSourceAudit=false;adding=true},enabled=!busy){Text("Привязать каталог")}
                            }
                        }
                    }
                }
            },confirmButton={TextButton(onClick={showSourceAudit=false}){Text("Закрыть")}})
            if(confirmRestricted) AlertDialog(onDismissRequest={confirmRestricted=false},title={Text("Показать разделы 18+?")},text={Text("Только для совершеннолетних. Настройка не снимает ограничений поставщика и не подтверждает возраст.")},confirmButton={TextButton(onClick={showRestricted=true;store.set("showRestricted","true");confirmRestricted=false;refresh()}){Text("Мне есть 18")}},dismissButton={TextButton(onClick={confirmRestricted=false}){Text("Отмена")}})
            if(adding) AddFeed(source=selectedSource,onDismiss={adding=false;selectedSource=null},onAdd={f-> if(feeds.none{it.url==f.url}){val next=feeds+f;feeds=next;store.feeds(next);refresh(next)};adding=false;selectedSource=null;page="Каталог"})
        }
    }
}
@Composable private fun Options(options: List<String>, current: String, onSelect: (String)->Unit) { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){options.forEach{o-> FilterChip(selected=o==current,onClick={onSelect(o)},label={Text(o)})}} }
@Composable private fun VideoCard(v: Video, feed: Feed?, favorite: Boolean, play:()->Unit, toggle:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(onClick=play, colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface), modifier=Modifier.onFocusChanged{focused=it.isFocused}.border(if(focused) 3.dp else 0.dp,if(focused) MaterialTheme.colorScheme.primary else Color.Transparent,RoundedCornerShape(16.dp)), shape=RoundedCornerShape(16.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f/10f).background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center){
            Text(v.title.take(1).uppercase().ifBlank { "▶" },style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(v.image.isNotBlank()) AsyncImage(model=v.image,contentDescription=v.title,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        }
        Column(Modifier.padding(10.dp)){ Text(v.title,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis);Text(v.category,style=MaterialTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis);if(feed!=null) Row(verticalAlignment=Alignment.CenterVertically){SourceMark(feed.name,feed.logo,24);Spacer(Modifier.width(6.dp));Text(feed.name,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)};TextButton(onClick=toggle){Text(if(favorite)"В избранном" else "В избранное")} }
    }
}
@Composable private fun SourceMark(name: String, logo: String, size: Int = 44) {
    Surface(modifier=Modifier.size(size.dp),shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
        Box(contentAlignment=Alignment.Center) {
            Text(name.trim().take(2).uppercase(),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(logo.isNotBlank()) AsyncImage(model=logo,contentDescription="Логотип "+name,modifier=Modifier.fillMaxSize().padding(3.dp),contentScale=ContentScale.Fit)
        }
    }
}
@Composable private fun AddFeed(source:SourceDescriptor?,onDismiss:()->Unit,onAdd:(Feed)->Unit) {
    var name by remember(source){mutableStateOf(source?.title.orEmpty())};var url by remember{mutableStateOf("")};var type by remember{mutableStateOf("M3U")};var restricted by remember{mutableStateOf(false)};var logo by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Новый источник")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Options(listOf("M3U","JSON","GlavTV XML","Видео"),type){type=it};OutlinedTextField(name,{name=it},label={Text("Название")},singleLine=true);OutlinedTextField(url,{url=it},label={Text(if(type=="Видео")"HTTPS / RTSP-адрес" else "HTTPS-адрес")},singleLine=true,isError=url.isNotEmpty()&&!(if(type=="Видео")playableUrl(url.trim()) else httpsUrl(url.trim())));OutlinedTextField(logo,{logo=it},label={Text("Логотип (HTTPS, необязательно)")},singleLine=true,isError=logo.isNotBlank()&&!httpsUrl(logo.trim()));Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=restricted,onCheckedChange={restricted=it});Text("Пометить источник как 18+")}}},confirmButton={Button(onClick={onAdd(Feed(name.trim(),url.trim(),type,source?.id.orEmpty(),restricted,logo.trim()))},enabled=name.isNotBlank()&&(logo.isBlank()||httpsUrl(logo.trim()))&&(if(type=="Видео")playableUrl(url.trim()) else httpsUrl(url.trim()))){Text("Добавить")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable private fun Playback(video:Video, preferred:String, store:Store,onQuality:(String)->Unit,close:()->Unit,playerChanged:(ExoPlayer?)->Unit){
    val context=LocalContext.current
    val player=remember(video.id){ExoPlayer.Builder(context).build()}
    var tracks by remember{mutableStateOf(Tracks.EMPTY)}
    var actual by remember{mutableStateOf(0)}
    var error by remember{mutableStateOf("")}
    var full by remember{mutableStateOf(false)}
    var isPlaying by remember(player){mutableStateOf(false)}
    var keepAwake by remember(player){mutableStateOf(false)}
    var lastSaved by remember(player){mutableLongStateOf(store.position(video.id))}
    fun savePosition() {
        if (!player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable) {
            val pos = player.currentPosition.coerceAtLeast(0)
            if (pos != lastSaved) { store.position(video.id,pos); lastSaved = pos }
        }
    }
    BackHandler(enabled=full){full=false}
    DisposableEffect(player){
        val listener=object:Player.Listener{
            override fun onTracksChanged(value:Tracks){tracks=value}
            override fun onIsPlayingChanged(value:Boolean){isPlaying=value;if(!value)savePosition()}
            override fun onEvents(p:Player,events:Player.Events){
                keepAwake=p.playWhenReady && (p.playbackState==Player.STATE_READY || p.playbackState==Player.STATE_BUFFERING)
            }
            override fun onVideoSizeChanged(size:VideoSize){actual=size.height}
            override fun onPlayerError(e:PlaybackException){error=e.errorCodeName}
        }
        player.addListener(listener);playerChanged(player)
        player.setAudioAttributes(AudioAttributes.DEFAULT,true)
        player.setHandleAudioBecomingNoisy(true)
        val media=MediaItem.Builder().setUri(video.url).apply{if(video.mime.isNotEmpty())setMimeType(video.mime)}.build()
        player.setMediaItem(media);player.seekTo(store.position(video.id));player.prepare();player.playWhenReady=true
        onDispose{savePosition();player.removeListener(listener);player.release();playerChanged(null)}
    }
    LaunchedEffect(player,isPlaying){if(isPlaying)while(true){delay(15000);savePosition()}}
    val available=remember(tracks){tracks.groups.filter{it.type==C.TRACK_TYPE_VIDEO}.flatMap{group->(0 until group.length).filter{group.isTrackSupported(it)&&group.getTrackFormat(it).height>0}.map{Triple(group,it,group.getTrackFormat(it).height)}}}
    LaunchedEffect(preferred,tracks){
        applyPreferredHeight(player, tracks, preferred.removeSuffix("p").toIntOrNull())
    }
    val view = LocalView.current
    DisposableEffect(full,view) {
        val window = (context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it,view) }
        if(full) { controller?.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        onDispose { if(full) controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().background(Color.Black).padding(if(full)0.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(!full)Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick=close){Text("Назад")};Text(video.title,modifier=Modifier.weight(1f),color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)}
        AndroidView(factory={PlayerView(it).apply{this.player=player;useController=true;keepScreenOn=false;isFocusable=true;isFocusableInTouchMode=true;setShowSubtitleButton(true);post{requestFocus()}}},update={if(it.player!==player)it.player=player;it.keepScreenOn=keepAwake},onRelease={it.player=null;it.keepScreenOn=false},modifier=Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){TextButton(onClick={full=!full}){Text(if(full)"Выйти из полного экрана" else "На весь экран")}}
        if(!full){
            Options(listOf("Авто")+(listOf(480,720,1080,2160)+available.map{it.third}).distinct().sorted().map{"${it}p"},preferred,onQuality)
            Text("Фактическое качество: ${if(actual>0)"${actual}p" else "определяется"}",color=Color.White)
            val requested=preferred.removeSuffix("p").toIntOrNull()
            val selectedHeight=chooseHeight(requested,available.map{it.third})
            if(requested!=null && selectedHeight!=null && requested!=selectedHeight) Text("${requested}p недоступно — выбрано ${selectedHeight}p",color=Color(0xFFFFD180))
            Text("Доступно: ${available.map{it.third}.distinct().sorted().joinToString{ "${it}p" }.ifBlank{"определяется"}}",color=Color.LightGray)
            if(error.isNotBlank())Row(verticalAlignment=Alignment.CenterVertically){Text("Ошибка: $error",color=Color.White,modifier=Modifier.weight(1f));Button(onClick={error="";player.prepare();player.play()}){Text("Повторить")}}
        }
    }
}
