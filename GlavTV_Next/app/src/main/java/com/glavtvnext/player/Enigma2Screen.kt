package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun Enigma2Screen(store: Store, onClose: () -> Unit, onPlay: (Video) -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(store.get("receiver_https")) }
    var port by remember { mutableStateOf(store.get("receiver_stream_port", "8001")) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(false) }
    var bouquets by remember { mutableStateOf(emptyList<ReceiverEntry>()) }
    var channels by remember { mutableStateOf(emptyList<ReceiverEntry>()) }
    var selected by remember { mutableStateOf<ReceiverEntry?>(null) }
    var query by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(store.ids("receiver_favorites")) }
    var onlyFavorites by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun load(bouquet: ReceiverEntry?) {
        if (busy) return
        busy = true; message = ""
        scope.launch {
            try {
                val root = receiverRoot(address)
                val result = loadReceiver(root, bouquet?.reference, username, password)
                if (bouquet == null) {
                    bouquets = result; selected = null; connected = true
                    store.set("receiver_https", root.toString())
                    store.set("receiver_stream_port", port)
                } else { selected = bouquet; channels = result }
                query = ""
                if (result.isEmpty()) message = "Нет записей"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = catalogError(e) }
            finally { busy = false }
        }
    }

    fun back() {
        when {
            busy -> Unit
            selected != null -> { selected = null; query = ""; message = "" }
            connected -> { connected = false; bouquets = emptyList(); channels = emptyList(); message = "" }
            else -> onClose()
        }
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { back() }, enabled = !busy) { Text("Назад") }
            Text(selected?.name ?: "Enigma2 / OpenWebif", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        if (!connected) {
            Text("Ваш собственный ресивер. Требуется HTTPS с доверенным сертификатом; пароль остаётся только в памяти.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS-адрес ресивера") }, singleLine = true, enabled = !busy)
            OutlinedTextField(port, { port = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS-порт потока") }, singleLine = true, enabled = !busy)
            OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), label = { Text("Логин (необязательно)") }, singleLine = true, enabled = !busy)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Пароль") }, singleLine = true, enabled = !busy, visualTransformation = PasswordVisualTransformation())
            Button(onClick = { load(null) }, enabled = !busy && runCatching { receiverRoot(address); true }.getOrDefault(false) && port.toIntOrNull() in 1..65535) { Text("Подключить") }
        } else {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск") }, singleLine = true)
            if (selected != null) FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites }, label = { Text("Избранное") })
            TextButton(onClick = { load(selected) }, enabled = !busy) { Text("Обновить") }
            val current = if (selected == null) bouquets else channels
            LazyColumn(Modifier.weight(1f)) {
                items(current.filter { entry ->
                    (selected == null || !onlyFavorites || videoId(address + "|" + entry.reference) in favorites) &&
                        (entry.name.contains(query.trim(), true) || entry.programme.contains(query.trim(), true))
                }, key = { it.reference }) { entry ->
                    val id = videoId(address + "|" + entry.reference)
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(entry.name, style = MaterialTheme.typography.titleMedium)
                        if (entry.programme.isNotBlank()) Text(entry.programme, style = MaterialTheme.typography.bodySmall)
                        if (entry.description.isNotBlank()) Text(entry.description, maxLines = 3, style = MaterialTheme.typography.bodySmall)
                        if (selected == null) TextButton(onClick = { load(entry) }, enabled = !busy) { Text("Каналы") }
                        else Row {
                            TextButton(onClick = {
                                favorites = if (id in favorites) favorites - id else favorites + id
                                store.ids("receiver_favorites", favorites)
                            }) { Text(if (id in favorites) "Убрать" else "В избранное") }
                            val stream = runCatching { receiverStream(receiverRoot(address), port.toInt(), entry.reference) }.getOrNull()
                            if (stream != null && username.isBlank()) TextButton(onClick = {
                                onPlay(Video(videoId(stream), entry.name, stream, category = "ТВ", description = entry.programme, sourceId = "enigma2"))
                            }, enabled = !busy) { Text("Смотреть") }
                            else if (username.isNotBlank()) Text("Поток с авторизацией пока не поддержан", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
    }
}
