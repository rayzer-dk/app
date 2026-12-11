package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
class PeredelkaCatalogTest{
 @Test fun actualCardShape(){
    val feed=peredelkaFeeds.first()
    val html="""<div class="base-card grid-item"><a class="base-card__title" href="/episodes/kv/room/">Новая комната</a><img data-src="/upload/room.jpg"><div class="base-card__text">ЭФИР: 05/12/2026</div></div><div class="base-card grid-item"><a class="base-card__title" href="https://example.org/episodes/kv/fake/">Fake</a></div>"""
    val row=parsePeredelkaCatalog(html,feed).single()
    assertEquals("Новая комната",row.title)
    assertEquals("https://peredelka.tv/upload/room.jpg",row.image)
    assertEquals(PEREDELKA_PAGE,row.mime)
    assertEquals(PEREDELKA_KV+"?PAGEN_1=2",peredelkaPageUrl(feed,2))
    assertTrue(supportsCataloguePaging(feed))
 }
 @Test fun publisherMediaOnly(){
    val base=PEREDELKA_KV+"room/"
    assertEquals("https://peredelka.tv/media/a.mp4" to "video/mp4",peredelkaMedia("""<video><source src="/media/a.mp4"></video>""",base))
    assertNull(peredelkaMedia("""<iframe src="https://example.org/a"></iframe><video src="https://example.org/a.mp4"></video>""",base))
 }
}
