package dk.musicday.app

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSpec

/** Resolve provider-specific endpoints when the player opens the stream, not when listing tracks. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal interface StreamProvider{
 fun accepts(uri:Uri):Boolean
 fun resolve(context:Context,spec:DataSpec):DataSpec
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object StreamResolver{
 private val providers=listOf(object:StreamProvider{
  override fun accepts(uri:Uri)=SoundCloudProvider.isStreamEndpoint(uri.toString())
  override fun resolve(context:Context,spec:DataSpec)=spec.withUri(Uri.parse(SoundCloudProvider.resolve(context,spec.uri.toString())))
 })
 fun resolve(context:Context,spec:DataSpec):DataSpec=providers.firstOrNull{it.accepts(spec.uri)}?.resolve(context,spec)?:spec
}
