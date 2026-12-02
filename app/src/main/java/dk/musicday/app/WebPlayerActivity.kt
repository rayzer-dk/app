package dk.musicday.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class WebPlayerActivity:AppCompatActivity(){
 private lateinit var web:WebView
 private lateinit var initial:String
 private lateinit var domain:String
 private lateinit var site:String
 private var rendererGone=false
 private fun permitted(uri:Uri):Boolean=WebPlaybackRoute.trusted(uri.toString(),site)!=null
 @SuppressLint("SetJavaScriptEnabled")
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  site=intent.getStringExtra("site").orEmpty()
  domain=WebPlaybackRoute.domain(site)?:run{finish();return}
  val requested=intent.getStringExtra("url")
  initial=if(requested.isNullOrBlank())WebPlaybackRoute.home(site)?:run{finish();return} else WebPlaybackRoute.trusted(requested,site)?.toString()?:run{finish();return}
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val toolbar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val back=ImageButton(this).apply{setImageResource(R.drawable.lucide_close);contentDescription="Закрыть веб-плеер";setOnClickListener{finish()}}
  val title=TextView(this).apply{text=intent.getStringExtra("title")?.take(180)?.takeIf{it.isNotBlank()}?:domain;textSize=15f;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;gravity=android.view.Gravity.CENTER_VERTICAL}
  val browser=ImageButton(this).apply{setImageResource(R.drawable.lucide_external);contentDescription="Открыть в браузере";setOnClickListener{runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(web.url?.takeIf{permitted(Uri.parse(it))}?:initial)))}}}
  val refresh=ImageButton(this).apply{setImageResource(R.drawable.lucide_refresh);contentDescription="Обновить";setOnClickListener{if(!rendererGone)web.reload()}}
  toolbar.addView(back);toolbar.addView(title,LinearLayout.LayoutParams(0,-1,1f));toolbar.addView(refresh);toolbar.addView(browser);root.addView(toolbar)
  val status=TextView(this).apply{text="";visibility=android.view.View.GONE;setPadding(16,8,16,8)}
  root.addView(status)
  root.addView(TextView(this).apply{text="Плеер "+domain+" · нажмите кнопку воспроизведения на странице";textSize=12f;setPadding(16,6,16,6)})
  fun problem(message:String){status.text=message+" · Откройте в браузере кнопкой сверху";status.visibility=android.view.View.VISIBLE}
  web=WebView(this)
  web.settings.apply{
   javaScriptEnabled=true;domStorageEnabled=true
   allowFileAccess=false;allowContentAccess=false
   mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
   mediaPlaybackRequiresUserGesture=true
   javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false)
   safeBrowsingEnabled=true
  }
  CookieManager.getInstance().setAcceptCookie(true)
  CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
  web.webViewClient=object:WebViewClient(){
   override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){
    if(url==null||!permitted(Uri.parse(url))){view.stopLoading();problem("Переход за пределы источника остановлен");return}
    status.visibility=android.view.View.GONE
   }
   override fun onRenderProcessGone(view:WebView,detail:RenderProcessGoneDetail):Boolean{
    rendererGone=true;(view.parent as? ViewGroup)?.removeView(view);view.destroy();Toast.makeText(this@WebPlayerActivity,"Веб-плеер остановлен Android. Откройте песню повторно.",Toast.LENGTH_LONG).show();finish();return true
   }
   override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:WebResourceResponse){if(request.isForMainFrame)problem("Страница: HTTP "+errorResponse.statusCode) else if(request.url.path.orEmpty().lowercase(java.util.Locale.ROOT).let{it.endsWith(".mp3")||it.endsWith(".m4a")||it.endsWith(".m3u8")||it.endsWith(".aac")})problem("Аудиоресурс: HTTP "+errorResponse.statusCode)}
   override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){if(request.isForMainFrame)problem("Страница: "+error.description)}
   override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
    if(!request.isForMainFrame)return false
    if(permitted(request.url))return false
    if(request.url.scheme=="https")problem("Сайт перенаправляет на другой домен")
    return true
   }
  }
  web.webChromeClient=WebChromeClient()
  web.setDownloadListener{url,_,disposition,mime,length->
   val uri=Uri.parse(url.orEmpty());val filename=URLUtil.guessFileName(url.orEmpty(),disposition,mime)
   val page=web.url.orEmpty()
   val hostOk=permitted(uri)&&permitted(Uri.parse(page))
   if(!hostOk||!Rules.webAudioAttachment(filename,mime.orEmpty(),disposition.orEmpty(),length)){
    androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Загрузка через браузер").setMessage("Этот сайт не предоставил обычный аудиофайл для загрузки внутри MusicDay. Откройте страницу в браузере и используйте её кнопку скачивания.").setNegativeButton("Отмена",null).setPositiveButton("Открыть"){_,_->runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(page.takeIf{permitted(Uri.parse(it))}?:initial)))}}.show()
   }else{
    androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Скачать аудиофайл?").setMessage(filename+"\nТолько если у вас есть право сохранить этот файл.").setNegativeButton("Отмена",null).setPositiveButton("Скачать"){_,_->
     val context=applicationContext
     java.util.concurrent.Executors.newSingleThreadExecutor().let{executor->
      executor.execute{
       val result=runCatching{Downloads.enqueueWebAttachment(context,url,filename,page,domain,length,context.getSharedPreferences("ui",MODE_PRIVATE).getBoolean("wifi_download",false))}
       runOnUiThread{if(!isDestroyed)Toast.makeText(this,if(result.isSuccess)"Загрузка добавлена в шторку" else "Ошибка загрузки: "+result.exceptionOrNull()?.message,Toast.LENGTH_LONG).show()}
      };executor.shutdown()
     }
    }.show()
   }
  }
  root.addView(web,LinearLayout.LayoutParams(-1,0,1f))
  androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);insets}
  setContentView(root)
  if(state==null||web.restoreState(state)==null||web.url?.let{permitted(Uri.parse(it))}!=true)web.loadUrl(initial)
 }
 override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);if(::web.isInitialized&&!rendererGone)web.saveState(outState)}
 override fun onPause(){super.onPause();if(::web.isInitialized&&!rendererGone)web.onPause()}
 override fun onResume(){super.onResume();if(::web.isInitialized&&!rendererGone)web.onResume()}
 override fun onDestroy(){if(::web.isInitialized&&!rendererGone){web.stopLoading();(web.parent as? ViewGroup)?.removeView(web);web.destroy()};super.onDestroy()}
}
