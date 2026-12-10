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

private val MEDIA_EXTENSIONS = setOf("mp4","mkv","avi","mov","webm","wmv","flv","ts","m2ts","mpg","mpeg","3gp","vob","rmvb","m4v","mp3","flac","aac","wav","ogg","opus","m4a","wma","ac3","alac")
internal fun isMediaFilename(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in MEDIA_EXTENSIONS
internal fun sameSubtitleStem(video: String, subtitle: String): Boolean =
    video.substringBeforeLast('.').equals(subtitle.substringBeforeLast('.'), ignoreCase = true)

internal fun shouldPollProgress(visible: Boolean, controls: Boolean, pip: Boolean): Boolean = visible && controls && !pip

internal fun joinFolderPath(parent: String, child: String): String = if (parent.isBlank()) child else if (child.isBlank()) parent else "$parent/$child"
