package dk.rayzer.nexplay
import android.app.Activity
import android.content.Intent
import android.net.Uri
internal object CompatibilityEngine {
    const val available = true
    fun open(activity: Activity, uri: Uri, subtitle: Uri?, title: String, position: Long) {
        activity.startActivity(Intent(activity, VlcActivity::class.java).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra("subtitle", subtitle?.toString()).putExtra("title", title).putExtra("position", position))
    }
}
