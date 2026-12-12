package com.glavtvnext.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun FeedMaintenanceDialog(feed: Feed, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(feed.id) { mutableStateOf(feed.name) }
    var checking by remember(feed.id) { mutableStateOf(false) }
    var result by remember(feed.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!checking) onDismiss() },
        title = { Text("Настройки источника") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название") },
                    singleLine = true, enabled = !checking, isError = name.trim().length !in 1..120)
                Text("Формат: " + feed.type, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    checking = true
                    result = ""
                    scope.launch {
                        try {
                            result = catalogueCheckMessage(loadFeed(feed, context))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            result = catalogError(e)
                        } finally {
                            checking = false
                        }
                    }
                }, enabled = !checking && canMaintainFeed(feed)) { Text("Проверить каталог") }
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (result.isNotBlank()) Text(result, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name.trim()) }, enabled = !checking && name.trim().length in 1..120) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !checking) { Text("Отмена") } }
    )
}
