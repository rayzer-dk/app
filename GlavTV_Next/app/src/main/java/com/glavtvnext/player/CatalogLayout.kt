package com.glavtvnext.player
/** Width is the available content area, after sidebar and padding. */
fun catalogColumnCount(widthDp: Int, landscape: Boolean, television: Boolean): Int =
    when {
        television -> (widthDp / 240).coerceIn(2, 8)
        !landscape && widthDp < 600 -> 2
        else -> (widthDp / 160).coerceIn(2, 7)
    }
