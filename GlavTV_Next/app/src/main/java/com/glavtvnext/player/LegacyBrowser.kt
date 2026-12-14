package com.glavtvnext.player
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class LegacySession(initial:String){
    var root by mutableStateOf(initial)
    var current by mutableStateOf<LegacyPage?>(null)
    var currentUrl by mutableStateOf(initial)
    var trail by mutableStateOf<List<Pair<String,LegacyPage>>>(emptyList())
    var query by mutableStateOf("")
    var requestedSource by mutableStateOf<String?>(null)
    var revision by mutableIntStateOf(0)
    var position by mutableStateOf(0 to 0)
    private val savedPositions=mutableMapOf<String,Pair<Int,Int>>()
    fun rememberPosition(index:Int,offset:Int){position=index to offset;savedPositions[currentUrl]=position}
    fun restorePosition(){position=savedPositions[currentUrl]?: (0 to 0)}
    fun clear(url:String){root=url;currentUrl=url;current=null;trail=emptyList();query="";position=0 to 0;savedPositions.clear();revision++}
    fun back():Boolean{
        val last=trail.lastOrNull()?:return false
        currentUrl=last.first;current=last.second;trail=trail.dropLast(1);query="";restorePosition();revision++;return true
    }
}
@Composable fun LegacyBrowser(session:LegacySession,showRestricted:Boolean,onSave:(String)->Unit,onClose:()->Unit,onPlay:(Video)->Unit){
    var input by remember(session.root){mutableStateOf(session.root)}
    var configure by remember{mutableStateOf(!validLegacyServer(session.root))}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var choice by remember{mutableStateOf<List<Video>>(emptyList())}
    var search by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val context=androidx.compose.ui.platform.LocalContext.current
    var packState by remember { mutableStateOf<OriginalPackState?>(null) }
    var importNotice by remember { mutableStateOf("") }
    LaunchedEffect(session.root){ if(session.root==EMBEDDED_CATALOG_ROOT)packState=originalPackState(context) }
    val packPicker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null && !busy){
            busy=true;error="";importNotice=""
            scope.launch{
                try{
                    val report=importOriginalProviderPack(context,uri)
                    packState=OriginalPackState.VERIFIED
                    importNotice="Импортировано "+report.implementations+" исходных модулей. Это не означает, что их онлайн-каталоги работают."
                    session.current=null;session.currentUrl=EMBEDDED_CATALOG_ROOT
                    session.root=EMBEDDED_CATALOG_ROOT;onSave(EMBEDDED_CATALOG_ROOT);configure=false
                }catch(e:CancellationException){throw e}
                catch(e:Exception){error=e.message?.take(200)?:"Ошибка импорта";packState=originalPackState(context)}
                finally{busy=false}
            }
        }
    }
    suspend fun fetch(url:String):LegacyPage = if(session.root==EMBEDDED_CATALOG_ROOT) fetchEmbeddedLegacyPage(context,url) else fetchLegacyPage(session.root,url)
    fun load(url:String,push:Boolean,append:Boolean=false){
        if(busy)return
        busy=true;error=""
        scope.launch{
            try{
                val next=fetch(url)
                val old=session.current
                if(append && old!=null){session.current=appendLegacyPage(old,next);session.currentUrl=url}
                else{
                    if(push && old!=null)session.trail=(session.trail+(session.currentUrl to old)).takeLast(10)
                    session.current=next;session.currentUrl=url;session.query="";session.position=0 to 0;session.revision++
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.message?.take(200) ?: "Не удалось подключиться"}
            finally{busy=false}
        }
    }
    fun back(){if(!busy){if(!session.back())onClose();error=""}}
    BackHandler{if(choice.isNotEmpty())choice=emptyList() else if(configure && session.root.isNotBlank())configure=false else back()}
    LaunchedEffect(session.root,session.requestedSource){
        val id=session.requestedSource
        if(id==null){
            if(validLegacyServer(session.root) && session.current==null)load(session.root,false)
        }else if(validLegacyServer(session.root)){
            busy=true;error=""
            try{
                val menu=fetch(session.root)
                val link=legacySourceLink(session.root,menu,id)
                session.current=menu;session.currentUrl=session.root;session.trail=emptyList()
                session.query="";session.position=0 to 0;session.revision++
                if(link==null)error="Источник не опубликован на подключённом совместимом сервере"
                else{
                    val next=fetch(link)
                    session.trail=listOf(session.root to menu)
                    session.current=next;session.currentUrl=link;session.revision++
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.message?.take(200) ?: "Не удалось открыть оригинальный каталог"}
            finally{session.requestedSource=null;busy=false}
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={back()}){Icon(painterResource(R.drawable.p_back),contentDescription="Назад")}
            Text(session.current?.title?:"Оригинальное ядро GlavTV",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            IconButton(onClick={search=!search;if(!search)session.query=""}){Icon(painterResource(R.drawable.n_search),contentDescription="Поиск")}
            IconButton(onClick={configure=true}){Icon(painterResource(R.drawable.p_settings),contentDescription="Адрес сервера")}
            IconButton(onClick={load(session.currentUrl,false)},enabled=!busy&&validLegacyServer(session.root)){Icon(painterResource(R.drawable.n_refresh),contentDescription="Обновить")}
        }
        if(configure){
            OutlinedButton(onClick={session.clear(EMBEDDED_CATALOG_ROOT);onSave(EMBEDDED_CATALOG_ROOT);configure=false},enabled=!busy){Text("Встроенный PHP (локальный каталог)")}
            Text("Встроенный PHP работает без отдельного сервера для проверенных локальных модулей. Для остальных каталогов пока доступен совместимый сервер. Импорт исходного ZIP не означает разрешение на выполнение всех модулей.",style=MaterialTheme.typography.bodyMedium)
            OutlinedTextField(input,{input=it},label={Text("Адрес XML-каталога")},singleLine=true,modifier=Modifier.fillMaxWidth(),isError=input.isNotBlank()&&!validLegacyServer(input.trim()))
            Button(onClick={
                val url=input.trim();val unchanged=url==session.root;val requested=session.requestedSource;session.clear(url);onSave(url);configure=false
                if(unchanged && requested==null)load(url,false)
            },enabled=!busy&&validLegacyServer(input.trim())){Text("Подключить")}
        }
        if(session.root==EMBEDDED_CATALOG_ROOT && packState!=null && packState!=OriginalPackState.VERIFIED){
            OutlinedButton(onClick={packPicker.launch(arrayOf("application/zip","application/octet-stream","*/*"))},enabled=!busy){
                Text(if(packState==OriginalPackState.INVALID)"Восстановить оригинальные модули из ZIP" else "Импортировать оригинальные модули из ZIP")
            }
        }
        if(importNotice.isNotBlank())Text(importNotice,style=MaterialTheme.typography.bodySmall)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        val p=session.current
        if(p!=null&&!configure){
            if(p.message!=null)Text(p.message)
            if(search){
                OutlinedTextField(session.query,{session.query=it},label={Text(if(p.searchUrl==null)"Поиск по открытой странице" else "Поиск в каталоге")},singleLine=true,modifier=Modifier.fillMaxWidth())
                if(p.searchUrl!=null)TextButton(onClick={legacySearchUrl(session.root,p.searchUrl,session.query)?.let{load(it,true)}},enabled=!busy&&session.query.isNotBlank()){Text("Искать на сервере")}
            }
            val current=p.currentPage
            val pages=p.totalPages
            val nextUrl=if(current!=null&&pages!=null&&current<pages)legacyPageUrl(session.root,session.currentUrl,current+1) else null
            if(p.pagination.isNotBlank())Text("Загружено: "+p.nodes.size+" · "+p.pagination,style=MaterialTheme.typography.labelSmall)
            val nodes=p.nodes.filter{(showRestricted||!it.restricted)&&(session.query.isBlank()||it.title.contains(session.query,true)||it.description.contains(session.query,true))}
            val listMode=p.template.contains("list",true)||p.template=="tv-channels"
            val ratio=if(listMode)3f else when(p.thumbnailRatio){0->1f;1->16f/9f;2->2f/3f;else->1.35f}
            if(nodes.isEmpty()&&p.message==null)Text("Нет доступных пунктов")
            val state=key(session.revision){rememberLazyGridState(session.position.first.coerceAtMost((nodes.size-1).coerceAtLeast(0)),session.position.second)}
            LaunchedEffect(state,session.revision){snapshotFlow{state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset}.collect{(i,o)->session.rememberPosition(i,o)}}
            val nearEnd by remember(state,nodes.size){derivedStateOf{val last=state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1;last>=0 && last>=nodes.size-5}}
            LaunchedEffect(nearEnd,nextUrl,busy,error,session.query){if(nearEnd&&nextUrl!=null&&!busy&&error.isBlank()&&session.query.isBlank())load(nextUrl,false,true)}
            LazyVerticalGrid(columns=GridCells.Adaptive(if(listMode)280.dp else 128.dp),state=state,modifier=Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                items(nodes){node->
                    Card(onClick={
                        when{
                            node.children.isNotEmpty()->{
                                session.trail=(session.trail+(session.currentUrl to p)).takeLast(10)
                                session.current=LegacyPage(node.title,p.template,node.children,searchUrl=node.searchUrl,thumbnailRatio=p.thumbnailRatio);session.query="";session.position=0 to 0;session.revision++
                            }
                            node.media.size==1->onPlay(node.media.first())
                            node.media.size>1->choice=node.media
                            node.link!=null->load(node.link,true)
                            else->error="Этот пункт не предоставляет доступного каталога или открытого видео"
                        }
                    },enabled=!busy,shape=RoundedCornerShape(12.dp)){
                        Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            if(node.image.isNotBlank())AsyncImage(model=node.image,contentDescription=null,modifier=Modifier.fillMaxWidth().aspectRatio(ratio),contentScale=ContentScale.Fit)
                            else Icon(painterResource(if(node.media.isNotEmpty())R.drawable.p_play else R.drawable.n_catalog),contentDescription=null,modifier=Modifier.size(28.dp))
                            Text(node.title,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                            val info=listOf(node.year,node.quality,node.translation,node.serialInfo,node.rating).filter(String::isNotBlank).joinToString(" · ")
                            if(info.isNotBlank())Text(info,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                            if(node.description.isNotBlank())Text(node.description,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if(nextUrl!=null&&session.query.isBlank())item(span={GridItemSpan(maxLineSpan)}){
                    Row(Modifier.fillMaxWidth().padding(8.dp),horizontalArrangement=Arrangement.Center){
                        if(busy)Text("Загрузка следующих записей…")
                        else TextButton(onClick={load(nextUrl,false,true)}){Text(if(error.isBlank())"Загрузить ещё" else "Повторить загрузку")}
                    }
                }
            }
        }
    }
    if(choice.isNotEmpty())AlertDialog(onDismissRequest={choice=emptyList()},title={Text("Варианты медиа")},text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){choice.take(100).forEachIndexed{i,v->TextButton(onClick={choice=emptyList();onPlay(v)}){Text(v.mediaKind().label+" "+(i+1)+" · "+v.mime.substringAfterLast('/'))}}}},confirmButton={TextButton(onClick={choice=emptyList()}){Text("Закрыть")}})
}
