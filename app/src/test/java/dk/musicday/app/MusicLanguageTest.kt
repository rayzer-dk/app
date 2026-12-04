package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class MusicLanguageTest {
 @org.junit.Test fun ukrainianOnlySourceDoesNotInheritRussianFilter(){
  org.junit.Assert.assertEquals("uk",MusicLanguage.forProvider("ukrtone","ru"))
  org.junit.Assert.assertEquals("all",MusicLanguage.forProvider("ukrtone","all"))
  org.junit.Assert.assertEquals("ru",MusicLanguage.forProvider("easyapps","ru"))
  org.junit.Assert.assertFalse(MusicLanguage.optionsFor("ukrtone").any{it.first=="ru"})
 }
 @Test fun distinguishesOnlyReasonablySpecificTitleSignals(){
  assertEquals("uk",MusicLanguage.classify("Дай же мені цей ритм"))
  assertEquals("uk",MusicLanguage.classify("Вчора у коханого"))
  assertEquals("ru",MusicLanguage.classify("Белые розы"))
  assertEquals("ru",MusicLanguage.classify("Синие глаза"))
  assertNull(MusicLanguage.classify("My Life My Rules"))
  assertNull(MusicLanguage.classify("Кино"))
  assertNull(MusicLanguage.classify("Любовь і кохання"))
 }
 @Test fun filtersWithoutChangingSourceOrCursor(){
  val ua=Track("z3:1","Тобі пасує",uri="",source="Z3.FM")
  val ru=Track("z3:2","Белые розы",uri="",source="Z3.FM")
  val unknown=Track("z3:3","One Life",uri="",source="Z3.FM")
  val page=CatalogResult(listOf(ua,ru,unknown),provider="z3",next="page2")
  assertEquals(listOf(ua),MusicLanguage.apply(page,"uk").rows)
  assertEquals(listOf(ru),MusicLanguage.apply(page,"ru").rows)
  assertEquals("page2",MusicLanguage.apply(page,"uk").next)
  assertEquals("z3",MusicLanguage.apply(page,"ru").provider)
  assertEquals(page,MusicLanguage.apply(page,"all"))
  assertEquals(page,MusicLanguage.apply(page,"invalid"))
 }
}
