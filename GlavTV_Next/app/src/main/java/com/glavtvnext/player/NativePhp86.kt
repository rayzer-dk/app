package com.glavtvnext.player

/** Fixed offline runtime health check. Never executes provider scripts or accepts code. */
internal object NativePhp86 {
    private val loaded by lazy {
        runCatching {
            System.loadLibrary("php")
            System.loadLibrary("glavtv_php86")
        }.onFailure { android.util.Log.e("GlavTVPhp86", "Native library loading failed", it) }.isSuccess
    }
    private external fun probe(page: Int, directory:String): ByteArray?
    fun check(page:Int,directory:java.io.File):String? {
        require(page in 1..6)
        if(!loaded)return null
        android.util.Log.i("GlavTVPhp86","Native libraries loaded; calling JNI probe $page")
        return runCatching{probe(page,directory.absolutePath)?.toString(Charsets.UTF_8)}
            .onFailure{android.util.Log.e("GlavTVPhp86","JNI probe invocation failed",it)}.getOrNull()
    }
}
