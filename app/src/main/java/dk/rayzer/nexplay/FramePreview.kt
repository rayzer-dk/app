package dk.rayzer.nexplay

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val previewLock = Mutex()
internal suspend fun previewFrame(context: Context, uri: Uri, position: Long): Bitmap? =
    withContext(Dispatchers.IO) {
        previewLock.withLock {
            currentCoroutineContext().ensureActive()
            if (uri.scheme != "content") return@withLock null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.getScaledFrameAtTime(position.coerceAtLeast(0L) * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 135)
            } catch (_: Exception) { null }
            finally { runCatching { retriever.release() } }
        }
    }
