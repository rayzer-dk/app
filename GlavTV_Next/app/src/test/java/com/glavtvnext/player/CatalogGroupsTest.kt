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
