package dk.musicday.app

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Network acceptance checks use the production HTTP adapters, not synthetic fixtures.
 * Run only in the explicitly enabled release gate. No audio or credentials are fetched. */
class LiveCatalogAcceptanceTest {
 @Before fun enabled(){assumeTrue("Live network checks are enabled only by CI",System.getenv("MUSICDAY_LIVE_CATALOG")=="1")}
 @Test fun z3PopularAndNextPage(){
  val first=Z3Catalog.load("","all",null)
  assertTrue("Z3 first page has fewer than 5 real tracks",first.entries.size>=5)
  assertTrue(first.entries.all{it.title.isNotBlank()&&it.artist.isNotBlank()})
  assertEquals(first.entries.size,first.entries.map{it.id}.distinct().size)
  assertNotNull("Z3 first page has no public next page",first.next)
  val second=Z3Catalog.load("","all",first.next)
  val ids=first.entries.map{it.id}.toSet()
  assertTrue("Z3 second page repeats first page or is empty",second.entries.count{it.id !in ids}>=5)
 }
 @Test fun z3NewAndSearch(){
  val latest=Z3Catalog.load("","new",null)
  assertTrue("Z3 new releases empty",latest.entries.size>=5)
  val term=latest.entries.first().artist.take(120)
  val search=Z3Catalog.load(term,"all",null)
  assertTrue("Z3 search failed for an artist from its own catalog",search.entries.any{it.artist.contains(term,true)})
 }

 @Test fun z3ArtworkCoverageAcrossRealCatalogs(){
  fun tracks(page:Z3Page)=page.entries.map{e->Track(e.id,e.title,e.artist,"","Z3.FM",e.artwork,sourcePage=e.page,durationLabel=e.duration)}
  val main=tracks(Z3Catalog.load("","all",null))
  val fresh=tracks(Z3Catalog.load("","new",null))
  val filter=tracks(Z3Catalog.load("Kolibri & Zlata Ko","all",null))
  Z3Catalog.reuseArtwork(main)
  val newRows=Z3Catalog.reuseArtwork(fresh)
  val filteredRows=Z3Catalog.reuseArtwork(filter)
  for((label,rows) in listOf("popular" to main,"new" to newRows,"artist" to filteredRows)){
   val ready=rows.count{Z3Catalog.knownArtwork(it.artwork)!=null}
   val resolved=rows.filter{Z3Catalog.knownArtwork(it.artwork)==null}.take(2).count{row->runCatching{Z3Catalog.resolveArtwork(row).isNotBlank()}.getOrDefault(false)}
   println("Z3 artwork "+label+": rows="+rows.size+", indexed="+ready+", sampleRecovered="+resolved)
  }
  assertTrue("Real Z3 popular page must contain genuine artwork URLs",main.any{Z3Catalog.artworkUrl(it.artwork)!=null})
  assertTrue("Real Z3 new releases must be present",fresh.isNotEmpty())
  assertTrue("Real artist search must return tracks",filter.isNotEmpty())
 }
 @Test fun zaycevPopularAndNextPage(){
  val first=PublicMusicCatalog.load("zaycev","","all",null)
  assertTrue("Zaycev popular first page empty",first.tracks.size>=5)
  assertTrue(first.tracks.all{it.title.isNotBlank()&&it.artist.isNotBlank()})
  assertEquals(first.tracks.size,first.tracks.map{it.id}.distinct().size)
  assertNotNull("Zaycev first page has no next page",first.next)
  val second=PublicMusicCatalog.load("zaycev","","all",first.next)
  val ids=first.tracks.map{it.id}.toSet()
  assertTrue("Zaycev second page repeats first page or is empty",second.tracks.count{it.id !in ids}>=5)
 }
 @Test fun zaycevNewReleases(){
  val latest=PublicMusicCatalog.load("zaycev","","new",null)
  assertTrue("Zaycev new releases empty",latest.tracks.size>=5)
 }
}
