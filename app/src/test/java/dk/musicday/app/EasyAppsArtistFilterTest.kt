package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class EasyAppsArtistFilterTest {
 private fun track(id:String,artist:String,title:String="Береги себя")=Track(id,title,artist,"","Easy Apps",sourcePage="https://labs.easyapps.kz/apps/z3/")

 @Test fun mixedScriptArtistKeepsSelectedTrackAndRejectsTitleOnly(){
  val selected=track("easyapps:ru:1","NЮ")
  val another=track("easyapps:ru:2","NЮ","Другой трек")
  val ukrainian=track("easyapps:uk:3","NЮ","Песня")
  val unrelated=track("easyapps:ru:4","Другой исполнитель","NЮ")
  val otherProvider=selected.copy(id="z3:1",source="Z3.FM")
  val rows=listOf(selected,another,ukrainian,unrelated,otherProvider,selected)
  assertEquals(listOf(selected,another,ukrainian),EasyAppsCatalog.artistRows(rows,"NЮ","all"))
  assertEquals(listOf(selected,another),EasyAppsCatalog.artistRows(rows,"NЮ","ru"))
  assertEquals(listOf(ukrainian),EasyAppsCatalog.artistRows(rows,"NЮ","uk"))
 }
 @Test fun exactArtistSearchAcceptsCollaborationButNotPrefix(){
  val collaboration=track("easyapps:ru:1","NЮ & Другой")
  val prefix=track("easyapps:ru:2","NЮник")
  assertEquals(listOf(collaboration),EasyAppsCatalog.artistRows(listOf(collaboration,prefix),"NЮ","all"))
 }
 @Test fun searchUsesEncodedArtistAndKeepsRealCatalogEndpoints(){
  val ru=EasyAppsCatalog.requestUrl("ru","all",1,"NЮ")
  assertEquals(listOf("apps","z3","data","searchTracks","NЮ","page","1"),ru.pathSegments)
  val uk=EasyAppsCatalog.requestUrl("uk","new",2,"NЮ")
  assertEquals("/apps/z3/uk/new/page/2",uk.encodedPath)
  val popular=EasyAppsCatalog.requestUrl("ru","popular",2,"")
  assertEquals("/apps/z3/data/popular",popular.encodedPath)
  assertEquals("2",popular.queryParameter("page"))
 }
}
