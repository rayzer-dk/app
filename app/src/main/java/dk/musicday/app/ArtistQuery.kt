package dk.musicday.app

import java.text.Normalizer
import java.util.Locale

internal object ArtistQuery {
 private val whitespace=Regex("\\s+")
 private val collaborations=Regex("(?i)\\s+(?:feat\\.?|ft\\.?|featuring|with|&|x)\\s+|,\\s*")
 fun display(raw:String):String=Normalizer.normalize(raw.trim(),Normalizer.Form.NFC).replace(whitespace," ").take(120).trim()
 fun matches(expected:String,credit:String):Boolean {
  val target=display(expected).lowercase(Locale.ROOT)
  if(target.isBlank())return false
  if(display(credit).lowercase(Locale.ROOT)==target)return true
  return credit.split(collaborations).any{display(it).lowercase(Locale.ROOT)==target}
 }
 fun provider(source:String):String?=when(source.trim().lowercase(Locale.ROOT)){
  "easy apps"->"easyapps"
  "z3.fm"->"z3"
  "зайцев.net"->"zaycev"
  "ukrtone"->"ukrtone"
  "audius"->"audius"
  "soundcloud"->"soundcloud"
  "openverse"->"openverse"
  "jamendo"->"jamendo"
  "wikimedia commons","commons"->"commons"
  "internet archive"->"archive"
  "pisniua"->"pisniua"
  "музпортал"->"muzportal"
  else->null
 }
}
