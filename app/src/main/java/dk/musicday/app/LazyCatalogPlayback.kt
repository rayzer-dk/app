package dk.musicday.app

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSpec
import java.io.IOException

/** Resolve catalog-only tracks just before opening them, on Media3's loader thread.
 * Only the selected recording and provider may be used. No alternative search across sources. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object LazyCatalogPlayback{
 const val SCHEME="sonora-catalog"
 fun eligible(t:Track)=!t.local&&Rules.catalogOnlyId(t.id,t.source)&&
  (t.source=="Музпортал"&&Rules.https(t.sourcePage)||WebPlaybackRoute.trackPage(t)!=null)
 fun media(t:Track,language:String):MediaItem?{
  if(Rules.playable(t))return t.media()
  if(!eligible(t))return null
  val uri=Uri.Builder().scheme(SCHEME).authority("track").appendPath(t.id).appendQueryParameter("language",language).build()
  return t.media().buildUpon().setUri(uri).build()
 }
 fun resolve(c:Context,spec:DataSpec):DataSpec{
  val uri=spec.uri
  if(uri.scheme!=SCHEME||uri.host!="track"||uri.pathSegments.size!=1)throw IOException("Неверная запись каталога")
  val dao=Library.of(c).dao()
  val track=dao.track(uri.pathSegments.single())?:throw IOException("Запись каталога не найдена")
  val local=dao.track(LibraryLinks.offlineId(track.id))
  if(local!=null&&readableOffline(c,local))return spec.withUri(Uri.parse(local.uri))
  val resolved=if(Rules.playable(track))track else{
   if(!eligible(track))throw IOException("Аудиопоток недоступен")
   val language=uri.getQueryParameter("language").orEmpty().ifBlank{"all"}
   if(track.source=="Музпортал")PublicMusicCatalog.resolveMuzportal(track)
   else ProviderNetworkAdapter.resolveInspection(c,track,language).track
  }
  if(resolved==null||resolved.id!=track.id||resolved.source!=track.source||!SearchFusion.exact(track,resolved)||!Rules.playable(resolved))
   throw IOException("Источник не предоставил аудио этой композиции")
  dao.remember(resolved)
  return StreamResolver.resolve(c,spec.withUri(Uri.parse(resolved.uri)))
 }
}
