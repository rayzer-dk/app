package dk.rayzer.nexplay

import android.Manifest
import android.content.Context
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

internal fun Context.hasMediaPermission(audio: Boolean): Boolean {
    fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    return if (Build.VERSION.SDK_INT < 33) granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    else if (audio) granted(Manifest.permission.READ_MEDIA_AUDIO)
    else granted(Manifest.permission.READ_MEDIA_VIDEO) ||
        (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
}
internal fun Context.mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}
internal fun Context.canReadIndexed(uri: Uri): Boolean =
    uri.scheme == "content" && uri.authority == "media" &&
        when {
            "video" in uri.pathSegments -> hasMediaPermission(false)
            "audio" in uri.pathSegments -> hasMediaPermission(true)
            else -> false
        }
internal suspend fun scanDeviceMedia(context: Context): LibraryScan {
    val entries = mutableListOf<FolderEntry>()
    var limited = false
    var skipped = 0
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH)
    val volumes = MediaStore.getExternalVolumeNames(context).sorted()
    for (volume in volumes) for (audio in listOf(false,true)) {
        currentCoroutineContext().ensureActive()
        if (!context.hasMediaPermission(audio)) continue
        if(entries.size >= MEDIA_LIMIT) { limited = true; break }
        val collection = if(audio) MediaStore.Audio.Media.getContentUri(volume) else MediaStore.Video.Media.getContentUri(volume)
        try {
            context.contentResolver.query(collection, columns, null,null,null)?.use { cursor ->
                while(cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if(entries.size >= MEDIA_LIMIT) { limited = true; break }
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: if(audio) "audio/*" else "video/*"
                    val label = if(volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "Память устройства" else "Накопитель " + volume
                    val path = joinFolderPath(label, cursor.getString(4).orEmpty().trimEnd('/'))
                    entries.add(FolderEntry(ContentUris.withAppendedId(collection,cursor.getLong(0)),name,mime,
                        if(cursor.isNull(3)) 0 else cursor.getLong(3),path))
                }
            } ?: run { skipped++ }
        } catch(e: kotlinx.coroutines.CancellationException) { throw e }
        catch(e: Exception) { skipped++ }
    }
    return LibraryScan(entries.sortedWith(compareBy<FolderEntry>{it.name.lowercase(Locale.ROOT)}.thenBy{it.parent}),limited,skipped)
}
