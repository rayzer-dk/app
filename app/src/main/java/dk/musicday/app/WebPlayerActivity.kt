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
 private val attachmentExecutor=java.util.concurrent.Executors.newSingleThreadExecutor()
 private var attachmentBusy=false
 private fun permitted(uri:Uri):Boolean=WebPlaybackRoute.trusted(uri.toString(),site)!=null
 @SuppressLint("SetJavaScriptEnabled")
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  site=intent.getStringExtra("site").orEmpty()
  domain=WebPlaybackRoute.domain(site)?:run{finish();return}
  val requested=intent.getStringExtra("url")
  initial=if(requested.isNullOrBlank())WebPlaybackRoute.home(site)?:run{finish();return} else WebPlaybackRoute.trusted(requested,site)?.toString()?:run{finish();return}
  val dark=getSharedPreferences("ui",MODE_PRIVATE).getBoolean("dark",false)
  val toolbarBg=android.graphics.Color.parseColor(if(dark)"#173440" else "#E1F0EE")
  val toolbarFg=android.graphics.Color.parseColor(if(dark)"#E4F2F1" else "#173440")
  fun dp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(toolbarBg)}
  val toolbar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL;setBackgroundColor(toolbarBg)}
  val back=ImageButton(this).apply{setImageResource(R.drawable.lucide_close);contentDescription="Закрыть веб-плеер";setOnClickListener{finish()}}
  val title=TextView(this).apply{text=intent.getStringExtra("title")?.take(180)?.takeIf{it.isNotBlank()}?:domain;textSize=14f;setTextColor(toolbarFg);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;gravity=android.view.Gravity.CENTER_VERTICAL}
  val browser=ImageButton(this).apply{setImageResource(R.drawable.lucide_external);contentDescription="Открыть в браузере";setOnClickListener{runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(web.url?.takeIf{permitted(Uri.parse(it))}?:initial)))}}}
  val refresh=ImageButton(this).apply{setImageResource(R.drawable.lucide_refresh);contentDescription="Обновить";setOnClickListener{if(!rendererGone)web.reload()}}
  for(b in listOf(back,refresh,browser)){b.setColorFilter(toolbarFg);b.setBackgroundColor(android.graphics.Color.TRANSPARENT);b.scaleType=ImageView.ScaleType.CENTER_INSIDE;b.setPadding(dp(10),dp(10),dp(10),dp(10))}
  toolbar.addView(back,LinearLayout.LayoutParams(dp(44),dp(44)));toolbar.addView(title,LinearLayout.LayoutParams(0,dp(44),1f));toolbar.addView(refresh,LinearLayout.LayoutParams(dp(44),dp(44)));toolbar.addView(browser,LinearLayout.LayoutParams(dp(44),dp(44)));root.addView(toolbar)
  androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply{isAppearanceLightStatusBars=!dark;isAppearanceLightNavigationBars=!dark}
  val status=TextView(this).apply{text="";setTextColor(toolbarFg);visibility=android.view.View.GONE;setPadding(dp(12),dp(6),dp(12),dp(6))}
  root.addView(status)
  val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;visibility=android.view.View.GONE;progressTintList=android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#79DABD"))}
  root.addView(progress,LinearLayout.LayoutParams(-1,dp(2)))
  val autoCatalog=site=="z3"&&intent.getBooleanExtra("auto_catalog",false)
  var importEpoch=0;var scheduledEpoch=-1;var importBusy=false;var attempts=0
  fun importCatalog(automatic:Boolean,epoch:Int=importEpoch){
   if(isDestroyed||isFinishing||rendererGone||epoch!=importEpoch||importBusy)return
   val current=web.url.orEmpty()
   if(!permitted(Uri.parse(current)))return
   if(automatic&&attempts>=5)return
   if(automatic)attempts++
   importBusy=true
   status.text="Распознаём песни Z3.FM…";status.visibility=android.view.View.VISIBLE
   web.evaluateJavascript(Z3RenderedCatalog.SCRIPT){raw->
    if(isFinishing||isDestroyed)return@evaluateJavascript
    importBusy=false
    if(epoch!=importEpoch||web.url!=current||!permitted(Uri.parse(current)))return@evaluateJavascript
    val decoded=runCatching{org.json.JSONTokener(raw).nextValue() as? String}.getOrNull()
    val mode=if(autoCatalog)intent.getStringExtra("catalog_mode")?:"all" else "all"
    val count=runCatching{Z3RenderedCatalog.save(applicationContext,decoded.orEmpty(),mode)}.getOrDefault(0)
    if(count>0){setResult(RESULT_OK,Intent().putExtra("z3_catalog_imported",true).putExtra("catalog_query",if(autoCatalog)intent.getStringExtra("catalog_query").orEmpty() else "").putExtra("catalog_mode",mode));finish()}
    else if(automatic&&attempts<5){web.postDelayed({importCatalog(true,epoch)},1400)}
    else{status.text="Песни на странице не распознаны. Откройте список популярных или поиск, затем обновите каталог.";status.visibility=android.view.View.VISIBLE}
   }
  }
  if(site=="z3"&&!initial.contains("/song/")){
   val importButton=com.google.android.material.button.MaterialButton(this).apply{
    text="Обновить каталог MusicDay";setTextColor(toolbarFg);setBackgroundColor(toolbarBg);textSize=13f
    setOnClickListener{importCatalog(false)}
   }
   root.addView(importButton,LinearLayout.LayoutParams(-1,dp(40)))
  }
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
    importEpoch++;attempts=0;importBusy=false
    status.visibility=android.view.View.GONE
   }
   override fun onPageFinished(view:WebView,url:String?){
    if(autoCatalog&&url!=null&&permitted(Uri.parse(url))&&scheduledEpoch!=importEpoch){scheduledEpoch=importEpoch;val epoch=importEpoch;view.postDelayed({importCatalog(true,epoch)},600)}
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
  web.webChromeClient=object:WebChromeClient(){
   override fun onProgressChanged(view:WebView,newProgress:Int){progress.progress=newProgress;progress.visibility=if(newProgress<100)android.view.View.VISIBLE else android.view.View.GONE}
  }
  onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){if(!rendererGone&&web.canGoBack())web.goBack() else finish()}})
  web.setDownloadListener{url,userAgent,disposition,mime,length->
   val uri=Uri.parse(url.orEmpty());val filename=URLUtil.guessFileName(url.orEmpty(),disposition,mime)
   val page=web.url.orEmpty()
   val hostOk=permitted(uri)&&permitted(Uri.parse(page))
   if(attachmentBusy){Toast.makeText(this,"Загрузка уже выполняется",Toast.LENGTH_SHORT).show();return@setDownloadListener}
   if(!hostOk||!Rules.webAudioAttachment(filename,mime.orEmpty(),disposition.orEmpty(),length)){
    androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Файл не предоставлен сайтом")
     .setMessage("Сервис не выдал обычный аудиофайл для скачивания. Потоки, страницы HTML и защищённые ссылки не сохраняются.")
     .setPositiveButton("ОК",null).show()
   }else{
    androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Сохранить аудиофайл")
     .setMessage(filename+"\nТолько если у вас есть право сохранить файл.")
     .setNegativeButton("Отмена",null).setPositiveButton("Скачать"){_,_->
      if(attachmentBusy)return@setPositiveButton
      attachmentBusy=true
      status.text="Сохраняем аудиофайл…";status.visibility=android.view.View.VISIBLE
      val context=applicationContext
      val agent=userAgent.orEmpty().ifBlank{web.settings.userAgentString}
      val trackTitle=intent.getStringExtra("track_title").orEmpty()
      val trackArtist=intent.getStringExtra("track_artist").orEmpty()
      attachmentExecutor.execute{
       val result=runCatching{ProviderAttachment.save(context,site,page,url.orEmpty(),filename,agent,trackTitle,trackArtist)}
       runOnUiThread{
        attachmentBusy=false
        if(!isDestroyed&&!isFinishing){
         status.text=if(result.isSuccess)"Аудиофайл сохранён и проверен. Доступен в медиатеке MusicDay." else "Загрузка не выполнена: "+(result.exceptionOrNull()?.message?:"ошибка источника")
         status.visibility=android.view.View.VISIBLE
         Toast.makeText(this,status.text,Toast.LENGTH_LONG).show()
        }
       }
      }
     }.show()
   }
  }
  root.addView(web,LinearLayout.LayoutParams(-1,0,1f))
  androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);insets}
  setContentView(root)
  androidx.core.view.ViewCompat.requestApplyInsets(root)
  if(state==null||web.restoreState(state)==null||web.url?.let{permitted(Uri.parse(it))}!=true)web.loadUrl(initial)
 }
 override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);if(::web.isInitialized&&!rendererGone)web.saveState(outState)}
 override fun onPause(){super.onPause();if(::web.isInitialized&&!rendererGone)web.onPause()}
 override fun onResume(){super.onResume();if(::web.isInitialized&&!rendererGone)web.onResume()}
 override fun onDestroy(){attachmentExecutor.shutdown();if(::web.isInitialized&&!rendererGone){web.stopLoading();(web.parent as? ViewGroup)?.removeView(web);web.destroy()};super.onDestroy()}
}
