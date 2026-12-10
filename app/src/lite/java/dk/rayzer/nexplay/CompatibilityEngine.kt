package dk.rayzer.nexplay
import android.app.Activity
import android.net.Uri
internal object CompatibilityEngine {
    const val available = false
    fun open(activity: Activity, uri: Uri, subtitle: Uri?, title: String, position: Long) = Unit
}
