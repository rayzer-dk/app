package dk.rayzer.nexplay

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.ArrayDeque
import java.util.Locale

internal data class FolderEntry(val uri: Uri, val name: String, val mime: String, val bytes: Long, val parent: String = "") {
    val media: Boolean = mime.startsWith("video/") || mime.startsWith("audio/") || isMediaFilename(name)
}
internal data class LibraryScan(val entries: List<FolderEntry>, val limited: Boolean = false, val skipped: Int = 0)
private data class ScanNode(val id: String, val path: String, val depth: Int)
internal const val MEDIA_LIMIT = 10000
internal suspend fun readFolder(resolver: ContentResolver, tree: Uri, recursive: Boolean): LibraryScan {
    val root = DocumentsContract.getTreeDocumentId(tree)
    val queue = ArrayDeque<ScanNode>()
    queue.add(ScanNode(root, "", 0))
    val visited = hashSetOf(root)
    val entries = mutableListOf<FolderEntry>()
    var rows = 0
    var limited = false
    var skipped = 0
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
    while (queue.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val node = queue.removeFirst()
        if (entries.size >= MEDIA_LIMIT || rows >= 100000) { limited = true; break }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, node.id)
        try {
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (++rows > 100000 || entries.size >= MEDIA_LIMIT) { limited = true; break }
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: "application/octet-stream"
                    if (mime == Document.MIME_TYPE_DIR) {
                        if (recursive && visited.add(id)) {
                            if (node.depth < 24 && visited.size <= 4096) queue.add(ScanNode(id, joinFolderPath(node.path,name), node.depth+1))
                            else limited = true
                        }
                    } else if (mime.startsWith("video/") || mime.startsWith("audio/") || isMediaFilename(name) || subtitleMime(name) != null) {
                        entries.add(FolderEntry(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, mime,
                            if(cursor.isNull(3)) 0 else cursor.getLong(3), node.path))
                    }
                }
            } ?: error("No folder cursor")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { if (node.depth == 0) throw e else skipped++ }
    }
    return LibraryScan(entries.sortedWith(compareBy<FolderEntry> { it.name.lowercase(Locale.ROOT) }.thenBy { it.parent }),limited,skipped)
}
internal fun findSidecar(entry: FolderEntry, files: List<FolderEntry>): FolderEntry? =
    files.firstOrNull { it.parent == entry.parent && subtitleMime(it.name) != null && sameSubtitleStem(entry.name, it.name) }
