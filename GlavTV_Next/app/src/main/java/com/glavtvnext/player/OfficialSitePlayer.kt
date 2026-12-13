package com.glavtvnext.player

import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URI
import java.util.Locale

// The publisher's own page is shown as-is, with its normal ads, login, and access restrictions.
// No JavaScript injection, bridge, request rewriting, certificate exceptions or token extraction.
internal const val RUTUBE_PAGE = "application/vnd.glavtv.rutube-page"
internal fun officialPagePlayback(video:Video):Boolean=runCatching{
    val u=URI(video.url)
    if(!httpsUrl(video.url) || u.port!=-1 || u.rawQuery!=null || u.fragment!=null)return@runCatching false
    val host=u.host.lowercase(Locale.ROOT)
    when(video.mime){
        RUTUBE_PAGE->host=="rutube.ru" && u.path.matches(Regex("/video/[a-fA-F0-9]{32}/"))
        RADIOPOTOK_PAGE->radioPotokStationUrl(video.url)
        FIRST_CHANNEL_PAGE->host in setOf("www.1tv.ru","1tv.ru") &&
            u.path.startsWith("/shows/chto-gde-kogda/") && u.path.trimEnd('/')!="/shows/chto-gde-kogda/vypuski"
        NTV_PAGE->host in setOf("www.ntv.ru","ntv.ru") &&
            u.path.matches(Regex("""/peredacha/svoya_igra/m\d+/o\d+(?:/video)?/?"""))
        MOSFILM_PAGE->mosfilmFilmUrl(video.url)
        PEREDELKA_PAGE->peredelkaEpisodeUrl(video.url)
        else->false
    }
}.getOrDefault(false)

internal fun officialPageNavigation(initial:String,next:String):Boolean=runCatching{
    val a=URI(initial)
    val b=URI(next)
    httpsUrl(next) && b.port==-1 && a.host.lowercase(Locale.ROOT).removePrefix("www.")==
        b.host.lowercase(Locale.ROOT).removePrefix("www.")
}.getOrDefault(false)

@Composable internal fun OfficialSitePlayer(video:Video,onClose:()->Unit){
    require(officialPagePlayback(video))
    val context=LocalContext.current
    var loading by remember(video.url){mutableStateOf(true)}
    var error by remember(video.url){mutableStateOf("")}
    var fullscreen by remember(video.url){mutableStateOf(false)}
    val web=remember(video.url){WebView(context)}
    val frame=remember(video.url){FrameLayout(context)}
    var customView:View? by remember(video.url){mutableStateOf(null)}
    var customCallback:WebChromeClient.CustomViewCallback? by remember(video.url){mutableStateOf(null)}
    fun hideFullscreen(){
        customView?.let{frame.removeView(it)}
        customView=null
        customCallback?.onCustomViewHidden()
        customCallback=null
        web.visibility=View.VISIBLE
        fullscreen=false
    }
    DisposableEffect(web){
        web.settings.apply{
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs=false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs=false
            mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically=false
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture=true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean =
                request.isForMainFrame && !officialPageNavigation(video.url,request.url.toString())
            override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){
                if(url!=null && !officialPageNavigation(video.url,url)){view.stopLoading();loading=false;error="Перенаправление за пределы сайта заблокировано";return}
                loading=true
            }
            override fun onPageFinished(view:WebView,url:String?){loading=false}
            override fun onReceivedSslError(view:WebView,handler:SslErrorHandler,errorInfo:SslError){
                handler.cancel()
                loading=false;error="Сайт не прошёл проверку сертификата"
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,errorInfo:WebResourceError){
                if(request.isForMainFrame){loading=false;error="Не удалось загрузить страницу поставщика"}
            }
            override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:WebResourceResponse){
                if(request.isForMainFrame){loading=false;error="HTTP "+errorResponse.statusCode}
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onShowCustomView(view:View,callback:CustomViewCallback){
                if(customView!=null){callback.onCustomViewHidden();return}
                customView=view;customCallback=callback
                web.visibility=View.GONE
                frame.addView(view,FrameLayout.LayoutParams(-1,-1))
                fullscreen=true
            }
            override fun onHideCustomView(){hideFullscreen()}
        }
        frame.addView(web,FrameLayout.LayoutParams(-1,-1))
        web.loadUrl(video.url)
        onDispose{
            hideFullscreen()
            web.stopLoading()
            web.onPause()
            frame.removeView(web)
            web.destroy()
        }
    }
    BackHandler{
        if(fullscreen)hideFullscreen() else onClose()
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()){
        if(!fullscreen){
            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp)){
                TextButton(onClick=onClose){Text("Назад")}
                Text(video.title,Modifier.weight(1f).padding(top=12.dp),maxLines=1)
                TextButton(onClick={error="";loading=true;web.loadUrl(video.url)}){Text("Обновить")}
            }
            Text("Официальный плеер • "+URI(video.url).host,Modifier.padding(horizontal=12.dp),style=MaterialTheme.typography.bodySmall)
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotBlank())Text(error,Modifier.padding(12.dp),color=MaterialTheme.colorScheme.error)
        }
        AndroidView(factory={frame},modifier=Modifier.weight(1f).fillMaxWidth())
        if(!fullscreen)TextButton(onClick={
            try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(video.url)))}
            catch(_:android.content.ActivityNotFoundException){error="Браузер недоступен"}
        }){Text("Открыть на сайте поставщика")}
    }
}
