package dk.savora.library;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import java.util.Locale;
public class MainActivity extends Activity {
 static final String HOST="appassets.androidplatform.net";
 WebView web;
 boolean local(Uri u){return "https".equals(u.getScheme())&&HOST.equals(u.getHost())&&u.getPort()==-1;}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().setStatusBarColor(Color.rgb(40,91,66));
  web=new WebView(this); setContentView(web);
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  WebView.setWebContentsDebuggingEnabled(false);
  web.setWebChromeClient(new WebChromeClient());
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){Uri u=r.getUrl(); if(local(u))return false;
    if(r.isForMainFrame()&&r.hasGesture()&&"https".equals(u.getScheme()))try{startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){} return true;
   }
   @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
    Uri u=r.getUrl(); if(!local(u))return error(403,"Forbidden");
    String p=u.getPath(); if(p==null||p.equals("/"))p="/index.html";
    if(!p.matches("/[A-Za-z0-9._/-]+")||p.contains(".."))return error(404,"Not Found");
    String f=p.toLowerCase(Locale.ROOT);
    String t=f.endsWith(".html")?"text/html":f.endsWith(".js")?"text/javascript":f.endsWith(".css")?"text/css":f.endsWith(".json")?"application/json":f.endsWith(".svg")?"image/svg+xml":f.endsWith(".png")?"image/png":f.endsWith(".webp")?"image/webp":f.endsWith(".webmanifest")?"application/manifest+json":"application/octet-stream";
    try{return new WebResourceResponse(t,t.startsWith("text/")||t.contains("json")?"UTF-8":null,getAssets().open("web"+p));}catch(Exception ex){return error(404,"Not Found");}
   }
   WebResourceResponse error(int n,String reason){return new WebResourceResponse("text/plain","UTF-8",n,reason,java.util.Collections.emptyMap(),new java.io.ByteArrayInputStream(new byte[0]));}
  });
  web.loadUrl("https://"+HOST+"/index.html");
 }
 @Override public void onBackPressed(){if(web.canGoBack())web.goBack();else super.onBackPressed();}
}
