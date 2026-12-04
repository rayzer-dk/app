package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class RadioBrowseTest {
 @Test fun combinesNameCountryGenreAndOffset(){
  val args=RadioBrowse.arguments(" DR P3 & Jazz ",RadioBrowse.mode("jazz","dk",true),40)
  assertEquals("hidebroken=true&limit=40&offset=40&order=name&reverse=false&name=DR+P3+%26+Jazz&countrycode=DK&tag=jazz",args)
 }
 @Test fun clearingSearchKeepsCountryAndDefaultSort(){
  assertEquals("hidebroken=true&limit=40&offset=0&order=clickcount&reverse=true&countrycode=UA",
   RadioBrowse.arguments("",RadioBrowse.mode("all","UA",false),0))
 }
 @Test fun picksCountriesByRussianAndEnglishNamesAndIsoCode(){
  assertTrue("DK" in RadioBrowse.countries("Дания"))
  assertTrue("UA" in RadioBrowse.countries("Ukraine"))
  assertTrue("US" in RadioBrowse.countries("US"))
  assertFalse(RadioBrowse.arguments("",RadioBrowse.mode("all","DK&name=bad",false),0).contains("countrycode"))
 }
}
