package com.glavtvnext.player

/** Prefer the highest supported resolution not exceeding the user's limit. */
fun chooseHeight(target: Int?, heights: List<Int>): Int? {
    if (target == null) return null
    val valid = heights.filter { it > 0 }
    return valid.filter { it <= target }.maxOrNull() ?: valid.minOrNull()
}
