package dk.musicday.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class Z3PublishedAudioTest {
 private val song=Track("z3:123456","Song","Artist","","Z3.FM",sourcePage="https://m.z3.fm/song/123456")
 private val mobile="""<a class="song-control-play" data-id="123456" data-artist="Artist" data-title="Song" data-url="/download/123456">Слушать</a>"""
 private val desktop="""<main><h1>Artist</h1><h2>Song</h2><span id="SongView" class="song-play" itemprop="audio" data-sid="123456" data-url="/download/123456">Слушать</span></main>"""
 @Test fun recognizesExactPublicPlayControlButDoesNotGrantPlaybackOrDownloadBeforeProbe(){
  for(markup in listOf(mobile,desktop)){
   val r=PublicTrackStream.inspect(song,markup,song.sourcePage)
   assertEquals("PUBLIC_Z3_PLAY_HANDLER",r.reason)
   assertEquals("https://m.z3.fm/download/123456?play=on",r.z3Play.toString())
   assertNull(r.track)
  }
  for(markup in listOf(mobile+mobile,mobile.replace("Artist","Other"),mobile.replace("Song","Other"),
   mobile.replace("song-control-play","song-control-download"),"<section hidden>"+mobile+"</section>",
   mobile.replace("/download/123456","/download/789"),mobile.replace("/download/123456","https://invalid.example/download/123456"),
   mobile.replace("/download/123456","/download/123456?session=example"))){
   assertNull(PublicTrackStream.inspect(song,markup,song.sourcePage).z3Play)
  }
 }
 @Test fun redirectsStayWithExactHandlerOrPublishedHttpsCdn(){
  val start="https://z3.fm/download/123456".toHttpUrl()
  assertNotNull(Z3PublishedAudio.atRedirect(start,"https://m.z3.fm/download/123456","123456"))
  assertNotNull(Z3PublishedAudio.atRedirect(start,"https://dll.z3.fm/media/track.mp3","123456"))
  for(location in listOf("/download/789","http://dll.z3.fm/a.mp3","https://example.net/a.mp3",
   "https://dll.z3.fm:8443/a.mp3","https://dll.z3.fm/a.html","https://user@dll.z3.fm/a.mp3"))
   assertNull(Z3PublishedAudio.atRedirect(start,location,"123456"))
 }
 @Test fun htmlErrorBodyNeverPassesAsAudio(){
  val id3=ByteArray(12).apply{this[0]=73;this[1]=68;this[2]=51}
  assertTrue(Z3PublishedAudio.mp3Header("audio/mpeg",id3))
  assertFalse(Z3PublishedAudio.mp3Header("text/html",id3))
  assertFalse(Z3PublishedAudio.mp3Header("audio/mpeg","<html>sorry</html>".toByteArray()))
  assertTrue(Z3PublishedAudio.mp3Header("audio/mpeg",byteArrayOf(255.toByte(),251.toByte(),144.toByte(),0)))
 }
 @Test fun tlsReportDistinguishesCertificateReasonWithoutIncludingRequest() {
  val tls=javax.net.ssl.SSLHandshakeException("https://dll.z3.fm/test?session=synthetic")
  tls.initCause(java.security.cert.CertPathValidatorException("invalid",null,null,-1,
   java.security.cert.CertPathValidatorException.BasicReason.EXPIRED))
  val diagnostic=Z3PublishedAudio.SecureConnectionFailure("audio","dll.z3.fm",tls).diagnostic()
  assertTrue(diagnostic.startsWith("audio dll.z3.fm:"))
  assertTrue(diagnostic.contains("EXPIRED"))
  assertFalse(diagnostic.contains("session"))
 }

 @Test fun onlyPublicPlayModeIsAccepted(){
  assertNotNull(Z3PublishedAudio.route("https://z3.fm/download/123456?play=on"))
  assertNull(Z3PublishedAudio.route("https://z3.fm/download/123456?play=off"))
  assertNull(Z3PublishedAudio.route("https://z3.fm/download/123456?play=on&session=x"))
  assertNull(Z3PublishedAudio.route("https://z3.fm/download/123456?play=on&play=on"))
 }

 @Test fun downloadRequiresAnExplicitVisibleControlForTheExactSong(){
  val html="""<main><h1>Artist</h1><h2>Song</h2><button data-url="/download/123456">Скачать</button></main>"""
  fun inspect(markup:String)=Z3PublishedAudio.publishedDownload(song,org.jsoup.Jsoup.parse(markup,song.sourcePage))
  assertEquals("https://m.z3.fm/download/123456",inspect(html).toString())
  for(markup in listOf(html.replace("Скачать","Слушать"),html.replace("123456","789"),
   html.replace("Artist","Other"),html.replace("<button","<button hidden"),
   html.replace("123456","123456?play=on"),html.replace("/download/123456","https://else.example/download/123456"))){
   assertNull(inspect(markup))
  }
  assertNull(inspect(desktop))
 }

 @Test fun downloadControlCanUsePublicMobileRecordingIdentity(){
  val control="""<button data-id="123456" title="Скачать"></button>"""
  val html="<section>"+mobile+control+"</section>"
  fun inspect(markup:String)=Z3PublishedAudio.publishedDownload(song,org.jsoup.Jsoup.parse(markup,song.sourcePage))
  assertEquals("https://m.z3.fm/download/123456",inspect(html).toString())
  assertNull(inspect(html.replace("button data-id=\"123456\"","button data-id=\"999\"")))
  assertNull(inspect(html.replace("title=\"Скачать\"","title=\"Слушать\"")))
  assertNull(inspect(html.replace("<button","<button hidden")))
  assertNull(inspect(html.replace("<button","<button data-url=\"/download/123456?play=on\"")))
  assertNull(inspect("<section>"+mobile+"</section>"))
 }
 @Test fun desktopDownloadControlsMayBeInSiblingWrappers(){
  val markup="""<main><header><h1>Artist</h1><h2>Song</h2></header><div><i data-href="/download/123456" title="Скачать"></i></div></main>"""
  assertEquals("https://m.z3.fm/download/123456",Z3PublishedAudio.publishedDownload(song,org.jsoup.Jsoup.parse(markup,song.sourcePage)).toString())
 }

 @Test fun unlinkedDownloadButtonRequiresVerifiedExactPublicPlayerAndNoOtherRecording(){
  val control="""<button title="Скачать"></button>"""
  val html="<section>"+desktop+control+"</section>"
  fun inspect(markup:String)=Z3PublishedAudio.publishedDownload(song,org.jsoup.Jsoup.parse(markup,song.sourcePage))
  assertEquals("https://m.z3.fm/download/123456",inspect(html).toString())
  assertNull(inspect(html.replace("song-play","not-a-player")))
  assertNull(inspect(html.replace("title=\"Скачать\"","title=\"Слушать\"")))
  assertNull(inspect(html.replace(control,control+"""<a href="/song/999">Another recording</a>""")))
  assertNull(inspect(html.replace("<button","<button data-url=\"/download/999\"")))
 }

 @Test fun originalPublicDownloadIsDistinctFromPlaybackAndRequiresExactRecording(){
  fun doc(markup:String)=org.jsoup.Jsoup.parse(markup,song.sourcePage)
  val download=Z3PublishedAudio.originalDownload(song,doc(mobile))!!
  assertEquals("https://m.z3.fm//download/123456",download.toString())
  assertNull(Z3PublishedAudio.route(download.toString()))
  assertNull(Z3PublishedAudio.originalDownload(song,doc(mobile.replace("Artist","Another"))))
  assertNull(Z3PublishedAudio.originalDownload(song,doc(mobile+"""<button disabled title="Скачать"></button>""")))
  assertNull(Z3PublishedAudio.downloadRedirect(download,"/download/999","123456"))
  assertNull(Z3PublishedAudio.downloadRedirect(download,"/download/123456?play=on","123456"))
  assertNotNull(Z3PublishedAudio.downloadRedirect(download,"/download/123456","123456"))
  assertTrue(Z3PublishedAudio.attachment("attachment; filename=track.mp3"))
  assertFalse(Z3PublishedAudio.attachment("inline; filename=track.mp3"))
  assertFalse(Z3PublishedAudio.attachment(null))
 }

 @Test fun legacyDownloadMimeRequiresAttachmentAndMp3Bytes(){
  val mp3=byteArrayOf(255.toByte(),251.toByte(),144.toByte(),0)
  val html="<html>error</html>".toByteArray()
  for(type in listOf("application/force-download","application/download","application/x-download","binary/octet-stream","audio/mpeg3","")){
   assertTrue(Z3PublishedAudio.downloadMp3Header(type,"attachment; filename=test.mp3",mp3))
   assertFalse(Z3PublishedAudio.downloadMp3Header(type,null,mp3))
   assertFalse(Z3PublishedAudio.downloadMp3Header(type,"attachment",html))
  }
  assertFalse(Z3PublishedAudio.downloadMp3Header("text/html","attachment",mp3))
  assertFalse(Z3PublishedAudio.downloadMp3Header("application/json","attachment",mp3))
  assertTrue(Z3PublishedAudio.downloadFailure("text/html",null,html).contains("HTML, MARKUP, attachment=false"))
 }
}
