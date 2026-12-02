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
 private fun permitted(uri:Uri):Boolean{
  val host=uri.host.orEmpty().lowercase(java.util.Locale.ROOT)
  return uri.scheme=="https"&&(host==domain||host.endsWith("."+domain))
 }
 @SuppressLint("SetJavaScriptEnabled")
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  domain=when(intent.getStringExtra("site")){"z3"->"z3.fm";"zaycev"->"zaycev.net";"jamendo"->"jamendo.com";else->{finish();return}}
  initial=when(domain){"z3.fm"->"https://m.z3.fm/";"jamendo.com"->"https://www.jamendo.com/";else->"https://"+domain+"/"}
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val toolbar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val back=ImageButton(this).apply{setImageResource(R.drawable.lucide_close);contentDescription="Закрыть веб-плеер";setOnClickListener{finish()}}
  val title=TextView(this).apply{text=domain;textSize=16f;gravity=android.view.Gravity.CENTER_VERTICAL}
  val browser=ImageButton(this).apply{setImageResource(R.drawable.lucide_external);contentDescription="Открыть в браузере";setOnClickListener{runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(web.url?.takeIf{permitted(Uri.parse(it))}?:initial)))}}}
  val refresh=ImageButton(this).apply{setImageResource(R.drawable.lucide_refresh);contentDescription="Обновить";setOnClickListener{web.reload()}}
  toolbar.addView(back);toolbar.addView(title,LinearLayout.LayoutParams(0,-1,1f));toolbar.addView(refresh);toolbar.addView(browser);root.addView(toolbar)
  val status=TextView(this).apply{text="";visibility=android.view.View.GONE;setPadding(16,8,16,8)}
  root.addView(status)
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
   override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){status.visibility=android.view.View.GONE}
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
  androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);insets}
  setContentView(root)
  web.loadUrl(initial)
 }
 override fun onPause(){super.onPause();if(::web.isInitialized)web.onPause()}
 override fun onResume(){super.onResume();if(::web.isInitialized)web.onResume()}
 override fun onDestroy(){if(::web.isInitialized){web.stopLoading();(web.parent as? ViewGroup)?.removeView(web);web.destroy()};super.onDestroy()}
}
