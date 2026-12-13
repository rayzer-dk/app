package com.glavtvnext.player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {
    @Test fun catalogAndSettings() {
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            assertTrue("Catalog not shown",device.wait(Until.hasObject(By.text("Каталог")),10000))
            val tv=InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
            if(tv) {
                // Initial TV focus is on Catalog; exercise real remote D-pad events.
                val menu=listOf("Избранное","История","Источники","Настройки")
                for(label in menu){
                    assertTrue("D-pad down failed",device.pressDPadDown())
                    assertTrue("TV focus did not reach "+label,device.wait(Until.hasObject(By.desc(label).focused(true)),5000))
                }
                assertTrue("D-pad select failed",device.pressDPadCenter())
            } else {
                val settings=device.wait(Until.findObject(By.desc("Настройки")),3000)
                if(settings==null){
                    device.swipe(device.displayWidth*9/10,device.displayHeight*9/10,device.displayWidth/10,device.displayHeight*9/10,20)
                }
                val button=device.wait(Until.findObject(By.desc("Настройки")),5000)
                assertNotNull("Settings tab missing",button)
                button.click()
            }
            assertTrue("Settings not opened",device.wait(Until.hasObject(By.text("Качество видео")),10000))
            assertTrue(device.wait(Until.hasObject(By.text("1080p")),5000))
        } finally { scenario.close() }
    }
}
