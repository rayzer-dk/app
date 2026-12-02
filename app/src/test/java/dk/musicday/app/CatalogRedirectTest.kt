package dk.musicday.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class CatalogRedirectTest {
 private val original="https://z3.fm/?sort=views".toHttpUrl()
 private val hosts=setOf("z3.fm","m.z3.fm","www.z3.fm")
 @Test fun permitsSameProviderAndRelativeUrls(){
  assertEquals("https://m.z3.fm/?sort=views",CatalogRedirect.target(original,"https://m.z3.fm/?sort=views",hosts).toString())
  assertEquals("https://z3.fm/new/",CatalogRedirect.target(original,"/new/",hosts).toString())
 }
 @Test fun blocksUnknownAndInsecureTargets(){
  for(url in listOf("https://evil.example/","http://z3.fm/","https://z3.fm.evil.example/","https://z3.fm:444/","https://user:pass@z3.fm/"))assertNull(CatalogRedirect.target(original,url,hosts))
  assertNull(CatalogRedirect.target(original,null,hosts))
 }
}
