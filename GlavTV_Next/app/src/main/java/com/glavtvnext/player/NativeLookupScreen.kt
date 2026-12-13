package com.glavtvnext.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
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
    var query by remember(source.id) { mutableStateOf(if(source.id in blenderChannels.keys)"" else if(source.id=="rutube")"документальный фильм" else defaultPublicQuery(source.id)) }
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
    LaunchedEffect(source.id) { if(source.id in externalVideoSources || source.id=="rutube")search(false) }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Назад") }
            Text(source.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        Text(if (source.id == "vkt") "Мои видео VK через официальный API. Просмотр в VK; закрытые записи не импортируются." else if (source.id == "nasa_video") "Официальная видеотека NASA. Просмотр открытых MP4 в приложении или на сайте." else if(source.id in externalVideoSources) "Официальный видеокаталог; просмотр на сайте поставщика." else if (source.id == "rutube") "Поиск видео и просмотр в официальном плеере внутри приложения." else "Поиск метаданных; фильмы не воспроизводятся этим модулем.", style = MaterialTheme.typography.bodySmall)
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
        val visible = (if (onlyFavorites) favorites else rows).filter {
            (source.id != "vkt" && source.id !in blenderChannels.keys) ||
                it.title.contains(query.trim(), true) || it.description.contains(query.trim(), true)
        }
        val playable = source.id == "rutube" || source.id == "nasa_video" || source.id in blenderChannels.keys ||
            source.id in archiveCollections || source.id == "commons_video"
        if (!busy && visible.isEmpty()) {
            Text(if (onlyFavorites) "Избранное пока пусто" else if (rows.isNotEmpty()) "Нет совпадений" else "Каталог пока пуст. Обновите его или измените запрос.", style = MaterialTheme.typography.bodyMedium)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(visible, key = { it.url }) { row ->
                val favorite = favorites.any { it.url == row.url }
                val openSite = {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.url))) }
                    catch (_: android.content.ActivityNotFoundException) { message = "Браузер недоступен" }
                }
                val toggle = {
                    favorites = toggleLookupFavorite(favorites, row)
                    preferences.set("lookup_fav_"+source.id, encodeLookupFavorites(source.id, favorites))
                }
                val play = {
                    if (!busy) {
                        busy=true
                        scope.launch {
                            try {
                                val video=when(source.id){
                                    "rutube"->Video(videoId(row.url),row.title,row.url,row.image,"RuTube",row.description,RUTUBE_PAGE,sourceId="rutube").takeIf(::officialPagePlayback)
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
                    }
                    Unit
                }
                Card(Modifier.fillMaxWidth(), shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        MediaArtwork(row.image,row.title,Modifier.fillMaxWidth().aspectRatio(16f/10f))
                        Text(row.title,style=MaterialTheme.typography.titleSmall,maxLines=2,minLines=2,overflow=TextOverflow.Ellipsis)
                        Text(row.description,style=MaterialTheme.typography.bodySmall,maxLines=2,minLines=2,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            TextButton(onClick=if(playable) play else openSite,enabled=!busy,modifier=Modifier.weight(1f),contentPadding=PaddingValues(0.dp)) {
                                Text(if(playable) "Смотреть" else "Сайт",maxLines=1)
                            }
                            if(playable) IconButton(onClick=openSite,modifier=Modifier.size(36.dp)) {
                                Icon(painterResource(R.drawable.p_external),"Открыть на сайте",Modifier.size(19.dp))
                            }
                            IconButton(onClick=toggle,modifier=Modifier.size(36.dp)) {
                                Icon(painterResource(R.drawable.n_favorite),if(favorite)"Убрать из избранного" else "В избранное",Modifier.size(20.dp),tint=if(favorite)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if(next && !onlyFavorites) item(span={GridItemSpan(maxLineSpan)}) {
                OutlinedButton(onClick={search(true)},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Следующая страница")}
            }
        }
    }
}
