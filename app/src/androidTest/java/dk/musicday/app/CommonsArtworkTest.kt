package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommonsArtworkTest {
 private val cover="https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Record_cover.jpg/250px-Record_cover.jpg"
 private fun info()=JSONObject("""{"url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/Recording.ogg","mime":"audio/ogg","descriptionurl":"https://commons.wikimedia.org/wiki/File:Recording.ogg","extmetadata":{"Artist":{"value":"Artist"},"LicenseShortName":{"value":"CC BY 4.0"},"LicenseUrl":{"value":"https://creativecommons.org/licenses/by/4.0/"}}}""")
 private fun page()=JSONObject().put("pageid",123).put("title","File:Recording.ogg")
 private fun image(url:String)=JSONObject().put("source",url).put("width",250).put("height",250)
 @Test fun associatedPageImageIsKeptInCatalogWithoutChangingAudio(){
  val p=page().put("pageimage","Record cover.jpg").put("thumbnail",image(cover))
  val i=info()
  p.put("imageinfo",org.json.JSONArray().put(i))
  val result=JSONObject().put("query",JSONObject().put("pages",org.json.JSONArray().put(p)))
  val row=Catalog.parseCommons(result).single()
  assertEquals(cover,row.artwork)
  assertEquals(i.getString("url"),row.uri)
  assertEquals(i.getString("descriptionurl"),row.sourcePage)
 }
 @Test fun actualFileThumbnailAcceptedWhenPageImageAbsent(){
  val i=info().put("thumbmime","image/jpeg").put("thumburl",cover).put("thumbwidth",250).put("thumbheight",250)
  assertEquals(cover,Catalog.commonsArtwork(page(),i))
 }
 @Test fun missingGenericOrUntrustedImagesRemainBlank(){
  assertEquals("",Catalog.commonsArtwork(page(),info()))
  for((name,url) in listOf(
    "Fileicon-ogg.png" to "https://upload.wikimedia.org/wikipedia/commons/a/ab/Fileicon-ogg.png",
    "License.png" to "https://upload.wikimedia.org/wikipedia/commons/a/ab/CC-BY.png",
    "Cover.jpg" to "https://example.org/cover.jpg",
    "Cover.jpg" to "https://upload.wikimedia.org.evil.example/wikipedia/commons/cover.jpg",
    "Cover.jpg" to "https://upload.wikimedia.org/wikipedia/commons/a/ab/Recording.ogg",
    "Cover.jpg" to "http://upload.wikimedia.org/wikipedia/commons/a/ab/Cover.jpg"
   )){
    val p=page().put("pageimage",name).put("thumbnail",image(url))
    assertEquals(url,"",Catalog.commonsArtwork(p,info()))
  }
 }
}
