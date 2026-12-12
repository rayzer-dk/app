package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
internal fun ProviderMetadataScreen(source: SourceDescriptor, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember(source.id) { mutableStateOf(emptyList<ProviderMovie>()) }
    var query by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf("") }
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
        if(busy || source.id !in publicArchiveSources)return
        busy=true;message=""
        scope.launch {
            try {
                val page=if(append)currentPage+1 else 1
                val result=loadPublicArchiveMetadata(source.id,page)
                val before=if(append)rows else emptyList()
                rows=(before+result.rows).distinctBy(::metadataMovieId)
                currentPage=page;online=true
                hasNext=result.next && result.rows.any { row -> before.none { metadataMovieId(it)==metadataMovieId(row) } }
                if(!append){year="";genre="";quality=""}
                message="Записей: "+rows.size
            }catch(e:CancellationException){throw e}
            catch(e:Exception){message=catalogError(e)}
            finally{busy=false}
        }
    }
    fun loadBundled() {
        if(busy || source.id !in bundledDirectorySources)return
        busy=true
        scope.launch {
            try {
                rows=loadBundledChannels(context,source.id)
                year="";genre="";quality="";online=false;hasNext=false
                message="Архивный справочник: "+rows.size+" записей; доступность каналов не проверена"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){message="Не удалось загрузить локальный справочник"}
            finally{busy=false}
        }
    }
    LaunchedEffect(source.id) { if(source.id in bundledDirectorySources)loadBundled() }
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
                    rows = result; year = ""; genre = ""; quality = ""; online=false;hasNext=false;currentPage=1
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
        Text(if(source.id in publicArchiveSources) "Справочный каталог мультфильмов. Только метаданные, без видеопотоков." else "Импорт справочных метаданных из разрешённого HTML/JSON-каталога. Воспроизведение не подключено.", style = MaterialTheme.typography.bodySmall)
        if(source.id in bundledDirectorySources) OutlinedButton(onClick={loadBundled()},enabled=!busy){Text("Архивный справочник")}
        if(source.id in publicArchiveSources) Button(onClick={loadOnline(false)},enabled=!busy){Text("Загрузить каталог") }
        OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/html", "application/json", "text/plain", "application/octet-stream")) }, enabled = !busy) { Text("Импорт каталога") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск") }, singleLine = true)
        if (rows.isNotEmpty()) {
            FilterChip(selected=onlyFavorites,onClick={onlyFavorites=!onlyFavorites},label={Text("Избранное")})
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            MetadataFilter("Год", rows.map { it.year }.filter { it.isNotBlank() }.distinct().sortedDescending(), year) { year = it }
            MetadataFilter("Жанр", rows.flatMap { it.genre.split(',').map(String::trim) }.filter { it.isNotBlank() }.distinct().sorted(), genre) { genre = it }
            MetadataFilter("Качество", rows.map { it.quality }.filter { it.isNotBlank() }.distinct().sorted(), quality) { quality = it }
            }
        }
        val filtered = filterProviderMovies(rows, query, year, genre, quality).filter{!onlyFavorites || metadataMovieId(it) in favorites}
        Text("Найдено: " + filtered.size, style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.weight(1f)) {
            items(filtered) { movie ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    val isChannel=source.id in bundledDirectorySources
                    MediaArtwork(movie.image,movie.title,Modifier.width(if(isChannel)52.dp else 84.dp).height(if(isChannel)52.dp else 110.dp),isChannel)
                    Column(Modifier.weight(1f)) {
                    Text(movie.title, style = MaterialTheme.typography.titleMedium)
                    Text(listOf(movie.year, movie.genre, movie.quality, movie.rating).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    if (movie.description.isNotBlank()) Text(movie.description, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick={toggleFavorite(movie)}){Text(if(metadataMovieId(movie) in favorites)"Убрать из избранного" else "В избранное")}
                    }
                }
                HorizontalDivider()
            }
            if(online && hasNext) item { TextButton(onClick={loadOnline(true)},enabled=!busy){Text("Следующая страница")} }
        }
    }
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
