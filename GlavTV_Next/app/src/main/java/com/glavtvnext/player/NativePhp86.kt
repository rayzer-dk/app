package com.glavtvnext.player

/** Embedded runtime with fixed health checks and a private catalogue dispatcher. */
internal object NativePhp86 {
    private val loaded by lazy {
        runCatching {
            System.loadLibrary("php")
            System.loadLibrary("glavtv_php86")
        }.onFailure { android.util.Log.e("GlavTVPhp86", "Native library loading failed", it) }.isSuccess
    }
    fun isAvailable():Boolean=loaded
    private external fun probe(page: Int, directory:String): ByteArray?
    fun check(page:Int,directory:java.io.File):String? {
        require(page in 1..7)
        if(!loaded)return null
        android.util.Log.i("GlavTVPhp86","Native libraries loaded; calling JNI probe $page")
        return runCatching{probe(page,directory.absolutePath)?.toString(Charsets.UTF_8)}
            .onFailure{android.util.Log.e("GlavTVPhp86","JNI probe invocation failed",it)}.getOrNull()
    }
}
