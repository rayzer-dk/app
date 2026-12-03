package dk.musicday.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppVersionTest {
 @Suppress("DEPRECATION")
 @Test fun labelMatchesInstalledPackage(){
  val c=InstrumentationRegistry.getInstrumentation().targetContext
  val info=c.packageManager.getPackageInfo(c.packageName,0)
  assertEquals("Версия "+info.versionName,AppVersion.installedLabel(c))
 }
}
