package com.glavtvnext.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable internal fun PhotoViewer(video:Video,onClose:()->Unit){
    var failed by remember(video.url){mutableStateOf(false)}
    var fit by remember{mutableStateOf(true)}
    var retry by remember{mutableIntStateOf(0)}
    BackHandler(onBack=onClose)
    Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=onClose){Text("Назад",color=Color.White)}
            Text(video.title,Modifier.weight(1f),color=Color.White,maxLines=2)
            TextButton(onClick={fit=!fit}){Text(if(fit)"Заполнить" else "Вписать",color=Color.White)}
        }
        Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){
            key(retry){
                AsyncImage(video.url,contentDescription=video.title,modifier=Modifier.fillMaxSize(),
                    contentScale=if(fit)ContentScale.Fit else ContentScale.Crop,
                    onError={failed=true},onSuccess={failed=false})
            }
            if(failed)Column(horizontalAlignment=Alignment.CenterHorizontally){
                Text("Изображение недоступно или формат не поддерживается",color=Color.White)
                TextButton(onClick={failed=false;retry++}){Text("Повторить",color=Color.White)}
            }
        }
        if(video.description.isNotBlank())Text(video.description,Modifier.padding(12.dp),color=Color.White,maxLines=4)
    }
}
