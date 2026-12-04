package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class ZkSourceSelectionTest {
 @Test fun defaultsAndRemovedSourcesReturnToNativeZk() {
  for(saved in listOf(null,"","auto","z3","zaycev","ukrtone","audius","soundcloud","jamendo","archive","openverse","pisniua","muzportal","unknown"))
   assertEquals(saved ?: "missing", "easyapps", ZkSourceSelection.initial(saved))
 }
 @Test fun thePickerHasOneEntryPerNativeSource() {
  val keys=ZkSourceSelection.choices.map { it.first }
  val labels=ZkSourceSelection.choices.map { it.second }
  assertEquals(listOf("easyapps","commons"), keys)
  assertEquals(labels.size, labels.toSet().size)
  keys.forEach { assertEquals(it,ZkSourceSelection.initial(it)) }
  assertFalse(ZkSourceSelection.selectable("z3"))
 }
}
