package dk.musicday.app

internal object AudiusNetwork {
    // Unknown/date Retry-After is treated conservatively: no immediate retry.
    fun retryAfter(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return value.trim().toLongOrNull()?.coerceIn(0L, 86400L)?.times(1000L) ?: 60000L
    }

    // One retry only for transient gateway errors; never retry access/rate denials.
    fun retryDelay(code: Int, retryAfterMs: Long?, errorCount: Int): Long? {
        if (code !in setOf(502, 503, 504) || errorCount != 1) return null
        if (retryAfterMs != null && retryAfterMs > 1000L) return null
        return maxOf(500L, retryAfterMs ?: 0L)
    }
}
