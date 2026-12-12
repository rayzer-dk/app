package com.glavtvnext.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun NativeLookupScreen(source: SourceDescriptor, onPlay: (Video) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember { Store(context) }
    val credentials = remember { LookupCredentials(context) }
    var query by remember(source.id) { mutableStateOf(if(source.id in blenderChannels.keys)"" else defaultPublicQuery(source.id)) }
    var token by remember(source.id) { mutableStateOf("") }
    var savedToken by remember(source.id) { mutableStateOf(false) }
    var rememberToken by remember(source.id) { mutableStateOf(true) }
    var favorites by remember(source.id) { mutableStateOf(decodeLookupFavorites(source.id, preferences.get("lookup_fav_"+source.id, "[]"))) }
    var onlyFavorites by remember(source.id) { mutableStateOf(false) }
    LaunchedEffect(source.id) {
        if (source.id in credentialSources) {
            val value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { credentials.load(source.id) }
            if (token.isBlank()) token = value
            savedToken = value.isNotBlank()
        }
    }
    var animation by remember { mutableStateOf(false) }
    var rows by remember(source.id) { mutableStateOf(emptyList<LookupItem>()) }
    var page by remember { mutableIntStateOf(1) }
    var next by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    fun search(append: Boolean) {
        if (busy) return
        val term = if (source.id == "vkt" || source.id in blenderChannels.keys) "library" else if (append) submitted else query.trim()
        if (term.isEmpty()) return
        val requested = if (append) page + 1 else 1
        busy = true
        message = ""
        scope.launch {
            try {
                val result = lookupProvider(source.id, term, requested, token, animation)
                val previous = if (append) rows else emptyList()
                rows = (previous + result.items).distinctBy { it.url }
                page = requested
                next = result.next && requested < 100 && result.items.any { row -> previous.none { it.url == row.url } }
                submitted = term
                onlyFavorites = false
                if (source.id in credentialSources) {
                    if (rememberToken) {
                        val stored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { credentials.save(source.id, token) }.isSuccess
                        }
                        savedToken = stored
                        message = if (stored) "API подключён; ключ сохранён" else "API подключён; сохранить ключ не удалось"
                    } else message = "API подключён"
                }
                if (rows.isEmpty()) message = listOf(message, "Ничего не найдено").filter { it.isNotBlank() }.joinToString(". ")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = if (source.id == "vkt" && e.message.orEmpty().matches(Regex("VK API -?[0-9]+"))) e.message.orEmpty() else catalogError(e)
                if (source.id in credentialSources && message in setOf("HTTP 401","HTTP 403")) message += " — проверьте API-ключ"
            } finally { busy = false }
        }
    }
    LaunchedEffect(source.id) { if(source.id in externalVideoSources)search(false) }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Назад") }
            Text(source.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        Text(if (source.id == "vkt") "Мои видео VK через официальный API. Просмотр в VK; закрытые записи не импортируются." else if (source.id == "nasa_video") "Официальная видеотека NASA. Просмотр открытых MP4 в приложении или на сайте." else if(source.id in externalVideoSources) "Официальный видеокаталог; просмотр на сайте поставщика." else if (source.id == "rutube") "Поиск видео; просмотр на сайте поставщика." else "Поиск метаданных; фильмы не воспроизводятся этим модулем.", style = MaterialTheme.typography.bodySmall)
        if (source.id in credentialSources) {
            OutlinedTextField(token, { token = it.trim(); next = false }, Modifier.fillMaxWidth(), label = { Text(when(source.id) { "themoviedb" -> "Свой TMDB API Read Access Token"; "vkt" -> "Свой пользовательский VK access token"; else -> "Свой API-ключ Kinopoisk Unofficial" }) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rememberToken, onCheckedChange = { rememberToken = it }, enabled = !busy)
                Text("Сохранить после успешного запроса", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            }
            if (savedToken) TextButton(onClick = {
                busy = true
                scope.launch {
                    try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { credentials.clear(source.id) }
                        token = ""; savedToken = false; next = false; message = "Ключ удалён"
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "Не удалось удалить ключ" }
                    finally { busy = false }
                }
            }, enabled = !busy) { Text("Удалить сохранённый ключ") }
            if (source.id == "themoviedb") Text("This product uses the TMDB API but is not endorsed or certified by TMDB.", style = MaterialTheme.typography.bodySmall)
        }
        if (source.id == "worldart") FilterChip(selected = animation, onClick = { animation = !animation }, enabled = !busy, label = { Text("Анимация") })
        OutlinedTextField(query, { query = it; if (source.id != "vkt" && source.id !in blenderChannels.keys) next = false }, Modifier.fillMaxWidth(), label = { Text(when(source.id) { "vkt", "blender_movies", "blender_studio" -> "Фильтр загруженных видео"; "imdb" -> "IMDb ID (tt...)"; "worldart", "kinopoisk" -> "Числовой ID"; else -> "Название" }) }, singleLine = true, enabled = !busy)
        Button(onClick = { search(false) }, enabled = !busy && (source.id == "vkt" || source.id in blenderChannels.keys || query.isNotBlank()) && (source.id !in credentialSources || validLookupCredential(source.id, token))) { Text(if (source.id == "vkt") "Загрузить мои видео" else if(source.id in blenderChannels.keys)"Обновить каталог" else "Найти") }
        FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites }, label = { Text("Избранное (" + favorites.size + ")") })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        LazyColumn(Modifier.weight(1f)) {
            items((if (onlyFavorites) favorites else rows).filter { (source.id != "vkt" && source.id !in blenderChannels.keys) || it.title.contains(query.trim(), true) || it.description.contains(query.trim(), true) }, key = { it.url }) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MediaArtwork(row.image,row.title,Modifier.width(90.dp).height(66.dp),false)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        if (row.description.isNotBlank()) Text(row.description, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                        TextButton(onClick = {
                            favorites = toggleLookupFavorite(favorites, row)
                            preferences.set("lookup_fav_"+source.id, encodeLookupFavorites(source.id, favorites))
                        }) { Text(if (favorites.any { it.url == row.url }) "Убрать из избранного" else "В избранное") }
                        if(source.id=="nasa_video" || source.id in blenderChannels.keys || source.id in archiveCollections || source.id=="commons_video") TextButton(onClick={
                            busy=true
                            scope.launch {
                                try {
                                    val video=when(source.id){
                                        "nasa_video"->resolveNasaVideo(row)
                                        "commons_video"->resolveCommonsFilm(row)
                                        in archiveCollections->resolveArchiveFilm(source.id,row)
                                        else->resolveOpenFilm(source.id,row)
                                    }
                                    if(video!=null)onPlay(video) else message="Открытый поток не найден; доступна страница поставщика"
                                } catch(e:CancellationException){throw e}
                                catch(e:Exception){message=catalogError(e)}
                                finally{busy=false}
                            }
                        },enabled=!busy){Text("Смотреть")}
                        TextButton(onClick = {
                            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.url))) }
                            catch (_: android.content.ActivityNotFoundException) { message = "Браузер недоступен" }
                        }) { Text("Открыть на сайте") }
                    }
                }
                HorizontalDivider()
            }
            if (next && !onlyFavorites) item { TextButton(onClick = { search(true) }, enabled = !busy) { Text("Следующая страница") } }
        }
    }
}
