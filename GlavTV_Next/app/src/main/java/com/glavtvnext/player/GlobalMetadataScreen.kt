package com.glavtvnext.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GlobalMetadataScreen(videos: List<Video>, onClose: () -> Unit, onPlay: (Video) -> Unit) {
    val context = LocalContext.current
    val credentials = remember { LookupCredentials(context) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<Map<String, List<LookupItem>>>(emptyMap()) }
    var messages by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var remote by remember { mutableStateOf(true) }
    val allowed = remember(videos) { videos.filterNot { it.isRestricted() } }
    val groups = remember(allowed) { allowed.groupBy(::catalogKey).mapValues { (_, rows) -> rows.first().sourceId.ifBlank { rows.first().category } } }
    val local = remember(allowed, submitted, selectedGroup) { globalLocalMatches(allowed, submitted, selectedGroup) }
    fun search() {
        val term = query.trim()
        if (term.isBlank() || busy) return
        submitted = term; results = emptyMap(); messages = emptyMap()
        if (!remote) return
        busy = true
        scope.launch {
            try {
                val keys = withContext(Dispatchers.IO) { globalMetadataSources.associateWith { credentials.load(it) }.filterValues { it.isNotBlank() } }
                val providers = metadataSearchProviders(term, keys.keys)
                if (providers.isEmpty()) messages = mapOf("API" to "Нет активных ключей TMDB / Kinopoisk Unofficial. Локальный поиск доступен.")
                coroutineScope {
                    providers.map { id ->
                        async {
                            try {
                                id to (lookupProvider(id, term, 1, keys[id].orEmpty()).items to "")
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { id to (emptyList<LookupItem>() to catalogError(e)) }
                        }
                    }.forEach { task ->
                        val (id, value) = task.await()
                        results = results + (id to value.first)
                        if (value.second.isNotBlank()) messages = messages + (id to value.second)
                    }
                }
            } finally { busy = false }
        }
    }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row { TextButton(onClick = onClose) { Text("Назад") }; Text("Глобальный поиск", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge) }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Название, IMDb ID или Кинопоиск ID") }, singleLine = true, enabled = !busy)
        FilterChip(selected = remote, onClick = { remote = !remote }, enabled = !busy, label = { Text("Поиск метаданных через API") })
        Button(onClick = { search() }, enabled = !busy && query.isNotBlank()) { Text("Найти") }
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text("Локальный источник: " + (groups[selectedGroup] ?: "Все")) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("Все") }, onClick = { selectedGroup = null; expanded = false })
                groups.entries.sortedBy { it.value }.take(200).forEach { (key, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { selectedGroup = key; expanded = false })
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f)) {
            item { Text("Загруженные каталоги: " + local.size, style = MaterialTheme.typography.titleMedium) }
            items(local, key = { "local:" + it.id }) { row ->
                TextButton(onClick = { onPlay(row) }, modifier = Modifier.fillMaxWidth()) { Text(row.title + " · " + row.category) }
            }
            results.forEach { (id, rows) ->
                item { Text(id + ": " + rows.size, style = MaterialTheme.typography.titleMedium) }
                items(rows, key = { id + ":" + it.url }) { row ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        if (row.description.isNotBlank()) Text(row.description, maxLines = 3, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            if (validLookupBookmark(id, row.url)) {
                                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.url))) }
                                catch (_: android.content.ActivityNotFoundException) { messages = messages + (id to "Браузер недоступен") }
                            }
                        }) { Text("Открыть на сайте") }
                    }
                    HorizontalDivider()
                }
            }
            messages.forEach { (id, message) -> item { Text(id + ": " + message, style = MaterialTheme.typography.bodySmall) } }
        }
    }
}
