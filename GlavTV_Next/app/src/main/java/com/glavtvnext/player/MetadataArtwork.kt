package com.glavtvnext.player

import java.net.URI
import org.jsoup.nodes.Element
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONObject
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

internal fun safeMetadataImage(raw:String,base:String=""):String=runCatching{
    if(raw.isBlank() || raw.length>2048)return@runCatching ""
    val u=if(base.isBlank())URI(raw.trim()) else URI(base).resolve(raw.trim())
    val path=u.path.lowercase(java.util.Locale.ROOT)
    u.toString().takeIf{httpsUrl(it) && u.port==-1 && u.rawQuery==null && u.fragment==null &&
        (mimeFromUrl(u.toString()).startsWith("image/") || (u.host=="archive.org" && path.matches(Regex("/services/img/[a-z0-9_.-]{1,160}"))))}.orEmpty()
}.getOrDefault("")
internal fun Element.posterArtwork(base:String=""):String =
    select("img[src],img[data-src],img[data-original],img[data-lazy-src],img[data-poster]").asSequence().take(20).flatMap{el->
        sequenceOf(el.attr("data-src"),el.attr("data-original"),el.attr("data-lazy-src"),el.attr("data-poster"),el.attr("src"))
    }.map{safeMetadataImage(it,base)}.firstOrNull{it.isNotBlank()}.orEmpty()

internal fun originalChannelLogo(name:String):String?{
    val key=name.trim().lowercase(java.util.Locale.ROOT).replace(Regex("""\s+(hd|sd|fhd|uhd|4k)$""",RegexOption.IGNORE_CASE),"")
        .replace(Regex("[^\\p{L}\\p{N}]"),"")
    return when(key){
        "первыйканал","орт","1канал"->"ort"
        "нтв","ntv"->"ntv"
        "тнт","tnt"->"tnt"
        "стс","sts","ctc"->"sts"
        "россия1","russia1"->"rossia1"
        "россияк","культура","культурароссияк"->"kultura"
        "карусель","karusel"->"karusel"
        "твц","твцентр","tvc"->"tvc"
        "рентв","rentv"->"rentv"
        "музтв","muztv"->"muz-tv"
        "rtvi","ртви"->"rtvi"
        "вести"->"vesti"
        "5канал","пятыйканал"->"5"
        else->null
    }
}
private object OriginalChannelArtwork {
    private var data:JSONObject?=null
    private val cache=mutableMapOf<String,Bitmap>()
    @Synchronized fun bitmap(context:Context,id:String):Bitmap?{
        cache[id]?.let{return it}
        return runCatching{
            val obj=data?:context.assets.open("original-channel-logos.json").use{JSONObject(CatalogTransport.readBounded(it,65536))}.also{data=it}
            val bytes=Base64.decode(obj.getString(id),Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.also{cache[id]=it}
        }.getOrNull()
    }
}
@Composable internal fun MediaArtwork(url:String,title:String,modifier:Modifier=Modifier,channel:Boolean=false){
    val ctx=LocalContext.current
    val local=remember(title,channel){if(channel)originalChannelLogo(title)?.let{OriginalChannelArtwork.bitmap(ctx,it)} else null}
    var failed by remember(url){mutableStateOf(false)}
    Surface(modifier=modifier,shape=RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.surfaceVariant){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            if(httpsUrl(url) && !failed)AsyncImage(url,contentDescription=title,modifier=Modifier.fillMaxSize().padding(if(channel)4.dp else 0.dp),contentScale=ContentScale.Fit,onError={failed=true})
            else if(local!=null)Image(local.asImageBitmap(),contentDescription="Архивный логотип "+title,modifier=Modifier.fillMaxSize().padding(4.dp),contentScale=ContentScale.Fit)
            else Icon(painterResource(if(channel)R.drawable.p_quality else R.drawable.n_catalog),contentDescription=null,modifier=Modifier.size(24.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
