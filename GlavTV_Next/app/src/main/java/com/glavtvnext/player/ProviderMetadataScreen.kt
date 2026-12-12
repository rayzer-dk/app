package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProviderMetadataScreen(source: SourceDescriptor, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember(source.id) { mutableStateOf(emptyList<ProviderMovie>()) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: error("No document")
                        val text = input.use { CatalogTransport.readBounded(it) }.removePrefix("\uFEFF")
                        parseProviderMetadata(source.id, text)
                    }
                    require(result.isNotEmpty())
                    rows = result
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
        Text("Импорт метаданных из собственного разрешённого HTML/JSON-каталога. Сетевой адаптер и воспроизведение не подключены.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/html", "application/json", "text/plain", "application/octet-stream")) }, enabled = !busy) { Text("Импорт каталога") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск") }, singleLine = true)
        LazyColumn(Modifier.weight(1f)) {
            items(rows.filter { it.title.contains(query.trim(), true) || it.genre.contains(query.trim(), true) }) { movie ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(movie.title, style = MaterialTheme.typography.titleMedium)
                    Text(listOf(movie.year, movie.genre, movie.quality, movie.rating).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    if (movie.description.isNotBlank()) Text(movie.description, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}
