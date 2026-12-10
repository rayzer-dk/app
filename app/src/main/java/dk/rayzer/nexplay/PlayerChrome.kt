package dk.rayzer.nexplay

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val NexOrange = Color(0xFFFF982A)
private val Ink = Color(0xFFF9F7F5)
private val Glass = Color(0x98121112)
internal fun nexColors(dark: Boolean) = if (dark) darkColorScheme(
    primary=NexOrange,onPrimary=Color(0xFF281404),primaryContainer=Color(0xFF64350D),onPrimaryContainer=Ink,
    secondary=Color(0xFFFFB978),onSecondary=Color(0xFF281404),secondaryContainer=Color(0xFF6D370D),onSecondaryContainer=Ink,
    tertiary=Color(0xFFFFB978),tertiaryContainer=Color(0xFF563519),onTertiaryContainer=Ink,surface=Color(0xFF201B18),surfaceContainerHigh=Color(0xFF30251E),
    surfaceVariant=Color(0xFF42342C),onSurface=Ink,onSurfaceVariant=Color(0xFFD8C5B7),
    background=Color(0xFF141211),outline=Color(0xFF8A7363)
) else lightColorScheme(primary=Color(0xFFAD4C00),onPrimary=Color.White,
    primaryContainer=Color(0xFFFFDDBF),onPrimaryContainer=Color(0xFF371900),secondary=Color(0xFF85532D),secondaryContainer=Color(0xFFFFDDBF),onSecondaryContainer=Color(0xFF371900))

internal enum class Glyph { BACK,MORE,PLAY,PAUSE,REWIND,FORWARD,LOCK,UNLOCK,CC,SETTINGS,PIP,FULL,EXIT_FULL,SOUND,SPEED,ASPECT,FOLDER,FILE,NETWORK,LIBRARY,REFRESH,SEARCH,HEADPHONES,LAYERS,TEXT,OFFSET,PALETTE,ROTATE,DECODER }
@Composable internal fun NexIcon(glyph: Glyph, modifier: Modifier = Modifier.size(24.dp), tint: Color = Ink) {
    Canvas(modifier) {
        scale(size.width/24f,size.height/24f,Offset.Zero) {
            fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(tint,Offset(x,y),Offset(a,b),1.85f,StrokeCap.Round)
            fun poly(vararg coords:Float, fill:Boolean=false) {
                val path=Path().apply { moveTo(coords[0],coords[1]); for(i in 2 until coords.size step 2) lineTo(coords[i],coords[i+1]); if(fill) close() }
                if(fill) drawPath(path,tint) else drawPath(path,tint,style=Stroke(1.85f,cap=StrokeCap.Round,join=StrokeJoin.Round))
            }
            fun rect(x:Float,y:Float,w:Float,h:Float)=drawRoundRect(tint,Offset(x,y),Size(w,h),androidx.compose.ui.geometry.CornerRadius(2f),style=Stroke(1.7f))
            fun circle(x:Float,y:Float,r:Float)=drawCircle(tint,r,Offset(x,y),style=Stroke(1.7f))
            when(glyph) {
                Glyph.ROTATE -> { rect(9f,6f,7f,12f);drawArc(tint,205f,140f,false,Offset(2f,2f),Size(20f,20f),style=Stroke(1.8f,cap=StrokeCap.Round));poly(21f,3f,21f,10f,15f,10f);drawArc(tint,25f,140f,false,Offset(2f,2f),Size(20f,20f),style=Stroke(1.8f,cap=StrokeCap.Round));poly(3f,21f,3f,14f,9f,14f) }
                Glyph.DECODER -> { rect(5f,5f,14f,14f);rect(9f,9f,6f,6f);for(x in listOf(8f,12f,16f)){line(x,2f,x,5f);line(x,19f,x,22f);line(2f,x,5f,x);line(19f,x,22f,x)} }
                Glyph.BACK -> { poly(12f,5f,5f,12f,12f,19f);line(5f,12f,21f,12f) }
                Glyph.MORE -> { for(y in listOf(5f,12f,19f)) drawCircle(tint,1.5f,Offset(12f,y)) }
                Glyph.PLAY -> poly(6f,2.5f,24f,12f,6f,21.5f,fill=true)
                Glyph.PAUSE -> { drawRoundRect(tint,Offset(4f,2.5f),Size(5.5f,19f),androidx.compose.ui.geometry.CornerRadius(1.2f));drawRoundRect(tint,Offset(14.5f,2.5f),Size(5.5f,19f),androidx.compose.ui.geometry.CornerRadius(1.2f)) }
                Glyph.REWIND,Glyph.FORWARD -> {
                    if(glyph==Glyph.REWIND) {
                        poly(11f,4f,1f,12f,11f,20f,fill=true)
                        poly(23f,4f,13f,12f,23f,20f,fill=true)
                    } else {
                        poly(1f,4f,11f,12f,1f,20f,fill=true)
                        poly(13f,4f,23f,12f,13f,20f,fill=true)
                    }
                }
                Glyph.LOCK,Glyph.UNLOCK -> { rect(5f,10f,14f,11f);drawArc(tint,180f,180f,false,Offset(8f,3f),Size(8f,11f),style=Stroke(1.8f));if(glyph==Glyph.LOCK)line(16f,8f,16f,10f);line(12f,14f,12f,17f) }
                Glyph.CC -> { rect(2f,5f,20f,14f);poly(10f,9f,7f,9f,6f,12f,7f,15f,10f,15f);poly(18f,9f,15f,9f,14f,12f,15f,15f,18f,15f) }
                Glyph.SETTINGS -> { circle(12f,12f,7f);circle(12f,12f,2.8f);for(i in 0..7){ val a=i*Math.PI/4;line(12f+(7*kotlin.math.cos(a)).toFloat(),12f+(7*kotlin.math.sin(a)).toFloat(),12f+(10*kotlin.math.cos(a)).toFloat(),12f+(10*kotlin.math.sin(a)).toFloat()) } }
                Glyph.PIP -> { rect(2f,4f,20f,16f);rect(12f,11f,7f,6f) }
                Glyph.FULL,Glyph.EXIT_FULL,Glyph.ASPECT -> {
                    if(glyph==Glyph.EXIT_FULL){poly(3f,8f,8f,8f,8f,3f);poly(16f,3f,16f,8f,21f,8f);poly(3f,16f,8f,16f,8f,21f);poly(16f,21f,16f,16f,21f,16f)}
                    else {poly(9f,3f,3f,3f,3f,9f);poly(15f,3f,21f,3f,21f,9f);poly(3f,15f,3f,21f,9f,21f);poly(21f,15f,21f,21f,15f,21f);if(glyph==Glyph.ASPECT)rect(7f,8f,10f,8f)}
                }
                Glyph.SOUND -> { poly(3f,9f,7f,9f,12f,5f,12f,19f,7f,15f,3f,15f,3f,9f);drawArc(tint,-55f,110f,false,Offset(8f,5f),Size(12f,14f),style=Stroke(1.8f));drawArc(tint,-45f,90f,false,Offset(12f,2f),Size(11f,20f),style=Stroke(1.8f)) }
                Glyph.SPEED -> { drawArc(tint,180f,180f,false,Offset(3f,4f),Size(18f,18f),style=Stroke(1.9f));line(12f,13f,17f,8f);circle(12f,13f,1f);line(4f,17f,20f,17f) }
                Glyph.FOLDER -> poly(2f,6f,10f,6f,12f,8f,22f,8f,22f,20f,2f,20f,2f,6f)
                Glyph.FILE -> { poly(5f,2f,14f,2f,19f,7f,19f,22f,5f,22f,5f,2f);poly(14f,2f,14f,7f,19f,7f);poly(10f,11f,15f,14f,10f,17f,fill=true) }
                Glyph.NETWORK -> { for(r in listOf(5f,9f,13f))drawArc(tint,225f,90f,false,Offset(12f-r,18f-r),Size(r*2,r*2),style=Stroke(1.8f,cap=StrokeCap.Round));drawCircle(tint,1.5f,Offset(12f,18f)) }
                Glyph.LIBRARY -> { rect(2f,4f,20f,16f);poly(10f,8f,16f,12f,10f,16f,fill=true) }
                Glyph.REFRESH -> { drawArc(tint,-70f,300f,false,Offset(4f,4f),Size(16f,16f),style=Stroke(1.8f));poly(14f,3f,20f,4f,20f,10f) }
                Glyph.SEARCH -> {circle(10f,10f,6f);line(15f,15f,21f,21f)}
                Glyph.HEADPHONES -> {drawArc(tint,180f,180f,false,Offset(3f,3f),Size(18f,18f),style=Stroke(1.8f));rect(3f,12f,4f,8f);rect(17f,12f,4f,8f)}
                Glyph.LAYERS -> {poly(2f,8f,12f,3f,22f,8f,12f,13f,2f,8f);poly(2f,12f,12f,17f,22f,12f);poly(2f,16f,12f,21f,22f,16f)}
                Glyph.TEXT -> {line(4f,5f,20f,5f);line(12f,5f,12f,20f);line(8f,20f,16f,20f)}
                Glyph.OFFSET -> {line(12f,3f,12f,21f);poly(7f,8f,12f,3f,17f,8f);poly(7f,16f,12f,21f,17f,16f)}
                Glyph.PALETTE -> {circle(12f,12f,9f);for(i in 0..3){val a=i*1.1;drawCircle(tint,1.35f,Offset(12f+(5*kotlin.math.cos(a)).toFloat(),12f+(5*kotlin.math.sin(a)).toFloat()))}}
            }
        }
    }
}

@Composable internal fun GlassButton(glyph:Glyph, label:String, onClick:()->Unit,
    modifier:Modifier=Modifier, big:Boolean=false, enabled:Boolean=true, selected:Boolean=false, tv:Boolean=false, diameter:Dp=if(big)60.dp else 44.dp, bare:Boolean=false) {
    val shape=CircleShape
    Box(modifier.size(diameter).tvFocus(tv).clip(shape)
        .background(if(big)NexOrange.copy(alpha=.23f) else if(bare)Color.Transparent else Color.Black.copy(alpha=.34f))
        .then(if(big)Modifier.border(1.dp,NexOrange.copy(alpha=.85f),shape) else Modifier)
        .clickable(enabled=enabled,role=Role.Button,onClick=onClick)
        .semantics { contentDescription=label },contentAlignment=Alignment.Center) {
        NexIcon(glyph,Modifier.size(if(big)29.dp else 21.dp),(if(selected||glyph==Glyph.SETTINGS)NexOrange else Ink).copy(alpha=if(enabled)1f else .38f))
    }
}
@Composable internal fun Modifier.glassPanel():Modifier = this.clip(RoundedCornerShape(14.dp)).background(Glass)

@Composable internal fun PlayerTop(title:String,onBack:()->Unit,onMore:()->Unit,modifier:Modifier=Modifier,tv:Boolean=false,onSettings:(()->Unit)?=null) {
    Row(modifier.glassPanel().padding(horizontal=2.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        GlassButton(Glyph.BACK,"Назад",onBack,tv=tv,bare=true)
        Text(title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,color=Ink,style=MaterialTheme.typography.titleSmall)
        if(onSettings!=null) GlassButton(Glyph.SETTINGS,"Настройки",onSettings,tv=tv,diameter=44.dp,bare=true)
        GlassButton(Glyph.MORE,"Дополнительно",onMore,tv=tv,diameter=44.dp,bare=true)
    }
}
@Composable private fun CenterControl(glyph:Glyph,label:String,action:()->Unit,diameter:Dp,iconSize:Dp,modifier:Modifier=Modifier,enabled:Boolean=true,tv:Boolean=false,primary:Boolean=false) {
    Box(modifier.size(diameter).tvFocus(tv).clip(CircleShape)
        .background(if(primary)NexOrange.copy(alpha=.78f)else Color(0x99171514))
        .border(1.dp,if(primary)Color(0xFFFFC078)else Color.White.copy(alpha=.40f),CircleShape)
        .clickable(enabled=enabled,role=Role.Button,onClick=action).semantics{contentDescription=label},contentAlignment=Alignment.Center) {
        NexIcon(glyph,Modifier.size(iconSize),Color.White.copy(alpha=if(enabled)1f else .38f))
    }
}
@Composable internal fun PlayerCenter(playing:Boolean,step:Int,seekable:Boolean,onSeek:(Long)->Unit,onToggle:()->Unit,modifier:Modifier=Modifier,tv:Boolean=false,playModifier:Modifier=Modifier) {
    val config=LocalConfiguration.current
    val landscape=config.screenWidthDp>config.screenHeightDp
    val compact=config.screenWidthDp<360 || (landscape&&config.screenHeightDp<360)
    val mainSize=if(tv)112.dp else if(compact)80.dp else 92.dp
    val sideSize=if(tv)84.dp else if(compact)60.dp else 72.dp
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(compact)12.dp else 20.dp)) {
        CenterControl(Glyph.REWIND,"Назад на $step секунд",{onSeek(-step*1000L)},sideSize,sideSize*.52f,enabled=seekable,tv=tv)
        CenterControl(if(playing)Glyph.PAUSE else Glyph.PLAY,if(playing)"Пауза" else "Воспроизвести",onToggle,mainSize,mainSize*.55f,modifier=playModifier,tv=tv,primary=true)
        CenterControl(Glyph.FORWARD,"Вперёд на $step секунд",{onSeek(step*1000L)},sideSize,sideSize*.52f,enabled=seekable,tv=tv)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun NexSlider(value:Float,onValue:(Float)->Unit,onFinish:()->Unit,enabled:Boolean=true,modifier:Modifier=Modifier,range:ClosedFloatingPointRange<Float> = 0f..1f,compact:Boolean=false) {
    Slider(value.coerceIn(range.start,range.endInclusive),onValue,modifier=if(compact)modifier.height(36.dp) else modifier,enabled=enabled,valueRange=range,onValueChangeFinished=onFinish,
        colors=SliderDefaults.colors(thumbColor=NexOrange,activeTrackColor=NexOrange,inactiveTrackColor=Color(0xFF695346)),
        thumb={ Box(Modifier.size(if(compact)12.dp else 15.dp).background(NexOrange,CircleShape)) },
        track={ state -> Canvas(Modifier.fillMaxWidth().height(if(compact)3.dp else 5.dp)) {
            val t=((state.value-range.start)/(range.endInclusive-range.start)).coerceIn(0f,1f)
            drawLine(Color.White.copy(alpha=.30f),Offset(0f,center.y),Offset(size.width,center.y),size.height,StrokeCap.Round)
            if(t>0f) drawLine(if(enabled)NexOrange else Color.Gray,Offset(0f,center.y),Offset(size.width*t,center.y),size.height,StrokeCap.Round)
        } })
}
internal fun setImmersive(activity:Activity, enabled:Boolean) {
    val controller=WindowCompat.getInsetsController(activity.window,activity.window.decorView)
    controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if(enabled)controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
}

// Change rate once on long press, restore on release or cancellation.
@Composable internal fun Modifier.playerTaps(gestures:Boolean,seekable:Boolean,onTap:()->Unit,onDouble:(Int)->Unit,onHold:()->Unit,onHoldEnd:()->Unit):Modifier {
    val tap by rememberUpdatedState(onTap); val double by rememberUpdatedState(onDouble)
    val hold by rememberUpdatedState(onHold); val end by rememberUpdatedState(onHoldEnd)
    val canHold by rememberUpdatedState(seekable)
    return pointerInput(gestures) {
        detectTapGestures(onTap={tap()},onDoubleTap={at->if(gestures)double(seekSide(at.x,size.width.toFloat()))else tap()},
            onLongPress={if(gestures&&canHold)hold()},
            onPress={try{tryAwaitRelease()}finally{end()}})
    }
}
@Composable internal fun HoldSpeedIndicator(rate:Float,modifier:Modifier=Modifier) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha=.70f)).padding(horizontal=12.dp,vertical=7.dp),
        horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
        NexIcon(Glyph.SPEED,Modifier.size(20.dp),NexOrange)
        Text(speedLabel(rate),style=MaterialTheme.typography.labelLarge,color=Color.White)
    }
}
internal val videoModes=listOf("fit" to "Вписать","width" to "По ширине","height" to "По высоте","zoom" to "Заполнить с обрезкой","stretch" to "Растянуть")
@Composable internal fun VideoModeDialog(mode:String,choose:(String)->Unit,close:()->Unit,extended:Boolean=true) {
    AlertDialog(onDismissRequest=close,containerColor=Color(0xEF30231C),title={Text("Масштаб видео",color=Ink)},
        text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            videoModes.filter{extended||it.first in setOf("fit","zoom","stretch")}.forEach{(id,label)->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable{choose(id);close()}.padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(mode==id,{choose(id);close()});Text(label,color=Ink)
                }
            }
        }},confirmButton={TextButton(onClick=close){Text("Готово",color=NexOrange)}})
}
@Composable internal fun SettingLabel(glyph:Glyph,title:String,modifier:Modifier=Modifier,subtitle:String?=null) {
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        NexIcon(glyph,Modifier.size(22.dp),NexOrange)
        Column(Modifier.weight(1f)) {Text(title,color=MaterialTheme.colorScheme.onSurface);if(subtitle!=null)Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}

@Composable internal fun PlayerToolRow(content:@Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically,content=content)
}
internal fun applyOrientation(activity:Activity,mode:String) {
    activity.requestedOrientation=when(mode) {
        "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        "reverse" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}
@Composable internal fun PlayerChoiceDialog(title:String,selected:String,choices:List<Pair<String,String>>,choose:(String)->Unit,close:()->Unit,description:String?=null,extra:(@Composable ()->Unit)?=null) {
    AlertDialog(onDismissRequest=close,containerColor=Color(0xF230231C),title={Text(title,color=Ink)},
        text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            description?.let{Text(it,style=MaterialTheme.typography.bodySmall,color=Color(0xFFD8C5B7))}
            choices.forEach{(id,label)->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable{choose(id);close()}.padding(5.dp),verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected==id,{choose(id);close()});Text(label,color=Ink)
                }
            }
            extra?.invoke()
        }},confirmButton={TextButton(onClick=close){Text("Готово",color=NexOrange)}})
}
internal val orientationChoices=listOf("auto" to "Автоматически","portrait" to "Вертикально","landscape" to "Горизонтально","reverse" to "Горизонтально 180°")
internal val media3DecoderChoices=listOf("auto" to "Автоматически","hw" to "HW · приоритет аппаратного","sw" to "SW · только программный")
internal val vlcDecoderChoices=listOf("auto" to "Автоматически","hw" to "HW · аппаратное декодирование","hwplus" to "HW+ · прямой вывод видео","sw" to "SW · программное декодирование")

@Composable internal fun HomeAction(glyph:Glyph,title:String,subtitle:String,onClick:()->Unit,modifier:Modifier=Modifier,primary:Boolean=false,tv:Boolean=false) {
    val scheme=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(20.dp)
    val color=if(primary)scheme.primaryContainer else scheme.surfaceContainerHigh
    val foreground=if(primary)scheme.onPrimaryContainer else scheme.onSurface
    Row(modifier.tvFocus(tv).clip(shape).background(color).border(1.dp,if(primary)NexOrange.copy(alpha=.7f) else scheme.outline.copy(alpha=.22f),shape)
        .clickable(role=Role.Button,onClick=onClick).padding(horizontal=14.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(42.dp).background(NexOrange.copy(alpha=.13f),RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center) {NexIcon(glyph,Modifier.size(24.dp),scheme.primary)}
        Column(Modifier.weight(1f)) {Text(title,color=foreground,style=MaterialTheme.typography.titleMedium,maxLines=2);Text(subtitle,color=foreground.copy(alpha=.76f),style=MaterialTheme.typography.bodySmall,maxLines=2)}
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SettingChoices(choices:List<Pair<String,String>>,selected:String,onChoose:(String)->Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
        choices.forEach{(id,title)->FilterChip(selected==id,{onChoose(id)},label={Text(title)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=NexOrange,selectedLabelColor=Color(0xFF281404),labelColor=MaterialTheme.colorScheme.onSurface))}
    }
}
@Composable internal fun NexSettingsDialog(close:()->Unit,player:Boolean,content:@Composable ColumnScope.()->Unit) {
    val maxHeight=(LocalConfiguration.current.screenHeightDp-40).coerceAtLeast(220).dp
    val colors=if(player)nexColors(true) else MaterialTheme.colorScheme
    androidx.compose.ui.window.Dialog(onDismissRequest=close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        MaterialTheme(colorScheme=colors) {
            val shape=RoundedCornerShape(28.dp)
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Column(Modifier.padding(14.dp).widthIn(max=560.dp).fillMaxWidth().heightIn(max=maxHeight).clip(shape)
                .background(if(player)Color(0xF2211C18)else colors.surfaceContainerHigh)
                .border(1.dp,NexOrange.copy(alpha=.46f),shape).padding(horizontal=18.dp,vertical=12.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    NexIcon(Glyph.SETTINGS,Modifier.size(26.dp),colors.primary);Spacer(Modifier.width(12.dp))
                    Text("Настройки",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,color=colors.onSurface)
                }
                HorizontalDivider(color=colors.outline.copy(alpha=.35f))
                Column(Modifier.weight(1f,fill=false).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
                HorizontalDivider(color=colors.outline.copy(alpha=.35f))
                Button(onClick=close,modifier=Modifier.fillMaxWidth().padding(top=10.dp),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=NexOrange,contentColor=Color(0xFF281404))) {Text("Готово")}
            }
            }
        }
    }
}
