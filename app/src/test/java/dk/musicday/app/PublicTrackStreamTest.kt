package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class PublicTrackStreamTest {
 private val z3=Track("z3:test","Song","Artist","","Z3.FM",sourcePage="https://z3.fm/song/123")
 private val zaycev=Track("zaycev:test","Song","Artist","","Зайцев.NET",sourcePage="https://zaycev.net/pages/123/12345.shtml")
 private fun html(host:String,license:Boolean=true,title:String="Song"):String{
  val link=if(license)"""<a rel="license" href="https://creativecommons.org/licenses/by/4.0/">CC BY</a>""" else ""
  return """<div itemscope itemtype="https://schema.org/MusicRecording"><span itemprop="name">$title</span><span itemprop="byArtist">Artist</span>$link<audio src="https://$host/song.mp3"></audio></div>"""
 }
 @Test fun resolvesExplicitTrackScopedAudio(){
  for(t in listOf(z3,zaycev)){
   val host=PublicTrackStream.page(t)!!.host
   val resolved=PublicTrackStream.parse(t,html(host),t.sourcePage)!!
   assertEquals("https://$host/song.mp3",resolved.uri)
   assertEquals("by",resolved.license)
   assertTrue(Rules.playable(resolved))
   assertTrue(Rules.canSave(resolved))
   assertFalse(Rules.canSave(resolved.copy(licenseUrl="")))
   assertFalse(Rules.canSave(resolved.copy(uri="https://evil.example/song.mp3")))
  }
 }
 @Test fun rejectsUnlicensedAndUnrelatedAudio(){
  assertNull(PublicTrackStream.parse(z3,html("z3.fm",false),z3.sourcePage))
  assertNull(PublicTrackStream.parse(z3,html("z3.fm",true,"Other"),z3.sourcePage))
  assertNull(PublicTrackStream.parse(z3,html("example.org"),z3.sourcePage))
  assertNull(PublicTrackStream.parse(z3,html("z3.fm"),"https://z3.fm/song/999"))
  assertNull(PublicTrackStream.parse(z3,"""<a rel="license" href="https://creativecommons.org/licenses/by/4.0/">CC</a>"""+html("z3.fm",false),z3.sourcePage))
 }
 @Test fun identifiesWhyNativeAudioIsUnavailable(){
  assertEquals("NO_HTML_AUDIO_SOURCE",PublicTrackStream.inspect(z3,"<h1>Song</h1>",z3.sourcePage).reason)
  assertEquals("NO_TRACK_METADATA_SCOPE",PublicTrackStream.inspect(z3,"<audio src='/song.mp3'></audio>",z3.sourcePage).reason)
  assertEquals("TRACK_METADATA_MISMATCH",PublicTrackStream.inspect(z3,html("z3.fm",true,"Other"),z3.sourcePage).reason)
  assertEquals("NO_CONFIRMED_NATIVE_PERMISSION",PublicTrackStream.inspect(z3,html("z3.fm",false),z3.sourcePage).reason)
  assertEquals("NO_SUPPORTED_SAME_PROVIDER_AUDIO",PublicTrackStream.inspect(z3,html("example.org"),z3.sourcePage).reason)
  assertEquals("AVAILABLE",PublicTrackStream.inspect(z3,html("z3.fm"),z3.sourcePage).reason)
 }
 @Test fun rejectsUnexpectedPages(){
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://z3.fm/")))
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://example.org/song/123")))
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://z3.fm/song/123?token=x")))
 }
}
