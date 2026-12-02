package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class SearchFusionTest {
 private fun t(id:String,title:String,artist:String,source:String="Audius")=Track(id,title,artist,"https://example.org/a.mp3",source)
 @Test fun exactMatchesRequireBothArtistAndTitle(){
  val original=t("1","Моя песня","Исполнитель")
  assertTrue(SearchFusion.exact(original,t("2","МОЯ ПЕСНЯ","исполнитель","Jamendo")))
  assertFalse(SearchFusion.exact(original,t("3","Моя песня (remix)","Исполнитель")))
  assertFalse(SearchFusion.exact(original,t("4","Моя песня","Другой")))
 }
 @Test fun rankKeepsDifferentProvidersAndRemovesDuplicateIds(){
  val rows=listOf(t("1","Other","Other"),t("2","Dream","Artist"),t("2","Dream","Artist"),t("3","Dream","Artist","Jamendo"))
  val result=SearchFusion.rank(rows,"Artist Dream")
  assertEquals(listOf("2","3","1"),result.map{it.id})
 }
}
