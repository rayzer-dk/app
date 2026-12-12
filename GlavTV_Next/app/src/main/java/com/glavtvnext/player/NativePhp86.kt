package com.glavtvnext.player
internal object NativePhp86 {
    init { System.loadLibrary("php"); System.loadLibrary("glavtv_php86") }
    external fun probe(page: Int): ByteArray?
}
