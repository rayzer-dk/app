package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

@Composable
internal fun EpgScreen(store: Store, onClose: () -> Unit) {
    var channels by remember { mutableStateOf(emptyList<EpgChannel>()) }
    var selected by remember { mutableStateOf<EpgChannel?>(null) }
    var programmes by remember { mutableStateOf(emptyList<EpgProgramme>()) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var query by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(store.ids("epgFavorites")) }
    var onlyFavorites by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }

    fun back() {
        if (selected == null) onClose() else {
            selected = null
            programmes = emptyList()
            error = ""
        }
    }
    BackHandler { back() }
    LaunchedEffect(selected?.id, date, retry) {
        loading = true
        error = ""
        try {
            val channel = selected
            if (channel == null) {
                if (channels.isEmpty() || retry > 0) channels = loadEpgChannels()
            } else {
                programmes = emptyList()
                programmes = loadEpgSchedule(channel, date)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = catalogError(e)
        } finally {
            loading = false
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { back() }) { Text("Назад") }
            Text(selected?.name ?: "Телепрограмма EPG", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { retry++ }, enabled = !loading) { Text("Обновить") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (selected == null) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск канала") }, singleLine = true)
            FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites }, label = { Text("Избранное") })
            val visible = channels.filter {
                (!onlyFavorites || it.id in favorites) && it.name.contains(query.trim(), ignoreCase = true)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = { it.id }) { channel ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(channel.image, null, modifier = Modifier.size(36.dp))
                        TextButton(onClick = { date = LocalDate.now(); selected = channel }, modifier = Modifier.weight(1f)) { Text(channel.name) }
                        TextButton(onClick = {
                            favorites = if (channel.id in favorites) favorites - channel.id else favorites + channel.id
                            store.ids("epgFavorites", favorites)
                        }) { Text(if (channel.id in favorites) "Убрать" else "В избранное") }
                    }
                    HorizontalDivider()
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { date = date.minusDays(1) }, enabled = !loading) { Text("Раньше") }
                Text(date.toString())
                TextButton(onClick = { date = date.plusDays(1) }, enabled = !loading) { Text("Позже") }
            }
            Text("Время по данным телепрограммы", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)) {
                items(programmes) { programme ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(programme.time, color = if (programme.state == "current") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(programme.title, Modifier.weight(1f))
                        if (programme.state == "current") Text("Сейчас", color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
