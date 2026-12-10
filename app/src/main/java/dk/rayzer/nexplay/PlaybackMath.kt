package dk.rayzer.nexplay
internal fun seekTarget(start: Long, delta: Long, duration: Long): Long =
    (start + delta).coerceIn(0L, duration.coerceAtLeast(0L))
internal fun subtitleMime(name: String): String? = when (name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) {
    "srt" -> "application/x-subrip"
    "ass", "ssa" -> "text/x-ssa"
    "vtt" -> "text/vtt"
    "ttml", "dfxp" -> "application/ttml+xml"
    else -> null
}
