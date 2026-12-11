package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class CatalogGroupsTest {
 @Test fun realInventoryVisibility(){
  val hidden=catalogGroups(emptyList(),emptyList(),visibleSources(false),false)
  val shown=catalogGroups(emptyList(),emptyList(),visibleSources(true),true)
  assertEquals(6,shown.count{it.ageRestricted})
  assertEquals(hidden.size+6,shown.size)
  assertTrue(hidden.none{it.ageRestricted})
  assertTrue(shown.filter{it.ageRestricted}.none{it.connected})
  assertTrue(shown.any{it.id=="source:domatvnet" && it.television})
  assertEquals(3,sourceGridColumns(350,false))
  assertEquals(6,sourceGridColumns(800,true))
 }
 @Test fun isolatedSearch(){
  val a=Video("a","Кино","https://example.org/a",sourceId="one")
  val b=Video("b","Кино","https://example.org/b",sourceId="two")
  val c=Video("c","Другой","https://example.org/c",sourceId="one",description="Приключения")
  assertEquals(listOf(a),searchCatalog(listOf(a,b,c),"source:one"," кино "))
  assertEquals(listOf(c),searchCatalog(listOf(a,b,c),"source:one","Приключения"))
  assertEquals(listOf(a,b),searchCatalog(listOf(a,b,c),null,"кино"))
 }
 @Test fun preserveIdenticalVideosInIndependentFeeds(){
  val one=Feed("One","https://example.org/1","JSON","one")
  val two=Feed("Two","https://example.org/2","JSON","two")
  val film=Video("same","Film","https://example.org/movie.mp4")
  val first=replaceFeedRows(emptyList(),one,listOf(film))
  val both=replaceFeedRows(first,two,listOf(film))
  assertEquals(2,both.size)
  assertEquals(1,searchCatalog(both,"source:one","").size)
  assertEquals(1,searchCatalog(both,"source:two","").size)
  assertEquals(1,searchCatalog(both,null,"").size)
  assertEquals(both,replaceFeedRows(both,two,emptyList()))
  val replacement=replaceFeedRows(both,one,listOf(film.copy(title="New")))
  assertEquals("New",replacement.first{it.sourceId=="one"}.title)
  assertEquals("Film",replacement.first{it.sourceId=="two"}.title)
 }
 @Test fun duplicateRestrictionSurvivesAcrossFeeds(){
  val one=Video("same","Film","https://example.org/movie.mp4",sourceId="one")
  val two=one.copy(sourceId="two",ageRestricted=true)
  assertTrue(mergeFeedRows(listOf(one,two)).all{it.ageRestricted})
 }
 @Test fun groupsCountsAndRestricted(){
  val feeds=listOf(Feed("One","https://example.org/1","JSON","one"),Feed("One more","https://example.org/2","JSON","one"),Feed("Private","https://example.org/3","JSON","adult",true))
  val v=Video("a","Film","https://example.org/a",sourceId="one")
  val adult=v.copy(id="b",sourceId="adult",ageRestricted=true)
  val sources=listOf(SourceDescriptor("one","One",""),SourceDescriptor("two","Two","Не подключён"),SourceDescriptor("adult","Adult","",true))
  val groups=catalogGroups(feeds,listOf(v,adult),sources,false)
  assertEquals(listOf("source:one","source:two"),groups.map{it.id})
  assertEquals(1,groups.first().count)
  assertTrue(groups.first().connected)
  assertFalse(groups.last().connected)
  assertTrue(catalogGroups(feeds,listOf(v,adult),sources,true).any{it.id=="source:adult"})
 }
}
