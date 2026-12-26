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

private val VIDEO_EXTENSIONS = setOf("mp4","mkv","avi","mov","webm","wmv","flv","ts","m2ts","mts","mpg","mpeg","mpe","3gp","3g2","vob","rm","rmvb","m4v","asf","divx","ogv","f4v","mxf","m1v","m2v","m2p","mpv","qt")
private val AUDIO_EXTENSIONS = setOf("mp3","flac","aac","wav","ogg","oga","opus","m4a","wma","ac3","eac3","alac","aif","aiff","ape","amr","dts","mka","mp2","mpa","au","wv","tta")
internal fun isMediaFilename(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT).let { it in VIDEO_EXTENSIONS || it in AUDIO_EXTENSIONS }
internal fun sameSubtitleStem(video: String, subtitle: String): Boolean =
    video.substringBeforeLast('.').equals(subtitle.substringBeforeLast('.'), ignoreCase = true)

internal fun shouldPollProgress(visible: Boolean, controls: Boolean, pip: Boolean): Boolean = visible && controls && !pip

internal fun joinFolderPath(parent: String, child: String): String = if (parent.isBlank()) child else if (child.isBlank()) parent else "$parent/$child"

internal fun profileGain(profile: String, hz: Int): Int = when (profile) {
    "bass" -> if (hz <= 160) 450 else if (hz <= 400) 200 else 0
    "voice" -> if (hz in 500..4000) 300 else if (hz < 200) -200 else 0
    "treble" -> if (hz >= 6000) 350 else if (hz >= 2000) 150 else 0
    else -> 0
}

// Only explicit supported network schemes, never credentials embedded in a URL.
internal fun networkEngine(scheme: String?, hasHost: Boolean, hasCredentials: Boolean, compat: Boolean): String? =
    if (!hasHost || hasCredentials) null else when (scheme) {
        "https", "rtsp" -> "media3"
        "smb" -> if (compat) "vlc" else null
        else -> null
    }

internal fun seekSide(x: Float, width: Float): Int = if (width <= 0f) 0 else if (x < width * .35f) -1 else if (x > width * .65f) 1 else 0

internal val holdSpeedOptions = listOf(1.5f, 2f, 3f, 5f)
internal fun validHoldSpeed(value: Float): Float = if(value in holdSpeedOptions) value else 2f
internal fun speedLabel(value: Float): String = if(value == value.toInt().toFloat()) value.toInt().toString()+"×" else value.toString().replace('.', ',')+"×"

internal fun matchesMediaType(name: String, mime: String, type: String): Boolean =
    when {
        type == "all" -> true
        mime.startsWith("video/", ignoreCase = true) -> type == "video"
        mime.startsWith("audio/", ignoreCase = true) -> type == "audio"
        else -> {
            val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
            when (type) {
                "video" -> extension in VIDEO_EXTENSIONS
                "audio" -> extension in AUDIO_EXTENSIONS
                else -> false
            }
        }
    }
