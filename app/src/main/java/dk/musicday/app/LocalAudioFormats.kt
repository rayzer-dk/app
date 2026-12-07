package dk.musicday.app

import android.content.Context
import android.net.Uri
import android.media.MediaExtractor
import java.util.Locale

/** Local import detection is separate from network download permission and verification.
 * Some formats accepted by Media3 cannot be inspected by MediaMetadataRetriever. */
internal object LocalAudioFormats{
 fun recognized(c:Context,uri:Uri,name:String):Boolean{
  if(uri.scheme !in setOf("content","file"))return false
  val ext=name.substringAfterLast('.', "").lowercase(Locale.ROOT)
  if(ext !in setOf("mp3","mp2","mp1","wav","flac","ogg","oga","opus","m4a","m4b","m4r","mp4","aac","adts","3gp","3gpp","3g2","amr","awb","alac","mka","webm","ac3","ec3","eac3","dts","mid","midi","smf"))return false
  val extractor=MediaExtractor()
  try{
   extractor.setDataSource(c,uri,null)
   if((0 until extractor.trackCount).any{extractor.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/")==true})return true
  }catch(_:Exception){}finally{runCatching{extractor.release()}}
  val header=runCatching{c.contentResolver.openInputStream(uri)?.use{input->
   val b=ByteArray(32);var n=0
   while(n<b.size){val k=input.read(b,n,b.size-n);if(k<=0)break;n+=k}
   b.copyOf(n)
  }}.getOrNull()?:return false
  fun starts(s:String)=header.size>=s.length&&header.copyOfRange(0,s.length).contentEquals(s.toByteArray(Charsets.US_ASCII))
  return when(ext){
   "mid","midi","smf"->header.size>=14&&starts("MThd")&&header[4].toInt()==0&&header[5].toInt()==0&&header[6].toInt()==0&&header[7].toInt()==6
   "amr"->starts("#!AMR\n")
   "awb"->starts("#!AMR-WB\n")
   "m4a","m4b","m4r","alac"->header.size>=12&&String(header,4,4,Charsets.US_ASCII)=="ftyp"
   else->false
  }
 }
}
