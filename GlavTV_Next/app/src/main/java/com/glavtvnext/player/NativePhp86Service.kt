package com.glavtvnext.player

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val PROBE=1
private const val RESULT=2
private const val OUTPUT="output"

/**
 * Private, separate Android process for the fixed runtime checks and reviewed local catalogue requests.
 * Native fatal startup errors cannot terminate the catalogue UI.
 * No external binding or arbitrary script/command arguments.
 */
class NativePhp86Service: Service() {
    private lateinit var worker:HandlerThread
    private lateinit var endpoint:Messenger

    override fun onCreate(){
        super.onCreate()
        android.util.Log.i("GlavTVPhp86","Private PHP worker created")
        worker=HandlerThread("GlavTV-PHP86").apply{start()}
        endpoint=Messenger(Handler(worker.looper){msg->
            if(msg.what!=PROBE || msg.arg1 !in 1..7 || msg.replyTo==null)return@Handler false
            val dir=when(msg.arg1){
                5->verifiedOriginalCommonCore(this)
                7->runCatching{prepareEmbeddedCatalog(this,msg.data.getString("request").orEmpty())}.getOrElse{android.util.Log.w("GlavTVPhp86","Catalogue preparation failed");null}
                else->java.io.File(cacheDir,"php86-probes").apply{mkdirs()}
            }
            android.util.Log.i("GlavTVPhp86","Worker received probe=${msg.arg1}; directoryReady=${dir != null && dir.isDirectory}")
            val result=dir?.let{NativePhp86.check(msg.arg1,it)}
            android.util.Log.i("GlavTVPhp86","Worker completed probe=${msg.arg1}; outputPresent=${result != null}")
            val reply=Message.obtain(null,RESULT).apply{
                arg1=msg.arg1
                data=Bundle().apply{putString(OUTPUT,result)}
            }
            try{msg.replyTo.send(reply)}catch(_:RemoteException){}
            true
        })
    }

    override fun onBind(intent:Intent?):IBinder=endpoint.binder
    override fun onDestroy(){
        worker.quitSafely()
        super.onDestroy()
    }
}

/** Only an explicit diagnostic call starts the private service. */
internal suspend fun probeNativePhp86(context:Context,page:Int,request:String?=null):String?=withContext(Dispatchers.Main.immediate){
    require(page in 1..7)
    require((page==7)==(request!=null))
    val app=context.applicationContext
    val result=CompletableDeferred<String?>()
    val replies=Messenger(Handler(Looper.getMainLooper()){msg->
        if(msg.what==RESULT && msg.arg1==page){
            result.complete(msg.data.getString(OUTPUT))
            true
        }else false
    })
    val connection=object:ServiceConnection{
        override fun onServiceConnected(name:ComponentName,binder:IBinder){
            try{
                Messenger(binder).send(Message.obtain(null,PROBE,page,0).apply{replyTo=replies;if(request!=null)data=Bundle().apply{putString("request",request)}})
            }catch(_:RemoteException){result.complete(null)}
        }
        override fun onServiceDisconnected(name:ComponentName){android.util.Log.e("GlavTVPhp86","PHP worker disconnected");result.complete(null)}
        override fun onBindingDied(name:ComponentName){android.util.Log.e("GlavTVPhp86","PHP worker binding died");result.complete(null)}
        override fun onNullBinding(name:ComponentName){android.util.Log.e("GlavTVPhp86","PHP worker returned null binding");result.complete(null)}
    }
    val bound=try{
        app.bindService(Intent(app,NativePhp86Service::class.java),connection,Context.BIND_AUTO_CREATE)
    }catch(e:RuntimeException){android.util.Log.e("GlavTVPhp86","PHP worker bind failed",e);false}
    if(!bound){android.util.Log.e("GlavTVPhp86","PHP worker not bound");return@withContext null}
    try{withTimeoutOrNull(if(page==7)30000L else 15000L){result.await()}.also{if(it==null)android.util.Log.e("GlavTVPhp86","Probe $page returned no output or timed out")}}
    finally{app.unbindService(connection)}
}

internal val legacyPhpExtensions=listOf("curl","mbstring","simplexml","dom","sqlite3","zip","openssl","iconv","gd")

internal fun describeNativePhp86(output:String?):String{
    if(output.isNullOrBlank())return "Встроенный PHP не запущен или отсутствует в этой сборке."
    return runCatching{
        val version=output.substringBefore('|')
        require(version.matches(Regex("""\d+\.\d+\.\d+""")))
        val report=org.json.JSONObject(output.substringAfter('|',""))
        val items=report.getJSONArray("provider_extensions")
        val enabled=(0 until items.length()).map{items.getString(it)}.toSet()
        val missing=legacyPhpExtensions.filterNot{it in enabled}
        "PHP $version запущен. "+if(missing.isEmpty())
            "Проверяемые расширения доступны. Работа поставщиков ещё не подтверждена."
        else "Недостающие расширения: "+missing.joinToString(", ")+". Это диагностика ядра, а не работа поставщиков."
    }.getOrElse{"PHP вернул некорректный диагностический ответ."}
}
