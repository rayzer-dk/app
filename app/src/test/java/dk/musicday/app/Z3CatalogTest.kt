package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class Z3CatalogTest {
 private val base="https://z3.fm/?sort=views"
 private val song="""<div class="song song-xl"><span class="song-artist">Example Artist</span><a class="song-name" href="/song/123">Example Song</a><span class="song-time">3:20</span><img class="song-img" src="/covers/test.jpg"><audio src="/media/example.mp3"></audio></div>"""
 @Test fun metadataWithoutPermissionIsNotPlayable(){
  val result=Z3Catalog.parse(song+song+"""<a href="?sort=views&page=2">2</a>""",base)
  assertEquals(1,result.entries.size)
  val entry=result.entries.single()
  assertEquals("Example Artist",entry.artist)
  assertEquals("Example Song",entry.title)
  assertEquals("3:20",entry.duration)
  assertEquals("https://z3.fm/covers/test.jpg",entry.artwork)
  assertEquals("",entry.stream)
  assertEquals("https://z3.fm/?sort=views&page=2",result.next)
 }
 @Test fun explicitTrackLicenseAndPublicAudioRequired(){
  val entry=Z3Catalog.parse(song.replace("<audio", """<a rel="license" href="https://creativecommons.org/licenses/by/4.0/">CC BY</a><audio"""),base).entries.single()
  assertEquals("https://z3.fm/media/example.mp3",entry.stream)
  assertEquals("https://creativecommons.org/licenses/by/4.0/",entry.licenseUrl)
 }
 @Test fun thirdPartyLinksAndSearchScopeChangesAreRejected(){
  val html=song+"""<a href="https://evil.example/?sort=views&page=2">2</a><a href="?sort=other&page=2">2</a><a href="?sort=views&page=3">3</a>"""
  assertNull(Z3Catalog.parse(html,base).next)
  val entry=Z3Catalog.parse(song.replace("<audio", """<a rel="license" href="https://creativecommons.org/licenses/by/4.0/">CC BY</a><audio""").replace("/media/example.mp3","https://evil.example/a.mp3"),base).entries.single()
  assertEquals("",entry.stream)
 }
 @Test fun alternateMarkupUsesOnlySingleTrackAndArtist(){
  val html="""<article><a href="/artist/42">Example Artist</a><a href="/song/123">Example Song</a><span>3:20</span></article>"""
  val entry=Z3Catalog.parse(html,base).entries.single()
  assertEquals("Example Artist",entry.artist)
  assertEquals("Example Song",entry.title)
  assertEquals("https://z3.fm/song/123",entry.page)
  assertEquals("3:20",entry.duration)
  assertEquals("",entry.stream)
 }
 @Test fun publicDesktopLinksWithoutDuration(){
  val html="""<section><div><a href="/artist/42">Example Artist</a><a href="/song/123">Example Song</a></div></section>"""
  val row=Z3Catalog.parse(html,base).entries.single()
  assertEquals("Example Artist",row.artist)
  assertEquals("Example Song",row.title)
  assertEquals("https://z3.fm/song/123",row.page)
  assertEquals("",row.duration)
 }
 @Test fun mobileDivWithoutClassicCss(){
  val html="""<div><div><img alt="Example Artist — Example Song" src="/covers/a.jpg"></div><div>Example Song Example Artist</div><span>3:20</span></div>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Artist",row.artist)
  assertEquals("Example Song",row.title)
  assertEquals("",row.stream)
 }
 @Test fun mobileMetadataInPublicLinkAttributes(){
  val html="""<div class="row"><a href="/song/123" title="Example Song"></a><a href="/artist/42" aria-label="Example Artist"></a><span>3:20</span></div>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Artist",row.artist)
  assertEquals("Example Song",row.title)
  assertEquals("https://m.z3.fm/song/123",row.page)
 }
 @Test fun mobileEmptyLinksWithNamedMetadata(){
  val html="""<div class="row"><a href="/song/123"></a><a href="/artist/42"></a><span class="track-title">Example Song</span><span class="track-artist">Example Artist</span><span>3:20</span></div>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Artist",row.artist)
  assertEquals("Example Song",row.title)
 }
 @Test fun mobileTracksItemUsesExplicitLabels(){
  val html="""<li class="tracks-item"><div class="tracks-description"><a href="/song/123"></a><a href="/artist/42"></a><span class="tracks-name">Example Song</span><span class="tracks-author">Example Artist</span></div></li>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Song",row.title)
  assertEquals("Example Artist",row.artist)
  assertEquals("https://m.z3.fm/song/123",row.page)
  assertEquals("",row.stream)
 }
 @Test fun nestedArtistIsNotRepeatedInTitle(){
  val html="""<li class="tracks-item"><div class="tracks-description"><a href="/song/123">Example Song <span>Example Artist</span></a><a href="/artist/42">Example Artist</a></div></li>"""
  val row=Z3Catalog.parse(html,"https://m.z3.fm/").entries.single()
  assertEquals("Example Song",row.title)
  assertEquals("Example Artist",row.artist)
 }
 @Test fun invalidLayoutIsNotSilentlyEmpty(){
  try{Z3Catalog.parse("<html><body>Unrelated page</body></html>",base);fail("Expected changed layout error")}catch(_:java.io.IOException){}
  assertTrue(Z3Catalog.parse("<p>Ничего не найдено</p>",base).entries.isEmpty())
 }
 @Test fun searchUsesEncodedQueryAndNewMode(){
  assertTrue(Z3Catalog.initial("A & B","all").contains("keywords=A%20%26%20B"))
  assertEquals("https://z3.fm/new",Z3Catalog.initial("","new"))
 }

 @Test fun exactSongLinkSurvivesEarlierCatalogOnlyDuplicate(){
  val listOnly=song.replace("href=\"/song/123\"","href=\"/\"")
  val exact="""<article><a href="/artist/42">Example Artist</a><a href="/song/123">Example Song</a><span>3:20</span></article>"""
  val row=Z3Catalog.parse(listOnly+exact,base).entries.single()
  assertEquals("https://z3.fm/song/123",row.page)
 }

 @Test fun exactLookupRejectsAmbiguousAndDifferentRecordings(){
  val t=Track("z3:sample","Example Song","Example Artist","","Z3.FM",sourcePage=base)
  val one=Z3Entry("one",t.title,t.artist,"3:20","https://z3.fm/song/123")
  assertEquals(one.page,Z3Catalog.exactPage(t,listOf(one,one.copy(page="https://m.z3.fm/song/123/"))))
  assertNull(Z3Catalog.exactPage(t,listOf(one,one.copy(page="https://z3.fm/song/456"))))
  assertNull(Z3Catalog.exactPage(t,listOf(one.copy(title="Different"))))
  assertNull(Z3Catalog.exactPage(t,Z3Catalog.parse(song+song.replace("/song/123","/song/456"),base).entries))
 }

 @Test fun publicDataPlayIdPreservesRecordingIdentityWithoutGrantingAudio(){
  val row="""<div class="song song-xl" data-play="123"><span class="song-artist">Example Artist</span><span class="song-name">Example Song</span><span class="song-time">3:20</span></div>"""
  val selected=Z3Catalog.parse(row,base).entries.single()
  assertEquals("https://z3.fm/song/123",selected.page)
  assertEquals("",selected.stream)
  assertEquals(base,Z3Catalog.parse(row.replace("data-play=\"123\"","data-play=\"bad\""),base).entries.single().page)
  assertEquals(base,Z3Catalog.parse("<section hidden>"+row+"</section>",base).entries.single().page)
 }

 @Test fun lazySearchArtworkTakesPrecedenceOverPlaceholder(){
  val search="https://z3.fm/mp3/search?keywords=Example"
  val html=song.replace("src=\"/covers/test.jpg\"","src=\"/covers/placeholder.jpg\" data-src=\"/covers/real.jpg\"")
  assertEquals("https://z3.fm/covers/real.jpg",Z3Catalog.parse(html,search).entries.single().artwork)
 }
 @Test fun duplicateWithoutCoverRetainsCoverFromSameRecording(){
  val blank=song.replace("<img class=\"song-img\" src=\"/covers/test.jpg\">","")
  assertEquals("https://z3.fm/covers/test.jpg",Z3Catalog.parse(blank+song,base).entries.single().artwork)
 }
 @Test fun artistSearchReusesCatalogCoverButNotAnotherRecording(){
  val original=Track("z3:artwork-regression","Example Song","Example Artist","","Z3.FM","https://z3.fm/covers/test.jpg",sourcePage="https://z3.fm/song/123",durationLabel="3:20")
  val filtered=original.copy(artwork="",sourcePage="https://m.z3.fm/song/123")
  Z3Catalog.reuseArtwork(listOf(original))
  assertEquals(original.artwork,Z3Catalog.reuseArtwork(listOf(filtered)).single().artwork)
  assertEquals(original.artwork,filtered.withLibraryState(original).artwork)
  assertEquals("",Z3Catalog.reuseArtwork(listOf(filtered.copy(sourcePage="https://z3.fm/song/999"))).single().artwork)
  assertEquals("",filtered.copy(source="UKRtone").withLibraryState(original).artwork)
 }

 @Test fun missingNewReleaseCoverUsesOnlyMatchingRecording(){
  val t=Track("z3:genre-test","Example Song","Example Artist","","Z3.FM",sourcePage="https://z3.fm/song/123",durationLabel="3:20")
  val correct=Z3Entry("z3:test","Example Song","Example Artist","3:20","https://m.z3.fm/song/123",artwork="https://z3.fm/covers/real.jpg")
  val wrong=correct.copy(page="https://z3.fm/song/999",artwork="https://z3.fm/covers/wrong.jpg")
  assertEquals(correct.artwork,Z3Catalog.coverFor(t,listOf(wrong,correct)))
  assertEquals("",Z3Catalog.coverFor(t,listOf(wrong)))
  assertEquals("",Z3Catalog.coverFor(t.copy(sourcePage="https://z3.fm/new"),listOf(correct,wrong)))
 }
 @Test fun newReleaseLazyArtworkIsParsed(){
  val html=song.replace("src=\"/covers/test.jpg\"","data-original=\"/covers/new.jpg\"")
  assertEquals("https://z3.fm/covers/new.jpg",Z3Catalog.parse(html,"https://z3.fm/new").entries.single().artwork)
 }

 @Test fun lazyCoverStylesAndSrcsetAreRecognized(){
  val img="<img class=\"song-img\" src=\"/images/default.png\" data-srcset=\"//img.z3.fm/covers/one.webp 1x, //img.z3.fm/covers/two.webp 2x\">"
  val html=song.replace("<img class=\"song-img\" src=\"/covers/test.jpg\">",img)
  assertEquals("https://img.z3.fm/covers/one.webp",Z3Catalog.parse(html,base).entries.single().artwork)
  val styled=song.replace("<img class=\"song-img\" src=\"/covers/test.jpg\">","<div class=\"song-img\" style=\"background-image:url('/covers/real.jpg')\"></div>")
  assertEquals("https://z3.fm/covers/real.jpg",Z3Catalog.parse(styled,base).entries.single().artwork)
 }
 @Test fun detailPageArtworkDoesNotUseOtherSongCover(){
  val t=Track("z3:detail-test","Example Song","Example Artist","","Z3.FM",sourcePage="https://z3.fm/song/123",durationLabel="3:20")
  val html="""<main><article><h1>Example Artist</h1><h2>Example Song</h2><img class="song-img" data-src="/covers/detail.jpg"></article><section><a href="/song/999"><img src="/covers/wrong.jpg"></a></section></main>"""
  assertEquals("https://z3.fm/covers/detail.jpg",Z3Catalog.detailArtwork(t,html,t.sourcePage))
  assertEquals("",Z3Catalog.detailArtwork(t,html.replace("Example Song","Another song"),t.sourcePage))
  assertEquals("",Z3Catalog.detailArtwork(t,html,"https://z3.fm/song/999"))
  val noCover=html.replace("<img class=\"song-img\" data-src=\"/covers/detail.jpg\">","")
  assertEquals("",Z3Catalog.detailArtwork(t,noCover,t.sourcePage))
 }
 @Test fun placeholderAndFailedCoverDoNotBlockRecovery(){
  assertNull(Z3Catalog.artworkUrl("https://z3.fm/images/default.png"))
  assertNull(Z3Catalog.artworkUrl("https://evil.example/covers/a.jpg"))
  val bad="https://z3.fm/covers/retry-test.jpg"
  assertEquals(bad,Z3Catalog.artworkUrl(bad))
  Z3Catalog.rejectArtwork(bad)
  assertNull(Z3Catalog.artworkUrl(bad))
  val t=Track("z3:failed-test","Song","Artist","","Z3.FM",bad,sourcePage="https://z3.fm/song/1")
  assertEquals("",Z3Catalog.reuseArtwork(listOf(t)).single().artwork)
 }

 @Test fun greyGifIsNotARealCoverAndCanBeRecovered(){
  val html=song.replace("src=\"/covers/test.jpg\"","src=\"/grey.gif\"")
  assertEquals("",Z3Catalog.parse(html,base).entries.single().artwork)
  assertNull(Z3Catalog.artworkUrl("https://z3.fm/grey.gif"))
  assertNull(Z3Catalog.artworkUrl("https://z3.fm/grey.gif?v=1"))
 }
 @Test fun sharedArtworkIndexUsesRecordingIdAcrossDifferentCatalogTitles(){
  val original=Track("z3:index-original","Example Song","Example Artist","","Z3.FM","https://z3.fm/covers/recording.jpg",sourcePage="https://z3.fm/song/901234",durationLabel="3:20")
  val filtered=original.copy(id="z3:index-filter",title="Example Song - Example Artist",artwork="",sourcePage="https://m.z3.fm/song/901234/")
  val rows=Z3Catalog.reuseArtwork(listOf(filtered,original))
  assertEquals(original.artwork,rows.first().artwork)
  assertTrue(Z3Catalog.sameArtworkTrack(filtered,original))
  assertFalse(Z3Catalog.sameArtworkTrack(filtered.copy(sourcePage="https://z3.fm/song/901235"),original))
  assertEquals("",Z3Catalog.reuseArtwork(listOf(filtered.copy(sourcePage="https://z3.fm/song/901235"))).single().artwork)
 }
 @Test fun archiveCoverIsAcceptedOnlyForExactPublicReleasePath(){
  val good="https://coverartarchive.org/release/12345678-1234-1234-1234-123456789abc/front-250"
  assertTrue(Z3ReleaseArtwork.validUrl(good))
  assertEquals(good,Z3Catalog.knownArtwork(good))
  assertFalse(Z3ReleaseArtwork.validUrl(good+"?other=1"))
  assertFalse(Z3ReleaseArtwork.validUrl(good.replace("coverartarchive.org","example.org")))
  val t=Track("z3:archive-regression","Song","Artist","","Z3.FM",good,sourcePage="https://z3.fm/song/901236",durationLabel="3:20")
  Z3Catalog.reuseArtwork(listOf(t))
  assertEquals(good,Z3Catalog.reuseArtwork(listOf(t.copy(artwork=""))).single().artwork)
 }
}
