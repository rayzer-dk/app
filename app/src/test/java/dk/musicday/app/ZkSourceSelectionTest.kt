package dk.musicday.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ZkSourceSelectionTest {
 @Test fun defaultsAndOldWebChoiceOpenNativeZk() {
  assertEquals("easyapps", ZkSourceSelection.initial(null, false))
  assertEquals("easyapps", ZkSourceSelection.initial("auto", false))
  assertEquals("easyapps", ZkSourceSelection.initial("z3", false))
 }
 @Test fun explicitSourceChoicesRemainAvailable() {
  assertEquals("audius", ZkSourceSelection.initial("audius", false))
  assertEquals("z3", ZkSourceSelection.initial("z3", true))
  assertEquals("auto", ZkSourceSelection.initial("auto", true))
 }
}
