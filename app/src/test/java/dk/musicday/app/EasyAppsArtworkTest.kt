package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class EasyAppsArtworkTest {
 @Test fun ukrainianHostPassesBothValidationStages(){
  for(url in listOf("https://ukrtone.com/uploads/posts/fixture.jpg","https://www.ukrtone.com/images/fixture.webp")){
   assertEquals(url,EasyAppsCatalog.image(url,"uk"))
   assertEquals("",EasyAppsCatalog.image(url,"ru"))
  }
  assertEquals("https://ukrtone.com/uploads/posts/fixture.jpg",EasyAppsCatalog.image("http://ukrtone.com/uploads/posts/fixture.jpg","uk"))
  assertEquals("https://ukrtone.com/images/fixture.jpg",EasyAppsCatalog.image("//ukrtone.com/images/fixture.jpg","uk"))
 }
 @Test fun russianCoverAndHostRestrictionsRemainIntact(){
  val russian="https://hitmcdn.com/covers/fixture.jpg"
  assertEquals(russian,EasyAppsCatalog.image(russian,"ru"))
  for(url in listOf("https://ukrtone.com.evil.example/images/fixture.jpg","https://ukrtone.com:8443/images/fixture.jpg","https://user@ukrtone.com/images/fixture.jpg","https://ukrtone.com/images/fixture.mp3","https://ukrtone.com/index.php?do=download&id=1")){
   assertEquals(url,"",EasyAppsCatalog.image(url,"uk"))
  }
  assertFalse(EasyAppsCatalog.mediaHost("ukrtone.com"))
 }
}
