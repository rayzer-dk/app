package dk.rayzer.nexplay

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.util.Locale

internal data class FolderEntry(val uri: Uri, val name: String, val mime: String, val bytes: Long) {
    val media: Boolean get() = mime.startsWith("video/") || mime.startsWith("audio/") || isMediaFilename(name)
}
internal fun readFolder(resolver: ContentResolver, tree: Uri): List<FolderEntry> {
    val root = DocumentsContract.getTreeDocumentId(tree)
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
    val entries = mutableListOf<FolderEntry>()
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
    resolver.query(children, columns, null, null, null)?.use { cursor ->
        while (cursor.moveToNext() && entries.size < 10000) {
            val id = cursor.getString(0) ?: continue
            val name = cursor.getString(1) ?: continue
            val mime = cursor.getString(2) ?: "application/octet-stream"
            if (mime != Document.MIME_TYPE_DIR && (mime.startsWith("video/") || mime.startsWith("audio/") || isMediaFilename(name) || subtitleMime(name) != null)) {
                entries.add(FolderEntry(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, mime, if (cursor.isNull(3)) 0 else cursor.getLong(3)))
            }
        }
    } ?: error("No folder cursor")
    return entries.sortedBy { it.name.lowercase(Locale.ROOT) }
}
internal fun findSidecar(entry: FolderEntry, files: List<FolderEntry>): FolderEntry? =
    files.filter { subtitleMime(it.name) != null }.firstOrNull { sameSubtitleStem(entry.name, it.name) }
