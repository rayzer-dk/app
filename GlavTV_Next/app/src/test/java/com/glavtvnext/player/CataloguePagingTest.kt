package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class CataloguePagingTest{
 @Test fun appendPreservesExistingAndDeduplicatesWithinFeed(){
    val feed=ntvFeed
    val a=Video("a","One","https://example.org/a")
    val b=Video("b","Two","https://example.org/b")
    val other=a.copy(sourceId="other",feedId="other")
    val first=replaceFeedRows(listOf(other),feed,listOf(a))
    val all=appendCataloguePage(first,feed,listOf(a,b,b))
    assertEquals(3,all.size)
    assertEquals(listOf("a","b"),all.filter{it.feedId==feed.id}.map{it.id})
    assertEquals(all,appendCataloguePage(all,feed,listOf(b)))
    assertTrue(supportsCataloguePaging(ntvFeed))
    assertTrue(supportsCataloguePaging(firstChannelFeed))
    assertTrue(supportsCataloguePaging(mosfilmFeed))
    assertFalse(supportsCataloguePaging(mosfilmFeed.copy(url="https://example.org/catalog")))
 }
 @Test fun emptyServerPageIsEnd(){
    assertTrue(parseFirstChannelCatalog("""{"data":[]}""",allowEmpty=true).isEmpty())
 }
}
