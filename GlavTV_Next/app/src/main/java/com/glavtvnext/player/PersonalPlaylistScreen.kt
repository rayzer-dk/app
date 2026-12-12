package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun PersonalPlaylistScreen(store: Store, videos: List<Video>, onClose: () -> Unit, onPlay: (Video) -> Unit) {
    var lists by remember { mutableStateOf(decodePersonalPlaylists(store.get("personal_playlists","[]"))) }
    var selected by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val current = lists.firstOrNull { it.id == selected }
    val available = remember(videos) { mergeVideos(videos).filterNot { it.isRestricted() } }
    fun save(next: List<PersonalPlaylist>) { lists=next;store.set("personal_playlists",encodePersonalPlaylists(next)) }
    fun back() {
        if (adding) { adding=false;query="" }
        else if (selected!=null) { selected=null;query="" }
        else onClose()
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick={back()}) { Text("Назад") }
            Text(current?.name ?: "Мои плейлисты",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        }
        if(current==null) {
            Button(onClick={name="";editing=true},enabled=lists.size<100) { Text("Создать плейлист") }
            LazyColumn(Modifier.weight(1f)) {
                items(lists,key={it.id}) { list ->
                    Card(onClick={selected=list.id;query=""},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(list.name,style=MaterialTheme.typography.titleMedium)
                            Text("Доступно: "+playlistRows(list,available).size+" из "+list.videoIds.size,style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={adding=!adding;query=""}) { Text(if(adding)"Готово" else "Добавить") }
                TextButton(onClick={name=current.name;editing=true}) { Text("Название") }
                TextButton(onClick={deleting=true}) { Text("Удалить") }
            }
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Поиск")},singleLine=true)
            val rows = if(adding) available.filter { it.title.contains(query.trim(),true) }.take(500) else playlistRows(current,available,query)
            if(rows.isEmpty()) Text("Нет доступных записей")
            LazyColumn(Modifier.weight(1f)) {
                items(rows,key={it.id}) { video ->
                    Row(Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                        TextButton(onClick={if(!adding)onPlay(video) else save(lists.map { if(it.id==current.id) togglePlaylistVideo(it,video) else it })},modifier=Modifier.weight(1f)) { Text(video.title) }
                        TextButton(onClick={save(lists.map { if(it.id==current.id)togglePlaylistVideo(it,video) else it })}) { Text(if(video.id in current.videoIds)"Убрать" else "Добавить") }
                    }
                    HorizontalDivider()
                }
            }
        }
        if(editing) {
            val valid=name.trim().length in 1..80 && lists.none { it.id!=selected && it.name.equals(name.trim(),true) }
            AlertDialog(onDismissRequest={editing=false},title={Text("Название плейлиста")},
                text={OutlinedTextField(name,{name=it},singleLine=true)},
                confirmButton={Button(onClick={
                    save(if(current==null)createPersonalPlaylist(lists,name) else lists.map { if(it.id==current.id)it.copy(name=name.trim()) else it })
                    editing=false
                },enabled=valid){Text("Сохранить")}},
                dismissButton={TextButton(onClick={editing=false}){Text("Отмена")}})
        }
        if(deleting && current!=null) AlertDialog(onDismissRequest={deleting=false},title={Text("Удалить плейлист?")},text={Text("Исходные видео и каталоги останутся без изменений.")},
            confirmButton={TextButton(onClick={save(lists.filterNot { it.id==current.id });selected=null;adding=false;deleting=false}){Text("Удалить")}},
            dismissButton={TextButton(onClick={deleting=false}){Text("Отмена")}})
    }
}
