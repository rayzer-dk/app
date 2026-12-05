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
 @Test fun publicListeningLinksAreNotDownloadLicenses(){
  for(t in listOf(z3,zaycev)){
   val host=PublicTrackStream.page(t)!!.host
   val link="""<a href="https://$host/song.mp3">Слушать</a>"""
   val page="""<div itemscope itemtype="https://schema.org/MusicRecording"><span itemprop="name">Song</span><span itemprop="byArtist">Artist</span>$link</div>"""
   val resolved=PublicTrackStream.parse(t,page,t.sourcePage)!!
   assertTrue(Rules.playable(resolved))
   assertFalse(Rules.canSave(resolved))
   assertEquals("",resolved.licenseUrl)
   assertNull(PublicTrackStream.parse(t,page.replace("Слушать","Скачать"),t.sourcePage))
   assertNull(PublicTrackStream.parse(t,page.replace("/song.mp3","/song.mp3?token=test"),t.sourcePage))
   assertNull(PublicTrackStream.parse(t,page.replace("https://$host/","https://example.org/"),t.sourcePage))
   assertNull(PublicTrackStream.parse(t,page.replace(">Song<",">Different<"),t.sourcePage))
   assertNull(PublicTrackStream.parse(t,page.replace("<a href=","<a hidden href="),t.sourcePage))
   assertFalse(Rules.playable(resolved.copy(uri="https://example.org/song.mp3")))
   assertFalse(Rules.playable(resolved.copy(playbackBasis="")))
  }
 }
 @Test fun headingLinkMustBelongToExactTrack(){
  val page="""<main><section><h1>Artist</h1><h2>Song</h2><a href="/music/record.mp3">Слушать</a></section></main>"""
  assertTrue(Rules.playable(PublicTrackStream.parse(z3,page,z3.sourcePage)!!))
  assertNull(PublicTrackStream.parse(z3,page.replace("<h2>Song</h2>","<h2>Other</h2>"),z3.sourcePage))
  assertNull(PublicTrackStream.parse(z3,page.replace("</section>","<a href='/song/999'>Other song</a></section>"),z3.sourcePage))
 }
 @Test fun rejectsUnexpectedPages(){
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://z3.fm/")))
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://example.org/song/123")))
  assertFalse(PublicTrackStream.supports(z3.copy(sourcePage="https://z3.fm/song/123?token=x")))
 }

 @Test fun visibleExactTrackControlsAllowPublicListeningButNotDownload(){
  val markup="""<div itemscope itemtype="https://schema.org/MusicRecording"><span itemprop="name">Song</span><span itemprop="byArtist">Artist</span><audio controls src="https://zaycev.net/public/song.mp3"></audio></div>"""
  val row=PublicTrackStream.parse(zaycev,markup,zaycev.sourcePage)!!
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio controls hidden"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio controls data-preview"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("/song.mp3","/song.mp3?token=x"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace(">Song<",">Different<"),zaycev.sourcePage))
 }
 @Test fun missingPrivateApiDoesNotPreventExplicitPublicZaycevPlayback(){
  val public=PublicTrackStream.parse(zaycev,html("zaycev.net"),zaycev.sourcePage)!!
  val result=ProviderNetworkAdapter.publicPlayback(zaycev){PublicTrackStream.Inspection(public,"AVAILABLE")}
  assertTrue(Rules.playable(result.track!!))
  assertEquals("",result.track!!.downloadUrl)
  val denied=ProviderNetworkAdapter.publicPlayback(zaycev){PublicTrackStream.Inspection(null,"NO_HTML_AUDIO_SOURCE",2,3,4)}
  assertEquals("PROVIDER_ACCESS_REQUIRED",denied.reason)
  assertEquals(4,denied.audioSources)
 }
 @Test fun alternateZ3PagePreservesExactRecordingAndFailsClosedOnAccessDenial(){
  val visited=mutableListOf<String>()
  val playable=PublicTrackStream.parse(z3,html("z3.fm"),z3.sourcePage)!!
  val result=PublicTrackStream.resolvePublicPages(z3){track,url->
   assertEquals(z3,track)
   assertEquals("/song/123",url.encodedPath)
   visited.add(url.host)
   if(visited.size==1)throw Z3PublishedAudio.SecureConnectionFailure("audio","dll.z3.fm",javax.net.ssl.SSLHandshakeException("fixture"))
   PublicTrackStream.Inspection(playable,"AVAILABLE")
  }
  assertEquals(listOf("z3.fm","m.z3.fm"),visited)
  assertEquals(playable,result.track)
  visited.clear()
  try{
   PublicTrackStream.resolvePublicPages(z3){_,url->visited.add(url.host);throw CatalogHttp(403,0)}
   fail("HTTP refusal cannot trigger alternate request")
  }catch(e:CatalogHttp){assertEquals(403,e.code)}
  assertEquals(listOf("z3.fm"),visited)
 }

 @Test fun zaycevPublicHeadingAllowsOnlyExactVisibleAudio(){
  val markup="""<main><section><h1>Artist - Song</h1><h2>Исполнитель: Artist</h2><audio controls src="/public/song.mp3"></audio></section></main>"""
  val row=PublicTrackStream.parse(zaycev,markup,zaycev.sourcePage)!!
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("Artist - Song","Artist - Other"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("Исполнитель: Artist","Исполнитель: Other"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio controls hidden"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio controls data-preview"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("</section>","<a href='/pages/123/999.shtml'>Other</a></section>"),zaycev.sourcePage))
 }
 @Test fun z3ExactHeadingSupportsStandardVisiblePlayer(){
  val markup="""<main><section><h1>Artist</h1><h2>Song</h2><audio controls src="/music/record.mp3"></audio></section></main>"""
  assertTrue(Rules.playable(PublicTrackStream.parse(z3,markup,z3.sourcePage)!!))
  assertNull(PublicTrackStream.parse(z3,markup.replace("audio controls","audio controls data-preview"),z3.sourcePage))
 }

 @Test fun zaycevPublicCdnRequiresExactVisibleListeningControl(){
  val markup="""<main><section><h1>Artist - Song</h1><h2>Исполнитель: Artist</h2><audio controls src="https://cdndl.zaycev.net/public/song.mp3"></audio></section></main>"""
  val row=PublicTrackStream.parse(zaycev,markup,zaycev.sourcePage)!!
  assertTrue(Rules.playable(row))
  assertFalse(Rules.canSave(row))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("cdndl.zaycev.net","cdndl.zaycev.net.example.org"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("song.mp3","song.mp3?token=example"),zaycev.sourcePage))
  assertNull(PublicTrackStream.parse(zaycev,markup.replace("audio controls","audio"),zaycev.sourcePage))
 }
}
