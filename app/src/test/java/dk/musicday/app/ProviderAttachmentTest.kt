package dk.musicday.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ProviderAttachmentTest {
 @Test fun sameOriginOnly(){
  val start="https://m.z3.fm/download/file".toHttpUrl()
  assertNotNull(ProviderAttachment.redirect(start,"/download/next",start,"z3"))
  assertNull(ProviderAttachment.redirect(start,"https://z3.fm/download/file",start,"z3"))
  assertNull(ProviderAttachment.redirect(start,"https://evil.example/file",start,"z3"))
  assertNull(ProviderAttachment.redirect(start,"http://m.z3.fm/file",start,"z3"))
  assertNull(ProviderAttachment.redirect(start,"https://m.z3.fm:8443/file",start,"z3"))
 }
 @Test fun headersRejectControlCharacters(){
  assertEquals("",ProviderAttachment.safeHeader("a\r\nCookie: other",512))
  assertEquals("",ProviderAttachment.safeHeader("abcdef",4))
  assertEquals("abcd",ProviderAttachment.safeHeader("abcd",4))
 }
}
