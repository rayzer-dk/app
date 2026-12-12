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
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun parseTvClubPersonalPlaylist(body:String):List<Video>{
    require(body.length<=CatalogTransport.MAX_BYTES && body.trimStart().startsWith("#EXTM3U"))
    return parseM3u(body,"").filter{!it.isRestricted() && httpsUrl(it.url)}.take(5000).map{it.copy(sourceId="tvclub")}
}

internal fun tvClubChannelKey(row:Video):String=videoId(row.title.trim().lowercase(java.util.Locale.ROOT)+"|"+row.category.trim().lowercase(java.util.Locale.ROOT))

@Composable internal fun TvClubPersonalScreen(store:Store,onClose:()->Unit,onPlay:(Video)->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var rows by remember{mutableStateOf(emptyList<Video>())}
    var query by remember{mutableStateOf("")}
    var category by remember{mutableStateOf("Все")}
    var favorites by remember{mutableStateOf(store.ids("tvclub_channel_favorites"))}
    var onlyFavorites by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var expanded by remember{mutableStateOf(false)}
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null && !busy){
            busy=true
            scope.launch{
                try{
                    val result=withContext(Dispatchers.IO){
                        val input=context.contentResolver.openInputStream(uri)?:error("No file")
                        parseTvClubPersonalPlaylist(input.use{readArchiveText(it)})
                    }
                    require(result.isNotEmpty())
                    rows=result;category="Все";query="";onlyFavorites=false
                    message="Загружено: "+rows.size+" каналов. Доступность потоков проверяется при просмотре."
                }catch(e:CancellationException){throw e}
                catch(_:Exception){message="Не удалось прочитать личный M3U. Поддерживаются открытые для вашего аккаунта HTTPS-потоки."}
                finally{busy=false}
            }
        }
    }
    BackHandler(onBack=onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=onClose){Text("Назад")}
            Text("TVClub",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        }
        Text("Для действующего аккаунта TVClub. Загрузите личный M3U-файл из кабинета абонента. Ссылки на каналы остаются в памяти этой сессии.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button(onClick={launcher.launch(arrayOf("*/*"))},enabled=!busy){Text("Импорт M3U")}
            TextButton(onClick={
                try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://tvclub.live/")))}
                catch(_:android.content.ActivityNotFoundException){message="Браузер недоступен"}
            }){Text("Кабинет TVClub")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
        if(rows.isNotEmpty()){
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Поиск телеканала")},singleLine=true)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Box{
                    OutlinedButton(onClick={expanded=true}){Text(category,maxLines=1)}
                    DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
                        (listOf("Все")+rows.map{it.category}.distinct().sorted()).forEach{c->
                            DropdownMenuItem(text={Text(c)},onClick={category=c;expanded=false})
                        }
                    }
                }
                FilterChip(selected=onlyFavorites,onClick={onlyFavorites=!onlyFavorites},label={Text("Избранное")})
            }
            val shown=searchCatalog(rows,null,query,category).filter{!onlyFavorites || tvClubChannelKey(it) in favorites}
            Text("Найдено: "+shown.size,style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)){
                items(shown,key={it.id}){v->
                    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                        MediaArtwork(v.image,v.title,Modifier.size(54.dp),true)
                        TextButton(onClick={onPlay(v)},modifier=Modifier.weight(1f)){Text(v.title)}
                        val key=tvClubChannelKey(v)
                        TextButton(onClick={
                            favorites=if(key in favorites)favorites-key else (favorites+key).take(5000).toSet()
                            store.ids("tvclub_channel_favorites",favorites)
                        }){Text(if(key in favorites)"Убрать" else "В избранное")}
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
