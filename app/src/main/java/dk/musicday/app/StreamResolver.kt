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
  override fun accepts(uri:Uri)=Z3PublishedAudio.route(uri.toString())!=null
  override fun resolve(context:Context,spec:DataSpec):DataSpec {
   val route=Z3PublishedAudio.route(spec.uri.toString())?:return spec
   return spec.withUri(Uri.parse(Z3PublishedAudio.resolve(route).toString()))
  }
 },object:StreamProvider{
  override fun accepts(uri:Uri)=UkrToneCatalog.playRoute(uri.toString())!=null
  override fun resolve(context:Context,spec:DataSpec)=spec.withRequestHeaders(spec.httpRequestHeaders+mapOf("Referer" to "https://ukrtone.com/"))
 },object:StreamProvider{
  override fun accepts(uri:Uri)=ZaycevPublicAudio.recording(uri.toString())!=null
  override fun resolve(context:Context,spec:DataSpec)=spec.withUri(Uri.parse(ZaycevPublicAudio.resolvePlayback(spec.uri.toString()).toString())).withRequestHeaders(spec.httpRequestHeaders+mapOf("Referer" to "https://zaycev.net/"))
 },object:StreamProvider{
  override fun accepts(uri:Uri)=SoundCloudProvider.isStreamEndpoint(uri.toString())
  override fun resolve(context:Context,spec:DataSpec)=spec.withUri(Uri.parse(SoundCloudProvider.resolve(context,spec.uri.toString())))
 })
 fun resolve(context:Context,spec:DataSpec):DataSpec=providers.firstOrNull{it.accepts(spec.uri)}?.resolve(context,spec)?:spec
}
