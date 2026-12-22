package dk.savora.library.full;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.webkit.*;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import org.json.JSONObject;

public class MainActivity extends Activity {
 static final String HOST="appassets.androidplatform.net";
 static final int PICK_PHOTO=1401, RECOGNIZE=1402, REQUEST_NOTIFICATIONS=1403;
 static final long IMAGE_LIMIT=35L*1024L*1024L;
 WebView web;
 ValueCallback<Uri[]> fileCallback;
 String speechId;
 boolean resumed;
 boolean local(Uri u){return u!=null&&"https".equals(u.getScheme())&&HOST.equals(u.getHost())&&u.getPort()==-1;}

 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().setStatusBarColor(Color.rgb(40,91,66));
  getWindow().setNavigationBarColor(Color.rgb(40,91,66));
  web=new WebView(this); setContentView(web);
  WebSettings s=web.getSettings();
  s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
  s.setAllowFileAccess(false);s.setAllowContentAccess(false);
  s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  WebView.setWebContentsDebuggingEnabled(false);
  web.addJavascriptInterface(new NativeBridge(),"SavoraNative");
  web.setWebChromeClient(new WebChromeClient(){
   @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
    if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}
    Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
    pick.setType("image/*");pick.addCategory(Intent.CATEGORY_OPENABLE);
    pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try{fileCallback=callback;startActivityForResult(pick,PICK_PHOTO);}
    catch(Exception e){fileCallback=null;callback.onReceiveValue(null);toast("Вибір фотографій недоступний");}
    return true;
   }
   @Override public void onPermissionRequest(PermissionRequest request){request.deny();}
   @Override public void onGeolocationPermissionsShowPrompt(String origin,GeolocationPermissions.Callback callback){callback.invoke(origin,false,false);}
  });
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){Uri u=r.getUrl();if(local(u))return false;
    if(r.isForMainFrame()&&r.hasGesture()&&"https".equals(u.getScheme()))try{startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){}return true;
   }
   @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
    Uri u=r.getUrl();if(!local(u)||!"GET".equals(r.getMethod()))return error(403,"Forbidden");
    String p=u.getPath();if(p==null||p.equals("/"))p="/index.html";
    if(!p.matches("/[A-Za-z0-9._/-]+")||p.contains(".."))return error(404,"Not Found");
    String f=p.toLowerCase(Locale.ROOT);
    String t=f.endsWith(".html")?"text/html":f.endsWith(".js")?"text/javascript":f.endsWith(".css")?"text/css":f.endsWith(".json")?"application/json":f.endsWith(".svg")?"image/svg+xml":f.endsWith(".png")?"image/png":f.endsWith(".webp")?"image/webp":f.endsWith(".jpeg")||f.endsWith(".jpg")?"image/jpeg":f.endsWith(".woff2")?"font/woff2":f.endsWith(".webmanifest")?"application/manifest+json":"application/octet-stream";
    try{return new WebResourceResponse(t,t.startsWith("text/")||t.contains("json")?"UTF-8":null,getAssets().open("web"+p));}catch(Exception ex){return error(404,"Not Found");}
   }
   WebResourceResponse error(int n,String reason){return new WebResourceResponse("text/plain","UTF-8",n,reason,Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
  });
  web.loadUrl("https://"+HOST+"/index.html");
 }
 void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
 boolean trustedPage(){return web!=null&&local(Uri.parse(web.getUrl()==null?"":web.getUrl()));}

 @Override protected void onResume(){super.onResume();resumed=true;KitchenTimerReceiver.reschedule(this);}
 @Override protected void onPause(){resumed=false;super.onPause();}
 @Override public void onBackPressed(){if(web.canGoBack())web.goBack();else super.onBackPressed();}
 @Override protected void onDestroy(){if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}if(web!=null){web.removeJavascriptInterface("SavoraNative");web.destroy();web=null;}super.onDestroy();}

 private void replySpeech(String id,String text,String error){
  if(!trustedPage())return;
  web.evaluateJavascript("window.SavoraAndroidSpeechResult&&window.SavoraAndroidSpeechResult("+JSONObject.quote(id)+","+JSONObject.quote(text)+","+JSONObject.quote(error)+")",null);
 }
 private Uri acceptableImage(Intent data){
  Uri u=data==null?null:data.getData();
  if(u==null||!"content".equals(u.getScheme()))return null;
  try{
   String mime=getContentResolver().getType(u);if(mime==null||!mime.startsWith("image/"))return null;
   try(AssetFileDescriptor fd=getContentResolver().openAssetFileDescriptor(u,"r")){if(fd==null||fd.getLength()>IMAGE_LIMIT)return null;}
   return u;
  }catch(Exception e){return null;}
 }
 @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
  super.onActivityResult(requestCode,resultCode,data);
  if(requestCode==PICK_PHOTO){
   ValueCallback<Uri[]> callback=fileCallback;fileCallback=null;
   if(callback!=null){Uri u=resultCode==RESULT_OK?acceptableImage(data):null;callback.onReceiveValue(u==null?null:new Uri[]{u});if(resultCode==RESULT_OK&&u==null)toast("Не вдалося відкрити фото");}
  }else if(requestCode==RECOGNIZE){
   String id=speechId;speechId=null;if(id==null)return;
   ArrayList<String> values=resultCode==RESULT_OK&&data!=null?data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS):null;
   String value=values!=null&&!values.isEmpty()?values.get(0):"";
   replySpeech(id,value==null?"":value,resultCode==RESULT_OK&&value!=null&&!value.trim().isEmpty()?"":resultCode==RESULT_CANCELED?"cancelled":"error");
  }
 }
 boolean notificationsAllowed(){return Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;}
 void promptNotifications(){if(!notificationsAllowed())requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},REQUEST_NOTIFICATIONS);}
 @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
  super.onRequestPermissionsResult(code,permissions,results);
  if(code==REQUEST_NOTIFICATIONS&&notificationsAllowed())KitchenTimerReceiver.reschedule(this);
 }
 public final class NativeBridge {
  @JavascriptInterface public boolean isNative(){return true;}
  @JavascriptInterface public void shareText(String title,String content){
   runOnUiThread(()->{
    if(!trustedPage()||!resumed||content==null||content.length()>200000)return;
    try{Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,content);if(title!=null&&title.length()<=300)intent.putExtra(Intent.EXTRA_SUBJECT,title);startActivity(Intent.createChooser(intent,"Поділитися"));}
    catch(Exception e){toast("Меню поширення недоступне");}
   });
  }
  @JavascriptInterface public void recognize(String id,String language){
   runOnUiThread(()->{
    if(!trustedPage()||!resumed||id==null||!id.matches("[A-Za-z0-9-]{1,80}"))return;
    if(speechId!=null){replySpeech(id,"","busy");return;}
    String lang=language!=null&&language.matches("[a-z]{2,3}(-[A-Z]{2})?")?language:"uk-UA";
    Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE,lang)
      .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
      .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
      .putExtra(RecognizerIntent.EXTRA_PROMPT,"Слухаю…");
    speechId=id;
    try{startActivityForResult(intent,RECOGNIZE);}catch(Exception e){speechId=null;replySpeech(id,"","unavailable");}
   });
  }
  @JavascriptInterface public void setKitchenTimer(double deadline,String label){
   runOnUiThread(()->{
    if(!trustedPage()||!Double.isFinite(deadline))return;long when=(long)deadline;
    if(when<=System.currentTimeMillis()||when-System.currentTimeMillis()>86401000L)return;
    KitchenTimerReceiver.schedule(MainActivity.this,when,label);
    if(resumed&&!notificationsAllowed())promptNotifications();
   });
  }
  @JavascriptInterface public void cancelKitchenTimer(){runOnUiThread(()->{if(trustedPage())KitchenTimerReceiver.cancel(MainActivity.this);});}
  @JavascriptInterface public void timerPermissions(){
   runOnUiThread(()->{
    if(!trustedPage()||!resumed)return;
    if(!notificationsAllowed()){promptNotifications();return;}
    AlarmManager manager=(AlarmManager)getSystemService(ALARM_SERVICE);
    if(Build.VERSION.SDK_INT>=31&&!manager.canScheduleExactAlarms()){
      try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception e){toast("Дозвіл точного таймера недоступний");}
    }else toast("Сповіщення таймера дозволені");
   });
  }
 }
}
