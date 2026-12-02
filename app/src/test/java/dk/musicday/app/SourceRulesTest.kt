package dk.musicday.app
import org.junit.Assert.*
import org.junit.Test
class SourceRulesTest{
 @Test fun commonsLicenses(){
  assertEquals("by-sa",Rules.commonsLicense("CC BY-SA 4.0","https://creativecommons.org/licenses/by-sa/4.0/"))
  assertEquals("pdm",Rules.commonsLicense("Public domain",""))
  assertNull(Rules.commonsLicense("Unknown","https://example.org/license"))
 }
 @Test fun downloads(){
  val t=Track("a","A",uri="https://example.org/music.ogg",source="Wikimedia Commons",license="by",sourcePage="https://commons.wikimedia.org/wiki/File:A.ogg")
  assertTrue(Rules.canSave(t));assertFalse(Rules.canSave(t.copy(source="Audius")));assertFalse(Rules.canSave(t.copy(license="unknown")))
 }
}
