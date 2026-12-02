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
  initial="https://"+(if(domain=="jamendo.com")"www." else "")+domain+"/"
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val toolbar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val back=ImageButton(this).apply{setImageResource(R.drawable.lucide_close);contentDescription="Закрыть веб-плеер";setOnClickListener{finish()}}
  val title=TextView(this).apply{text=domain;textSize=16f;gravity=android.view.Gravity.CENTER_VERTICAL}
  val browser=ImageButton(this).apply{setImageResource(R.drawable.lucide_external);contentDescription="Открыть в браузере";setOnClickListener{runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(web.url?.takeIf{permitted(Uri.parse(it))}?:initial)))}}}
  val refresh=ImageButton(this).apply{setImageResource(R.drawable.lucide_refresh);contentDescription="Обновить";setOnClickListener{web.reload()}}
  toolbar.addView(back);toolbar.addView(title,LinearLayout.LayoutParams(0,-1,1f));toolbar.addView(refresh);toolbar.addView(browser);root.addView(toolbar)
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
   override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
    if(!request.isForMainFrame)return false
    return !permitted(request.url)
   }
  }
  web.webChromeClient=WebChromeClient()
  web.setDownloadListener{_,_,_,_,_->Toast.makeText(this,"Используйте разрешённую загрузку на сайте в обычном браузере",Toast.LENGTH_LONG).show()}
  root.addView(web,LinearLayout.LayoutParams(-1,0,1f))
  androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);insets}
  setContentView(root)
  web.loadUrl(initial)
 }
 override fun onPause(){super.onPause();if(::web.isInitialized)web.onPause()}
 override fun onResume(){super.onResume();if(::web.isInitialized)web.onResume()}
 override fun onDestroy(){if(::web.isInitialized){web.stopLoading();(web.parent as? ViewGroup)?.removeView(web);web.destroy()};super.onDestroy()}
}
