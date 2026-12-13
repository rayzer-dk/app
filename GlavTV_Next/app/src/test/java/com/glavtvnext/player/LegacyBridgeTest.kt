package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class LegacyBridgeTest{
 private val base="http://127.0.0.1:19090/catalog/"
 @Test fun nestedOriginalMenuAndMedia(){
    val page=parseLegacyPage("""<channel><title>Services</title><template>icon-table</template><pager><current>1</current><pages>4</pages><total>100</total></pager><items><item><title>Studio</title><link>?srv=studio&amp;req=catalog</link><thumbnail>/logo.png</thumbnail><items><item><title>Film</title><enclosures><enclosure type="video/mp4" url="https://example.org/movie.mp4"/></enclosures></item></items></item></items></channel>""",base)
    assertEquals("Services",page.title)
    assertEquals("1 / 4 / 100",page.pagination)
    val node=page.nodes.single()
    assertEquals("http://127.0.0.1:19090/catalog/?srv=studio&req=catalog",node.link)
    assertEquals("http://127.0.0.1:19090/logo.png",node.image)
    assertEquals("https://example.org/movie.mp4",node.children.single().media.single().url)
 }
 @Test fun scopeAndAuth(){
    assertTrue(validLegacyServer(base))
    assertFalse(validLegacyServer("http://example.org/catalog"))
    assertNull(legacyNavigation(base,"https://example.org/page"))
    assertNull(legacyNavigation(base,"http://127.0.0.1:19091/catalog"))
    assertNull(legacyNavigation(base,"?req=saveIniParams"))
    assertNull(legacyNavigation(base,"?token=example"))
    val node=parseLegacyPage("""<channel><item><title>Video</title><enclosure url="https://example.org/a.mp4" type="video/mp4" headers="Cookie,value"/></item></channel>""",base).nodes.single()
    assertTrue(node.media.isEmpty())
 }
 @Test fun originalSearchEndpoint(){
    val p=parseLegacyPage("<channel><title>Catalog</title><searchUrl>/GlavTV/?srv=studio&amp;req=search</searchUrl></channel>",base)
    assertEquals("http://127.0.0.1:19090/GlavTV/?srv=studio&req=search&input=two+words",legacySearchUrl(base,requireNotNull(p.searchUrl),"two words"))
    assertNull(legacySearchUrl(base,"https://other.example/search","test"))
 }
 @Test fun originalPagerAndPosterRatio(){
    val p=parseLegacyPage("<channel><title>Films</title><thumbRatio>2</thumbRatio><pager><current>2</current><pages>5</pages><total>100</total></pager></channel>",base)
    assertEquals(2,p.currentPage)
    assertEquals(5,p.totalPages)
    assertEquals(2,p.thumbnailRatio)
    assertEquals(base+"?srv=studio&req=catalog&genre=drama&page=3",legacyPageUrl(base,base+"?srv=studio&req=catalog&page=2&genre=drama",3))
    assertNull(legacyPageUrl(base,base+"?req=update&srv=studio",3))
    assertNull(legacyPageUrl(base,base+"?srv=studio",3))
 }
 @Test fun serverMessage(){
    assertEquals("Login required",parseLegacyPage("<message><caption>Notice</caption><text>Login required</text></message>",base).message)
 }
 @Test(expected=IllegalArgumentException::class) fun rejectDtd(){parseLegacyPage("""<!DOCTYPE channel [<!ENTITY x SYSTEM "file:///etc/passwd">]><channel>&x;</channel>""",base)}

 @Test fun appendPagesWithoutLosingExistingItems(){
    val one=parseLegacyPage("""<channel><pager><current>1</current><pages>3</pages></pager><items><item><title>A</title><link>?srv=studio&amp;req=a</link></item></items></channel>""",base)
    val two=parseLegacyPage("""<channel><pager><current>2</current><pages>3</pages></pager><items><item><title>A</title><link>?srv=studio&amp;req=a</link></item><item><title>B</title><link>?srv=studio&amp;req=b</link></item></items></channel>""",base)
    val merged=appendLegacyPage(one,two)
    assertEquals(listOf("A","B"),merged.nodes.map{it.title})
    assertEquals(2,merged.currentPage)
    val repeated=appendLegacyPage(merged,two.copy(currentPage=3))
    assertEquals(2,repeated.nodes.size)
    assertEquals(3,repeated.totalPages)
 }
 @Test(expected=IllegalArgumentException::class) fun rejectWrongPage(){
    val p=LegacyPage("Catalogue","",emptyList(),currentPage=1,totalPages=4)
    appendLegacyPage(p,p.copy(currentPage=3))
 }
 @Test fun originalRegistryUsesAdvertisedServiceOnly(){
    val p=parseLegacyPage("""<channel><item><title>Studio</title><link>?srv=mosfilm&amp;req=catalog</link></item><item><title>Other</title><link>?srv=ntv&amp;req=catalog</link></item></channel>""",base)
    assertEquals(base+"?srv=mosfilm&req=catalog",legacySourceLink(base,p,"mosfilm"))
    assertNull(legacySourceLink(base,p,"radiopotok"))
    assertNull(legacySourceLink(base,p,"unknown"))
 }
 @Test fun rejectAmbiguousServiceLinks(){
    val p=parseLegacyPage("""<channel><item><title>Studio</title><link>?srv=mosfilm&amp;srv=other&amp;req=catalog</link></item></channel>""",base)
    assertNull(legacySourceLink(base,p,"mosfilm"))
 }
}
