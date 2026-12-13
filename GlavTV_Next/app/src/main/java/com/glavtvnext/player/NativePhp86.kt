package com.glavtvnext.player

/** Fixed offline runtime health check. Never executes provider scripts or accepts code. */
internal object NativePhp86 {
    private val loaded by lazy {
        runCatching {
            System.loadLibrary("php")
            System.loadLibrary("glavtv_php86")
        }.onFailure { android.util.Log.e("GlavTVPhp86", "Native library loading failed", it) }.isSuccess
    }
    private external fun probe(page: Int): ByteArray?
    fun check(page:Int):String? {
        require(page in 1..4)
        if(!loaded)return null
        return runCatching{probe(page)?.toString(Charsets.UTF_8)}.getOrNull()
    }
}
