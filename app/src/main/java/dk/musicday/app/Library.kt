package dk.musicday.app

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.room.*

@Entity(tableName="tracks")
data class Track(
 @PrimaryKey val id:String, val title:String, val artist:String="", val uri:String,
 val source:String, val artwork:String="", val license:String="", val sourcePage:String="",
 val licenseUrl:String="", val favorite:Boolean=false, val local:Boolean=false,
 val lastPlayed:Long=0, val savedAt:Long=0, @ColumnInfo(defaultValue="''") val downloadUrl:String="", @ColumnInfo(defaultValue="''") val durationLabel:String="",
 @ColumnInfo(defaultValue="''") val playbackBasis:String="", @ColumnInfo(defaultValue="''") val album:String=""
){
 fun media():MediaItem {
  val meta=MediaMetadata.Builder().setTitle(title).setArtist(artist.ifBlank{source}).setIsPlayable(true).setIsBrowsable(false)
  if(artwork.startsWith("https://")||((local||source=="Wikimedia Commons"||source=="Z3.FM")&&artwork.startsWith("content://dk.musicday.app.provider.audio/covers/")))meta.setArtworkUri(Uri.parse(artwork))
  if(album.isNotBlank())meta.setAlbumTitle(album)
  return MediaItem.Builder().setMediaId(id).setUri(uri).setMediaMetadata(meta.build()).apply{if(source=="SoundCloud")setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) else if(!local&&(ZaycevPublicAudio.playable(this@Track)||UkrToneCatalog.playable(this@Track)))setMimeType(androidx.media3.common.MimeTypes.AUDIO_MPEG)}.build()
 }
}
@Entity(tableName="playlists") data class Playlist(@PrimaryKey val name:String)
@Entity(tableName="entries",primaryKeys=["playlist","trackId"]) data class Entry(val playlist:String,val trackId:String,val added:Long)
@Dao interface LibraryDao {
 @Query("SELECT * FROM tracks WHERE id=:id") fun track(id:String):Track?
 @Query("SELECT * FROM tracks WHERE id IN (:ids)") fun tracks(ids:List<String>):List<Track>
 @Query("SELECT * FROM tracks WHERE source=:source AND local=0 ORDER BY lastPlayed DESC, savedAt DESC LIMIT 3000")
 fun knownSourceTracks(source:String):List<Track>
 @Transaction fun knownArtistRows(artist:String,provider:String):List<Track>{
  val source=when(provider){"easyapps"->"Easy Apps";"z3"->"Z3.FM";"zaycev"->"Зайцев.NET";"ukrtone"->"UKRtone";"audius"->"Audius";"soundcloud"->"SoundCloud";"commons"->"Wikimedia Commons";"openverse"->"Openverse";"jamendo"->"Jamendo";"archive"->"Internet Archive";"pisniua"->"PisniUA";"muzportal"->"Музпортал";else->return emptyList()}
  return knownSourceTracks(source).filter{ArtistQuery.matches(artist,it.artist)}.take(Paging.MAX_ROWS)
 }
 @Insert(onConflict=OnConflictStrategy.REPLACE) fun put(t:Track)
 @Insert(onConflict=OnConflictStrategy.REPLACE) fun putAll(rows:List<Track>)
 @Query("SELECT * FROM tracks WHERE favorite=1 ORDER BY savedAt DESC, id") fun favoriteRows():List<Track>
 @Transaction fun favorites():List<Track>{
  // The download and heart are independent. In case old data marked both
  // copies, show the original selection once, not the downloaded copy.
  return favoriteRows().groupBy{LibraryLinks.originalId(it.id)}.values.map{rows->
   rows.firstOrNull{!it.id.startsWith("download:")}?:rows.first()
  }
 }
 @Query("SELECT * FROM tracks WHERE local=1 ORDER BY title COLLATE NOCASE") fun local():List<Track>
 @Query("SELECT * FROM tracks WHERE local=1 AND sourcePage=:tree AND id LIKE 'folder:%' ORDER BY title COLLATE NOCASE, id")
 fun folder(tree:String):List<Track>
 @Query("UPDATE tracks SET local=0 WHERE sourcePage=:tree AND id IN (:ids) AND id LIKE 'folder:%'")
 fun hideMissingFolderFiles(tree:String,ids:List<String>)
 @Query("SELECT * FROM tracks WHERE lastPlayed>0 ORDER BY lastPlayed DESC LIMIT 200") fun history():List<Track>
 @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE") fun playlists():List<Playlist>
 @Insert(onConflict=OnConflictStrategy.IGNORE) fun playlist(p:Playlist)
 @Insert(onConflict=OnConflictStrategy.REPLACE) fun entry(e:Entry)
 @Query("SELECT tracks.* FROM tracks INNER JOIN entries ON tracks.id=entries.trackId WHERE entries.playlist=:name ORDER BY entries.added") fun items(name:String):List<Track>
 @Query("DELETE FROM entries WHERE playlist=:name AND trackId=:id") fun remove(name:String,id:String)
 @Query("DELETE FROM entries WHERE playlist=:name") fun clearPlaylist(name:String)
 @Query("DELETE FROM playlists WHERE name=:name") fun deletePlaylist(name:String)
 @Query("UPDATE tracks SET artwork=:artwork WHERE id=:id AND artwork=:previous") fun updateArtwork(id:String,previous:String,artwork:String)
 @Query("UPDATE tracks SET lastPlayed=:now WHERE id=:id") fun played(id:String,now:Long)
 @Transaction fun rememberArtwork(t:Track,artwork:String){
  if(t.local||!(t.source=="UKRtone"&&Rules.https(artwork)||t.source=="Wikimedia Commons"&&OfflineArtwork.isLocal(artwork)||t.source=="Z3.FM"&&Z3Catalog.knownArtwork(artwork)!=null))return
  val old=track(t.id)
  if(old==null){remember(t.copy(artwork=artwork));return}
  if(old.source==t.source&&old.sourcePage==t.sourcePage&&(old.artwork.isBlank()||old.source=="Z3.FM"&&Z3Catalog.knownArtwork(old.artwork)==null))updateArtwork(old.id,old.artwork,artwork)
 }
 @Transaction fun remember(t:Track){
  val old=track(t.id);val merged=t.withLibraryState(old)
  if(merged!=old)put(merged)
 }
 @Transaction fun rememberAll(rows:List<Track>){
  val unique=rows.associateBy{it.id}.values
  val stored=lookupTracks(unique.map{it.id})
  val changed=unique.mapNotNull{row->val old=stored[row.id];row.withLibraryState(old).takeIf{it!=old}}
  if(changed.isNotEmpty())putAll(changed)
 }
 @Transaction fun replaceFolder(tree:String,rows:List<Track>,complete:Boolean){
  val unique=rows.filter{it.sourcePage==tree&&it.id.startsWith("folder:")}.associateBy{it.id}
  if(complete)folder(tree).asSequence().map{it.id}.filter{it !in unique}.toList().chunked(400).forEach{hideMissingFolderFiles(tree,it)}
  val stored=lookupTracks(unique.keys.toList())
  val changed=unique.values.mapNotNull{row->val old=stored[row.id];row.withLibraryState(old).copy(local=true).takeIf{it!=old}}
  if(changed.isNotEmpty())putAll(changed)
 }
 @Transaction fun toggle(t:Track):Boolean{
  val current=t.withLibraryState(track(t.id))
  val original=LibraryLinks.originalId(t.id)
  val counterpart=track(if(original==t.id)LibraryLinks.offlineId(t.id)else original)
  val marked=!current.favorite&&counterpart?.favorite!=true
  val now=System.currentTimeMillis()
  if(marked&&original!=t.id&&counterpart!=null){
   // A heart on the offline copy marks the same song, without promoting
   // the downloaded file to a second favorite.
   put(counterpart.copy(favorite=true,savedAt=now))
  }else{
   put(current.copy(favorite=marked,savedAt=now))
   if(!marked&&counterpart?.favorite==true)put(counterpart.copy(favorite=false))
  }
  return marked
 }
 @Transaction fun add(name:String,t:Track){remember(t);playlist(Playlist(name));entry(Entry(name,t.id,System.currentTimeMillis()))}
 @Transaction fun delete(name:String){clearPlaylist(name);deletePlaylist(name)}
}
internal object LibraryLinks {
 fun originalId(id:String)=id.removePrefix("download:")
 fun offlineId(id:String)="download:"+originalId(id)
 fun sameSong(first:String?,second:String)=first!=null&&originalId(first)==originalId(second)
}

// Keep below SQLite's bind-variable limit, including on older Android versions.
internal fun LibraryDao.lookupTracks(ids:List<String>):Map<String,Track> =
 ids.distinct().chunked(400).flatMap{tracks(it)}.associateBy{it.id}

internal fun Track.withLibraryState(old:Track?):Track =
 if(old==null)this else copy(favorite=old.favorite,local=old.local,lastPlayed=old.lastPlayed,savedAt=old.savedAt,artwork=artwork.ifBlank{if(Z3Catalog.sameArtworkTrack(this,old)||(source in setOf("UKRtone","Wikimedia Commons")&&source==old.source&&sourcePage.isNotBlank()&&sourcePage==old.sourcePage))old.artwork else ""})

@Database(entities=[Track::class,Playlist::class,Entry::class],version=5,exportSchema=false)
abstract class Library:RoomDatabase(){
 abstract fun dao():LibraryDao
 companion object{
  @Volatile private var instance:Library?=null
  fun of(c:Context):Library=instance?:synchronized(this){instance?:Room.databaseBuilder(c.applicationContext,Library::class.java,"musicday.db").addMigrations(object:androidx.room.migration.Migration(1,2){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){db.execSQL("ALTER TABLE tracks ADD COLUMN downloadUrl TEXT NOT NULL DEFAULT ''")}
   },object:androidx.room.migration.Migration(2,3){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){db.execSQL("ALTER TABLE tracks ADD COLUMN durationLabel TEXT NOT NULL DEFAULT ''")}
   },object:androidx.room.migration.Migration(3,4){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){db.execSQL("ALTER TABLE tracks ADD COLUMN playbackBasis TEXT NOT NULL DEFAULT ''")}
   },object:androidx.room.migration.Migration(4,5){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){db.execSQL("ALTER TABLE tracks ADD COLUMN album TEXT NOT NULL DEFAULT ''")}
   }).build().also{instance=it}}
 }
}
object Rules{
 fun https(s:String)=s.startsWith("https://",true)&&s.length<=4096
 fun catalogOnlyId(id:String,source:String)=when(source){"Easy Apps"->id.startsWith("easyapps:");"UKRtone"->id.startsWith("ukrtone:");"Z3.FM"->id.startsWith("z3:");"PisniUA"->id.startsWith("pisniua:");"Музпортал"->id.startsWith("muzportal:");"Зайцев.NET"->id.startsWith("zaycev:");else->false}
 fun playable(t:Track)=if(t.source=="Easy Apps")EasyAppsCatalog.playable(t) else if(t.source=="UKRtone")UkrToneCatalog.playable(t) else if(t.source=="SoundCloud")SoundCloudProvider.isStreamEndpoint(t.uri) else if(catalogOnlyId(t.id,t.source))((https(t.uri)&&archiveLicense(t.licenseUrl)!=null)||PublicTrackStream.isPublicListenTrack(t)||Z3PublishedAudio.playable(t)||ZaycevPublicAudio.playable(t)||PublicMusicCatalog.isMuzportalPlayable(t)||ProviderNetworkAdapter.isPlayable(t)) else https(t.uri)||t.uri.startsWith("content://")
 fun licensed(s:String)=s.lowercase() in setOf("cc0","pdm","by","by-sa","by-nc","by-nc-sa","by-nd","by-nc-nd")
 fun canSave(t:Track)=https(t.sourcePage)&&when(t.source){
  "Easy Apps"->EasyAppsCatalog.downloadable(t)
  "UKRtone"->UkrToneCatalog.downloadable(t)
  "Audius"->AudiusDownload.canSave(t)
  "Jamendo"->https(t.downloadUrl)
  "Openverse","Wikimedia Commons"->licensed(t.license)&&https(t.uri)
  "Z3.FM","Зайцев.NET"->ProviderNetworkAdapter.canDownload(t)||(archiveLicense(t.licenseUrl)==t.license&&licensed(t.license)&&https(t.uri)&&archiveAudioName(t.uri)&&PublicTrackStream.supports(t)&&WebPlaybackRoute.key(t.source)?.let{WebPlaybackRoute.trusted(t.uri,it)!=null}==true)
  "PisniUA","Музпортал"->PublicMusicCatalog.canSaveLicensed(t)
  "Internet Archive"->archiveLicense(t.licenseUrl)==t.license&&licensed(t.license)&&https(t.uri)&&archiveAudioName(t.uri)&&t.uri.startsWith("https://archive.org/download/")
  else->false
 }
 fun supportedAudio(mime:String,url:String):Boolean{
  val ext=url.substringBefore('?').substringBefore('#').substringAfterLast('.',"").lowercase(java.util.Locale.ROOT)
  val type=mime.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  return ext in setOf("mp3","mp2","ogg","oga","opus","flac","wav","m4a","m4b","aac","adts","webm","mka","mp4","amr","awb","ac3","ec3","eac3","mid","midi","ts","m3u8","mpd")&&type !in setOf("audio/speex","audio/x-speex","text/html","application/json")
 }
 fun webAudioAttachment(name:String,mime:String,disposition:String,length:Long):Boolean{
  val type=mime.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)
  return name.length in 1..200&&archiveAudioName(name)&&(type.startsWith("audio/")||type=="application/octet-stream")&&disposition.trim().startsWith("attachment",true)&&(length<0||length in 1..250L*1024*1024)
 }
 fun archiveAudioName(name:String):Boolean=name.substringBefore('?').substringBefore('#').substringAfterLast('.',"").lowercase(java.util.Locale.ROOT) in setOf("mp3","ogg","oga","opus","flac","wav","m4a","aac","mid","midi","mp2")
 fun archiveLicense(url:String):String?{
  val u=url.trim().lowercase(java.util.Locale.ROOT)
  if(u.matches(Regex("https?://creativecommons\\.org/publicdomain/(zero|mark)/1\\.0/?")))return if(u.contains("/zero/"))"cc0" else "pdm"
  if(!u.matches(Regex("https?://creativecommons\\.org/licenses/(by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/[1-4]\\.[0-9]/?")))return null
  return u.substringAfter("/licenses/").substringBefore('/')
 }
 fun commonsLicense(name:String,url:String):String?{
  val n=name.trim().lowercase(java.util.Locale.ROOT)
  if(n=="public domain")return "pdm"
  if(n.startsWith("cc0"))return "cc0"
  if(!url.startsWith("https://creativecommons.org/licenses/")&&!url.startsWith("http://creativecommons.org/licenses/"))return null
  return url.substringAfter("/licenses/").substringBefore('/').takeIf{licensed(it)}
 }
 fun duration(ms:Long):String {val sec=ms.coerceAtLeast(0)/1000;return "%d:%02d".format(java.util.Locale.ROOT,sec/60,sec%60)}
}
