package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProviderMetadataScreen(source: SourceDescriptor, onImportMedia:()->Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember(source.id) { mutableStateOf(emptyList<ProviderMovie>()) }
    var query by remember { mutableStateOf("") }
    var remoteQuery by remember(source.id) { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("") }
    var ratingFilter by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<ProviderMovie?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var currentPage by remember { mutableIntStateOf(1) }
    var hasNext by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(false) }
    var onlyFavorites by remember { mutableStateOf(false) }
    val store=remember { Store(context) }
    val favoriteKey="metadata_favorites_"+source.id
    var favorites by remember(source.id) { mutableStateOf(store.ids(favoriteKey)) }
    fun toggleFavorite(row:ProviderMovie) {
        val id=metadataMovieId(row)
        favorites=if(id in favorites)favorites-id else (favorites+id).take(3000).toSet()
        store.ids(favoriteKey,favorites)
    }
    fun loadOnline(append:Boolean) {
        if(busy || source.id !in onlineMetadataSources || (source.id=="kinobox" && remoteQuery.isBlank()))return
        busy=true;message=""
        scope.launch {
            try {
                val page=if(append)currentPage+1 else 1
                val result=loadOnlineProviderMetadata(source.id,page,remoteQuery.trim())
                val before=if(append)rows else emptyList()
                rows=(before+result.rows).distinctBy(::metadataMovieId)
                currentPage=page;online=true
                hasNext=result.next && result.rows.any { row -> before.none { metadataMovieId(it)==metadataMovieId(row) } }
                if(!append){year="";genre="";quality="";country="";kind="";ratingFilter="";translation=""}
                message="Записей: "+rows.size
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                val reason=catalogError(e)
                val snapshot=if(source.id=="filmix" && rows.isEmpty())loadFilmixMetadataSnapshot(context) else null
                if(snapshot!=null){rows=snapshot.rows;online=false;hasNext=false;message="Сохранённый каталог от "+snapshot.captured+". "+reason+". Видео не проверено."}
                else message=reason
            }
            finally{busy=false}
        }
    }
    fun loadBundled() {
        if(busy || source.id !in bundledDirectorySources)return
        busy=true
        scope.launch {
            try {
                rows=loadBundledChannels(context,source.id)
                year="";genre="";quality="";country="";kind="";ratingFilter="";translation="";online=false;hasNext=false
                message="Архивный справочник: "+rows.size+" записей; доступность каналов не проверена"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){message="Не удалось загрузить локальный справочник"}
            finally{busy=false}
        }
    }
    LaunchedEffect(source.id) { if(source.id in bundledDirectorySources)loadBundled() else if(source.id in onlineMetadataSources && source.id!="kinobox")loadOnline(false) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: error("No document")
                        val text = input.use { readArchiveText(it) }
                        parseProviderMetadata(source.id, text)
                    }
                    require(result.isNotEmpty())
                    rows = result; year = ""; genre = ""; quality = ""; country="";kind="";ratingFilter="";translation=""; online=false;hasNext=false;currentPage=1
                    message = "Записей: " + result.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = "Не удалось прочитать каталог выбранного формата"
                } finally {
                    busy = false
                }
            }
        }
    }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = onClose) { Text("Назад") }
            Text(source.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        Text(if(source.id=="yohoho")"Импорт списка вариантов озвучки и качества. Сетевой поиск не подключён." else if(source.id=="kinobox") "KinoBox: онлайн-поиск названий, постеров и описаний. Видеопотоки не подключены." else if(source.id=="kinobd") "KinoBD: каталог через официальный JSON API kino.is. Собственного видеопотока нет." else if(source.id=="filmix") "Онлайн-каталог Filmix: фильмы, сериалы, постеры и описания. Доступность воспроизведения не подтверждена." else if(source.id in publicArchiveSources) "Справочный каталог мультфильмов. Только метаданные." else "Импорт справочных метаданных. Для воспроизведения используйте собственный каталог с прямыми медиассылками.", style = MaterialTheme.typography.bodySmall)
        if(source.id in bundledDirectorySources) OutlinedButton(onClick={loadBundled()},enabled=!busy){Text("Архивный справочник")}
        if(source.id=="kinobox"){
            OutlinedTextField(remoteQuery,{remoteQuery=it.take(200)},Modifier.fillMaxWidth(),label={Text("Название фильма или сериала")},singleLine=true)
            Button(onClick={loadOnline(false)},enabled=!busy && remoteQuery.isNotBlank()){Text("Поиск в KinoBox")}
        }else if(source.id in onlineMetadataSources) Button(onClick={loadOnline(false)},enabled=!busy){Text("Загрузить каталог") }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/html", "application/json", "text/plain", "application/octet-stream")) }, enabled = !busy) { Text("Импорт описаний") }
            if(canAttachCatalog(source))OutlinedButton(onClick=onImportMedia,enabled=!busy){Text("Импорт медиа")}
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск") }, singleLine = true)
        if (rows.isNotEmpty()) {
            FilterChip(selected=onlyFavorites,onClick={onlyFavorites=!onlyFavorites},label={Text("Избранное")})
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            MetadataFilter("Год", rows.map { it.year }.filter { it.isNotBlank() }.distinct().sortedDescending(), year) { year = it }
            MetadataFilter("Жанр", rows.flatMap { it.genre.split(',').map(String::trim) }.filter { it.isNotBlank() }.distinct().sorted(), genre) { genre = it }
            MetadataFilter("Качество", rows.map { it.quality }.filter { it.isNotBlank() }.distinct().sorted(), quality) { quality = it }
            MetadataFilter("Страна", rows.flatMap { it.country.split(',').map(String::trim) }.filter(String::isNotBlank).distinct().sorted(), country) { country=it }
            MetadataFilter("Озвучка",rows.map{it.translation}.filter(String::isNotBlank).distinct().sorted(),translation){translation=it}
            MetadataFilter("Тип",rows.map{it.kind}.filter(String::isNotBlank).distinct().sorted(),kind){kind=it}
            if(rows.any{it.displayRating()!=null})MetadataFilter("Рейтинг от",listOf("5","6","7","8","9"),ratingFilter){ratingFilter=it}
            MetadataFilter("Сортировка",listOf("По названию","Сначала новые","По рейтингу"),sort){sort=it}
            }
        }
        val filtered = sortProviderMovies(filterProviderMovies(rows, query, year, genre, quality,country,kind,ratingFilter.toDoubleOrNull(),translation).filter{!onlyFavorites || metadataMovieId(it) in favorites},sort)
        Text("Найдено: " + filtered.size, style = MaterialTheme.typography.bodySmall)
        if(!busy && filtered.isEmpty()) Text(if(rows.isEmpty()) "Каталог пока не загружен. "+if(source.id=="kinobox") "Введите название и запустите поиск." else if(source.id in onlineMetadataSources) "Повторите загрузку." else if(source.id in bundledDirectorySources) "Откройте архивный справочник." else "Доступен импорт описаний; сетевой адаптер ещё не подключён." else "Нет совпадений с фильтрами.",style=MaterialTheme.typography.bodySmall)
        LazyVerticalGrid(columns=GridCells.Adaptive(150.dp),modifier=Modifier.weight(1f),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            items(filtered) { movie ->
                val isChannel=source.id in bundledDirectorySources
                val favorite=metadataMovieId(movie) in favorites
                Card(onClick={detail=movie},modifier=Modifier.fillMaxWidth(),shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp)){
                    Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        MediaArtwork(movie.image,movie.title,Modifier.fillMaxWidth().aspectRatio(if(isChannel)16f/9f else 3f/4f),isChannel)
                        Text(movie.title,style=MaterialTheme.typography.titleSmall,minLines=2,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(listOf(movie.year,movie.genre,movie.quality,movie.rating).filter{it.isNotBlank()}.joinToString(" · "),style=MaterialTheme.typography.bodySmall,minLines=2,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(movie.description,style=MaterialTheme.typography.bodySmall,minLines=2,maxLines=2,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={detail=movie},modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp)){Text("Подробнее",maxLines=1)}
                            IconButton(onClick={toggleFavorite(movie)},modifier=Modifier.size(36.dp)){
                                Icon(painterResource(R.drawable.n_favorite),if(favorite)"Убрать из избранного" else "В избранное",Modifier.size(20.dp),tint=if(favorite)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if(online && hasNext) item(span={GridItemSpan(maxLineSpan)}) { OutlinedButton(onClick={loadOnline(true)},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Следующая страница")} }
        }
    }
    detail?.let{movie->AlertDialog(onDismissRequest={detail=null},title={Text(movie.title)},text={Column(Modifier.heightIn(max=450.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        MediaArtwork(movie.image,movie.title,Modifier.fillMaxWidth().height(150.dp))
        Text(listOf(movie.year,movie.kind,movie.country,movie.genre,movie.quality).filter(String::isNotBlank).joinToString(" · "))
        if(movie.serialInfo.isNotBlank())Text(movie.serialInfo)
        if(movie.rating.isNotBlank())Text("Рейтинг источника: "+movie.rating)
        if(movie.kpRating.isNotBlank())Text("Кинопоиск: "+movie.kpRating)
        if(movie.imdbRating.isNotBlank())Text("IMDb: "+movie.imdbRating)
        if(movie.description.isNotBlank())Text(movie.description,maxLines=8)
        if(source.id=="kinobd" && validKinoBdInformationUrl(movie.informationUrl)) TextButton(onClick={
            try{context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(movie.informationUrl)))}catch(_:android.content.ActivityNotFoundException){message="Браузер недоступен"}
        }){Text("Где смотреть") }
    }},confirmButton={TextButton(onClick={detail=null}){Text("Закрыть")}})}
}

@Composable private fun MetadataFilter(label: String, options: List<String>, selected: String, onChange: (String) -> Unit) {
    if (options.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(label + ": " + selected.ifBlank { "Все" }, maxLines = 1) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Все") }, onClick = { onChange(""); expanded = false })
            options.take(300).forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onChange(option); expanded = false })
            }
        }
    }
}
