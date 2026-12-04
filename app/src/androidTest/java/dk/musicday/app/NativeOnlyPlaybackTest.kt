package dk.musicday.app

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeOnlyPlaybackTest {
 @Suppress("DEPRECATION")
 @Test fun musicWebPlayerIsNotInstalledAndCatalogueIsNotAudio(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val web=ComponentName(c,c.packageName+".WebPlayerActivity")
  val result=runCatching{c.packageManager.getActivityInfo(web,0)}
  assertTrue("The legacy website player must not be registered",result.exceptionOrNull() is PackageManager.NameNotFoundException)
  val zaycev=Track("zaycev:123","Catalog entry","Artist",uri="",source="Зайцев.NET",sourcePage="https://zaycev.net/pages/1/123.shtml")
  assertFalse(Rules.playable(zaycev))
  assertFalse(Rules.canSave(zaycev))
  assertFalse(Rules.playable(zaycev.copy(uri=zaycev.sourcePage)))
 }
}
