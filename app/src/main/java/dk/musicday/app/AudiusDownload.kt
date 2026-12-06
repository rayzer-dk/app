package dk.musicday.app

import org.json.JSONObject

/** Only the documented download operation, never the streaming URL. */
internal object AudiusDownload {
 private val validId=Regex("[A-Za-z0-9_-]{1,100}")
 fun url(id:String):String?=id.takeIf{validId.matches(it)}?.let{"https://api.audius.co/v1/tracks/$it/download?app_name=Sonora"}
 fun permitted(row:JSONObject):Boolean{
  val flags=listOf("downloadable","is_downloadable").filter{row.has(it)}
  return flags.isNotEmpty()&&flags.all{row.opt(it)==true}&&
   !row.optBoolean("is_unlisted",false)&&!row.optBoolean("is_delete",false)&&!row.optBoolean("is_scheduled_release",false)&&
   !row.optBoolean("is_download_gated",false)&&row.isNull("download_conditions")&&
   !row.optBoolean("is_stream_gated",false)&&row.isNull("stream_conditions")&&
   (row.isNull("access_authorities")||row.optJSONArray("access_authorities")?.length()==0)&&
   (row.isNull("allowed_api_keys")||row.optJSONArray("allowed_api_keys")?.length()==0)
 }
 fun canSave(t:Track):Boolean{
  if(t.local||t.source!="Audius"||!t.id.startsWith("audius:"))return false
  val expected=url(t.id.removePrefix("audius:"))?:return false
  return t.downloadUrl==expected&&t.sourcePage.startsWith("https://audius.co/")&&t.playbackBasis=="audius-public-download-v1"
 }
}
